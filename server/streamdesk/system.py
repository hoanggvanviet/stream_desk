"""Điều khiển hệ thống: nhạc đang phát, độ sáng màn hình (DDC/CI), nguồn (khóa/ngủ/khởi động lại/tắt)."""
from __future__ import annotations

import asyncio
import base64
import ctypes
import logging
import subprocess
import threading

from monitorcontrol import get_monitors

log = logging.getLogger("streamdesk.system")

# ---------------------------------------------------------------- nhạc

try:
    from winrt.windows.media.control import (
        GlobalSystemMediaTransportControlsSessionManager as _MediaManager,
    )
    from winrt.windows.storage.streams import Buffer, InputStreamOptions
except ImportError:  # thư viện chưa cài: tắt khối nhạc
    _MediaManager = None

_STATUS = {4: "playing", 5: "paused"}


class Media:
    """Thông tin bài đang phát (Spotify, Chrome, ...) qua Windows Media Session."""

    def __init__(self) -> None:
        self._mgr = None
        self._art_key: tuple | None = None

    async def _session(self):
        if _MediaManager is None:
            return None
        if self._mgr is None:
            self._mgr = await _MediaManager.request_async()
        return self._mgr.get_current_session()

    async def snapshot(self) -> tuple[dict, str | None, bool]:
        """(trạng thái, ảnh bìa base64 hoặc None, ảnh bìa có đổi không)."""
        s = await self._session()
        if s is None:
            changed = self._art_key is not None
            self._art_key = None
            return {"status": "none", "title": "", "artist": "", "app": ""}, None, changed
        props = await s.try_get_media_properties_async()
        status = _STATUS.get(int(s.get_playback_info().playback_status), "paused")
        app = (s.source_app_user_model_id or "").split("!")[-1].removesuffix(".exe")
        state = {"status": status, "title": props.title or "", "artist": props.artist or "", "app": app}
        key = (props.title, props.artist, app)
        if key == self._art_key:
            return state, None, False
        self._art_key = key
        art = await self._read_art(props.thumbnail)
        return state, art, True

    @staticmethod
    async def _read_art(ref) -> str | None:
        if ref is None:
            return None
        try:
            stream = await ref.open_read_async()
            size = int(stream.size)
            if not size or size > 2_000_000:
                return None
            buf = Buffer(size)
            await stream.read_async(buf, size, InputStreamOptions.READ_AHEAD)
            return base64.b64encode(bytes(buf)).decode()
        except Exception:  # noqa: BLE001 - ảnh bìa chỉ để trang trí
            log.debug("Không đọc được ảnh bìa", exc_info=True)
            return None

    async def control(self, action: str) -> None:
        s = await self._session()
        if s is None:
            _media_key(action)
            return
        if action == "play_pause":
            await s.try_toggle_play_pause_async()
        elif action == "next":
            await s.try_skip_next_async()
        elif action == "prev":
            await s.try_skip_previous_async()


def _media_key(action: str) -> None:
    """Không có phiên nhạc nào: gửi phím media như bàn phím thật."""
    vk = {"play_pause": 0xB3, "next": 0xB0, "prev": 0xB1}.get(action)
    if vk:
        ctypes.windll.user32.keybd_event(vk, 0, 0, 0)
        ctypes.windll.user32.keybd_event(vk, 0, 2, 0)


# ---------------------------------------------------------------- độ sáng


class Brightness:
    """Độ sáng mọi màn hình hỗ trợ DDC/CI. Lệnh DDC chậm nên chạy ở luồng riêng, lệnh mới đè lệnh cũ."""

    def __init__(self) -> None:
        self.value: float | None = None
        self._target: float | None = None
        self._wake = threading.Event()
        self._lock = threading.Lock()
        threading.Thread(target=self._worker, name="ddc", daemon=True).start()

    @property
    def available(self) -> bool:
        return self.value is not None

    def set(self, value: float) -> None:
        with self._lock:
            self._target = max(0.0, min(1.0, float(value)))
            self.value = self._target
        self._wake.set()

    def _worker(self) -> None:
        self._read()
        while True:
            woke = self._wake.wait(timeout=5)
            self._wake.clear()
            if woke:
                with self._lock:
                    target, self._target = self._target, None
                if target is not None:
                    self._write(target)
            else:
                self._read()

    def _read(self) -> None:
        values = []
        try:
            for m in get_monitors():
                try:
                    with m:
                        values.append(m.get_luminance())
                except Exception:  # noqa: BLE001 - màn hình không hỗ trợ
                    pass
        except Exception:  # noqa: BLE001
            pass
        with self._lock:
            if self._target is None:
                self.value = (max(values) / 100.0) if values else None

    @staticmethod
    def _write(v: float) -> None:
        for m in get_monitors():
            try:
                with m:
                    m.set_luminance(round(v * 100))
            except Exception:  # noqa: BLE001
                pass


# ---------------------------------------------------------------- nguồn


def power(action: str) -> None:
    flags = getattr(subprocess, "CREATE_NO_WINDOW", 0)
    if action == "lock":
        ctypes.windll.user32.LockWorkStation()
    elif action == "sleep":
        ctypes.windll.powrprof.SetSuspendState(0, 0, 0)
    elif action == "restart":
        subprocess.Popen(["shutdown", "/r", "/t", "0"], creationflags=flags)
    elif action == "shutdown":
        subprocess.Popen(["shutdown", "/s", "/t", "0"], creationflags=flags)


async def power_async(action: str) -> None:
    # Ngủ/khóa chặn luồng gọi; chạy ở luồng khác để server kịp gửi phản hồi trước.
    await asyncio.sleep(0.3)
    await asyncio.to_thread(power, action)


# ---------------------------------------------------------------- YouTube Music

_ytmusic = None


def ytm_search(q: str) -> list[dict]:
    """Tìm bài hát trên YouTube Music (không cần đăng nhập)."""
    global _ytmusic
    import re

    from ytmusicapi import YTMusic

    if _ytmusic is None:
        _ytmusic = YTMusic(location="VN")
    out = []
    for r in _ytmusic.search(q, filter="songs", limit=25):
        if not r.get("videoId"):
            continue
        thumbs = r.get("thumbnails") or []
        url = thumbs[-1]["url"] if thumbs else ""
        out.append({
            "vid": r["videoId"],
            "title": r.get("title") or "",
            "artist": ", ".join(a["name"] for a in r.get("artists") or [] if a.get("name")),
            "len": r.get("duration") or "",
            "thumb": re.sub(r"=w\d+-h\d+", "=w120-h120", url),
        })
    return out[:25]
