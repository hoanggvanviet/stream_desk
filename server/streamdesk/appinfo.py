"""Lấy tên hiển thị và icon (PNG) của một file .exe trên Windows bằng ctypes."""
from __future__ import annotations

import ctypes
import io
import os
from ctypes import wintypes
from functools import lru_cache

from PIL import Image

_version = ctypes.WinDLL("version", use_last_error=True)
_shell32 = ctypes.WinDLL("shell32", use_last_error=True)
_user32 = ctypes.WinDLL("user32", use_last_error=True)
_gdi32 = ctypes.WinDLL("gdi32", use_last_error=True)

_version.GetFileVersionInfoSizeW.argtypes = [wintypes.LPCWSTR, ctypes.POINTER(wintypes.DWORD)]
_version.GetFileVersionInfoSizeW.restype = wintypes.DWORD
_version.GetFileVersionInfoW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD, ctypes.c_void_p]
_version.GetFileVersionInfoW.restype = wintypes.BOOL
_version.VerQueryValueW.argtypes = [ctypes.c_void_p, wintypes.LPCWSTR, ctypes.POINTER(ctypes.c_void_p), ctypes.POINTER(wintypes.UINT)]
_version.VerQueryValueW.restype = wintypes.BOOL

_shell32.ExtractIconExW.argtypes = [wintypes.LPCWSTR, ctypes.c_int, ctypes.POINTER(wintypes.HICON), ctypes.POINTER(wintypes.HICON), wintypes.UINT]
_shell32.ExtractIconExW.restype = wintypes.UINT
_user32.DestroyIcon.argtypes = [wintypes.HICON]
_user32.GetIconInfo.argtypes = [wintypes.HICON, ctypes.c_void_p]
_user32.GetDC.argtypes = [wintypes.HWND]
_user32.GetDC.restype = wintypes.HDC
_user32.ReleaseDC.argtypes = [wintypes.HWND, wintypes.HDC]
_gdi32.GetDIBits.argtypes = [wintypes.HDC, wintypes.HBITMAP, wintypes.UINT, wintypes.UINT, ctypes.c_void_p, ctypes.c_void_p, wintypes.UINT]
_gdi32.GetObjectW.argtypes = [wintypes.HANDLE, ctypes.c_int, ctypes.c_void_p]
_gdi32.DeleteObject.argtypes = [wintypes.HGDIOBJ]


class _ICONINFO(ctypes.Structure):
    _fields_ = [
        ("fIcon", wintypes.BOOL),
        ("xHotspot", wintypes.DWORD),
        ("yHotspot", wintypes.DWORD),
        ("hbmMask", wintypes.HBITMAP),
        ("hbmColor", wintypes.HBITMAP),
    ]


class _BITMAP(ctypes.Structure):
    _fields_ = [
        ("bmType", wintypes.LONG),
        ("bmWidth", wintypes.LONG),
        ("bmHeight", wintypes.LONG),
        ("bmWidthBytes", wintypes.LONG),
        ("bmPlanes", wintypes.WORD),
        ("bmBitsPixel", wintypes.WORD),
        ("bmBits", ctypes.c_void_p),
    ]


class _BITMAPINFOHEADER(ctypes.Structure):
    _fields_ = [
        ("biSize", wintypes.DWORD),
        ("biWidth", wintypes.LONG),
        ("biHeight", wintypes.LONG),
        ("biPlanes", wintypes.WORD),
        ("biBitCount", wintypes.WORD),
        ("biCompression", wintypes.DWORD),
        ("biSizeImage", wintypes.DWORD),
        ("biXPelsPerMeter", wintypes.LONG),
        ("biYPelsPerMeter", wintypes.LONG),
        ("biClrUsed", wintypes.DWORD),
        ("biClrImportant", wintypes.DWORD),
    ]


@lru_cache(maxsize=256)
def display_name(exe_path: str | None, fallback: str) -> str:
    """FileDescription của exe (ví dụ 'Google Chrome'), nếu không có thì dùng tên file."""
    pretty = os.path.splitext(fallback)[0]
    pretty = pretty[:1].upper() + pretty[1:]
    if not exe_path:
        return pretty
    try:
        size = _version.GetFileVersionInfoSizeW(exe_path, None)
        if not size:
            return pretty
        buf = ctypes.create_string_buffer(size)
        if not _version.GetFileVersionInfoW(exe_path, 0, size, buf):
            return pretty
        ptr = ctypes.c_void_p()
        length = wintypes.UINT()
        if not _version.VerQueryValueW(buf, r"\VarFileInfo\Translation", ctypes.byref(ptr), ctypes.byref(length)) or length.value < 4:
            langs = [(0x0409, 0x04B0)]
        else:
            arr = ctypes.cast(ptr, ctypes.POINTER(wintypes.WORD))
            langs = [(arr[i * 2], arr[i * 2 + 1]) for i in range(length.value // 4)]
        for lang, cp in langs + [(0x0409, 0x04B0), (0x0409, 0x04E4)]:
            key = rf"\StringFileInfo\{lang:04x}{cp:04x}\FileDescription"
            if _version.VerQueryValueW(buf, key, ctypes.byref(ptr), ctypes.byref(length)) and length.value > 1:
                text = ctypes.wstring_at(ptr.value, length.value - 1).strip()
                if text:
                    return text
    except OSError:
        pass
    return pretty


@lru_cache(maxsize=256)
def icon_png(exe_path: str | None) -> bytes | None:
    """Icon lớn của exe dưới dạng PNG (thường 32x32), hoặc None."""
    if not exe_path:
        return None
    large = wintypes.HICON()
    if _shell32.ExtractIconExW(exe_path, 0, ctypes.byref(large), None, 1) == 0 or not large.value:
        return None
    try:
        return _hicon_to_png(large)
    except Exception:  # noqa: BLE001 - icon chỉ để trang trí
        return None
    finally:
        _user32.DestroyIcon(large)


def _hicon_to_png(hicon: wintypes.HICON) -> bytes | None:
    info = _ICONINFO()
    if not _user32.GetIconInfo(hicon, ctypes.byref(info)):
        return None
    try:
        if not info.hbmColor:
            return None
        bmp = _BITMAP()
        _gdi32.GetObjectW(info.hbmColor, ctypes.sizeof(bmp), ctypes.byref(bmp))
        w, h = bmp.bmWidth, bmp.bmHeight
        header = _BITMAPINFOHEADER()
        header.biSize = ctypes.sizeof(header)
        header.biWidth = w
        header.biHeight = -h  # top-down
        header.biPlanes = 1
        header.biBitCount = 32
        header.biCompression = 0  # BI_RGB
        pixels = ctypes.create_string_buffer(w * h * 4)
        hdc = _user32.GetDC(None)
        try:
            _gdi32.GetDIBits(hdc, info.hbmColor, 0, h, pixels, ctypes.byref(header), 0)
        finally:
            _user32.ReleaseDC(None, hdc)
        img = Image.frombuffer("RGBA", (w, h), pixels.raw, "raw", "BGRA", 0, 1)
        if img.getchannel("A").getextrema() == (0, 0):
            # Icon kiểu cũ không có alpha: dùng mask để tạo nền trong suốt.
            mask_buf = ctypes.create_string_buffer(w * h * 4)
            hdc = _user32.GetDC(None)
            try:
                _gdi32.GetDIBits(hdc, info.hbmMask, 0, h, mask_buf, ctypes.byref(header), 0)
            finally:
                _user32.ReleaseDC(None, hdc)
            mask = Image.frombuffer("RGBA", (w, h), mask_buf.raw, "raw", "BGRA", 0, 1).convert("L")
            img.putalpha(mask.point(lambda v: 0 if v else 255))
        out = io.BytesIO()
        img.save(out, "PNG")
        return out.getvalue()
    finally:
        if info.hbmColor:
            _gdi32.DeleteObject(info.hbmColor)
        if info.hbmMask:
            _gdi32.DeleteObject(info.hbmMask)
