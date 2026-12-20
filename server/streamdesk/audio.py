"""Đọc và chỉnh âm lượng Windows (tổng + từng ứng dụng).

Mọi lời gọi COM chạy trên một luồng riêng duy nhất (đã CoInitialize), nên
AudioController chỉ được dùng qua `run()` từ asyncio.
"""
from __future__ import annotations

import asyncio
import base64
import concurrent.futures
import gc
from dataclasses import dataclass, field

import comtypes
import psutil
from ctypes import POINTER, cast

from comtypes import CLSCTX_ALL
from pycaw.pycaw import AudioUtilities, IAudioEndpointVolume

from . import appinfo

SYSTEM_ID = "system"


@dataclass
class _Group:
    id: str
    name: str
    exe: str | None
    volumes: list = field(default_factory=list)  # ISimpleAudioVolume
    active: bool = False


class AudioController:
    def __init__(self) -> None:
        self._pool = concurrent.futures.ThreadPoolExecutor(
            max_workers=1, initializer=comtypes.CoInitialize, thread_name_prefix="audio"
        )
        self._groups: dict[str, _Group] = {}
        self._endpoint = None
        self._endpoint_id = None
        self._mic_ep = None
        self._mic_id = None
        self._polls = 0
        # Đối tượng COM chỉ được giải phóng trên luồng audio (đã CoInitialize). Nếu bộ dọn rác
        # tự chạy ở luồng khác (ví dụ luồng tìm kiếm) mà gặp đối tượng COM thì Python bị
        # access violation. Vì vậy tắt dọn rác tự động và tự dọn trên luồng audio.
        gc.disable()

    async def run(self, fn, *args):
        return await asyncio.get_running_loop().run_in_executor(self._pool, fn, *args)

    # ---- chạy trên luồng audio ----
    def _master(self):
        device = AudioUtilities.GetSpeakers()
        if self._endpoint is None or device.id != self._endpoint_id:
            self._endpoint = device.EndpointVolume
            self._endpoint_id = device.id
        return self._endpoint

    def _mic(self):
        """IAudioEndpointVolume của micro mặc định, hoặc None nếu máy không có mic."""
        dev = AudioUtilities.GetMicrophone()
        if dev is None:
            self._mic_ep = self._mic_id = None
            return None
        dev_id = dev.GetId()
        if self._mic_ep is None or dev_id != self._mic_id:
            iface = dev.Activate(IAudioEndpointVolume._iid_, CLSCTX_ALL, None)
            self._mic_ep = cast(iface, POINTER(IAudioEndpointVolume))
            self._mic_id = dev_id
        return self._mic_ep

    def set_mic(self, muted: bool) -> None:
        mic = self._mic()
        if mic is not None:
            mic.SetMute(1 if muted else 0, None)

    def _refresh_sessions(self) -> None:
        groups: dict[str, _Group] = {}
        for s in AudioUtilities.GetAllSessions():
            if s.State == 2:  # expired
                continue
            if s.ProcessId == 0 or s.Process is None:
                gid, name, exe = SYSTEM_ID, "Hệ thống", None
            else:
                try:
                    proc_name = s.Process.name()
                    exe = s.Process.exe()
                except (psutil.Error, OSError):
                    continue
                gid = proc_name.lower()
                name = appinfo.display_name(exe, proc_name)
            g = groups.get(gid)
            if g is None:
                g = groups[gid] = _Group(gid, name, exe)
            g.volumes.append(s.SimpleAudioVolume)
            g.active = g.active or s.State == 1
        self._groups = groups

    def snapshot(self) -> dict:
        ep = self._master()
        self._refresh_sessions()
        apps = []
        for g in self._groups.values():
            try:
                vol = g.volumes[0].GetMasterVolume()
                muted = all(v.GetMute() for v in g.volumes)
            except comtypes.COMError:
                continue
            apps.append({"id": g.id, "name": g.name, "volume": round(vol, 3), "muted": bool(muted), "active": g.active})
        # Ứng dụng đang phát tiếng lên trước, âm thanh hệ thống luôn cuối.
        apps.sort(key=lambda a: (a["id"] == SYSTEM_ID, not a["active"], a["name"].lower()))
        try:
            mic = self._mic()
            mic_state = {"available": mic is not None, "muted": bool(mic.GetMute()) if mic else False}
        except comtypes.COMError:
            mic_state = {"available": False, "muted": False}
        self._polls += 1
        gc.collect(0 if self._polls % 10 else 2)
        return {
            "mic": mic_state,
            "master": {
                "volume": round(ep.GetMasterVolumeLevelScalar(), 3),
                "muted": bool(ep.GetMute()),
            },
            "apps": apps,
        }

    def icon_b64(self, gid: str) -> str | None:
        g = self._groups.get(gid)
        png = appinfo.icon_png(g.exe) if g else None
        return base64.b64encode(png).decode() if png else None

    def set_master(self, volume: float | None = None, muted: bool | None = None) -> None:
        ep = self._master()
        if volume is not None:
            ep.SetMasterVolumeLevelScalar(max(0.0, min(1.0, float(volume))), None)
            if volume > 0 and ep.GetMute():
                ep.SetMute(0, None)
        if muted is not None:
            ep.SetMute(1 if muted else 0, None)

    def set_app(self, gid: str, volume: float | None = None, muted: bool | None = None) -> None:
        g = self._groups.get(gid)
        if g is None:
            self._refresh_sessions()
            g = self._groups.get(gid)
            if g is None:
                return
        for v in g.volumes:
            try:
                if volume is not None:
                    v.SetMasterVolume(max(0.0, min(1.0, float(volume))), None)
                    if volume > 0 and v.GetMute():
                        v.SetMute(0, None)
                if muted is not None:
                    v.SetMute(1 if muted else 0, None)
            except comtypes.COMError:
                pass
