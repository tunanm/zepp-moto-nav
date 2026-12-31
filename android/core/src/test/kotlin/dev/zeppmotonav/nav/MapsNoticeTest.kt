package dev.zeppmotonav.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapsNoticeTest {
    private fun parse(title: String?, text: String? = null, sub: String? = null) = MapsNotice.parse(title, text, sub)!!

    @Test
    fun `distance and instruction may share one line or use two`() {
        val one = parse("220\u00a0m · Rẽ trái vào Phố Phải", sub = "1 giờ 5 phút · 12,4 km · 22:39")
        assertEquals(MapsNotice(Phase.ENROUTE, 220, Turn.LEFT, "Phố Phải", null, 12_400, 3_900), one)
        val two = parse("1,2 km", "Rẽ phải vào Lê Lợi")
        assertEquals(1_200 to Turn.RIGHT, two.meters to two.turn)
        assertEquals("Lê Lợi", two.road)
        assertEquals(1_200, parse("1.200 m", "Đi thẳng").meters)
    }

    @Test
    fun `turns are read in Vietnamese and English`() {
        val cases = mapOf(
            "Rẽ ngoặt sang trái" to Turn.SHARP_LEFT,
            "Chếch sang phải vào Trần Phú" to Turn.SLIGHT_RIGHT,
            "Quay đầu" to Turn.U_LEFT,
            "Đi thẳng" to Turn.STRAIGHT,
            "Keep right onto A" to Turn.KEEP_RIGHT,
            "Turn left onto Right Street" to Turn.LEFT,
        )
        for ((text, turn) in cases) assertEquals(text, turn, parse("80 m", text).turn)
        val round = parse("90 m", "Tại vòng xuyến, đi theo lối ra thứ 3 vào Đường B")
        assertEquals(Triple(Turn.ROUND, 3, "Đường B"), Triple(round.turn, round.exit, round.road))
    }

    @Test
    fun `unknown wording still warns and keeps the whole text`() {
        val n = parse("150 m", "Phố Huế")
        assertEquals(Turn.UNKNOWN to "Phố Huế", n.turn to n.road)
        assertEquals(true, n.turn.needsAction)
        assertNull(parse("Rẽ trái vào Phố Huế").meters)
    }

    @Test
    fun `other phases and route progress`() {
        assertEquals(Phase.REROUTING, parse("Đang định tuyến lại...").phase)
        assertEquals(Phase.ARRIVED, parse("Bạn đã đến nơi").phase)
        assertEquals(700, MapsNotice.parse("50 m", "Rẽ trái", "Đến lúc 22:39", 300, 1_000)!!.remainMeters)
        assertNull(MapsNotice.parse(null, " ", null))
    }
}
