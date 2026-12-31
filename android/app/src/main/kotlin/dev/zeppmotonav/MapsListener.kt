package dev.zeppmotonav

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import dev.zeppmotonav.nav.MapsNotice

/** Chỉ đọc thông báo dẫn đường của Google Maps. Thông báo của app khác bị bỏ qua ngay, không đọc nội dung. */
class MapsListener : NotificationListenerService() {

    interface Client {
        fun onMapsNotice(notice: MapsNotice?, raw: Array<Pair<String, Any?>>)
        fun onMapsGone()
        fun onMapsLink(connected: Boolean)
    }

    override fun onListenerConnected() {
        connected = this
        client?.let(::attach)
    }

    override fun onListenerDisconnected() {
        connected = null
        client?.onMapsLink(false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val to = client ?: return
        if (isNavigation(sbn)) deliver(sbn.notification, to)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (isNavigation(sbn)) client?.onMapsGone()
    }

    private fun attach(to: Client) {
        to.onMapsLink(true)
        activeNotifications.orEmpty().filter(::isNavigation).forEach { deliver(it.notification, to) }
    }

    private fun isNavigation(sbn: StatusBarNotification) = sbn.packageName == MAPS_PACKAGE && sbn.isOngoing

    private fun deliver(n: Notification, to: Client) {
        val extras = n.extras
        fun text(key: String) = extras.getCharSequence(key)?.toString()
        val title = text(Notification.EXTRA_TITLE)
        val body = text(Notification.EXTRA_TEXT)
        val sub = text(Notification.EXTRA_SUB_TEXT)
        val progress = extras.getInt(Notification.EXTRA_PROGRESS)
        val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX)
        val raw = arrayOf<Pair<String, Any?>>(
            "title" to title,
            "text" to body,
            "sub" to sub,
            "big" to text(Notification.EXTRA_BIG_TEXT),
            "info" to text(Notification.EXTRA_INFO_TEXT),
            "progress" to progress,
            "progress_max" to progressMax,
            "category" to n.category,
            "template" to text(Notification.EXTRA_TEMPLATE),
            "keys" to extras.keySet().sorted().joinToString(" "),
            "views" to customTexts(n),
            "icon" to runCatching { iconBits(n) }.getOrNull(),
        )
        to.onMapsNotice(MapsNotice.parse(title, body, sub, progress, progressMax), raw)
    }

    /** Bản Maps cũ vẽ thông báo bằng layout riêng nên chữ không nằm trong extras. */
    @Suppress("DEPRECATION")
    private fun customTexts(n: Notification): String? {
        val views = n.bigContentView ?: n.contentView ?: return null
        return runCatching { texts(views.apply(this, FrameLayout(this))).joinToString(" | ") }
            .getOrElse { "error ${it.javaClass.simpleName}" }
    }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString()).filter { it.isNotBlank() }
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    /** Hình mũi tên thu về lưới đen trắng, đủ để nhận mặt từng mũi tên khi đọc log. */
    private fun iconBits(n: Notification): String? {
        val drawable = n.getLargeIcon()?.loadDrawable(this) ?: return null
        val bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, ICON_SIZE, ICON_SIZE)
        drawable.draw(Canvas(bitmap))
        val pixels = IntArray(ICON_SIZE * ICON_SIZE)
        bitmap.getPixels(pixels, 0, ICON_SIZE, 0, 0, ICON_SIZE, ICON_SIZE)
        bitmap.recycle()
        // Mỗi điểm một ký tự: độ đậm (0-3) x 4 + độ sáng (0-3), vì có bản vẽ mũi tên trên nền đặc.
        return pixels.joinToString("") { p ->
            val alpha = (p ushr 24) shr 6
            val light = ((p shr 16 and 0xff) + (p shr 8 and 0xff) + (p and 0xff)) / 3 shr 6
            (alpha * 4 + light).toString(16)
        }
    }

    companion object {
        const val MAPS_PACKAGE = "com.google.android.apps.maps"
        private const val ICON_SIZE = 24

        private var connected: MapsListener? = null
        private var client: Client? = null

        private fun component(context: Context) = ComponentName(context, MapsListener::class.java)

        fun isAllowed(context: Context) = context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(component(context))

        /** Gọi trên luồng chính, cùng luồng với các callback của service. */
        fun start(context: Context, to: Client) {
            client = to
            val service = connected
            if (service != null) service.attach(to) else requestRebind(component(context))
        }

        fun stop() {
            client = null
        }
    }
}
