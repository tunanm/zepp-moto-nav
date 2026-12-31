# Đi thử và thu log

## Đi theo Google Maps (cách chính)

Moto Nav đọc thông báo dẫn đường của Google Maps. Không cần API key.

1. Cài APK và mini app như mục Cài đặt bên dưới, bỏ qua bước nhập key.
2. Bấm **Bắt đầu theo Google Maps**. Lần đầu app xin quyền truy cập thông báo. Nếu công tắc bị mờ vì app cài từ file APK:
   mở Thông tin ứng dụng, dấu ba chấm, **Cho phép chế độ cài đặt bị hạn chế**, rồi thử lại.
3. Mở Moto Nav trên đồng hồ, rồi chỉ đường trong Google Maps như bình thường.
4. Thoát chỉ đường trong Google Maps thì khoảng 20 giây sau Moto Nav tự dừng.

Giọng đọc là của Google Maps. Khi đồng hồ mất tín hiệu, Moto Nav không tự đọc thay.

**Chưa kiểm chứng:** các mẫu câu tiếng Việt trong `MapsNotice.kt` chưa được đối chiếu với thông báo thật. Hướng rẽ chỉ lấy từ
chữ. Nếu Maps chỉ để hướng rẽ trong hình mũi tên thì đồng hồ vẫn rung và hiện chữ, nhưng không có mũi tên.

Log có thêm: `maps_raw` (nguyên văn thông báo, **có tên đường**, và hình mũi tên thu nhỏ 24 x 24), `maps` (những gì app đọc được),
`maps_link`, `maps_gone`. Tắt công tắc **Ghi nguyên văn thông báo Google Maps** thì không có `maps_raw`.

## Cài đặt

1. Tải `moto-nav-apk` ở lần chạy mới nhất trong [Actions](https://github.com/tunanm/zepp-moto-nav/actions), giải nén,
   cài đè lên bản cũ.
2. Trên máy tính: `git pull`, `cd watch`, `npm install`, `npx zeus preview`, rồi quét QR bằng app Zepp.
3. Mở Moto Nav trên điện thoại, cấp quyền vị trí **chính xác**, thông báo và thiết bị ở gần.
4. Bấm **Nhập API key**, dán key rồi **Lưu**. Ô đó hiện tên gói và SHA-1: vào
   [Credentials](https://console.cloud.google.com/google/maps-apis/credentials), mở key, chọn giới hạn **Android apps**
   và nhập hai giá trị này.

Repo và APK đều không chứa key. Nếu tự build, có thể đặt `MAPS_API_KEY=…` trong `android/local.properties`.

## Thử đồng hồ khi chưa có key

Bấm **Chạy thử không cần key** rồi mở Moto Nav trên đồng hồ. App phát một chuyến đi giả khoảng 4 phút với 5 khúc rẽ, một lần
tính lại đường và lúc đến nơi. Không cần điểm đến, không gọi Google, không có giọng đọc. Dùng để kiểm tra mũi tên, số mét, lúc
rung, việc nối lại Bluetooth và file log. Phần đọc hướng rẽ thật từ Google thì phải có key mới thử được.

## Thử ở nhà với key

1. Google Maps: mở một địa điểm cách vài km, **Chia sẻ**, chọn **Moto Nav**.
2. Bấm **Xem trên bản đồ** để chắc đúng chỗ.
3. Bấm **Chạy mô phỏng**, đồng ý điều khoản của Google ở lần đầu, rồi mở Moto Nav trên đồng hồ.

Mô phỏng cũng tính là một điểm đến trong hạn mức. Cần thấy:

- Đồng hồ hiện mũi tên, số mét giảm dần, tên đường. Mũi tên khớp với giọng đọc.
- Rung 1 lần khi còn khoảng 200 m, 2 lần khi còn khoảng 50 m.
- Tắt Bluetooth: sau khoảng 10 giây đồng hồ rung 4 nhịp và báo MẤT TÍN HIỆU. Bật lại thì tự nối.
- Bấm **Dừng**: có file `trip-….txt` trong Download.

## Khi đi thật

Chọn điểm đến và bấm **Bắt đầu đi** trước khi lăn bánh, mở mini app trên đồng hồ, rồi cất điện thoại. Đồng hồ giữ sáng
suốt chuyến nên sẽ tốn pin. Để loa hoặc tai nghe bật ở các chuyến đầu: đồng hồ chưa được kiểm chứng.

## Trong log có gì

Mỗi dòng là một object JSON: `t` là ms từ lúc máy khởi động, `at` là giờ thật, `e` là loại sự kiện.

| `e` | Nội dung |
| --- | --- |
| `start`, `end` | Phiên bản, cài đặt, lý do dừng, tổng số gói |
| `nav` | Dữ liệu gốc từ Navigation SDK: mã rẽ, mét, trạng thái |
| `loc` | Tốc độ, sai số GPS, hướng |
| `pkt`, `fetch`, `ack` | Gói tạo ra, Side Service lấy, đồng hồ xác nhận (kèm `shown`: số mét đang hiện và lần rung) |
| `route`, `route_changed`, `rerouting`, `arrival` | Diễn biến tuyến đường |
| `voice`, `bt`, `screen`, `doze`, `battery` | Giọng đọc, Bluetooth, màn hình, tiết kiệm pin, pin |
| `side`, `watch` | Chẩn đoán khi có gói bị trễ hay mất, xem [protocol.md](protocol.md) |
| `*_error`, `failed`, `crash` | Lỗi |

Ngoài `maps_raw`, mặc định log **không** có tọa độ, tên điểm đến hay tên đường. Công tắc **Ghi tọa độ và điểm đến vào log** thêm tọa độ
và điểm đến; bật nó thì log cho biết bạn ở đâu, nên cân nhắc trước khi gửi cho ai. API key không bao giờ được ghi.
