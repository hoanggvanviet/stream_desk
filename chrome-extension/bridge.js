// Cầu nối: trang (page.js, chạy trong ngữ cảnh của trang) <-> service worker của extension.
let port = null;

function open() {
  port = chrome.runtime.connect({ name: "ytm" });
  port.onMessage.addListener((m) => window.postMessage({ source: "streamdesk-bridge", msg: m }, location.origin));
  port.onDisconnect.addListener(() => {
    port = null;
    setTimeout(open, 1000); // service worker khởi động lại: nối lại
  });
  // Nhờ trang gửi lại toàn bộ trạng thái cho kết nối mới.
  window.postMessage({ source: "streamdesk-bridge", msg: { type: "resync" } }, location.origin);
}

window.addEventListener("message", (e) => {
  if (e.source !== window || e.data?.source !== "streamdesk-page") return;
  try { port?.postMessage(e.data.msg); } catch { /* đang nối lại */ }
});

open();
