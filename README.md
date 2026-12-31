# zepp-moto-nav

Dẫn đường xe máy: app Android tính đường, đồng hồ Amazfit Active 2 (Zepp OS) hiện mũi tên, số mét và rung.
Dự án cá nhân, unofficial, không liên kết với Zepp Health hay Google.

```
Thông báo Google Maps -> App Android -> HTTP 127.0.0.1 -> Side Service (trong app Zepp) -> BLE -> mini app trên đồng hồ
```

| Thư mục | Nội dung |
| --- | --- |
| `android/core` | HTTP server, gói dẫn đường, đọc link chia sẻ, bộ đếm đo đường truyền. Kotlin thuần, test chạy trên máy tính. |
| `android/app` | Navigation SDK, màn hình chính, log chuyến đi, màn hình đo. |
| `watch/` | Mini app Zepp OS và Side Service. |
| `docs/` | [Giao thức](docs/protocol.md), [đi thử](docs/ride-test.md), [đo đường truyền](docs/link-test.md), [phiên bản](docs/versions.md). |

## Tiến độ

1. **Thử đường truyền**: đã đo trên máy thật. 3 giây một gói thì đạt, mỗi giây một gói thì Bluetooth đứt.
2. **Nguồn dẫn đường**: đang chuyển sang đọc thông báo Google Maps, chưa chạy trên máy thật. Navigation SDK đã có code nhưng
   để dành, vì Google Cloud đòi nạp tiền trước.
3. **Màn hình đồng hồ và rung**: đã chạy với chuyến đi giả trên máy thật, chưa thử khi đi đường.
4. **Nhận điểm đến từ Share intent**: chỉ dùng với Navigation SDK. Đang lỗi trên máy thật, chưa sửa.

## Đọc code theo thứ tự nào

Đi theo Google Maps: `MapsListener.kt` nhận thông báo, `MapsNotice.kt` tách chữ thành số, `MapsGuide.kt` ước lượng mét giữa hai
lần cập nhật, rồi vào `NavService.kt` như các chế độ khác.

1. `android/app/.../MainActivity.kt`, `PlaceResolver.kt`: nhận chia sẻ, đổi link thành tọa độ, xác nhận.
2. `android/app/.../NavService.kt`: một chuyến đi, từ lúc bắt đầu tới lúc ghi xong log.
3. `android/core/.../nav/`: `Turn.kt` đổi mã rẽ, `Guidance.kt` dựng gói, `NavFeed.kt` giữ gói mới nhất.
4. `android/core/.../link/`: `LinkServer.kt` và `Pairing.kt`.
5. `watch/app-side/index.js`, `watch/shared/relay.js`: chuyển gói sang đồng hồ.
6. `watch/shared/tracker.js`: trừ mét giữa hai gói, quyết định lúc rung. `watch/page/index.js`: vẽ.
