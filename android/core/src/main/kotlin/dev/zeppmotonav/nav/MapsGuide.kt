package dev.zeppmotonav.nav

/**
 * Ước lượng số mét tới khúc rẽ giữa các lần Google Maps cập nhật thông báo.
 * Maps làm tròn số mét và có thể bỏ hẳn số ở vài chục mét cuối, nên phần thiếu được bù bằng tốc độ GPS.
 */
class MapsGuide {
    private var notice: MapsNotice? = null
    private var step: Step? = null
    /** Số mét gần nhất đọc được cho khúc rẽ này. */
    private var base: Int? = null
    private var travelled = 0.0
    private var lastAt = 0L

    @Synchronized
    fun onNotice(next: MapsNotice, speed: Float, nowMs: Long) {
        advance(speed, nowMs)
        notice = next
        if (next.phase != Phase.ENROUTE) {
            step = null
            base = null
            return
        }
        val nextStep = Step(next.turn, next.road, next.exit, fromPrevMeters = null)
        if (nextStep != step) {
            step = nextStep
            base = next.meters
            travelled = 0.0
        } else if (next.meters != null && next.meters != base) {
            base = next.meters
            travelled = 0.0
        }
    }

    /** Gọi đều đặn. Trả về trạng thái tại đúng [nowMs]. */
    @Synchronized
    fun at(speed: Float, nowMs: Long): Guidance {
        advance(speed, nowMs)
        val n = notice ?: return Guidance(Phase.WAITING, nowMs)
        if (n.phase != Phase.ENROUTE) return Guidance(n.phase, nowMs)
        return Guidance(
            phase = Phase.ENROUTE,
            atMs = nowMs,
            step = step,
            meters = base?.let { estimate(it, showsMeters = n.meters != null) },
            remainMeters = n.remainMeters,
            remainSeconds = n.remainSeconds,
        )
    }

    private fun advance(speed: Float, nowMs: Long) {
        if (lastAt != 0L) travelled += speed * (nowMs - lastAt).coerceAtLeast(0) / 1000.0
        lastAt = nowMs
    }

    private fun estimate(meters: Int, showsMeters: Boolean): Int {
        val guess = (meters - travelled).toInt().coerceAtLeast(0)
        // Maps còn hiện con số này nghĩa là chưa đi qua nấc làm tròn kế tiếp.
        return if (showsMeters) guess.coerceAtLeast(meters - rounding(meters)) else guess
    }

    private fun rounding(meters: Int) = when {
        meters >= 1000 -> 100
        meters >= 300 -> 50
        else -> 10
    }
}
