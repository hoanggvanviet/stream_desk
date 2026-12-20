"""WebSocket server: gửi trạng thái âm lượng cho điện thoại và nhận lệnh chỉnh."""
from __future__ import annotations

import asyncio
import json
import logging
import socket

from websockets.asyncio.server import ServerConnection, broadcast, serve
from websockets.exceptions import ConnectionClosed

from . import net, system
from .audio import AudioController

log = logging.getLogger("streamdesk.server")

POLL_SECONDS = 0.3
YTM_OFF = json.dumps({"type": "ytm_queue", "available": False, "items": [], "current": -1, "playlists": []})


class StreamDeskServer:
    def __init__(self) -> None:
        self.audio = AudioController()
        self.clients: set[ServerConnection] = set()
        self.state: dict | None = None
        self.icons: dict[str, str | None] = {}
        self._poke = asyncio.Event()
        self.media = system.Media()
        self.brightness = system.Brightness()
        self.sys_state: dict | None = None
        self.art: str | None = None
        self._sys_poke = asyncio.Event()
        self.ytm: ServerConnection | None = None
        self.ytm_queue: str = YTM_OFF
        self.ytm_pos: str | None = None
        self.ytm_source = "ytm"  # nguồn đang phát qua extension: ytm / yt / sc

    def _hello(self) -> str:
        info = net.lan_info()
        return json.dumps({
            "type": "hello",
            "name": socket.gethostname(),
            "mac": info.get("mac"),
            "broadcast": info.get("broadcast"),
            "ip": info.get("ip"),
        })

    async def handler(self, ws: ServerConnection) -> None:
        origin = ws.request.headers.get("Origin") if ws.request else None
        path = ws.request.path if ws.request else "/"
        if path.startswith("/ytm"):
            # Chỉ extension Chrome của StreamDesk được nối vào đường này.
            if not (origin or "").startswith("chrome-extension://"):
                await ws.close(1008, "forbidden")
                return
            await self.ytm_handler(ws)
            return
        if origin:
            # Trình duyệt luôn gửi Origin, app điện thoại thì không: chặn trang web lạ
            # trên máy tự nối vào để chỉnh âm lượng hay tắt máy.
            log.warning("Từ chối kết nối từ trang web: %s", origin)
            await ws.close(1008, "forbidden")
            return
        log.info("Điện thoại kết nối: %s", ws.remote_address)
        self.clients.add(ws)
        try:
            await ws.send(self._hello())
            if self.state:
                await ws.send(json.dumps({"type": "state", **self.state}))
            for gid, b64 in self.icons.items():
                if b64:
                    await ws.send(json.dumps({"type": "icon", "id": gid, "png": b64}))
            if self.sys_state:
                await ws.send(json.dumps({"type": "system", **self.sys_state}))
            await ws.send(json.dumps({"type": "art", "data": self.art}))
            await ws.send(self.ytm_queue)
            if self.ytm_pos:
                await ws.send(self.ytm_pos)
            async for raw in ws:
                await self._on_message(raw, ws)
        except ConnectionClosed:
            pass
        finally:
            self.clients.discard(ws)
            log.info("Điện thoại ngắt: %s", ws.remote_address)

    async def _on_message(self, raw, ws: ServerConnection) -> None:
        try:
            msg = json.loads(raw)
        except (TypeError, ValueError):
            return
        kind = msg.get("type")
        vol = msg.get("volume")
        muted = msg.get("muted")
        action = msg.get("action")
        if kind == "set_master":
            await self.audio.run(self.audio.set_master, vol, muted)
        elif kind == "set_app" and isinstance(msg.get("id"), str):
            await self.audio.run(self.audio.set_app, msg["id"], vol, muted)
        elif kind == "set_mic" and isinstance(muted, bool):
            await self.audio.run(self.audio.set_mic, muted)
        elif kind == "set_brightness" and isinstance(msg.get("value"), (int, float)):
            self.brightness.set(msg["value"])
        elif kind == "media" and action in ("play_pause", "next", "prev"):
            try:
                await self.media.control(action)
            except Exception:  # noqa: BLE001
                log.exception("Lệnh nhạc lỗi")
            await asyncio.sleep(0.25)
            self._sys_poke.set()
        elif kind == "power" and action in ("lock", "sleep", "restart", "shutdown"):
            log.info("Lệnh nguồn từ điện thoại: %s", action)
            asyncio.create_task(system.power_async(action))
        elif kind == "ytm_cmd":
            if self.ytm is not None:
                try:
                    await self.ytm.send(json.dumps(msg))
                except ConnectionClosed:
                    pass
            return
        elif kind == "ytm_search" and isinstance(msg.get("q"), str):
            if self.ytm is not None and self.ytm_source != "ytm":
                # YouTube / SoundCloud: trang trong Chrome tự tìm (dùng đúng tài khoản, đúng khu vực).
                try:
                    await self.ytm.send(json.dumps({"type": "ytm_cmd", "action": "search", "q": msg["q"]}))
                except ConnectionClosed:
                    await ws.send(json.dumps({"type": "ytm_results", "q": msg["q"], "items": [], "error": True}))
            else:
                asyncio.create_task(self._search(ws, msg["q"]))
            return
        elif kind == "ping":
            return
        self._poke.set()

    # ------------------------------------------------------------ YouTube Music

    async def ytm_handler(self, ws: ServerConnection) -> None:
        log.info("Extension StreamDesk (Chrome) đã nối")
        old, self.ytm = self.ytm, ws
        if old is not None:
            await old.close()
        try:
            async for raw in ws:
                try:
                    msg = json.loads(raw)
                except (TypeError, ValueError):
                    continue
                if msg.get("type") == "ytm_queue":
                    src = msg.get("source") or "ytm"
                    if src != self.ytm_source:
                        log.info("Nguồn nhạc trên Chrome: %s", src)
                        self.ytm_source = src
                    self.ytm_queue = raw
                    broadcast(self.clients, raw)
                elif msg.get("type") == "ytm_pos":
                    self.ytm_pos = raw
                    broadcast(self.clients, raw)
                elif msg.get("type") == "ytm_results":
                    broadcast(self.clients, raw)
        except ConnectionClosed:
            pass
        finally:
            if self.ytm is ws:
                self.ytm = None
                self.ytm_queue = YTM_OFF
                self.ytm_pos = None
                self.ytm_source = "ytm"
                broadcast(self.clients, YTM_OFF)
                log.info("Extension StreamDesk (Chrome) đã ngắt")

    async def _search(self, ws: ServerConnection, q: str) -> None:
        try:
            items = await asyncio.to_thread(system.ytm_search, q)
            reply = {"type": "ytm_results", "q": q, "items": items}
        except Exception:  # noqa: BLE001 - mất mạng, YouTube đổi API...
            log.exception("Tìm kiếm YouTube Music lỗi")
            reply = {"type": "ytm_results", "q": q, "items": [], "error": True}
        try:
            await ws.send(json.dumps(reply))
        except ConnectionClosed:
            pass

    async def system_loop(self) -> None:
        """Nhạc đang phát + độ sáng, cập nhật mỗi giây (hoặc ngay sau lệnh nhạc)."""
        while True:
            try:
                media, art, art_changed = await self.media.snapshot()
            except Exception:  # noqa: BLE001 - phiên nhạc có thể biến mất giữa chừng
                log.debug("Không đọc được nhạc", exc_info=True)
                media, art, art_changed = {"status": "none", "title": "", "artist": "", "app": ""}, None, False
            sys_state = {
                "media": media,
                "brightness": None if self.brightness.value is None else round(self.brightness.value, 2),
            }
            if art_changed:
                self.art = art
                broadcast(self.clients, json.dumps({"type": "art", "data": art}))
            if sys_state != self.sys_state:
                self.sys_state = sys_state
                broadcast(self.clients, json.dumps({"type": "system", **sys_state}))
            try:
                await asyncio.wait_for(self._sys_poke.wait(), 1.0)
            except asyncio.TimeoutError:
                pass
            self._sys_poke.clear()

    async def poll_loop(self) -> None:
        while True:
            try:
                snap = await self.audio.run(self.audio.snapshot)
            except Exception:  # noqa: BLE001 - thiết bị âm thanh có thể đổi giữa chừng
                log.exception("Không đọc được âm lượng")
                snap = None
            if snap is not None:
                for app in snap["apps"]:
                    if app["id"] not in self.icons:
                        b64 = await self.audio.run(self.audio.icon_b64, app["id"])
                        self.icons[app["id"]] = b64
                        if b64:
                            broadcast(self.clients, json.dumps({"type": "icon", "id": app["id"], "png": b64}))
                if snap != self.state:
                    self.state = snap
                    broadcast(self.clients, json.dumps({"type": "state", **snap}))
            try:
                await asyncio.wait_for(self._poke.wait(), POLL_SECONDS)
            except asyncio.TimeoutError:
                pass
            self._poke.clear()

    async def run(self, usb: bool = True) -> None:
        await net.start_discovery()
        async with serve(self.handler, "0.0.0.0", net.WS_PORT, ping_interval=10, ping_timeout=10):
            log.info("WebSocket đang nghe cổng %d", net.WS_PORT)
            tasks = [self.poll_loop(), self.system_loop()]
            if usb:
                tasks.append(net.adb_reverse_loop())
            await asyncio.gather(*tasks)
