package dev.zeppmotonav.link

data class Summary(
    val total: Int,
    val generated: Int,
    val acked: Int,
    /** Side Service không hề lấy gói: Zepp hoặc Side Service bị treo, hoặc chậm quá một nhịp. */
    val notFetched: Int,
    /** Side Service đã lấy nhưng không có xác nhận từ đồng hồ. */
    val notAcked: Int,
    /** Trong [notAcked], số gói đồng hồ thật ra đã nhận, chỉ xác nhận bị mất. */
    val ackLost: Int,
    val longestLoss: Int,
    val screenOffGenerated: Int,
    val screenOffMissing: Int,
    val rttP50: Long?,
    val rttP95: Long?,
    val rttMax: Long?,
    val bleP50: Long?,
    val maxTickGap: Long?,
    val pageOpens: Int,
    val batteryStart: Int?,
    val batteryEnd: Int?,
) {
    val missing: Int get() = generated - acked
    val missingPercent: Double get() = if (generated == 0) 0.0 else missing * 100.0 / generated

    fun toText(): String = buildString {
        appendLine("Đã gửi: $generated/$total gói")
        appendLine("Có xác nhận: $acked, thiếu: $missing (${"%.2f".format(java.util.Locale.ROOT, missingPercent)}%)")
        appendLine("  Side Service không lấy: $notFetched")
        appendLine("  Đã lấy, không có xác nhận: $notAcked (đồng hồ vẫn nhận được: $ackLost)")
        appendLine("Thiếu liên tiếp dài nhất: $longestLoss gói")
        appendLine("Khi tắt màn hình: thiếu $screenOffMissing/$screenOffGenerated gói")
        appendLine("Trễ khứ hồi: giữa ${ms(rttP50)}, p95 ${ms(rttP95)}, lớn nhất ${ms(rttMax)}")
        appendLine("  Riêng đoạn BLE khứ hồi, giữa: ${ms(bleP50)}")
        appendLine("Khoảng cách nhịp lớn nhất trên điện thoại: ${ms(maxTickGap)}")
        appendLine("Số lần mở trang trên đồng hồ: $pageOpens")
        append("Pin đồng hồ: ${batteryStart ?: "?"}% -> ${batteryEnd ?: "?"}%")
    }

    private fun ms(v: Long?) = if (v == null) "?" else "$v ms"
}
