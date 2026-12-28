package dev.zeppmotonav.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkTestTest {
    private var now = 0L
    private val lines = mutableListOf<String>()
    private val test = LinkTest(run = 7, total = 5, clock = { now }, log = { lines += it })

    private fun ack(seq: Int, rx: Int, boot: String = "a") = test.ack(Ack(7, seq, rx, boot, 90, 40))

    @Test
    fun `tick stops at total`() {
        assertEquals(listOf(true, true, true, true, false, false), List(6) { test.tick() })
        assertEquals(5, test.summary().generated)
    }

    @Test
    fun `next returns only the newest packet`() {
        repeat(3) { test.tick() }
        assertEquals(3, test.next(run = 7, after = 1, waitMs = 0)?.seq)
        assertNull(test.next(run = 7, after = 3, waitMs = 0))
    }

    @Test
    fun `a stale run id starts from the newest packet`() {
        test.tick()
        assertEquals(1, test.next(run = 6, after = 999, waitMs = 0)?.seq)
    }

    @Test
    fun `summary separates where packets were lost`() {
        repeat(5) {
            now += 1000
            if (it == 3) test.screen(off = true)
            test.tick()
        }
        // 1: xác nhận đủ. 2: đồng hồ nhận nhưng mất xác nhận. 3: lấy rồi mất. 4: không ai lấy. 5: đủ.
        listOf(1, 2, 3, 5).forEach(test::markFetched)
        now = 5200
        assertTrue(ack(1, rx = 1))
        assertTrue(ack(5, rx = 3))
        val s = test.finish()
        assertEquals(2, s.acked)
        assertEquals(1, s.notFetched)
        assertEquals(2, s.notAcked)
        assertEquals(1, s.ackLost)
        assertEquals(3, s.longestLoss)
        assertEquals(2, s.screenOffGenerated)
        assertEquals(1, s.screenOffMissing)
        assertEquals(200L, s.rttP50)
        assertEquals(4200L, s.rttMax)
        assertEquals(1000L, s.maxTickGap)
    }

    @Test
    fun `rx is added across page restarts and duplicates do not count twice`() {
        repeat(3) { test.tick() }
        ack(1, rx = 1)
        ack(1, rx = 1)
        ack(3, rx = 1, boot = "b")
        val s = test.summary()
        assertEquals(2, s.acked)
        assertEquals(0, s.ackLost)
        assertEquals(2, s.pageOpens)
    }

    @Test
    fun `acks for another run or an unsent packet are refused`() {
        test.tick()
        assertFalse(test.ack(Ack(6, 1, 1, "a", null, null)))
        assertFalse(ack(2, rx = 1))
        assertEquals(0, test.summary().acked)
    }

    @Test
    fun `summary of an empty test does not fail`() {
        assertTrue(test.finish().toText().contains("0/5"))
    }

    @Test
    fun `every csv line has the header's columns`() {
        test.tick()
        test.markFetched(1)
        ack(1, rx = 1)
        test.screen(off = true)
        val columns = LinkTest.CSV_HEADER.split(',').size
        assertTrue(lines.size >= 5)
        lines.forEach { assertEquals(it, columns, it.split(',').size) }
    }

    @Test
    fun `percentile uses nearest rank`() {
        val v = (1L..100L).toList()
        assertEquals(50L, LinkTest.percentile(v, 50))
        assertEquals(95L, LinkTest.percentile(v, 95))
        assertEquals(1L, LinkTest.percentile(listOf(1L), 95))
        assertNull(LinkTest.percentile(emptyList(), 50))
    }
}
