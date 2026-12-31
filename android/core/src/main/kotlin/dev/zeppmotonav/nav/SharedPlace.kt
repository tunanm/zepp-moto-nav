package dev.zeppmotonav.nav

import java.net.URI
import java.net.URLDecoder

data class LatLng(val lat: Double, val lng: Double) {
    companion object {
        fun of(lat: String, lng: String): LatLng? {
            val a = lat.toDoubleOrNull() ?: return null
            val b = lng.toDoubleOrNull() ?: return null
            return if (a in -90.0..90.0 && b in -180.0..180.0) LatLng(a, b) else null
        }
    }
}

/** Chữ mà Google Maps gửi qua nút Chia sẻ: vài dòng tên và địa chỉ, rồi tới link. */
data class SharedText(val lines: List<String>, val url: String?) {
    val title: String? get() = lines.firstOrNull()

    /** Tìm theo cả tên lẫn địa chỉ nếu link không chứa tọa độ. */
    val query: String? get() = lines.take(2).joinToString(", ").ifBlank { null }

    companion object {
        private val URL = Regex("""https?://\S+""")

        fun parse(text: String): SharedText {
            val url = URL.find(text)?.value
            val lines = text.replace(URL, "").lines().map { it.trim() }.filter { it.isNotEmpty() }
            return SharedText(lines, url)
        }
    }
}

object MapsUrl {
    private const val NUM = """(-?\d{1,3}(?:\.\d+)?)"""

    // Tọa độ của chính địa điểm nằm trong !3d…!4d…; @… chỉ là tâm màn hình nên xét sau cùng.
    private val PLACE = Regex("!3d$NUM!4d$NUM")
    private val PAIR = Regex("""^(?:loc:)?\s*$NUM\s*,\s*\+?$NUM$""")
    private val SEARCH = Regex("""/(?:search|place|dir/[^/]*)/$NUM,[ +]?$NUM(?:[/?]|$)""")
    private val CENTER = Regex("""/@$NUM,$NUM""")
    private val NAME = Regex("""/place/([^/@?]+)""")
    private val QUERY_KEYS = listOf("destination", "daddr", "q", "query", "ll")

    /** Chỉ mở link của Google, vì chữ chia sẻ có thể đến từ app bất kỳ. */
    fun isMaps(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            (host == "maps.app.goo.gl" || host == "goo.gl" || GOOGLE.matches(host))
    }

    fun position(url: String): LatLng? {
        val decoded = decode(url)
        PLACE.findAll(decoded).lastOrNull()?.let { m -> return pair(m) }
        val params = params(url)
        for (key in QUERY_KEYS) params[key]?.let { PAIR.find(it) }?.let { m -> return pair(m) }
        SEARCH.find(decoded)?.let { m -> return pair(m) }
        // Có tên địa điểm mà không có tọa độ của nó thì để bên gọi tìm theo tên, chính xác hơn tâm màn hình.
        if (name(url) != null) return null
        return CENTER.find(decoded)?.let { pair(it) }
    }

    /** Tên hoặc địa chỉ trong link, để tìm tọa độ. */
    fun name(url: String): String? =
        (QUERY_KEYS.firstNotNullOfOrNull { params(url)[it] } ?: NAME.find(url)?.let { decode(it.groupValues[1]) })
            ?.trim()?.takeIf { it.isNotEmpty() && !PAIR.containsMatchIn(it) }

    /** [redirect] trả về header Location của [url], null nếu không chuyển hướng. */
    fun expand(url: String, redirect: (String) -> String?): String {
        var current = url.replaceFirst("http://", "https://")
        repeat(MAX_HOPS) {
            if (!isMaps(current) || position(current) != null) return current
            val next = redirect(current) ?: return current
            val absolute = URI(current).resolve(next).toString()
            if (!isMaps(absolute)) return current
            current = absolute
        }
        return current
    }

    private const val MAX_HOPS = 6
    private val GOOGLE = Regex("""(?:[a-z0-9-]+\.)*google\.(?:com|com\.vn|[a-z]{2})""")

    private fun pair(m: MatchResult) = LatLng.of(m.groupValues[1], m.groupValues[2])

    private fun params(url: String): Map<String, String> =
        url.substringAfter('?', "").substringBefore('#').split('&').filter { '=' in it }
            .associate { it.substringBefore('=') to decode(it.substringAfter('=')) }

    private fun decode(text: String): String =
        runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)
}
