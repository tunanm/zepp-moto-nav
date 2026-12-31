package dev.zeppmotonav

import android.content.Context
import android.os.SystemClock
import dev.zeppmotonav.nav.jsonOf
import java.io.IOException

/** Mỗi dòng một object JSON: `t` là ms từ lúc máy khởi động, `at` là giờ thật, `e` là tên sự kiện. */
class TripLog(context: Context) {
    private val file = LogFile.create(context, "trip", "txt", "text/plain")
    private var closed = false

    val name get() = file.name
    val uri get() = file.uri

    @Synchronized
    fun write(event: String, vararg fields: Pair<String, Any?>) {
        if (closed) return
        val head = arrayOf<Pair<String, Any?>>(
            "t" to SystemClock.elapsedRealtime(),
            "at" to System.currentTimeMillis(),
            "e" to event,
        )
        try {
            file.line(jsonOf(*head, *fields))
        } catch (_: IOException) {
            // Hết bộ nhớ thì mất log chứ không được làm dừng dẫn đường.
        }
    }

    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        runCatching { file.close() }
    }
}
