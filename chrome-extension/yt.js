// Chạy trong ngữ cảnh của trang YouTube (www.youtube.com): đọc danh sách phát / video tiếp theo,
// playlist của tài khoản, vị trí phát; tìm video và chọn bài mà không tải lại trang.
(() => {
  const SOURCE = "yt";
  const send = (msg) => window.postMessage({ source: "streamdesk-page", msg: { ...msg, source: SOURCE } }, location.origin);
  const text = (t) => (t?.runs || []).map((r) => r.text).join("") || t?.simpleText || t?.content || "";
  const thumbOf = (vid) => (vid ? `https://i.ytimg.com/vi/${vid}/mqdefault.jpg` : "");
  const player = () => document.querySelector("#movie_player");
  const fmt = (s) => {
    s = Math.floor(s || 0);
    const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = String(s % 60).padStart(2, "0");
    return h ? `${h}:${String(m).padStart(2, "0")}:${x}` : `${m}:${x}`;
  };

  function navigate(url, endpoint) {
    document.querySelector("ytd-app")?.dispatchEvent(
      new CustomEvent("yt-navigate", {
        bubbles: true,
        composed: true,
        detail: { endpoint: { commandMetadata: { webCommandMetadata: { url, webPageType: "WEB_PAGE_TYPE_WATCH", rootVe: 3832 } }, ...endpoint } },
      }),
    );
  }
  const playVideo = (vid) => navigate(`/watch?v=${vid}`, { watchEndpoint: { videoId: vid } });

  // ---------------------------------------------------------------- hàng chờ

  function currentVid() {
    if (location.pathname !== "/watch") return "";
    return new URLSearchParams(location.search).get("v") || "";
  }

  function playlistItems() {
    return [...document.querySelectorAll("ytd-playlist-panel-renderer#playlist ytd-playlist-panel-video-renderer")]
      .filter((el) => el.data?.videoId)
      .map((el) => ({
        vid: el.data.videoId,
        title: text(el.data.title),
        artist: text(el.data.shortBylineText) || text(el.data.longBylineText),
        len: text(el.data.lengthText),
        thumb: thumbOf(el.data.videoId),
      }));
  }

  function relatedItems() {
    const out = [];
    for (const el of document.querySelectorAll("#related yt-lockup-view-model, #related ytd-compact-video-renderer")) {
      const a = el.querySelector('a[href^="/watch"]');
      const vid = a && new URL(a.href, location.origin).searchParams.get("v");
      if (!vid || out.some((x) => x.vid === vid)) continue;
      const rows = [...el.querySelectorAll(".ytContentMetadataViewModelMetadataRow, #channel-name #text")];
      out.push({
        vid,
        title: (el.querySelector("h3, #video-title")?.textContent || "").trim(),
        artist: (rows[0]?.textContent || "").trim(),
        len: (el.querySelector(".ytBadgeShapeText, badge-shape, .badge-shape-wiz__text, #time-status #text")?.textContent || "").trim(),
        thumb: thumbOf(vid),
      });
    }
    return out.slice(0, 40);
  }

  function readQueue() {
    const vid = currentVid();
    if (!vid) return { items: [], current: -1 };
    const inList = playlistItems();
    if (inList.length && inList.some((x) => x.vid === vid)) {
      return { items: inList, current: inList.findIndex((x) => x.vid === vid) };
    }
    // Không có danh sách phát: bài đang xem + các video "Tiếp theo" bên phải.
    const p = player();
    const d = p?.getVideoData?.() || {};
    const self = {
      vid,
      title: d.video_id === vid ? d.title || document.title.replace(/ - YouTube$/, "") : document.title.replace(/ - YouTube$/, ""),
      artist: d.video_id === vid ? d.author || "" : "",
      len: fmt(p?.getDuration?.()),
      thumb: thumbOf(vid),
    };
    return { items: [self, ...relatedItems().filter((x) => x.vid !== vid)], current: 0 };
  }

  // ---------------------------------------------------------------- playlist (cần đăng nhập)

  async function sapisidHash() {
    const c = document.cookie.match(/(?:^|; )(?:SAPISID|__Secure-3PAPISID)=([^;]+)/);
    if (!c) return null;
    const ts = Math.floor(Date.now() / 1000);
    const buf = await crypto.subtle.digest("SHA-1", new TextEncoder().encode(`${ts} ${c[1]} ${location.origin}`));
    const hex = [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
    return `SAPISIDHASH ${ts}_${hex}`;
  }

  async function innertube(path, body) {
    const headers = { "content-type": "application/json", "X-Origin": location.origin };
    const auth = await sapisidHash();
    if (auth) {
      headers.Authorization = auth;
      headers["X-Goog-AuthUser"] = String(window.ytcfg?.get("SESSION_INDEX") ?? 0);
    }
    const r = await fetch(`/youtubei/v1/${path}?prettyPrint=false`, {
      method: "POST",
      headers,
      credentials: "include",
      body: JSON.stringify({ context: window.ytcfg?.get("INNERTUBE_CONTEXT"), ...body }),
    });
    return r.json();
  }

  let playlists = [];
  async function loadPlaylists() {
    try {
      const g = await innertube("guide", {});
      const out = [];
      (function walk(o) {
        if (!o || typeof o !== "object") return;
        const e = o.guideEntryRenderer;
        const id = e?.navigationEndpoint?.browseEndpoint?.browseId || "";
        if (id.startsWith("VL") && !out.some((p) => p.id === id)) {
          out.push({ id, title: text(e.formattedTitle) || e.title || "", sub: "" });
        }
        for (const k in o) walk(o[k]);
      })(g);
      // Mục cố định của tài khoản (Xem sau, Video đã thích) để đầu danh sách.
      const fixed = { VLWL: "Xem sau", VLLL: "Video đã thích" };
      out.sort((a, b) => (fixed[b.id] ? 1 : 0) - (fixed[a.id] ? 1 : 0));
      for (const p of out) if (fixed[p.id]) p.title = fixed[p.id];
      playlists = out;
    } catch {
      /* chưa đăng nhập hoặc YouTube đổi API: để trống */
    }
  }

  // ---------------------------------------------------------------- tìm kiếm

  async function search(q) {
    const r = await innertube("search", { query: q });
    const out = [];
    (function walk(o) {
      if (!o || typeof o !== "object" || out.length >= 25) return;
      if (o.videoRenderer?.videoId) {
        const v = o.videoRenderer;
        out.push({ vid: v.videoId, title: text(v.title), artist: text(v.ownerText || v.shortBylineText), len: text(v.lengthText), thumb: thumbOf(v.videoId) });
        return;
      }
      const l = o.lockupViewModel;
      if (l?.contentType === "LOCKUP_CONTENT_TYPE_VIDEO" && l.contentId) {
        const m = l.metadata?.lockupMetadataViewModel;
        const parts = m?.metadata?.contentMetadataViewModel?.metadataRows?.[0]?.metadataParts || [];
        let len = "";
        (function find(x) {
          if (len || !x || typeof x !== "object") return;
          if (x.thumbnailBadgeViewModel?.text) len = x.thumbnailBadgeViewModel.text;
          for (const k in x) find(x[k]);
        })(l.contentImage);
        out.push({ vid: l.contentId, title: m?.title?.content || "", artist: parts[0]?.text?.content || "", len, thumb: thumbOf(l.contentId) });
        return;
      }
      for (const k in o) walk(o[k]);
    })(r.contents);
    return out;
  }

  // ---------------------------------------------------------------- gửi trạng thái

  let lastQueue = "";
  let lastPos = "";
  function tick(force) {
    const q = { type: "ytm_queue", available: true, ...readQueue(), playlists };
    const qs = JSON.stringify(q);
    if (force || qs !== lastQueue) {
      lastQueue = qs;
      send(q);
    }
    const p = player();
    if (p?.getPlayerState && currentVid()) {
      const state = p.getPlayerState(); // 1 đang phát, 3 đang tải
      const pos = {
        type: "ytm_pos",
        pos: Math.floor(p.getCurrentTime?.() || 0),
        dur: Math.floor(p.getDuration?.() || 0),
        paused: !(state === 1 || state === 3),
      };
      const ps = JSON.stringify(pos);
      if (force || ps !== lastPos) {
        lastPos = ps;
        send(pos);
      }
    } else if (force || lastPos !== "none") {
      lastPos = "none";
      send({ type: "ytm_pos", pos: 0, dur: 0, paused: true });
    }
  }

  async function run(cmd) {
    switch (cmd.action) {
      case "play_queue":
      case "play_video": {
        const list = new URLSearchParams(location.search).get("list");
        const inList = cmd.action === "play_queue" && list && playlistItems().some((x) => x.vid === cmd.vid);
        if (inList) navigate(`/watch?v=${cmd.vid}&list=${list}`, { watchEndpoint: { videoId: cmd.vid, playlistId: list } });
        else if (cmd.vid) playVideo(cmd.vid);
        break;
      }
      case "play_playlist": {
        const id = String(cmd.id).replace(/^VL/, "");
        navigate(`/watch?list=${id}`, { watchEndpoint: { playlistId: id } });
        break;
      }
      case "seek": {
        const p = player();
        if (p?.seekTo && isFinite(cmd.pos)) p.seekTo(cmd.pos, true);
        break;
      }
      case "search": {
        let items = [];
        let error = false;
        try {
          items = await search(String(cmd.q || ""));
        } catch {
          error = true;
        }
        send({ type: "ytm_results", q: cmd.q, items, error });
        return;
      }
    }
    setTimeout(() => tick(false), 800);
  }

  window.addEventListener("message", (e) => {
    if (e.source !== window || e.data?.source !== "streamdesk-bridge") return;
    const m = e.data.msg;
    if (m.type === "resync") tick(true);
    else if (m.type === "ytm_cmd") run(m);
  });

  loadPlaylists().then(() => tick(false));
  setInterval(loadPlaylists, 5 * 60 * 1000);
  setInterval(() => tick(false), 1000);
  tick(true);
})();
