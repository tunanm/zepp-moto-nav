package dev.zeppmotonav.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class MapsGuideTest {
    private fun notice(meters: Int?, road: String = "A") = MapsNotice(Phase.ENROUTE, meters, Turn.LEFT, road)

    @Test
    fun `a rounded number holds until the next one, a missing number keeps counting down`() {
        val guide = MapsGuide()
        assertEquals(Phase.WAITING, guide.at(0f, 1_000).phase)
        guide.onNotice(notice(60), 10f, 1_000)
        assertEquals(55, guide.at(5f, 2_000).meters)
        assertEquals(50, guide.at(10f, 4_000).meters)
        guide.onNotice(notice(50), 10f, 4_000)
        guide.onNotice(notice(null), 10f, 5_000)
        assertEquals(30, guide.at(10f, 6_000).meters)
        assertEquals(0, guide.at(10f, 60_000).meters)
    }

    @Test
    fun `a new turn starts from its own number`() {
        val guide = MapsGuide()
        guide.onNotice(notice(20), 0f, 1_000)
        guide.onNotice(notice(null, "B"), 0f, 2_000)
        assertEquals(null, guide.at(0f, 2_000).meters)
        guide.onNotice(notice(400, "B"), 0f, 3_000)
        assertEquals(400, guide.at(0f, 3_000).meters)
    }
}
