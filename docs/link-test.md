# Bước 1: đo đường truyền trên máy thật

Điện thoại sinh một số mỗi giây trong 30 phút, gửi sang đồng hồ, đồng hồ xác nhận từng số.

## Cài đặt

**App Android.** Mở thư mục `android/` bằng Android Studio rồi bấm Run, hoặc:

```
cd android
gradlew.bat :app:installDebug
```

**Mini app đồng hồ.** Cần Node.js 22.12 trở lên, và tài khoản Zepp để tạo mã QR. Với Node 20, `zeus` dừng ngay
vì lỗi `ERR_REQUIRE_ESM`.

```
cd watch
npm install
npx zeus login
npx zeus preview
```

1. Chọn `round` hoặc `square` theo mặt đồng hồ.
2. Bật Developer Mode: app Zepp, biểu tượng người ở góc trên bên phải, Settings, About, bấm biểu tượng Zepp 7 lần.
3. Tab Device, kéo xuống cuối, General, Developer Mode, bấm dấu **+** góc trên bên phải, Scan, rồi quét mã QR.

`appId` trong `watch/app.json` (1098437) là số tạm. Nếu `zeus preview` từ chối, tạo app trên
[Zepp Open Platform](https://console.zepp.com/) rồi thay bằng id được cấp.

**Pin.** Trong cài đặt pin của Android, đặt cả **Moto Nav** và **Zepp** thành không hạn chế (Unrestricted).

## Đo thử 2 phút

1. Mở Moto Nav trên điện thoại, bấm **Đo thử 2 phút**.
2. Mở Moto Nav trên đồng hồ. Số phải bắt đầu chạy trong vài giây.
3. Không thấy số chạy thì đọc dòng dưới cùng trên đồng hồ:
   - `Lỗi: …`: Side Service chạy nhưng không gọi được app Android.
   - `Đang nối điện thoại...` hoặc `Mất tín hiệu`: đồng hồ chưa nói chuyện được với Side Service. Xem log trong
     Developer Mode của app Zepp.

## Đo 30 phút

1. Rút sạc điện thoại (đang sạc thì Android không vào Doze, kết quả sẽ đẹp hơn thật).
2. Bấm **Đo 30 phút**, mở app trên đồng hồ, chờ số chạy.
3. Tắt màn hình điện thoại, cất vào túi như lúc đi xe. Đeo đồng hồ bình thường. Không mở lại điện thoại.
4. Sau khoảng 31 phút, mở app và bấm **Gửi file log**. File `link-test-….csv` cũng nằm trong thư mục Download.

Màn hình đồng hồ sẽ sáng suốt lượt đo, vì tắt thì hệ thống thoát mini app.

## Đo 30 phút, 3 giây một gói

Làm y như trên, chỉ khác nút bấm. So hai lượt để biết gửi thưa hơn có làm Bluetooth bớt ngắt không.
Trong log có dòng `period_1000` hoặc `period_3000`. Các ngưỡng tính theo gói chỉ áp dụng cho lượt 1 giây.

## Kết quả đã đo (2026-12-31, Android 17, OS4.0)

- 1 giây một gói: 5 đợt đứt 45 đến 81 giây trong hai lượt, thiếu 9,3% và 13,4%. Chưa đạt.
- Cả 5 đợt trùng với lúc Bluetooth Classic ngắt, mã 0x0E (Connection Rejected Security Reasons), theo
  `adb shell dumpsys bluetooth_manager`. Zepp không bị đóng băng hay bị tắt trong các đợt này.
- 3 giây một gói: 600/600 gói có xác nhận trong 30 phút, tắt màn hình thiếu 0/597, không đợt đứt nào.
  Trễ khứ hồi giữa 417 ms, p95 812 ms, lớn nhất 1472 ms.
- 1 giây một gói, đo lại sau khi bật tự khởi chạy cho Bluetooth: dừng ở 902 gói, thiếu 70 (7,8%), một đợt đứt 47 giây và
  một đợt nữa ở cuối. Tự khởi chạy không ngăn được việc đứt.
- Kết luận tạm: gửi thưa giảm đứt rõ rệt, nhưng lượt 3 giây mới có một lần nên chưa chắc. Bước 3 không gửi đều mỗi giây,
  và đồng hồ vẫn phải xử lý được khi mất tín hiệu tới khoảng 80 giây.

## Đọc kết quả

| Dòng | Ý nghĩa |
| --- | --- |
| Side Service không lấy | App Zepp bị hệ thống dừng hoặc làm chậm. Thường do tối ưu pin. |
| Đã lấy, không có xác nhận | Mất trên đoạn BLE hoặc trên đồng hồ. |
| Trễ khứ hồi | Điện thoại đến đồng hồ rồi quay lại, đo bằng một đồng hồ duy nhất. Trễ một chiều luôn nhỏ hơn số này. |
| Khoảng cách nhịp lớn nhất | Phải gần 1000 ms. Lớn hơn nhiều nghĩa là chính app Android bị ngủ. |
| Số lần mở trang | Lớn hơn 1 nghĩa là mini app bị thoát giữa chừng. |

Ngưỡng đề xuất để sang bước 2: thiếu không quá 1%, thiếu liên tiếp không quá 3 gói, p95 khứ hồi dưới 2 giây.
Ở 50 km/h xe đi khoảng 14 m mỗi giây, nên trễ 1 giây còn chấp nhận được với mốc rung 50 m.

## Cột trong file CSV

`ms` là thời gian từ lúc điện thoại khởi động. `event` gồm `gen` (sinh gói), `fetch` (Side Service đã lấy),
`ack` (đồng hồ đã nhận), `contact`, `screen_on`, `screen_off`, `doze_on`, `doze_off`, `battery_exempt`,
`battery_optimized`, `zepp_exempt`, `zepp_optimized`, `light_doze_on`, `light_doze_off` (Android 13 trở lên), và `side`, `watch`
(ghi chú lỗi, xem `docs/protocol.md`). Các dòng cuối bắt đầu bằng `#` là phần tóm tắt.
