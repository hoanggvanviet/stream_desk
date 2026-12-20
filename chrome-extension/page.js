// Chạy trong ngữ cảnh của trang YouTube Music: đọc hàng chờ, playlist, vị trí phát
// và thực hiện lệnh chọn bài mà không tải lại trang (nhạc không bị ngắt).
(() => {
  const send = (msg) => window.postMessage({ source: "streamdesk-page", msg: { ...msg, source: "ytm" } }, location.origin);
  const text = (t) => (t?.runs || []).map((r) => r.text).join("") || t?.simpleText || "";
  const thumb = (t) => {
    const list = t?.thumbnails || t?.musicThumbnailRenderer?.thumbnail?.thumbnails || [];
    const url = list.length ? list[list.length - 1].url : "";
    return url.replace(/=w\d+-h\d+/, "=w120-h120");
  };

  function navigate(endpoint) {
    document.querySelector("ytmusic-app")?.dispatchEvent(
      new CustomEvent("yt-navigate", { bubbles: true, composed: true, detail: { endpoint } }),
    );
  }

  function queueItems() {
    // Hàng chờ (#contents) + phần tự phát tiếp (#automix-contents). Bài có cả bản audio
    // và video nằm trong một "wrapper": bỏ bản phụ (#counterpart-renderer).
    return [...document.querySelectorAll("ytmusic-player-queue ytmusic-player-queue-item")]
      .filter((el) => el.data && !el.closest("#counterpart-renderer"));
  }

  function readQueue() {
    const els = queueItems();
    const items = els.map((el) => ({
      vid: el.data.videoId || "",
      title: text(el.data.title),
      artist: text(el.data.shortBylineText) || text(el.data.longBylineText),
      len: text(el.data.lengthText),
      thumb: thumb(el.data.thumbnail),
    }));
    const current = els.findIndex((el) => el.hasAttribute("selected") || el.data.selected);
    return { items, current };
  }

  function readPlaylists() {
    const out = [];
    for (const g of document.querySelectorAll("ytmusic-guide-entry-renderer")) {
      const id = g.data?.navigationEndpoint?.browseEndpoint?.browseId || "";
      if (!id.startsWith("VL")) continue; // chỉ lấy playlist (VL...)
      if (out.some((p) => p.id === id)) continue;
      out.push({ id, title: text(g.data.formattedTitle), sub: text(g.data.subtitle) });
    }
    return out;
  }

  let lastQueue = "";
  let lastPos = "";
  function tick(force) {
    const q = { type: "ytm_queue", available: true, ...readQueue(), playlists: readPlaylists() };
    const qs = JSON.stringify(q);
    if (force || qs !== lastQueue) {
      lastQueue = qs;
      send(q);
    }
    const v = document.querySelector("video");
    if (v) {
      const p = {
        type: "ytm_pos",
        pos: Math.floor(v.currentTime || 0),
        dur: Math.floor(isFinite(v.duration) ? v.duration : 0),
        paused: v.paused,
      };
      const ps = JSON.stringify(p);
      if (force || ps !== lastPos) {
        lastPos = ps;
        send(p);
      }
    }
  }

  function run(cmd) {
    switch (cmd.action) {
      case "play_queue": {
        const el = queueItems().find((e) => e.data.videoId === cmd.vid) || queueItems()[cmd.index];
        const ep = el?.data?.navigationEndpoint || el?.data?.queueNavigationEndpoint;
        if (ep) navigate(ep);
        break;
      }
      case "play_video":
        navigate({ watchEndpoint: { videoId: cmd.vid } });
        break;
      case "play_playlist":
        navigate({ watchEndpoint: { playlistId: String(cmd.id).replace(/^VL/, "") } });
        break;
      case "seek": {
        const v = document.querySelector("video");
        if (v && isFinite(cmd.pos)) v.currentTime = cmd.pos;
        break;
      }
    }
    setTimeout(() => tick(false), 600);
  }

  window.addEventListener("message", (e) => {
    if (e.source !== window || e.data?.source !== "streamdesk-bridge") return;
    const m = e.data.msg;
    if (m.type === "resync") tick(true);
    else if (m.type === "ytm_cmd") run(m);
  });

  setInterval(() => tick(false), 1000);
  tick(true);
})();
