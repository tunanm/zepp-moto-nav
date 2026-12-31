package dev.zeppmotonav.link

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.Socket
import java.net.URI
import kotlin.concurrent.thread

class LinkServerTest {
    private val lines = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val test = LinkTest(run = 7, total = 5, clock = { System.nanoTime() / 1_000_000 }, log = { lines += it })
    private val server = LinkServer(test, port = 0)

    @Before fun start() = server.start()
    @After fun stop() = server.close()

    private fun http(method: String, path: String, body: String? = null): Pair<Int, String> {
        val url = URI("http://127.0.0.1:${server.localPort}$path").toURL()
        val c = url.openConnection(Proxy.NO_PROXY) as HttpURLConnection
        c.requestMethod = method
        if (body != null) {
            c.doOutput = true
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val stream = if (c.responseCode < 400) c.inputStream else c.errorStream
        return c.responseCode to stream.bufferedReader().readText()
    }

    @Test
    fun `long poll wakes up on the next tick`() {
        thread {
            Thread.sleep(200)
            test.tick()
        }
        val started = System.nanoTime()
        val (status, body) = http("GET", "/v1/next?run=0&after=0&wait=5000")
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(200, status)
        assertEquals("""{"v":1,"run":7,"seq":1,"total":5}""", body)
        assertTrue("took $tookMs ms", tookMs in 150..2000)
    }

    @Test
    fun `an empty poll reports seq 0`() {
        assertEquals("""{"v":1,"run":7,"seq":0,"total":5}""", http("GET", "/v1/next?run=7&after=0&wait=50").second)
    }

    @Test
    fun `diagnostics go to the last csv column and unsafe text is dropped`() {
        test.tick()
        http("GET", "/v1/next?run=0&after=0&wait=0&diag=id-ab.late-3000")
        http("GET", "/v1/next?run=0&after=0&wait=0&diag=a,b")
        http("POST", "/v1/ack", "run=7&seq=1&rx=1&boot=ab12&diag=silent-9000.down-2")
        val notes = lines.filter { ",side," in it || ",watch," in it }.map { it.substringAfter(',') }
        assertEquals(listOf("side,,,,,id-ab.late-3000", "watch,,,,,silent-9000.down-2"), notes)
    }

    @Test
    fun `ack is recorded`() {
        test.tick()
        assertEquals(200, http("POST", "/v1/ack", "run=7&seq=1&rx=1&boot=ab12&battery=80&ble=90").first)
        val s = test.summary()
        assertEquals(1, s.acked)
        assertEquals(80, s.batteryEnd)
        assertEquals(90L, s.bleP50)
    }

    @Test
    fun `bad requests are refused`() {
        assertEquals(404, http("GET", "/").first)
        assertEquals(400, http("POST", "/v1/ack", "run=7").first)
        assertEquals(409, http("POST", "/v1/ack", "run=8&seq=1&rx=1&boot=a").first)
        assertEquals(413, http("POST", "/v1/ack", "x".repeat(5000)).first)
    }

    @Test
    fun `only loopback is bound`() {
        Socket("127.0.0.1", server.localPort).use { assertTrue(it.isConnected) }
        val other = java.net.NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is java.net.Inet4Address } ?: return
        val refused = runCatching { Socket(other, server.localPort).close() }.isFailure
        assertTrue("reachable on $other", refused)
    }
}
