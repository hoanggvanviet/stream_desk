// Giữ một kết nối WebSocket tới server StreamDesk trên máy (cổng 8765, đường dẫn /ytm)
// khi có ít nhất một tab YouTube Music / YouTube / SoundCloud đang mở.
// Nhiều tab cùng mở: chỉ tab đang phát (hoặc vừa phát gần nhất) được gửi lên điện thoại
// và nhận lệnh chọn bài.

const URL = "ws://127.0.0.1:8765/ytm";
const tabs = new Map(); // port -> { last: {loại tin: chuỗi JSON}, playedAt }
let active = null;
let ws = null;
let retry = null;

const isOpen = () => ws && ws.readyState === WebSocket.OPEN;

function sendState(port) {
  const t = tabs.get(port);
  if (!t || !isOpen()) return;
  for (const s of Object.values(t.last)) ws.send(s);
}

/** Đổi tab đang theo dõi (gửi ngay trạng thái của tab mới lên điện thoại). */
function setActive(port) {
  if (port === active) return;
  active = port;
  sendState(active);
}

/** Tab đang theo dõi không còn (hoặc đã dừng phát): chọn tab khác đang phát, không có thì tab mới phát gần nhất. */
function pickActive() {
  let best = null;
  for (const [port, t] of tabs) {
    if (!best) { best = port; continue; }
    const b = tabs.get(best);
    if ((t.playing && !b.playing) || (t.playing === b.playing && t.playedAt > b.playedAt)) best = port;
  }
  setActive(best);
}

function connect() {
  if (ws || tabs.size === 0) return;
  clearTimeout(retry);
  ws = new WebSocket(URL);
  ws.onopen = () => sendState(active);
  ws.onmessage = (e) => {
    let m;
    try { m = JSON.parse(e.data); } catch { return; }
    if (m.type === "ytm_cmd" && active) active.postMessage(m);
  };
  ws.onclose = () => {
    ws = null;
    if (tabs.size) retry = setTimeout(connect, 3000);
  };
  ws.onerror = () => {};
}

chrome.runtime.onConnect.addListener((port) => {
  if (port.name !== "ytm") return;
  tabs.set(port, { last: {}, playedAt: 0, playing: false });
  if (!active) active = port;
  port.onMessage.addListener((m) => {
    const t = tabs.get(port);
    if (!t) return;
    const s = JSON.stringify(m);
    if (m.type !== "ytm_results") t.last[m.type] = s;
    if (m.type === "ytm_pos") {
      const was = t.playing;
      t.playing = !m.paused;
      if (t.playing) t.playedAt = Date.now();
      // Chỉ đổi tab khi một tab VỪA bắt đầu phát, hoặc tab đang theo dõi dừng mà tab khác còn phát.
      // (Hai tab cùng phát thì giữ nguyên tab đang theo dõi, không nhảy qua lại.)
      if (t.playing && !was && port !== active) setActive(port);
      else if (!t.playing && was && port === active) pickActive();
    }
    if (port === active && isOpen()) ws.send(s);
  });
  port.onDisconnect.addListener(() => {
    tabs.delete(port);
    if (port === active) {
      active = null;
      pickActive();
    }
    if (tabs.size === 0 && ws) ws.close();
  });
  connect();
});

// Tin nhắn đều đặn giữ service worker không bị Chrome tắt khi đang kết nối.
setInterval(() => {
  if (isOpen()) ws.send('{"type":"ping"}');
}, 20000);
