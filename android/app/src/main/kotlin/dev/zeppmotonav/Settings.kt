package dev.zeppmotonav

import android.content.Context
import dev.zeppmotonav.link.Pairing

/** Lưu trong vùng riêng của app. API key không được ghi ra log. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Key nhập trong app được ưu tiên hơn key trong `local.properties`. */
    var apiKey: String
        get() = prefs.getString("api_key", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.MAPS_API_KEY
        set(value) = prefs.edit().putString("api_key", value.trim()).apply()

    /** Luôn đọc hướng rẽ. Tắt thì chỉ đọc khi đồng hồ không trả lời. */
    var alwaysSpeak: Boolean
        get() = prefs.getBoolean("always_speak", true)
        set(value) = prefs.edit().putBoolean("always_speak", value).apply()

    var avoidHighways: Boolean
        get() = prefs.getBoolean("avoid_highways", true)
        set(value) = prefs.edit().putBoolean("avoid_highways", value).apply()

    var logPosition: Boolean
        get() = prefs.getBoolean("log_position", false)
        set(value) = prefs.edit().putBoolean("log_position", value).apply()

    /** Ghi nguyên văn thông báo Google Maps, gồm cả tên đường, để sửa phần đọc chữ. */
    var logMaps: Boolean
        get() = prefs.getBoolean("log_maps", true)
        set(value) = prefs.edit().putBoolean("log_maps", value).apply()

    val pairing = Pairing(
        load = { prefs.getString("watch_key", null) },
        save = { prefs.edit().putString("watch_key", it).apply() },
    )

    fun forgetWatch() = prefs.edit().remove("watch_key").apply()
}
