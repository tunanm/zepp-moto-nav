package dev.zeppmotonav.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SharedPlaceTest {
    private val hoGuom = LatLng(21.0285, 105.8542)

    @Test
    fun `share text splits into lines and url`() {
        val s = SharedText.parse("Hồ Gươm\nHoàn Kiếm, Hà Nội\n\nhttps://maps.app.goo.gl/AbC123?g_st=ac")
        assertEquals("Hồ Gươm", s.title)
        assertEquals("Hồ Gươm, Hoàn Kiếm, Hà Nội", s.query)
        assertEquals("https://maps.app.goo.gl/AbC123?g_st=ac", s.url)
        assertNull(SharedText.parse("https://maps.app.goo.gl/x").title)
    }

    @Test
    fun `position comes from the place, not from the screen center`() {
        assertEquals(hoGuom, MapsUrl.position("https://www.google.com/maps/place/H/@20.9,105.7,17z/data=!3m1!4b1!8m2!3d21.0285!4d105.8542?x=1"))
        assertEquals(hoGuom, MapsUrl.position("https://www.google.com/maps?q=21.0285,105.8542&z=17"))
        assertEquals(hoGuom, MapsUrl.position("https://www.google.com/maps/search/21.0285,+105.8542?entry=tts"))
        assertEquals(hoGuom, MapsUrl.position("https://www.google.com/maps/@21.0285,105.8542,17z"))
        assertNull(MapsUrl.position("https://www.google.com/maps/place/H/@20.9,105.7,17z"))
        assertNull(MapsUrl.position("https://www.google.com/maps?q=99.5,200.1"))
    }

    @Test
    fun `address link gives a name to search for`() {
        val url = "https://www.google.com/maps?q=36+Ho%C3%A0ng+C%E1%BA%A7u,+H%C3%A0+N%E1%BB%99i&ftid=0x1:0x2"
        assertNull(MapsUrl.position(url))
        assertEquals("36 Hoàng Cầu, Hà Nội", MapsUrl.name(url))
        assertEquals("Hồ Gươm", MapsUrl.name("https://www.google.com/maps/place/H%E1%BB%93+G%C6%B0%C6%A1m/@1,2,3z"))
    }

    @Test
    fun `redirects are followed only within google`() {
        val hops = mapOf(
            "https://maps.app.goo.gl/a" to "https://www.google.com/maps?q=21.0285,105.8542",
            "https://maps.app.goo.gl/b" to "https://evil.example/maps?q=1,2",
        )
        assertEquals(hoGuom, MapsUrl.position(MapsUrl.expand("https://maps.app.goo.gl/a", hops::get)))
        assertEquals("https://maps.app.goo.gl/b", MapsUrl.expand("https://maps.app.goo.gl/b", hops::get))
        assertFalse(MapsUrl.isMaps("https://google.com.evil.example/maps"))
        assertFalse(MapsUrl.isMaps("https://evilgoogle.com/maps"))
    }
}
