package dev.zeppmotonav.link

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** HTTP server tối giản, chỉ nghe trên 127.0.0.1. Giao thức: docs/protocol.md. */
class LinkServer(
    private val feed: Feed,
    private val port: Int = PORT,
    /** Kiểm tra mã của Side Service, xem [Pairing]. */
    private val authorize: (String?) -> Boolean = { true },
    private val onError: (Throwable) -> Unit = {},
) : AutoCloseable {
    private val socket = ServerSocket()
    private val pool: ExecutorService = Executors.newCachedThreadPool { task ->
        Thread(task, "link-server").apply { isDaemon = true }
    }

    val localPort: Int get() = socket.localPort

    /** Ném IOException nếu cổng đang bị chiếm. */
    fun start() {
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(LOOPBACK, port))
        pool.execute(::acceptLoop)
    }

    override fun close() {
        socket.close()
        pool.shutdownNow()
    }

    private fun acceptLoop() {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (e: IOException) {
                if (!socket.isClosed) onError(e)
                return
            }
            pool.execute {
                try {
                    client.use(::handle)
                } catch (e: IOException) {
                    onError(e)
                }
            }
        }
    }

    private fun handle(client: Socket) {
        client.soTimeout = READ_TIMEOUT_MS
        client.tcpNoDelay = true
        val input = BufferedInputStream(client.getInputStream())
        val requestLine = readLine(input)?.split(' ') ?: return
        if (requestLine.size < 2) return respond(client, 400, """{"error":"bad_request"}""")
        var length = 0
        while (true) {
            val header = readLine(input) ?: return
            if (header.isEmpty()) break
            if (header.startsWith("content-length:", ignoreCase = true)) {
                length = header.substringAfter(':').trim().toIntOrNull() ?: -1
            }
        }
        if (length !in 0..MAX_BODY) return respond(client, 413, """{"error":"body_size"}""")
        // InputStream.readNBytes cần API 33, còn minSdk là 29.
        val bytes = ByteArray(length).also { DataInputStream(input).readFully(it) }
        val body = String(bytes, Charsets.UTF_8)

        val method = requestLine[0]
        val path = requestLine[1].substringBefore('?')
        val query = parseForm(requestLine[1].substringAfter('?', ""))
        when ("$method $path") {
            "GET /v1/next" -> if (allowed(client, query)) next(client, query)
            "POST /v1/ack" -> parseForm(body).let { if (allowed(client, it)) ack(client, it) }
            else -> respond(client, 404, """{"error":"not_found"}""")
        }
    }

    private fun allowed(client: Socket, form: Map<String, String>): Boolean {
        if (authorize(form["key"])) return true
        respond(client, 403, """{"error":"not_paired"}""")
        return false
    }

    /** Ghi chú chẩn đoán từ Side Service hoặc đồng hồ. Chỉ nhận ký tự an toàn cho CSV. */
    private fun note(event: String, form: Map<String, String>) {
        form["diag"]?.takeIf { it.matches(DIAG) }?.let { feed.note(event, it) }
    }

    private fun next(client: Socket, query: Map<String, String>) {
        note("side", query)
        val packet = feed.next(
            run = query["run"]?.toLongOrNull() ?: 0,
            after = query["after"]?.toIntOrNull() ?: 0,
            waitMs = (query["wait"]?.toLongOrNull() ?: 0).coerceIn(0, MAX_WAIT_MS),
        )
        val seq = packet?.seq ?: 0
        val nav = packet?.nav?.let { ""","nav":$it""" } ?: ""
        respond(client, 200, """{"v":1,"run":${feed.run},"seq":$seq,"total":${feed.total}$nav}""")
        if (packet != null) feed.markFetched(packet.seq)
    }

    private fun ack(client: Socket, form: Map<String, String>) {
        val run = form["run"]?.toLongOrNull()
        val seq = form["seq"]?.toIntOrNull()
        val rx = form["rx"]?.toIntOrNull()
        val boot = form["boot"]?.takeIf { it.matches(BOOT) }
        if (run == null || seq == null || rx == null || boot == null) {
            return respond(client, 400, """{"error":"bad_ack"}""")
        }
        note("watch", form)
        val ok = feed.ack(
            Ack(
                run, seq, rx, boot, form["battery"]?.toIntOrNull(), form["ble"]?.toIntOrNull(),
                form["shown"]?.takeIf { it.matches(DIAG) },
            ),
        )
        respond(client, if (ok) 200 else 409, """{"ok":$ok}""")
    }

    private fun respond(client: Socket, status: Int, json: String) {
        val body = json.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $status ${REASONS[status]}\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        client.getOutputStream().apply {
            write(head.toByteArray(Charsets.US_ASCII) + body)
            flush()
        }
    }

    companion object {
        const val PORT = 47825
        const val MAX_WAIT_MS = 8_000L
        private const val READ_TIMEOUT_MS = 5_000
        private const val MAX_BODY = 4_096
        private const val MAX_LINE = 4_096
        private val LOOPBACK = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        private val BOOT = Regex("[a-z0-9]{1,16}")
        private val DIAG = Regex("[A-Za-z0-9_.-]{1,160}")
        private val REASONS = mapOf(
            200 to "OK",
            400 to "Bad Request",
            403 to "Forbidden",
            404 to "Not Found",
            409 to "Conflict",
            413 to "Content Too Large",
        )

        private fun readLine(input: InputStream): String? {
            val line = StringBuilder()
            while (true) {
                val c = input.read()
                if (c < 0) return null
                if (c == '\n'.code) return line.removeSuffix("\r").toString()
                if (line.length >= MAX_LINE) throw IOException("header line too long")
                line.append(c.toChar())
            }
        }

        /** Chỉ gồm số và chữ thường nên không cần giải mã %XX. */
        private fun parseForm(text: String): Map<String, String> =
            text.split('&').filter { '=' in it }
                .associate { it.substringBefore('=') to it.substringAfter('=') }
    }
}
