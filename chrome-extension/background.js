// Giữ một kết nối WebSocket tới server StreamDesk trên máy (cổng 8765, đường dẫn /ytm)
// khi có ít nhất một tab YouTube Music đang mở, và chuyển tin qua lại với tab đó.

const URL = "ws://127.0.0.1:8765/ytm";
const ports = new Set();
const last = {}; // tin gần nhất theo loại, gửi lại khi kết nối lại
let ws = null;
let retry = null;

function connect() {
  if (ws || ports.size === 0) return;
  clearTimeout(retry);
  ws = new WebSocket(URL);
  ws.onopen = () => {
    for (const s of Object.values(last)) ws.send(s);
  };
  ws.onmessage = (e) => {
    let m;
    try { m = JSON.parse(e.data); } catch { return; }
    if (m.type === "ytm_cmd") {
      // Gửi cho tab mới nhất (tab đang dùng để nghe).
      const p = [...ports].pop();
      if (p) p.postMessage(m);
    }
  };
  ws.onclose = () => {
    ws = null;
    if (ports.size) retry = setTimeout(connect, 3000);
  };
  ws.onerror = () => {};
}

chrome.runtime.onConnect.addListener((port) => {
  if (port.name !== "ytm") return;
  ports.add(port);
  port.onMessage.addListener((m) => {
    const s = JSON.stringify(m);
    last[m.type] = s;
    if (ws && ws.readyState === WebSocket.OPEN) ws.send(s);
  });
  port.onDisconnect.addListener(() => {
    ports.delete(port);
    if (ports.size === 0) {
      for (const k of Object.keys(last)) delete last[k];
      if (ws) ws.close();
    }
  });
  connect();
});

// Tin nhắn đều đặn giữ service worker không bị Chrome tắt khi đang kết nối.
setInterval(() => {
  if (ws && ws.readyState === WebSocket.OPEN) ws.send('{"type":"ping"}');
}, 20000);
