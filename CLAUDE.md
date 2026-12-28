# Quy tắc của dự án

Dẫn đường xe máy: điện thoại Android tính đường, đồng hồ Amazfit Active 2 hiện hướng rẽ, số mét và rung.
Dự án cá nhân, unofficial, không liên kết với Zepp Health hay Google. Trao đổi bằng tiếng Việt.

## Git

- Chỉ push lên `https://github.com/tunanm/zepp-moto-nav`. Không push code này lên bất kỳ nơi nào khác.
- Không tự tạo repo, không fork, không thêm remote khác.
- Không đụng tới repo hay thư mục nào khác trên máy.
- Repo này public: kiểm tra khóa bí mật trước mỗi commit. API key chỉ để trong `android/local.properties`
  (đã nằm trong `.gitignore`), không in ra log.

## Cách làm

- Làm theo thứ tự trong `README.md`. Bước trước chạy được trên máy thật rồi mới sang bước sau.
- Đọc tài liệu chính thức trước khi dùng API của Zepp OS hoặc Navigation SDK. Không đoán tên hàm.
  Ghi phiên bản và những gì tra được vào `docs/versions.md`.
- Điều gì chỉ kiểm tra được trên máy thật thì nói rõ cách kiểm tra, không coi là đã chạy.

## Kiến trúc đã chốt

- Điện thoại lo định tuyến, bám đường, đi lệch. Đồng hồ chỉ vẽ và rung. Phương tiện: xe máy (two-wheeler).
- Không gửi bản đồ hay ảnh sang đồng hồ. Chỉ gửi hướng rẽ, mét còn lại, tên đường, trạng thái.
- Rung 1 lần khi còn 200 m, 2 lần khi còn 50 m.
- Nhận điểm đến qua Share intent từ Google Maps.

## Lệnh

- `cd android && ./gradlew :core:test :app:assembleDebug`
- `cd watch && npm install && npm test && npx zeus build`
