# Cho Stream Desk server tự chạy (ẩn, có icon ở khay hệ thống) mỗi khi đăng nhập Windows.
# Gỡ: .\install_autostart.ps1 -Remove
param([switch]$Remove)

$root = Split-Path -Parent $PSScriptRoot
$pythonw = Join-Path $root "server\.venv\Scripts\pythonw.exe"
$main = Join-Path $root "server\main.py"
$key = "HKCU:\Software\Microsoft\Windows\CurrentVersion\Run"

if ($Remove) {
    Remove-ItemProperty -Path $key -Name "StreamDesk" -ErrorAction SilentlyContinue
    Write-Output "Đã gỡ tự khởi động."
    return
}

Set-ItemProperty -Path $key -Name "StreamDesk" -Value "`"$pythonw`" `"$main`""
Write-Output "Đã bật tự khởi động: $pythonw $main"
