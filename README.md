# zepp-moto-nav

Dẫn đường xe máy: app Android tính đường, đồng hồ Amazfit Active 2 (Zepp OS) hiện mũi tên, số mét và rung.
Dự án cá nhân, unofficial, không liên kết với Zepp Health hay Google.

```
App Android -> HTTP 127.0.0.1 -> Side Service (trong app Zepp) -> BLE -> mini app trên đồng hồ
```

| Thư mục | Nội dung |
| --- | --- |
| `android/core` | Bộ đếm, thống kê, HTTP server. Kotlin thuần, test chạy trên máy tính. |
| `android/app` | Foreground service và màn hình đo. |
| `watch/` | Mini app Zepp OS và Side Service. |
| `docs/` | [Giao thức](docs/protocol.md), [cách đo bước 1](docs/link-test.md), [phiên bản](docs/versions.md). |

## Tiến độ

1. **Thử đường truyền**: đã có code, chưa đo trên máy thật.
2. Navigation SDK: in dữ liệu chặng rẽ ra logcat.
3. Ghép hai phần, vẽ màn hình đồng hồ và rung.
4. Nhận điểm đến từ Share intent.
