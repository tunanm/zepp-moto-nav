package dev.zeppmotonav.link

/** Nguồn gói cho [LinkServer]: lượt đo đường truyền hoặc chuyến đi. */
interface Feed {
    val run: Long
    val total: Int

    /** Chờ tối đa [waitMs] để có gói mới hơn [after]; null nếu chưa có. */
    fun next(run: Long, after: Int, waitMs: Long): Packet?

    /** Gọi sau khi đã ghi xong phản hồi HTTP chứa gói [seq]. */
    fun markFetched(seq: Int)

    /** Trả về false nếu xác nhận không thuộc lượt hiện tại. */
    fun ack(ack: Ack): Boolean

    /** Ghi chú chẩn đoán từ Side Service (`side`) hoặc đồng hồ (`watch`). */
    fun note(name: String, text: String)
}

/** [nav] là một object JSON, null khi chỉ đo đường truyền. */
data class Packet(val run: Long, val seq: Int, val total: Int, val nav: String? = null)

data class Ack(
    val run: Long,
    val seq: Int,
    /** Số gói đồng hồ đã nhận kể từ khi mở trang. */
    val rx: Int,
    /** Mã ngẫu nhiên của mỗi lần mở trang trên đồng hồ. */
    val boot: String,
    val battery: Int?,
    /** Từ lúc Side Service gửi đến lúc nó nhận xác nhận, tính bằng ms. */
    val bleMs: Int?,
    /** Đồng hồ đang hiện gì và đã rung ở đâu. Định dạng: docs/protocol.md. */
    val shown: String? = null,
)
