package dev.zeppmotonav

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import dev.zeppmotonav.link.LinkServer
import dev.zeppmotonav.link.LinkTest
import dev.zeppmotonav.link.Summary
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** Giữ bộ đếm và HTTP server sống khi tắt màn hình. */
class LinkTestService : Service() {

    private var session: Session? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            session?.finish()
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        if (session == null) {
            val total = intent?.getIntExtra(EXTRA_TOTAL, LONG_TEST) ?: LONG_TEST
            val periodMs = intent?.getLongExtra(EXTRA_PERIOD, PERIOD_MS) ?: PERIOD_MS
            try {
                session = Session(total, periodMs)
            } catch (e: IOException) {
                Log.e(TAG, "start failed", e)
                state = State.Failed(e.message ?: e.javaClass.simpleName)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        session?.finish()
        session = null
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, LinkTestActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.running))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /** Mọi thứ của một lượt đo. Mở theo thứ tự có thể lỗi trước: file log, rồi cổng. */
    private inner class Session(total: Int, private val periodMs: Long) {
        private val power = getSystemService(PowerManager::class.java)
        private val log = LogFile.create(this@LinkTestService, "link-test", "csv", "text/csv")
        private val test = LinkTest(System.currentTimeMillis(), total, SystemClock::elapsedRealtime, log::line)
        private val server = LinkServer(test, authorize = Settings(this@LinkTestService).pairing::check) { Log.w(TAG, "server", it) }
        private val ticker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
        private val wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MotoNav:link-test")
        private var done = false
        private var tailStarted = false

        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> test.screen(off = true)
                    Intent.ACTION_SCREEN_ON -> test.screen(off = false)
                    PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED ->
                        test.event(if (power.isDeviceIdleMode) "doze_on" else "doze_off")
                    LIGHT_IDLE_CHANGED -> lightDoze()
                }
            }
        }

        init {
            try {
                server.start()
            } catch (e: IOException) {
                ticker.shutdownNow()
                log.close()
                throw e
            }
            test.event("period_$periodMs")
            test.event(if (power.isIgnoringBatteryOptimizations(packageName)) "battery_exempt" else "battery_optimized")
            test.event(if (power.isIgnoringBatteryOptimizations(ZEPP_PACKAGE)) "zepp_exempt" else "zepp_optimized")
            registerReceiver(
                receiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
                    if (LIGHT_IDLE_CHANGED != null) addAction(LIGHT_IDLE_CHANGED)
                },
            )
            state = State.Running(test, log)
            wakeLock.acquire(WAIT_LIMIT_MS + total * periodMs + TAIL_MS)
            waitForWatch(System.nanoTime())
        }

        private fun lightDoze() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
            test.event(if (power.isDeviceLightIdleMode) "light_doze_on" else "light_doze_off")
        }

        /** Chỉ bắt đầu đếm khi Side Service đã hỏi lần đầu, để không tính mất gói lúc chưa mở app. */
        private fun waitForWatch(since: Long) {
            ticker.schedule({
                when {
                    test.hasContact -> ticker.scheduleAtFixedRate(::tick, 0, periodMs, TimeUnit.MILLISECONDS)
                    System.nanoTime() - since > TimeUnit.MILLISECONDS.toNanos(WAIT_LIMIT_MS) -> stopSelf()
                    else -> waitForWatch(since)
                }
            }, 200, TimeUnit.MILLISECONDS)
        }

        private fun tick() {
            if (test.tick() || tailStarted) return
            tailStarted = true
            ticker.schedule({ stopSelf() }, TAIL_MS, TimeUnit.MILLISECONDS)
        }

        fun finish() {
            if (done) return
            done = true
            ticker.shutdownNow()
            unregisterReceiver(receiver)
            val summary = test.finish()
            server.close()
            summary.toText().lines().forEach { log.line("# $it") }
            log.close()
            Log.i(TAG, summary.toText())
            if (wakeLock.isHeld) wakeLock.release()
            state = State.Finished(summary, log.name, log.uri)
        }
    }

    sealed interface State {
        data object Idle : State
        class Running(val test: LinkTest, val log: LogFile) : State
        class Finished(val summary: Summary, val logName: String, val logUri: Uri) : State
        class Failed(val reason: String) : State
    }

    companion object {
        const val LONG_TEST = 30 * 60
        const val SHORT_TEST = 2 * 60
        const val SPARSE_TEST = 10 * 60
        const val SPARSE_PERIOD_MS = 3_000L
        private const val ZEPP_PACKAGE = "com.huami.watch.hmwatchmanager"
        private val LIGHT_IDLE_CHANGED: String? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PowerManager.ACTION_DEVICE_LIGHT_IDLE_MODE_CHANGED
            } else {
                null
            }
        private const val TAG = "MotoNavLink"
        private const val EXTRA_TOTAL = "total"
        private const val EXTRA_PERIOD = "period"
        private const val ACTION_STOP = "stop"
        private const val CHANNEL = "link-test"
        private const val NOTIFICATION_ID = 1
        private const val PERIOD_MS = 1_000L
        private const val TAIL_MS = 10_000L
        private const val WAIT_LIMIT_MS = 10 * 60_000L

        @Volatile
        var state: State = State.Idle
            private set

        fun start(context: Context, total: Int, periodMs: Long = PERIOD_MS) {
            context.startForegroundService(
                Intent(context, LinkTestService::class.java).putExtra(EXTRA_TOTAL, total)
                    .putExtra(EXTRA_PERIOD, periodMs),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LinkTestService::class.java).setAction(ACTION_STOP))
        }
    }
}
