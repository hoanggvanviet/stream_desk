"""Mạng: thông tin LAN (cho Wake-on-LAN), tìm PC qua UDP, và adb reverse cho cáp USB."""
from __future__ import annotations

import asyncio
import ipaddress
import json
import logging
import os
import shutil
import socket
import subprocess

import psutil

log = logging.getLogger("streamdesk.net")

WS_PORT = 8765
DISCOVERY_PORT = 8766
DISCOVERY_MAGIC = b"STREAMDESK_DISCOVER"


def lan_info() -> dict:
    """IP, MAC và địa chỉ broadcast của card mạng đang ra Internet (dùng cho Wake-on-LAN)."""
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            ip = s.getsockname()[0]
    except OSError:
        return {}
    for name, addrs in psutil.net_if_addrs().items():
        v4 = next((a for a in addrs if a.family == socket.AF_INET and a.address == ip), None)
        if not v4:
            continue
        mac = next((a.address for a in addrs if a.family == psutil.AF_LINK), None)
        bcast = None
        if v4.netmask:
            bcast = str(ipaddress.IPv4Network(f"{ip}/{v4.netmask}", strict=False).broadcast_address)
        return {
            "ip": ip,
            "mac": mac.replace("-", ":").upper() if mac else None,
            "broadcast": bcast,
            "interface": name,
        }
    return {"ip": ip}


class _DiscoveryProtocol(asyncio.DatagramProtocol):
    def __init__(self, name: str) -> None:
        self.name = name
        self.transport: asyncio.DatagramTransport | None = None

    def connection_made(self, transport) -> None:
        self.transport = transport

    def datagram_received(self, data: bytes, addr) -> None:
        if data.strip() == DISCOVERY_MAGIC and self.transport:
            reply = json.dumps({"app": "streamdesk", "port": WS_PORT, "name": self.name}).encode()
            self.transport.sendto(reply, addr)


async def start_discovery() -> None:
    loop = asyncio.get_running_loop()
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    sock.bind(("0.0.0.0", DISCOVERY_PORT))
    await loop.create_datagram_endpoint(lambda: _DiscoveryProtocol(socket.gethostname()), sock=sock)
    log.info("Discovery đang nghe UDP %d", DISCOVERY_PORT)


def find_adb() -> str | None:
    candidates = []
    for env in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(env):
            candidates.append(os.path.join(os.environ[env], "platform-tools", "adb.exe"))
    candidates.append(os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk", "platform-tools", "adb.exe"))
    for c in candidates:
        if os.path.isfile(c):
            return c
    return shutil.which("adb")


def _run(args: list[str]) -> str:
    flags = getattr(subprocess, "CREATE_NO_WINDOW", 0)
    res = subprocess.run(args, capture_output=True, text=True, timeout=10, creationflags=flags)
    return res.stdout


async def adb_reverse_loop() -> None:
    """Mỗi 3 giây: điện thoại nào cắm cáp thì chuyển localhost:8765 của nó về PC."""
    adb = find_adb()
    if not adb:
        log.warning("Không tìm thấy adb, chỉ dùng được Wi-Fi")
        return
    log.info("adb: %s", adb)
    while True:
        try:
            out = await asyncio.to_thread(_run, [adb, "devices"])
            serials = {
                parts[0]
                for line in out.splitlines()[1:]
                if len(parts := line.split()) == 2 and parts[1] == "device"
            }
            for serial in serials:
                rev = await asyncio.to_thread(_run, [adb, "-s", serial, "reverse", "--list"])
                if f"tcp:{WS_PORT}" not in rev:
                    await asyncio.to_thread(_run, [adb, "-s", serial, "reverse", f"tcp:{WS_PORT}", f"tcp:{WS_PORT}"])
                    log.info("adb reverse cho %s", serial)
        except (OSError, subprocess.SubprocessError) as e:
            log.debug("adb lỗi: %s", e)
        await asyncio.sleep(3)
