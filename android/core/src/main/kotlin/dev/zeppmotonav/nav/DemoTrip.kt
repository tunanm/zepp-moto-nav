package dev.zeppmotonav.nav

/** Chuyến đi giả khoảng 4 phút, để thử đồng hồ mà không cần API key, GPS hay mạng. */
object DemoTrip {
    private class Leg(val meters: Int, val speed: Float, val turn: Turn, val road: String, val exit: Int? = null)

    private val LEGS = listOf(
        Leg(350, 9f, Turn.RIGHT, "Đường Thử Một"),
        Leg(120, 7f, Turn.LEFT, "Đường Thử Hai"),
        Leg(500, 12f, Turn.ROUND_LEFT, "Đường Thử Ba", exit = 3),
        Leg(300, 8f, Turn.KEEP_RIGHT, "Đường Tên Rất Dài Để Xem Có Bị Cắt Không"),
        Leg(450, 11f, Turn.U_LEFT, "Đường Thử Năm"),
        Leg(280, 8f, Turn.DESTINATION, "Điểm đến giả"),
    )

    /** Sau khúc rẽ này thì giả vờ đi lệch, để xem màn hình "đang tính lại đường". */
    private const val REROUTE_AFTER = 3
    private const val REROUTE_MS = 7_000L

    class Moment(val guidance: Guidance, val speed: Float)

    /** Trạng thái sau [elapsedMs] kể từ lúc bắt đầu; [nowMs] là đồng hồ đơn điệu ghi vào [Guidance]. */
    fun at(elapsedMs: Long, nowMs: Long): Moment {
        var left = elapsedMs
        for ((index, leg) in LEGS.withIndex()) {
            val legMs = (leg.meters * 1000 / leg.speed).toLong()
            if (left < legMs) return Moment(enroute(index, left, nowMs), leg.speed)
            left -= legMs
            if (index + 1 == REROUTE_AFTER) {
                if (left < REROUTE_MS) return Moment(Guidance(Phase.REROUTING, nowMs), leg.speed)
                left -= REROUTE_MS
            }
        }
        return Moment(Guidance(Phase.ARRIVED, nowMs), 0f)
    }

    private fun enroute(index: Int, legElapsedMs: Long, nowMs: Long): Guidance {
        val leg = LEGS[index]
        val meters = leg.meters - (leg.speed * legElapsedMs / 1000).toInt()
        val rest = LEGS.drop(index + 1)
        return Guidance(
            phase = Phase.ENROUTE,
            atMs = nowMs,
            step = step(leg),
            meters = meters,
            next = rest.firstOrNull()?.let(::step),
            remainMeters = meters + rest.sumOf { it.meters },
            remainSeconds = (meters / leg.speed + rest.sumOf { (it.meters / it.speed).toDouble() }).toInt(),
        )
    }

    private fun step(leg: Leg) = Step(leg.turn, leg.road, leg.exit, fromPrevMeters = leg.meters)
}
