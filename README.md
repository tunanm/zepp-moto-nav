# zepp-moto-nav

Dẫn đường xe máy: app Android tính đường, đồng hồ Amazfit Active 2 (Zepp OS) hiện mũi tên, số mét và rung.
Dự án cá nhân, unofficial, không liên kết với Zepp Health hay Google.

```
App Android -> HTTP 127.0.0.1 -> Side Service (trong app Zepp) -> BLE -> mini app trên đồng hồ
```

| Thư mục | Nội dung |
| --- | --- |
| `android/core` | HTTP server, gói dẫn đường, đọc link chia sẻ, bộ đếm đo đường truyền. Kotlin thuần, test chạy trên máy tính. |
| `android/app` | Navigation SDK, màn hình chính, log chuyến đi, màn hình đo. |
| `watch/` | Mini app Zepp OS và Side Service. |
| `docs/` | [Giao thức](docs/protocol.md), [đi thử](docs/ride-test.md), [đo đường truyền](docs/link-test.md), [phiên bản](docs/versions.md). |

## Tiến độ

1. **Thử đường truyền**: đã đo trên máy thật. 3 giây một gói thì đạt, mỗi giây một gói thì Bluetooth đứt.
2. **Navigation SDK**: đã có code, chưa chạy trên máy thật.
3. **Màn hình đồng hồ và rung**: đã có code, chưa chạy trên máy thật.
4. **Nhận điểm đến từ Share intent**: đã có code, chưa chạy trên máy thật.

## Đọc code theo thứ tự nào

1. `android/app/.../MainActivity.kt`, `PlaceResolver.kt`: nhận chia sẻ, đổi link thành tọa độ, xác nhận.
2. `android/app/.../NavService.kt`: một chuyến đi, từ lúc bắt đầu tới lúc ghi xong log.
3. `android/core/.../nav/`: `Turn.kt` đổi mã rẽ, `Guidance.kt` dựng gói, `NavFeed.kt` giữ gói mới nhất.
4. `android/core/.../link/`: `LinkServer.kt` và `Pairing.kt`.
5. `watch/app-side/index.js`, `watch/shared/relay.js`: chuyển gói sang đồng hồ.
6. `watch/shared/tracker.js`: trừ mét giữa hai gói, quyết định lúc rung. `watch/page/index.js`: vẽ.
