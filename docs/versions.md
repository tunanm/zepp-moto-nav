# Phiên bản và tài liệu đã tra

Tra ngày 2026-12-28.

| Thành phần | Phiên bản |
| --- | --- |
| `@zeppos/zml` | 0.0.43 (không dùng 0.0.50, xem dưới) |
| `@zeppos/zeus-cli` | 1.10.3 |
| `@zeppos/device-types` | 4.0.0 |
| Node.js (để chạy `zeus`) | 22.12 trở lên |
| API_LEVEL tối thiểu của mini app | 3.6 |
| Android Gradle Plugin | 9.5.3 (cần Gradle 9.6.0, JDK 17 trở lên) |
| Kotlin | 2.5.0 |
| compileSdk / targetSdk / minSdk | 36 / 36 / 29 |

Bản zml 0.0.50 có class field tên `set`, `qjsc` 1.0.2 của Zeus hiểu nhầm là từ khóa nên `zeus preview` dừng với lỗi
`SyntaxError: invalid property name at app.js:1`. `zeus build` không gặp lỗi này. `watch/test/qjsc.test.js`
kiểm tra điều đó, nên hãy chạy `npm test` trước khi nâng phiên bản zml.

## Đồng hồ

Theo [danh sách thiết bị](https://docs.zepp.com/docs/reference/related-resources/device-list/):

| Bản | API_LEVEL | Màn hình | `deviceSource` |
| --- | --- | --- | --- |
| Active 2 (Round) | 4.2 | 466 x 466 | 8913152, 8913153, 8913155, 8913159, 10092800, 10092801, 10092803, 10092807 |
| Active 2 (Square) | 4.2 | 390 x 450 | 10223872, 10223873, 10223875 |

- Bản tròn có ba model, theo danh sách thiết bị mà Zeus tải về: A2437 (8913155, 8913159, 10092803, 10092807),
  A2433 có NFC (8913152, 8913153, 10092800, 10092801) và A2552 (10617091, chưa có trong tài liệu trên web).
  `zeus preview` đóng gói riêng cho từng bản, nên phải chọn đúng.
- Màn hình tắt khoảng 10 giây thì hệ thống thoát mini app
  ([setWakeUpRelaunch](https://docs.zepp.com/docs/reference/device-app-api/newAPI/display/setWakeUpRelaunch/)).
  Bước 1 giữ màn hình đồng hồ sáng bằng `setPageBrightTime`, `pauseDropWristScreenOff`, `pausePalmScreenOff`.
- [App Service](https://docs.zepp.com/docs/guides/framework/device/app-service/) chạy được khi màn hình đồng hồ tắt,
  dùng được BLE nhưng không có `setTimeout`/`setInterval`. Đây là lựa chọn cho bước 3 nếu giữ màn hình sáng quá tốn pin.
- [Fetch API](https://docs.zepp.com/docs/reference/side-service-api/fetch/) của Side Service nhận một object
  `{url, method, headers, body}`; `res.body` có thể là chuỗi hoặc object. Tài liệu không nói gì về `127.0.0.1`.
  Các dự án [SimpleZepp](https://github.com/iArti/SimpleZepp) và
  [Maps-Route-for-Amazfit-Active-2-Round](https://github.com/ZudaPradana/Maps-Route-for-Amazfit-Active-2-Round)
  mô tả cách nối này, còn ở đây thì chưa đo.

## Android

- Foreground service kiểu
  [`specialUse`](https://developer.android.com/develop/background-work/services/fgs/service-types).
  Từ bước 2, khi dùng vị trí, sẽ đổi sang `location`.
- Android 17 chặn loopback giữa các
  [hồ sơ người dùng khác nhau](https://developer.android.com/about/versions/17/behavior-changes-all):
  app này và app Zepp phải cùng một hồ sơ, không để một trong hai ở bản nhân đôi hay hồ sơ công việc.
- Android 17 có quyền mới `android.permission.USE_LOOPBACK_INTERFACE` (thấy trong mã framework). Chưa tìm được
  trang chính thức nói quyền này áp dụng thế nào, nên giữ `targetSdk` 36. Phải tra lại trước khi nâng lên 37.
