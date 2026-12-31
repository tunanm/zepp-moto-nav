package dev.zeppmotonav

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.google.android.libraries.mapsplatform.turnbyturn.TurnByTurnManager
import com.google.android.libraries.mapsplatform.turnbyturn.model.NavInfo

/**
 * Navigation SDK tự bind service này và gửi dữ liệu từng chặng khoảng mỗi giây một lần.
 * developers.google.com/maps/documentation/navigation/android-sdk/tbt-feed
 */
class NavUpdatesService : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var messenger: Messenger
    private val manager = TurnByTurnManager.createInstance()

    private inner class Incoming(looper: Looper) : Handler(looper) {
        override fun handleMessage(msg: Message) {
            if (msg.what != TurnByTurnManager.MSG_NAV_INFO) return
            val info = manager.readNavInfoFromBundle(msg.data) ?: return
            onNavInfo?.invoke(info)
        }
    }

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("nav-updates").apply { start() }
        messenger = Messenger(Incoming(thread.looper))
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        thread.quitSafely()
        super.onDestroy()
    }

    companion object {
        /** Được gọi trên luồng riêng của service. */
        @Volatile
        var onNavInfo: ((NavInfo) -> Unit)? = null
    }
}
