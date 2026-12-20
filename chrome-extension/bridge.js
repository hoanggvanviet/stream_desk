// Cầu nối: trang (page.js, chạy trong ngữ cảnh của trang) <-> service worker của extension.
let port = null;

// Sau khi extension được tải lại (hoặc cập nhật), script cũ còn trong tab mất liên lạc vĩnh viễn:
// chrome.runtime.id biến mất và connect() ném lỗi "Extension context invalidated".
// Khi đó thôi nối lại; tải lại tab để script mới chạy.
const alive = () => {
  try {
    return !!chrome.runtime?.id;
  } catch {
    return false;
  }
};

function open() {
  if (!alive()) return;
  try {
    port = chrome.runtime.connect({ name: "ytm" });
  } catch {
    port = null;
    return;
  }
  port.onMessage.addListener((m) => window.postMessage({ source: "streamdesk-bridge", msg: m }, location.origin));
  port.onDisconnect.addListener(() => {
    void chrome.runtime.lastError; // đọc để Chrome không báo lỗi "Unchecked runtime.lastError"
    port = null;
    if (alive()) setTimeout(open, 1000); // service worker khởi động lại: nối lại
  });
  // Nhờ trang gửi lại toàn bộ trạng thái cho kết nối mới.
  window.postMessage({ source: "streamdesk-bridge", msg: { type: "resync" } }, location.origin);
}

window.addEventListener("message", (e) => {
  if (e.source !== window || e.data?.source !== "streamdesk-page") return;
  try {
    port?.postMessage(e.data.msg);
  } catch {
    port = null; // kết nối đã đứt; onDisconnect sẽ nối lại nếu còn được
  }
});

open();
