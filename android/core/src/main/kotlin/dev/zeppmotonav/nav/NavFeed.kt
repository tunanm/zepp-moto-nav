package dev.zeppmotonav.nav

import dev.zeppmotonav.link.Ack
import dev.zeppmotonav.link.Feed
import dev.zeppmotonav.link.Packet
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Gói dẫn đường. Chỉ giữ gói mới nhất: hướng rẽ cũ là vô dụng. */
class NavFeed(
    override val run: Long,
    private val clock: () -> Long,
    private val log: (event: String, fields: Array<out Pair<String, Any?>>) -> Unit,
) : Feed {
    override val total = 0

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var seq = 0
    private var nav: String? = null
    private var closed = false
    private var lastAckAt: Long? = null
    private var sentAt = 0L

    var acked = 0
        private set

    val sent: Int get() = lock.withLock { seq }

    /** Từ lần xác nhận gần nhất, null nếu đồng hồ chưa từng trả lời. */
    val silentMs: Long? get() = lock.withLock { lastAckAt?.let { clock() - it } }

    /** [logged] là bản không có tên đường: log có thể được chia sẻ, và nguồn bản đồ có thể cấm lưu. */
    fun publish(json: String, logged: String = json) = lock.withLock {
        seq++
        nav = json
        sentAt = clock()
        log("pkt", arrayOf("seq" to seq, "nav" to Raw(logged)))
        changed.signalAll()
    }

    fun close() = lock.withLock {
        closed = true
        changed.signalAll()
    }

    override fun next(run: Long, after: Int, waitMs: Long): Packet? = lock.withLock {
        val seen = if (run == this.run) after else 0
        var left = TimeUnit.MILLISECONDS.toNanos(waitMs)
        while (seq <= seen && !closed && left > 0) left = changed.awaitNanos(left)
        if (seq > seen) Packet(this.run, seq, total, nav) else null
    }

    override fun markFetched(seq: Int) = lock.withLock { log("fetch", arrayOf("seq" to seq)) }

    override fun ack(ack: Ack): Boolean = lock.withLock {
        if (ack.run != run || ack.seq !in 1..seq) return false
        val now = clock()
        lastAckAt = now
        acked++
        log(
            "ack",
            arrayOf(
                "seq" to ack.seq,
                "rx" to ack.rx,
                "rtt" to if (ack.seq == seq) now - sentAt else null,
                "ble" to ack.bleMs,
                "bat" to ack.battery,
                "boot" to ack.boot,
                "shown" to ack.shown,
            ),
        )
        true
    }

    override fun note(name: String, text: String) = log(name, arrayOf("diag" to text))
}
