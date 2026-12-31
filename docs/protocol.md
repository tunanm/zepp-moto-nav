# Giao thức điện thoại <-> đồng hồ (v1, chỉ để thử đường truyền)

Mã nguồn: `LinkServer.kt`, `LinkTest.kt`, `watch/shared/relay.js`, `watch/page/index.js`.

## Điện thoại <-> Side Service

HTTP trên `127.0.0.1:47825`. Chỉ nghe loopback, nhưng app khác trên cùng điện thoại vẫn gọi được.
Bước 1 chỉ có bộ đếm nên chưa cần xác thực. Trước bước 3, khi có tên đường, phải thêm mã bí mật chung.

### `GET /v1/next?run=R&after=N&wait=MS`

Long poll. Trả về ngay khi có gói mới hơn `N`, hoặc sau `MS` (tối đa 8000).

```json
{"v":1,"run":1798430000000,"seq":12,"total":1800}
```

- `run`: mã của lượt đo. Nếu `R` khác `run` hiện tại thì `N` bị bỏ qua.
- `seq`: gói **mới nhất**, 0 nếu chưa có. Gói cũ không được gửi bù, vì dữ liệu dẫn đường cũ là vô dụng.

### `POST /v1/ack`

Body dạng form: `run=…&seq=12&rx=12&boot=ab12cd&battery=80&ble=95`

- `rx`: số gói đồng hồ đã nhận từ khi mở trang. Nhờ nó mà phân biệt được mất gói với mất xác nhận.
- `boot`: mã ngẫu nhiên của mỗi lần mở trang.
- `battery`: pin đồng hồ (%), có thể thiếu.
- `ble`: số ms từ lúc Side Service gửi gói đến lúc nhận xác nhận, có thể thiếu.

### Tham số `diag`

Có thể kèm vào cả hai yêu cầu trên, chỉ khi vừa có chuyện bất thường. Điện thoại ghi vào cột cuối của CSV.

- Từ Side Service (dòng `side`): `id` mã lần khởi động, `start` 1 nếu vừa khởi động, `late` nhịp timer trễ nhất (ms),
  `http` số yêu cầu HTTP hỏng và lỗi cuối, `send` số lần gửi sang đồng hồ hỏng, `idle` số lần ngừng hỏi vì đồng hồ im lặng.
- Từ đồng hồ (dòng `watch`, lặp lại tối đa 3 lần): `silent` đợt im lặng dài bao nhiêu ms, `checks` số lần kiểm tra trong đợt đó,
  `down` số lần `connectStatus()` báo mất Bluetooth, `failed` số lần gửi hỏng.

Trả về 409 nếu `run` hoặc `seq` không thuộc lượt đo hiện tại.

## Side Service <-> đồng hồ

Tin một chiều của ZML (`this.call`), dạng `{method, params}`.

| Chiều | `method` | `params` | Khi nào |
| --- | --- | --- | --- |
| Đồng hồ gửi | `hello` | `boot` | Mở trang, và mỗi 6 giây nếu không nhận được gì |
| Đồng hồ gửi | `ack` | `run, seq, rx, boot, battery` | Mỗi gói nhận được |
| Đồng hồ gửi | `alive` | | Trả lời `link` |
| Đồng hồ nhận | `pkt` | `run, seq, total` | Có gói mới |
| Đồng hồ nhận | `link` | `ok, error?` | Không có gói sau 2 giây, hoặc gọi điện thoại bị lỗi |

Đồng hồ phải gửi tin trước thì Side Service mới gửi sang được (yêu cầu của ZML), nên `hello` luôn đi đầu.
Đồng hồ im lặng quá 30 giây thì Side Service ngừng hỏi điện thoại.
