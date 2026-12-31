package dev.zeppmotonav

import android.content.Context
import android.location.Geocoder
import dev.zeppmotonav.nav.LatLng
import dev.zeppmotonav.nav.MapsUrl
import dev.zeppmotonav.nav.SharedText
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Đổi chữ chia sẻ từ Google Maps thành điểm đến. Có gọi mạng, không chạy trên luồng chính. */
object PlaceResolver {
    /** [exact] là false nếu phải tìm tọa độ theo tên, nên cần người dùng xem lại kỹ hơn. */
    class Result(val destination: NavService.Destination, val exact: Boolean)

    fun resolve(context: Context, text: String): Result? {
        val shared = SharedText.parse(text)
        val link = shared.url?.takeIf(MapsUrl::isMaps)?.let { MapsUrl.expand(it, ::redirect) }
        val name = shared.title ?: link?.let(MapsUrl::name) ?: context.getString(R.string.shared_point)
        link?.let(MapsUrl::position)?.let { return Result(NavService.Destination(name, it), exact = true) }
        val query = shared.query ?: link?.let(MapsUrl::name) ?: return null
        return search(context, query)?.let { Result(NavService.Destination(name, it), exact = false) }
    }

    private fun redirect(url: String): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode in 300..399) connection.getHeaderField("Location") else null
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun search(context: Context, query: String): LatLng? = try {
        @Suppress("DEPRECATION")
        Geocoder(context, Locale.forLanguageTag("vi-VN")).getFromLocationName(query, 1)
            ?.firstOrNull()?.let { LatLng(it.latitude, it.longitude) }
    } catch (_: IOException) {
        null
    }

    private const val TIMEOUT_MS = 8_000
}
