package dev.zeppmotonav.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GuidanceTest {
    private val left = Step(Turn.LEFT, "Phố \"Huế\"", exit = -1, fromPrevMeters = 900)
    private val right = Step(Turn.RIGHT, "Lê Duẩn", exit = null, fromPrevMeters = 300)

    @Test
    fun `packet carries the current and the next turn`() {
        val g = Guidance(Phase.ENROUTE, atMs = 1_000, step = left, meters = 250, next = right, remainMeters = 4200, remainSeconds = 600)
        assertEquals(
            """{"st":"go","i":3,"t":"l","d":230,"v":10.0,"r":"Phố \"Huế\"","n":{"t":"r","d":300,"r":"Lê Duẩn"},"D":4200,"T":600}""",
            NavPacket.encode(g, stepId = 3, speed = 10f, nowMs = 3_000),
        )
    }

    @Test
    fun `distance never goes negative and other phases carry no distance`() {
        val g = Guidance(Phase.ENROUTE, 0, step = left, meters = 5)
        assertEquals(true, """"d":0""" in NavPacket.encode(g, 1, 20f, 3_000))
        assertEquals("""{"st":"re"}""", NavPacket.encode(g.copy(phase = Phase.REROUTING), 1, 20f, 0))
    }

    @Test
    fun `a turn keeps its id until it changes`() {
        val ids = StepIds()
        val first = ids.of(left, 900)
        assertEquals(first, ids.of(left, 400))
        assertEquals("tính lại đường nhưng vẫn khúc rẽ đó", first, ids.of(left, 450))
        val second = ids.of(right, 300)
        assertNotEquals(first, second)
        ids.of(right, 10)
        assertNotEquals("cùng hướng cùng tên nhưng ở xa hẳn", second, ids.of(right, 500))
    }

    @Test
    fun `every sdk maneuver has a picture except unknown and depart`() {
        assertEquals(listOf(0, 1), (0..65).filter { Turn.of(it) == Turn.NONE })
        assertEquals(Turn.U_LEFT, Turn.of(15))
        assertEquals(Turn.ROUND_RIGHT, Turn.of(50))
    }
}
