package dev.zeppmotonav.nav

import dev.zeppmotonav.link.Ack
import dev.zeppmotonav.link.LinkServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI

class NavFeedTest {
    private var now = 100L
    private val log = mutableListOf<String>()
    private val feed = NavFeed(9, { now }) { event, fields -> log += event + jsonOf(*fields) }

    @Test
    fun `only the newest packet is served and silence is measured from the last ack`() {
        assertNull(feed.next(0, 0, 0))
        feed.publish("""{"st":"wait"}""")
        feed.publish("""{"st":"re"}""")
        assertEquals("""{"st":"re"}""", feed.next(9, 0, 0)?.nav)
        assertNull(feed.next(9, 2, 0))
        assertNull(feed.silentMs)
        now = 500
        assertFalse(feed.ack(Ack(8, 1, 1, "a", null, null)))
        assertTrue(feed.ack(Ack(9, 2, 1, "a", 80, 300, "d-120")))
        now = 900
        assertEquals(400L, feed.silentMs)
        assertEquals("""ack{"seq":2,"rx":1,"rtt":400,"ble":300,"bat":80,"boot":"a","shown":"d-120"}""", log.last())
    }

    @Test
    fun `server sends the packet only to the paired side service`() {
        LinkServer(feed, port = 0, authorize = { it == "secret" }).use { server ->
            server.start()
            feed.publish("""{"st":"go"}""")
            fun get(key: String): Pair<Int, String?> {
                val url = URI("http://127.0.0.1:${server.localPort}/v1/next?run=0&after=0&wait=0&key=$key").toURL()
                val c = url.openConnection(Proxy.NO_PROXY) as HttpURLConnection
                return c.responseCode to if (c.responseCode == 200) c.inputStream.bufferedReader().readText() else null
            }
            assertEquals(403 to null, get("wrong"))
            assertEquals(200 to """{"v":1,"run":9,"seq":1,"total":0,"nav":{"st":"go"}}""", get("secret"))
        }
    }
}
