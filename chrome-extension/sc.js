// Chạy trong ngữ cảnh của trang SoundCloud: đọc "Next up", playlist của tài khoản, vị trí phát;
// tìm bài và chọn bài bằng cách chuyển trang nội bộ (nhạc không bị ngắt, trang không tải lại).
(() => {
  const SOURCE = "sc";
  const API = "https://api-v2.soundcloud.com";
  const send = (msg) => window.postMessage({ source: "streamdesk-page", msg: { ...msg, source: SOURCE } }, location.origin);
  const $ = (s, root = document) => root.querySelector(s);
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const path = (href) => {
    try {
      return new URL(href, location.origin).pathname;
    } catch {
      return "";
    }
  };
  const fmt = (ms) => {
    const s = Math.floor((ms || 0) / 1000);
    const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = String(s % 60).padStart(2, "0");
    return h ? `${h}:${String(m).padStart(2, "0")}:${x}` : `${m}:${x}`;
  };
  const secs = (t) => (t || "").trim().split(":").reduce((a, b) => a * 60 + (parseInt(b, 10) || 0), 0);
  const art = (url) => (url || "").replace(/-(large|t\d+x\d+|small|badge|tiny)\./, "-t120x120.");
  const bgUrl = (el) => (el?.style?.backgroundImage || "").match(/url\("?([^")]+)"?\)/)?.[1] || "";

  // ---------------------------------------------------------------- API (client_id lấy từ chính trang)

  function clientId() {
    for (const e of performance.getEntriesByType("resource")) {
      const m = e.name.match(/[?&]client_id=([^&]+)/);
      if (m) return m[1];
    }
    return null;
  }

  async function api(p, params = {}) {
    const cid = clientId();
    if (!cid) throw new Error("no client_id");
    const u = new URL(API + p);
    for (const [k, v] of Object.entries({ ...params, client_id: cid })) u.searchParams.set(k, v);
    const headers = {};
    const tok = document.cookie.match(/(?:^|; )oauth_token=([^;]+)/)?.[1];
    if (tok) headers.Authorization = `OAuth ${tok}`;
    const r = await fetch(u, { headers });
    if (!r.ok) throw new Error(`HTTP ${r.status}`);
    return r.json();
  }

  const trackItem = (t) => ({
    vid: path(t.permalink_url),
    title: t.title || "",
    artist: t.publisher_metadata?.artist || t.user?.username || "",
    len: fmt(t.full_duration || t.duration),
    thumb: art(t.artwork_url || t.user?.avatar_url),
  });

  // ---------------------------------------------------------------- chuyển trang + bấm phát

  function go(p) {
    if (location.pathname === p) return;
    history.pushState({}, "", p);
    dispatchEvent(new PopStateEvent("popstate", { state: {} }));
  }

  /** Mở trang của bài / playlist rồi bấm nút phát lớn ở đầu trang. */
  async function openAndPlay(p) {
    go(p);
    for (let i = 0; i < 40; i++) {
      await sleep(250);
      if (location.pathname !== p) continue;
      const btn = $(".fullHero__playButton .sc-button-play, .listenHero .sc-button-play, .sc-button-play.sc-button-xxlarge");
      if (!btn) continue;
      await sleep(300); // để trang gắn xong sự kiện
      if (!btn.classList.contains("sc-button-pause") && !btn.classList.contains("playing")) btn.click();
      return;
    }
  }

  // ---------------------------------------------------------------- hàng chờ

  function nowPlaying() {
    const a = $(".playbackSoundBadge__titleLink");
    if (!a) return null;
    return {
      vid: path(a.getAttribute("href")),
      title: a.getAttribute("title") || a.textContent.trim(),
      artist: ($(".playbackSoundBadge__lightLink")?.getAttribute("title") || "").trim(),
      len: ($(".playbackTimeline__duration span[aria-hidden]")?.textContent || "").trim(),
      thumb: art(bgUrl($(".playbackSoundBadge__avatar span.sc-artwork"))),
    };
  }

  function queueRows() {
    return [...document.querySelectorAll(".queue__itemWrapper")].filter((w) => w.querySelector("a[href]"));
  }

  function readQueue() {
    const cur = nowPlaying();
    const items = queueRows().map((w) => {
      const all = [...w.querySelectorAll("a[href]")];
      // Mỗi dòng có thêm dòng nguồn "From Related tracks: …" (cũng là link tới một bài): bỏ qua nó.
      const links = all.filter((a) => !a.closest('[class*="context"]') && !/^\s*(from|từ)\s/i.test(a.textContent));
      const depth = (a) => path(a.href).split("/").filter(Boolean).length;
      const t =
        links.find((a) => /title/i.test(a.className) && depth(a) >= 2) ||
        links.find((a) => depth(a) >= 2) ||
        links[0] ||
        all[0];
      const u = links.find((a) => a !== t && depth(a) === 1) || links.find((a) => a !== t && /user|artist|username/i.test(a.className));
      return {
        vid: path(t.href),
        title: (t.getAttribute("title") || t.textContent).trim().replace(/^(from|từ)\s[^:]*:\s*/i, ""),
        artist: (u?.getAttribute("title") || u?.textContent || "").trim(),
        len: (w.querySelector('[class*="duration"]')?.textContent || "").trim(),
        thumb: art(bgUrl(w.querySelector("span.sc-artwork"))),
      };
    });
    if (!cur) return { items, current: -1 };
    let current = items.findIndex((x) => x.vid === cur.vid);
    if (current < 0) {
      items.unshift(cur);
      current = 0;
    }
    return { items, current };
  }

  // Bảng "Next up" chỉ có nội dung sau khi được mở một lần: mở rồi đóng ngay khi trang vừa tải.
  async function primeQueue() {
    for (let i = 0; i < 20 && !$(".playbackSoundBadge__showQueue"); i++) await sleep(500);
    const toggle = $(".playbackSoundBadge__showQueue");
    if (!toggle || $(".playControls.m-queueVisible")) return;
    toggle.click();
    await sleep(400);
    if ($(".playControls.m-queueVisible")) $(".queue__hide")?.click() || toggle.click();
  }

  // ---------------------------------------------------------------- playlist (cần đăng nhập)

  let playlists = [];
  async function loadPlaylists() {
    if (!document.cookie.includes("oauth_token=")) return;
    try {
      const me = await api("/me");
      const r = await api(`/users/${me.id}/playlists/liked_and_owned`, { limit: 50 });
      const out = [{ id: "/you/likes", title: "Bài đã thích", sub: "" }];
      for (const it of r.collection || []) {
        const p = it.playlist || it.system_playlist;
        if (!p?.permalink_url) continue;
        const n = p.track_count ?? p.tracks?.length;
        out.push({ id: path(p.permalink_url), title: p.title || "", sub: [p.user?.username, n != null ? `${n} bài` : ""].filter(Boolean).join(" · ") });
      }
      playlists = out;
    } catch {
      /* chưa đăng nhập hoặc SoundCloud đổi API */
    }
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
    const ctl = $(".playControl");
    const pos = {
      type: "ytm_pos",
      pos: secs($(".playbackTimeline__timePassed span[aria-hidden]")?.textContent),
      dur: secs($(".playbackTimeline__duration span[aria-hidden]")?.textContent),
      paused: !ctl?.classList.contains("playing"),
    };
    const ps = JSON.stringify(pos);
    if (force || ps !== lastPos) {
      lastPos = ps;
      send(pos);
    }
  }

  function seek(sec) {
    const bar = $(".playbackTimeline__progressWrapper");
    const dur = secs($(".playbackTimeline__duration span[aria-hidden]")?.textContent);
    if (!bar || !dur) return;
    const r = bar.getBoundingClientRect();
    const x = r.left + (r.width * Math.min(Math.max(sec / dur, 0), 0.999));
    const y = r.top + r.height / 2;
    for (const type of ["mousedown", "mouseup", "click"]) {
      bar.dispatchEvent(new MouseEvent(type, { bubbles: true, clientX: x, clientY: y, button: 0 }));
    }
  }

  async function run(cmd) {
    switch (cmd.action) {
      case "play_queue": {
        const row = queueRows().find((w) => [...w.querySelectorAll("a[href]")].some((a) => path(a.href) === cmd.vid));
        const btn = row?.querySelector(".sc-button-play, [class*='play']");
        if (btn) btn.click();
        else if (cmd.vid && cmd.vid !== nowPlaying()?.vid) await openAndPlay(cmd.vid);
        break;
      }
      case "play_video":
        if (cmd.vid) await openAndPlay(cmd.vid);
        break;
      case "play_playlist":
        if (cmd.id) await openAndPlay(String(cmd.id));
        break;
      case "seek":
        if (isFinite(cmd.pos)) seek(cmd.pos);
        break;
      case "search": {
        let items = [];
        let error = false;
        try {
          const r = await api("/search/tracks", { q: String(cmd.q || ""), limit: 25 });
          items = (r.collection || []).filter((t) => t.permalink_url).map(trackItem);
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

  primeQueue();
  setTimeout(() => loadPlaylists().then(() => tick(false)), 3000);
  setInterval(loadPlaylists, 5 * 60 * 1000);
  setInterval(() => tick(false), 1000);
  tick(true);
})();
