# Giao thức điện thoại <-> đồng hồ (v1)

Mã nguồn: `LinkServer.kt`, `LinkTest.kt`, `NavFeed.kt`, `Guidance.kt`, `watch/shared/relay.js`, `watch/page/index.js`.

## Điện thoại <-> Side Service

HTTP trên `127.0.0.1:47825`. Chỉ nghe loopback, nhưng app khác trên cùng điện thoại vẫn gọi được, nên mỗi yêu cầu
phải kèm `key`. Side Service tự sinh key 32 ký tự và giữ lại. Điện thoại tin key đầu tiên gọi tới, lưu lại, rồi trả
403 cho mọi key khác. Cài lại mini app thì key đổi: bấm **Quên đồng hồ đã ghép** trong app.

### `GET /v1/next?run=R&after=N&wait=MS&key=K`

Long poll. Trả về ngay khi có gói mới hơn `N`, hoặc sau `MS` (tối đa 8000).

```json
{"v":1,"run":1798430000000,"seq":12,"total":1800}
```

- `run`: mã của lượt đo. Nếu `R` khác `run` hiện tại thì `N` bị bỏ qua.
- `seq`: gói **mới nhất**, 0 nếu chưa có. Gói cũ không được gửi bù, vì dữ liệu dẫn đường cũ là vô dụng.

Khi dẫn đường, `total` là 0 và có thêm `nav`:

```json
{"st":"go","i":4,"t":"r","d":180,"v":8.3,"r":"Lê Lợi","n":{"t":"l","d":90,"r":"Pasteur"},"D":5200,"T":780}
```

| Trường | Nghĩa |
| --- | --- |
| `st` | `go` đang đi, `wait` chưa có đường, `re` đang tính lại, `end` đã đến |
| `i` | mã khúc rẽ, đổi khi sang khúc mới; nhờ nó mà mỗi mốc chỉ rung một lần |
| `t` | hướng rẽ, trùng tên icon `turn-*.png`; bảng mã ở `Turn.kt` |
| `q` | 1 nếu khúc này không cần làm gì, đồng hồ không rung |
| `d`, `v` | mét còn lại (thiếu nếu chưa biết), tốc độ m/s; giữa hai gói đồng hồ tự trừ `v` x thời gian |
| `r`, `x` | tên đường, số lối ra của vòng xuyến |
| `n` | khúc kế tiếp |
| `D`, `T` | mét và giây còn lại tới đích |

Gói đi theo nhịp cố định 3 giây, xem [link-test.md](link-test.md) để biết vì sao không gửi mỗi giây.

### `POST /v1/ack`

Body dạng form: `key=…&run=…&seq=12&rx=12&boot=ab12cd&battery=80&ble=95&shown=d-150.b1-4-198`

- `rx`: số gói đồng hồ đã nhận từ khi mở trang. Nhờ nó mà phân biệt được mất gói với mất xác nhận.
- `boot`: mã ngẫu nhiên của mỗi lần mở trang.
- `battery`: pin đồng hồ (%), có thể thiếu.
- `ble`: số ms từ lúc Side Service gửi gói đến lúc nhận xác nhận, có thể thiếu.

- `shown`: chỉ khi dẫn đường. `d` là số mét đồng hồ đang ước lượng ngay trước khi nhận gói. `b1`/`b2` là lần rung ở
  mốc 200/50 m, kèm mã khúc và số mét lúc rung. `lost` là lần báo mất tín hiệu, kèm số ms im lặng.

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
| Đồng hồ gửi | `ack` | `run, seq, rx, boot, battery, shown?, diag?` | Mỗi gói nhận được |
| Đồng hồ gửi | `alive` | | Trả lời `link` |
| Đồng hồ nhận | `pkt` | `run, seq, total, nav?` | Có gói mới |
| Đồng hồ nhận | `link` | `ok, error?` | Không có gói sau 4 giây, hoặc gọi điện thoại bị lỗi |

Đồng hồ phải gửi tin trước thì Side Service mới gửi sang được (yêu cầu của ZML), nên `hello` luôn đi đầu.
Đồng hồ im lặng quá 30 giây thì Side Service ngừng hỏi điện thoại.

## Khi mất tín hiệu

- Quá 10 giây không có gói: đồng hồ rung 4 nhịp ngắn, hiện MẤT TÍN HIỆU, số mét có dấu `~`. Quá 40 giây thì ẩn số mét.
- Quá 10 giây không có xác nhận: điện thoại bật giọng đọc và rung của Navigation SDK.
