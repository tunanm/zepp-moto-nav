package dev.zeppmotonav.nav

enum class Phase(val code: String) {
    /** Chưa có GPS hoặc chưa có đường. */
    WAITING("wait"),
    ENROUTE("go"),
    REROUTING("re"),
    ARRIVED("end"),
}

data class Step(
    val turn: Turn,
    val road: String?,
    /** Lối ra thứ mấy của vòng xuyến. */
    val exit: Int?,
    val fromPrevMeters: Int?,
)

/** Lần cập nhật gần nhất từ Navigation SDK, lúc [atMs] theo đồng hồ đơn điệu. */
data class Guidance(
    val phase: Phase,
    val atMs: Long,
    val step: Step? = null,
    val meters: Int? = null,
    val next: Step? = null,
    val remainMeters: Int? = null,
    val remainSeconds: Int? = null,
)

/**
 * Đặt số cho từng khúc rẽ, để đồng hồ rung đúng một lần ở mỗi mốc.
 * Số thứ tự của SDK không dùng được vì nó đếm lại từ đầu mỗi khi tính lại đường.
 */
class StepIds {
    private var id = 0
    private var last: Step? = null
    private var lastMeters: Int? = null

    fun of(step: Step, meters: Int?): Int {
        val same = last?.let { it.turn == step.turn && it.road == step.road && it.exit == step.exit } == true
        // Cùng hướng, cùng tên đường mà khoảng cách nhảy xa hẳn ra thì là khúc rẽ khác.
        val before = lastMeters.takeIf { same }
        if (!same || (meters != null && before != null && meters > before + JUMP_METERS)) id++
        last = step
        lastMeters = meters ?: before
        return id
    }

    private companion object {
        const val JUMP_METERS = 150
    }
}

object NavPacket {
    private const val MAX_ROAD = 40
    private const val MAX_AGE_MS = 5_000L

    /** Định dạng: docs/protocol.md. [speed] tính bằng m/s. */
    fun encode(g: Guidance, stepId: Int, speed: Float, nowMs: Long, withRoads: Boolean = true): String {
        val step = g.step
        val meters = g.meters
        if (g.phase == Phase.ENROUTE && step == null) return jsonOf("st" to Phase.WAITING.code)
        if (g.phase != Phase.ENROUTE || step == null) return jsonOf("st" to g.phase.code)
        // Bù quãng đã đi từ lúc SDK báo, để đồng hồ không chậm thêm một nhịp.
        val age = (nowMs - g.atMs).coerceIn(0, MAX_AGE_MS)
        return jsonOf(
            "st" to g.phase.code,
            "i" to stepId,
            "t" to step.turn.code,
            "q" to if (step.turn.needsAction) null else 1,
            "d" to meters?.let { (it - speed * age / 1000).toInt().coerceAtLeast(0) },
            "v" to Math.round(speed * 10) / 10.0,
            "r" to step.road?.take(MAX_ROAD).takeIf { withRoads },
            "x" to step.exit?.takeIf { it > 0 },
            "n" to g.next?.let { next ->
                Raw(jsonOf("t" to next.turn.code, "d" to next.fromPrevMeters, "r" to next.road?.take(MAX_ROAD).takeIf { withRoads }))
            },
            "D" to g.remainMeters,
            "T" to g.remainSeconds,
        )
    }
}
