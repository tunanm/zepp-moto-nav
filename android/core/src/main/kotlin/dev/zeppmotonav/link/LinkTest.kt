package dev.zeppmotonav.link

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class Packet(val run: Long, val seq: Int, val total: Int)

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
)

/**
 * Một lượt đo. Bộ đếm luôn chỉ giữ giá trị mới nhất, giống dữ liệu dẫn đường:
 * bên nhận chậm quá một nhịp thì gói cũ bị bỏ và tính là mất.
 *
 * [clock] phải là đồng hồ đơn điệu, vẫn chạy khi máy ngủ (Android: elapsedRealtime).
 */
class LinkTest(
    val run: Long,
    val total: Int,
    private val clock: () -> Long,
    private val log: (String) -> Unit,
) {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    private val generatedAt = LongArray(total + 1) { NONE }
    private val fetchedAt = LongArray(total + 1) { NONE }
    private val ackedAt = LongArray(total + 1) { NONE }
    private val screenOffAt = BooleanArray(total + 1)
    private val bleMs = mutableListOf<Long>()
    private val rxByBoot = linkedMapOf<String, Int>()

    private var latest = 0
    private var finished = false
    private var contacted = false
    private var screenOff = false
    private var firstBattery: Int? = null
    private var lastBattery: Int? = null

    init {
        log(CSV_HEADER)
    }

    val hasContact: Boolean get() = lock.withLock { contacted }

    /** Sinh gói kế tiếp. Trả về false khi đã đủ số gói. */
    fun tick(): Boolean = lock.withLock {
        if (finished || latest >= total) return false
        latest++
        generatedAt[latest] = clock()
        screenOffAt[latest] = screenOff
        write(generatedAt[latest], "gen", latest)
        changed.signalAll()
        latest < total
    }

    /** Chờ tối đa [waitMs] để có gói mới hơn [after]; null nếu chưa có. */
    fun next(run: Long, after: Int, waitMs: Long): Packet? = lock.withLock {
        if (!contacted) {
            contacted = true
            write(clock(), "contact")
        }
        val seen = if (run == this.run) after else 0
        var left = TimeUnit.MILLISECONDS.toNanos(waitMs)
        while (latest <= seen && !finished && left > 0) left = changed.awaitNanos(left)
        if (latest > seen) Packet(this.run, latest, total) else null
    }

    /** Gọi sau khi đã ghi xong phản hồi HTTP chứa gói [seq]. */
    fun markFetched(seq: Int) = lock.withLock {
        if (seq in 1..latest && fetchedAt[seq] == NONE) {
            fetchedAt[seq] = clock()
            write(fetchedAt[seq], "fetch", seq)
        }
    }

    fun ack(ack: Ack): Boolean = lock.withLock {
        if (ack.run != run || ack.seq !in 1..latest) return false
        rxByBoot[ack.boot] = maxOf(rxByBoot[ack.boot] ?: 0, ack.rx)
        if (ack.battery != null) {
            if (firstBattery == null) firstBattery = ack.battery
            lastBattery = ack.battery
        }
        if (ackedAt[ack.seq] == NONE) {
            ackedAt[ack.seq] = clock()
            ack.bleMs?.let { bleMs += it.toLong() }
            write(ackedAt[ack.seq], "ack", ack.seq, ack.rx, ack.bleMs, ack.battery, ack.boot)
        }
        true
    }

    fun screen(off: Boolean) = lock.withLock {
        screenOff = off
        write(clock(), if (off) "screen_off" else "screen_on")
    }

    fun event(name: String) = lock.withLock { write(clock(), name) }

    /** [text] nằm ở cột cuối của CSV. */
    fun note(name: String, text: String) = lock.withLock { write(clock(), name, null, null, null, null, text) }

    fun finish(): Summary = lock.withLock {
        finished = true
        changed.signalAll()
        summaryLocked()
    }

    fun summary(): Summary = lock.withLock { summaryLocked() }

    private fun summaryLocked(): Summary {
        val seqs = 1..latest
        val rtt = seqs.filter { ackedAt[it] != NONE }.map { ackedAt[it] - generatedAt[it] }.sorted()
        val acked = rtt.size
        var streak = 0
        var longest = 0
        for (seq in seqs) {
            streak = if (ackedAt[seq] == NONE) streak + 1 else 0
            longest = maxOf(longest, streak)
        }
        val off = seqs.filter { screenOffAt[it] }
        val watchRx = rxByBoot.values.sum()
        return Summary(
            total = total,
            generated = latest,
            acked = acked,
            notFetched = seqs.count { fetchedAt[it] == NONE && ackedAt[it] == NONE },
            notAcked = seqs.count { fetchedAt[it] != NONE && ackedAt[it] == NONE },
            ackLost = (watchRx - acked).coerceAtLeast(0),
            longestLoss = longest,
            screenOffGenerated = off.size,
            screenOffMissing = off.count { ackedAt[it] == NONE },
            rttP50 = percentile(rtt, 50),
            rttP95 = percentile(rtt, 95),
            rttMax = rtt.lastOrNull(),
            bleP50 = percentile(bleMs.sorted(), 50),
            maxTickGap = (2..latest).maxOfOrNull { generatedAt[it] - generatedAt[it - 1] },
            pageOpens = rxByBoot.size,
            batteryStart = firstBattery,
            batteryEnd = lastBattery,
        )
    }

    private fun write(ms: Long, event: String, vararg rest: Any?) {
        val cells = arrayOfNulls<Any?>(5)
        rest.forEachIndexed { i, v -> cells[i] = v }
        log("$ms,$event," + cells.joinToString(",") { it?.toString() ?: "" })
    }

    companion object {
        const val CSV_HEADER = "ms,event,seq,watch_rx,ble_ms,watch_battery,boot"
        private const val NONE = -1L

        /** Phân vị theo hạng gần nhất trên danh sách đã sắp xếp. */
        fun percentile(sorted: List<Long>, p: Int): Long? =
            if (sorted.isEmpty()) null else sorted[(sorted.size * p + 99) / 100 - 1]
    }
}
