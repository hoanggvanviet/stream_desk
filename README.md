# Stream Desk

Biến điện thoại Android thành một màn điều khiển phụ cho máy tính Windows, kiểu Control Center của iPhone.

![Màn điều khiển](docs/screenshots/control.jpg)

## Tính năng

- **Âm lượng:** thanh trượt âm lượng tổng. Chạm vào thanh để mở bảng chỉnh riêng từng ứng dụng (Chrome, Discord, game…).
- **Độ sáng màn hình:** chỉnh độ sáng màn hình máy tính (DDC/CI) ngay từ điện thoại.
- **Mic và loa:** nút tắt/bật mic và tắt/bật tiếng nhanh.
- **Nguồn:** khóa máy, ngủ, khởi động lại, tắt máy (có hỏi lại trước khi ngủ, khởi động lại hoặc tắt).
- **Nhạc:** xem bài đang phát kèm ảnh bìa; phát/dừng, bài trước, bài sau.
- **YouTube Music, YouTube, SoundCloud:** xem hàng chờ, mở playlist, tìm bài và chọn bài để phát trên máy tính; chỉnh âm lượng Chrome ngay trên màn phát nhạc.
- **Đồng hồ StandBy:** tự hiện khi không dùng, có 3 kiểu (trắng, hồng, lật số).
- **Bật máy tính từ xa:** khi điện thoại không thấy máy tính, hiện nút gửi Wake-on-LAN.
- **Trợ lý giọng nói "Javit ơi":** gọi bằng giọng rồi ra lệnh tiếng Việt để bấm các nút trên app. Nhận dạng ngay trên điện thoại, không cần mạng, và chỉ nghe giọng chủ máy.
- **Không làm phiền:** khi mở app, điện thoại tự chặn thông báo; thoát app thì trở lại như cũ.
- **Kết nối:** qua cáp USB hoặc tự tìm máy tính trong cùng mạng Wi-Fi.

## Ảnh màn hình

| Giao diện tối | Đồng hồ kèm widget nhạc |
|---|---|
| ![Giao diện tối](docs/screenshots/control-dark.jpg) | ![Đồng hồ và widget nhạc](docs/screenshots/clock-music.jpg) |

| Âm lượng từng ứng dụng | Hỏi lại trước khi tắt máy |
|---|---|
| ![Âm lượng từng ứng dụng](docs/screenshots/app-volume.jpg) | ![Tắt máy](docs/screenshots/power.jpg) |

| Đang phát: hàng chờ, âm lượng Chrome | Playlist |
|---|---|
| ![Hàng chờ](docs/screenshots/now-playing.jpg) | ![Playlist](docs/screenshots/playlists.jpg) |

| Tìm bài | Đồng hồ StandBy trắng |
|---|---|
| ![Tìm kiếm](docs/screenshots/search.jpg) | ![Đồng hồ trắng](docs/screenshots/clock-white.jpg) |

| Đồng hồ StandBy hồng | Đồng hồ lật số |
|---|---|
| ![Đồng hồ hồng](docs/screenshots/clock-pink.jpg) | ![Đồng hồ lật](docs/screenshots/clock-flip.jpg) |

## Cài đặt

Cần: Windows 10/11, Python 3.13, điện thoại Android 8 trở lên, Chrome (nếu dùng YouTube Music, YouTube hoặc SoundCloud).

**1. Chương trình trên máy tính**

```powershell
cd server
python -m venv .venv
.venv\Scripts\pip install -r requirements.txt
powershell -ExecutionPolicy Bypass -File ..\scripts\install_autostart.ps1
```

Lệnh cuối cho chương trình tự chạy mỗi khi đăng nhập Windows (biểu tượng ở khay hệ thống, chuột phải → Thoát để tắt). Lần đầu nên chạy tay một lần bằng `.venv\Scripts\pythonw.exe main.py`.

**2. App trên điện thoại**

Cắm cáp, bật gỡ lỗi USB trên điện thoại, rồi:

```powershell
cd android
.\gradlew.bat installDebug
```

**3. Extension Chrome (không bắt buộc)**

1. Mở `chrome://extensions` trong Chrome, bật **Developer mode** ở góc trên bên phải.
2. Bấm **Load unpacked** và chọn thư mục `chrome-extension`.
3. Tải lại các tab `music.youtube.com`, `youtube.com`, `soundcloud.com` đang mở.

## Hướng dẫn sử dụng

**Kết nối:** mở app Stream Desk. App tự tìm máy tính qua cáp USB, không có cáp thì tìm qua Wi-Fi (điện thoại và máy tính phải chung mạng).

**Màn điều khiển**

| Thao tác | Kết quả |
|---|---|
| Kéo thanh loa | Chỉnh âm lượng tổng |
| Chạm thanh loa | Mở bảng âm lượng từng ứng dụng |
| Kéo thanh mặt trời | Chỉnh độ sáng màn hình máy tính |
| Chạm nút mic / loa | Tắt hoặc bật mic / tiếng |
| Chạm khối nhạc | Mở màn Đang phát |
| Chạm khóa / trăng / vòng tròn / nút nguồn | Khóa / ngủ / khởi động lại / tắt máy |
| Chạm 2 lần vào chỗ trống | Sang đồng hồ |

**Đồng hồ**

- Tự hiện sau 20 giây không chạm.
- Chạm 1 lần để quay lại màn điều khiển.
- Vuốt 2 ngón để đổi kiểu đồng hồ.
- Khi máy tính đang mở nhạc, widget nhạc hiện cạnh đồng hồ (bên phải khi để ngang, bên dưới khi để dọc): ảnh bìa, tên bài, nút phát/chuyển bài và âm lượng. Kéo từ phải sang trái ở bất kỳ đâu thì widget đi theo tay, kéo quá một đoạn rồi thả là widget tự trượt ra hết (chưa đủ thì trượt về); kéo ngược lại để ẩn; chạm vào widget để mở màn Đang phát. Đồng hồ tự thu nhỏ nhường chỗ.

**Đang phát (YouTube Music, YouTube, SoundCloud)**

Cần mở YouTube Music, YouTube hoặc SoundCloud trong Chrome đã cài extension. Mở nhiều trang cùng lúc thì điện thoại theo trang đang phát nhạc.

- **Tiếp theo:** hàng chờ hiện tại, chạm một bài để phát. Trên YouTube là danh sách phát đang mở, hoặc các video "Tiếp theo"; trên SoundCloud là "Next up".
- **Playlist:** playlist trong tài khoản của bạn (cần đăng nhập trên Chrome), chạm để phát cả playlist.
- **Tìm kiếm:** gõ tên bài, chạm kết quả để phát. Tìm trên đúng trang đang phát. Chuyển sang tab khác là từ khóa cũ được xóa.
- Kéo thanh thời gian để tua; thanh dưới nút phát chỉnh âm lượng riêng của Chrome.
- Kéo màn xuống để về màn điều khiển.

**Trợ lý giọng nói**

Chỉ nghe khi app đang mở (chấm cam nhỏ ở góc trên bên phải). Lần đầu mở app, cho phép dùng micro.

1. Nói **"Javit ơi"**: viền màn hình sáng lên. Trong 6 giây, nói lệnh. Hoặc nói liền: "Javit ơi tắt mic".
2. Đăng ký giọng: bấm nút **Cài đặt giọng** ở trên cùng, rồi nói "Javit ơi" 5 lần. Từ đó chỉ giọng bạn mới mở khóa được trợ lý; sau khi mở khóa, ai nói lệnh cũng được trong 10 giây (tự gia hạn sau mỗi lệnh). Muốn cài lại: "Javit ơi, xóa giọng".

| Nói | Làm |
|---|---|
| tăng / giảm âm lượng, âm lượng năm mươi | Âm lượng tổng |
| tắt tiếng / bật tiếng | Nút loa |
| tắt mic / bật mic | Nút mic |
| tăng / giảm độ sáng, độ sáng tám mươi | Độ sáng màn hình |
| phát nhạc / dừng nhạc / bài tiếp / bài trước | Khối nhạc |
| mở danh sách nhạc | Màn Đang phát |
| xem đồng hồ / quay lại | Chuyển màn hình |
| khóa máy | Khóa máy tính |
| cho máy ngủ / tắt máy / khởi động lại | Mở hộp hỏi lại, vẫn phải bấm xác nhận |

**Chặn thông báo**

Lần đầu mở app, bấm **Cấp quyền** ở trên cùng và bật Stream Desk trong danh sách "Quyền truy cập Không làm phiền". Sau đó mỗi lần mở app, thông báo trên điện thoại sẽ bị chặn (trừ báo thức và nhạc).

**Bật máy tính từ xa**

Khi máy tính đang ngủ hoặc tắt, app hiện nút bật máy. Điện thoại phải chung Wi-Fi với máy tính. Muốn bật từ trạng thái tắt hẳn thì cần bật Wake-on-LAN trong BIOS.
