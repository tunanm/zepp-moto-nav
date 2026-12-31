package dev.zeppmotonav.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoTripTest {
    private val moments = (0..400L).map { DemoTrip.at(it * 1_000, it * 1_000) }

    @Test
    fun `goes through every phase and ends after a few minutes`() {
        val phases = moments.map { it.guidance.phase }
        assertEquals(Phase.ENROUTE, phases.first())
        assertTrue(Phase.REROUTING in phases)
        assertTrue(phases.indexOf(Phase.ARRIVED) in 180..300)
        assertEquals(Phase.ARRIVED, phases.last())
    }

    @Test
    fun `every leg gets its own step id and distances only shrink within it`() {
        val ids = StepIds()
        val seen = moments.map { it.guidance }.filter { it.phase == Phase.ENROUTE }
            .map { ids.of(it.step!!, it.meters!!) to it.meters!! }
        assertEquals(6, seen.map { it.first }.distinct().size)
        for ((a, b) in seen.zipWithNext()) if (a.first == b.first) assertTrue(b.second < a.second)
    }
}
