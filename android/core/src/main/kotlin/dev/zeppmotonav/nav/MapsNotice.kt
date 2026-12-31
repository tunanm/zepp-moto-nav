package dev.zeppmotonav.nav

/**
 * Nội dung một thông báo dẫn đường của Google Maps, đã tách thành số.
 *
 * Đây là chữ viết cho người đọc, không phải API, nên có thể đổi theo phiên bản Maps. Các mẫu câu dưới đây chưa được
 * đối chiếu với thông báo thật trên máy; log chuyến đi ghi nguyên văn để sửa lại.
 */
data class MapsNotice(
    val phase: Phase,
    val meters: Int? = null,
    val turn: Turn = Turn.UNKNOWN,
    val road: String? = null,
    val exit: Int? = null,
    val remainMeters: Int? = null,
    val remainSeconds: Int? = null,
) {
    companion object {
        private const val SPACE = """[\s\u00a0\u202f]"""
        private const val DISTANCE = """(\d+(?:[.,]\d+)*)$SPACE*(km|m)(?![\p{L}\d])"""
        private val LEADING = Regex("""^$SPACE*(?:(?:sau|còn|trong|in)$SPACE+)?$DISTANCE$SPACE*[·•,:\-–—]*$SPACE*""", RegexOption.IGNORE_CASE)
        private val ANY_DISTANCE = Regex(DISTANCE, RegexOption.IGNORE_CASE)
        private val HOURS = Regex("""(\d+)$SPACE*(?:giờ|hr|h)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
        private val MINUTES = Regex("""(\d+)$SPACE*(?:phút|ph|min)(?!\p{L})""", RegexOption.IGNORE_CASE)
        private val REROUTING = Regex("""(?:tính|định|tìm).{0,12}lại|rerouting""", RegexOption.IGNORE_CASE)
        private val ARRIVED = Regex("""đã đến|đã tới|you.{0,6}arrived""", RegexOption.IGNORE_CASE)

        // Tên đường đứng sau những chữ này, nên hướng rẽ chỉ tìm ở phần trước đó.
        private val ROAD = Regex("""$SPACE(?:vào|lên|onto|on|toward|về phía|về hướng)$SPACE+""", RegexOption.IGNORE_CASE)
        private val EXIT = Regex("""lối ra$SPACE+(?:thứ$SPACE+)?(\d+)|(\d+)(?:st|nd|rd|th)$SPACE+exit""", RegexOption.IGNORE_CASE)

        private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
        private val LEFT = words("trái|left")
        private val RIGHT = words("phải|right")
        private val ROUND = words("vòng xuyến|vòng xoay|bùng binh|roundabout")
        private val U_TURN = words("quay đầu|u-turn")
        private val SHARP = words("ngoặt|gấp|sharp")
        private val SLIGHT = words("chếch|hơi|slight")
        private val KEEP = words("giữ|đi theo làn|keep")
        private val DESTINATION = words("điểm đến|đến nơi|destination|arrive")
        private val STRAIGHT = words("đi thẳng|tiếp tục|đi tiếp|straight|continue")

        /** [progress] và [progressMax] là quãng đã đi và cả tuyến, tính bằng mét, 0 nếu không có. */
        fun parse(title: String?, text: String?, subText: String?, progress: Int = 0, progressMax: Int = 0): MapsNotice? {
            val lines = listOfNotNull(title, text).map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return null
            if (lines.any(REROUTING::containsMatchIn)) return MapsNotice(Phase.REROUTING)
            if (lines.any(ARRIVED::containsMatchIn)) return MapsNotice(Phase.ARRIVED)

            val distance = lines.firstNotNullOfOrNull { LEADING.find(it) }
            val instruction = lines.map { it.replace(LEADING, "") }.filter { it.isNotBlank() }
            val whole = instruction.joinToString(" ")
            val marker = ROAD.find(whole)
            val head = if (marker == null) whole else whole.substring(0, marker.range.first)
            val turn = turnOf(head)
            // Không thấy hướng rẽ thì để nguyên cả câu trên đồng hồ, còn hơn là cắt mất.
            val road = if (marker != null && turn != Turn.UNKNOWN) whole.substring(marker.range.last + 1) else whole

            val summary = subText.orEmpty()
            val minutes = MINUTES.find(summary)?.let { it.groupValues[1].toIntOrNull() }
            val hours = HOURS.find(summary)?.let { it.groupValues[1].toIntOrNull() }
            return MapsNotice(
                phase = Phase.ENROUTE,
                meters = distance?.let { meters(it.groupValues[1], it.groupValues[2]) },
                turn = turn,
                road = road.trim().ifEmpty { null },
                exit = EXIT.find(whole)?.let { m -> m.groupValues.drop(1).firstNotNullOfOrNull { it.toIntOrNull() } },
                remainMeters = ANY_DISTANCE.find(summary)?.let { meters(it.groupValues[1], it.groupValues[2]) }
                    ?: (progressMax - progress).takeIf { progressMax > 0 && it >= 0 },
                remainSeconds = if (minutes == null && hours == null) null else (hours ?: 0) * 3600 + (minutes ?: 0) * 60,
            )
        }

        private fun turnOf(head: String): Turn {
            fun has(pattern: Regex) = pattern.containsMatchIn(head)
            val left = has(LEFT)
            val right = has(RIGHT)
            return when {
                has(ROUND) -> Turn.ROUND
                has(U_TURN) -> if (right) Turn.U_RIGHT else Turn.U_LEFT
                has(DESTINATION) -> Turn.DESTINATION
                left == right -> if (!left && has(STRAIGHT)) Turn.STRAIGHT else Turn.UNKNOWN
                has(SHARP) -> if (left) Turn.SHARP_LEFT else Turn.SHARP_RIGHT
                has(SLIGHT) -> if (left) Turn.SLIGHT_LEFT else Turn.SLIGHT_RIGHT
                has(KEEP) -> if (left) Turn.KEEP_LEFT else Turn.KEEP_RIGHT
                else -> if (left) Turn.LEFT else Turn.RIGHT
            }
        }

        private fun meters(number: String, unit: String): Int? {
            // "1.200 m" là hàng nghìn, "1,2 km" là phần lẻ.
            if (unit.equals("m", ignoreCase = true)) return number.filter { it.isDigit() }.toIntOrNull()
            return number.replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 1000).toInt() }
        }
    }
}
