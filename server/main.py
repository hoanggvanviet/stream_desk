"""Stream Desk - chương trình chạy trên PC.

    python main.py            chạy kèm icon ở khay hệ thống (dùng pythonw để ẩn cửa sổ)
    python main.py --console  chạy trong terminal, log ra màn hình
    thêm --no-usb             không tự làm adb reverse (để thử kết nối Wi-Fi)
"""
from __future__ import annotations

import asyncio
import logging
import os
import sys
import threading

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from streamdesk.server import StreamDeskServer  # noqa: E402


def setup_logging(console: bool) -> None:
    handlers: list[logging.Handler] = [logging.FileHandler(os.path.join(HERE, "streamdesk.log"), encoding="utf-8")]
    if console:
        handlers.append(logging.StreamHandler())
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(levelname)s %(message)s", handlers=handlers)


def run_with_tray() -> None:
    import pystray
    from PIL import Image, ImageDraw

    loop = asyncio.new_event_loop()
    server = StreamDeskServer()

    def worker() -> None:
        asyncio.set_event_loop(loop)
        try:
            loop.run_until_complete(server.run())
        except Exception:  # noqa: BLE001
            logging.exception("Server dừng do lỗi")
            icon.stop()

    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle((6, 6, 58, 58), radius=12, fill=(30, 30, 30, 255))
    for i, h in enumerate((18, 34, 26)):
        x = 16 + i * 12
        d.rounded_rectangle((x, 50 - h, x + 7, 50), radius=3, fill=(120, 200, 255, 255))

    def quit_app(icon_, _item) -> None:
        icon_.stop()
        loop.call_soon_threadsafe(loop.stop)

    icon = pystray.Icon(
        "streamdesk",
        img,
        "Stream Desk",
        menu=pystray.Menu(pystray.MenuItem("Stream Desk đang chạy", None, enabled=False), pystray.MenuItem("Thoát", quit_app)),
    )
    threading.Thread(target=worker, daemon=True).start()
    icon.run()
    os._exit(0)


def main() -> None:
    console = "--console" in sys.argv
    setup_logging(console)
    if console:
        try:
            asyncio.run(StreamDeskServer().run(usb="--no-usb" not in sys.argv))
        except KeyboardInterrupt:
            pass
    else:
        run_with_tray()


if __name__ == "__main__":
    main()
