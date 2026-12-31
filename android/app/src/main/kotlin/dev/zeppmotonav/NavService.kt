package dev.zeppmotonav

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import com.google.android.libraries.mapsplatform.turnbyturn.model.NavInfo
import com.google.android.libraries.mapsplatform.turnbyturn.model.NavState
import com.google.android.libraries.mapsplatform.turnbyturn.model.StepInfo
import com.google.android.libraries.navigation.AudioGuidanceSettings
import com.google.android.libraries.navigation.NavigationApi
import com.google.android.libraries.navigation.NavigationUpdatesOptions
import com.google.android.libraries.navigation.Navigator
import com.google.android.libraries.navigation.RoadSnappedLocationProvider
import com.google.android.libraries.navigation.RoutingOptions
import com.google.android.libraries.navigation.SimulationOptions
import com.google.android.libraries.navigation.Waypoint
import dev.zeppmotonav.link.LinkServer
import dev.zeppmotonav.nav.DemoTrip
import dev.zeppmotonav.nav.Guidance
import dev.zeppmotonav.nav.LatLng
import dev.zeppmotonav.nav.MapsGuide
import dev.zeppmotonav.nav.MapsNotice
import dev.zeppmotonav.nav.NavFeed
import dev.zeppmotonav.nav.NavPacket
import dev.zeppmotonav.nav.Phase
import dev.zeppmotonav.nav.Step
import dev.zeppmotonav.nav.StepIds
import dev.zeppmotonav.nav.Turn
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Một chuyến đi: Navigation SDK lo dẫn đường, service gửi chặng rẽ sang đồng hồ và ghi log. */
class NavService : Service() {

    private var trip: Trip? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val destination = intent?.let(::destinationOf)
        if (intent?.action == ACTION_STOP || destination == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        trip?.finish("new_trip")
        trip = null
        try {
            val mode = Mode.valueOf(intent.getStringExtra(EXTRA_MODE) ?: Mode.REAL.name)
            trip = Trip(destination, mode).also { it.begin() }
        } catch (e: IOException) {
            Log.e(TAG, "start failed", e)
            state = State.Failed(getString(R.string.start_failed, LinkServer.PORT, e.message ?: ""))
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        trip?.finish("stopped")
        trip = null
        super.onDestroy()
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.nav_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.nav_running))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    /** Navigation SDK chỉ được gọi trên luồng chính; server và ticker chạy luồng riêng. */
    private inner class Trip(private val destination: Destination, private val mode: Mode) {
        private val main = Handler(Looper.getMainLooper())
        private val settings = Settings(this@NavService)
        private val power = getSystemService(PowerManager::class.java)
        private val log = TripLog(this@NavService)
        private val feed = NavFeed(System.currentTimeMillis(), SystemClock::elapsedRealtime) { event, fields ->
            log.write(event, *fields)
        }
        private val server = LinkServer(feed, authorize = ::authorize) { log.write("server_error", "msg" to it.toString()) }
        private val ticker = Executors.newSingleThreadScheduledExecutor()
        private val wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MotoNav:trip")
        private val stepIds = StepIds()
        private val startedAt = SystemClock.elapsedRealtime()
        private val crashHandler = Thread.getDefaultUncaughtExceptionHandler()

        private var navigator: Navigator? = null
        private var locations: RoadSnappedLocationProvider? = null
        private var attempts = 0
        private var audio: Pair<Boolean, Boolean>? = null
        private var ticks = 0
        private var refused = false

        @Volatile
        private var guidance = Guidance(Phase.WAITING, SystemClock.elapsedRealtime())

        @Volatile
        private var speed = 0f

        @Volatile
        private var done = false

        private val arrivalListener = Navigator.ArrivalListener { event ->
            log.write("arrival", "final" to event.isFinalDestination)
            if (event.isFinalDestination) arrived()
        }
        private val reroutingListener = Navigator.ReroutingListener { log.write("rerouting") }
        private val routeListener = Navigator.RouteChangedListener { log.write("route_changed") }

        private val mapsGuide = MapsGuide()
        private var mapsShown: List<Any?>? = null
        private val gps = getSystemService(LocationManager::class.java)
        private val gpsListener = LocationListener { location -> onLocation(location) }
        private val mapsGone = Runnable {
            if (guidance.phase != Phase.ARRIVED) stopSelf()
        }

        private val mapsClient = object : MapsListener.Client {
            override fun onMapsNotice(notice: MapsNotice?, raw: Array<Pair<String, Any?>>) = onMaps(notice, raw)

            override fun onMapsGone() {
                log.write("maps_gone")
                // Maps có thể gỡ rồi đăng lại thông báo, nên chờ một lúc mới coi là đã thoát.
                main.removeCallbacks(mapsGone)
                main.postDelayed(mapsGone, MAPS_GONE_MS)
            }

            override fun onMapsLink(connected: Boolean) = log.write("maps_link", "on" to connected)
        }

        private val locationListener = RoadSnappedLocationProvider.LocationListener { location -> onLocation(location) }

        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> log.write("screen", "on" to false)
                    Intent.ACTION_SCREEN_ON -> log.write("screen", "on" to true)
                    PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED -> log.write("doze", "on" to power.isDeviceIdleMode)
                    BluetoothDevice.ACTION_ACL_CONNECTED -> log.write("bt", "on" to true, "name" to deviceName(intent))
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> log.write("bt", "on" to false, "name" to deviceName(intent))
                }
            }
        }

        fun begin() {
            try {
                server.start()
            } catch (e: IOException) {
                done = true
                ticker.shutdownNow()
                log.write("server_failed", "msg" to e.toString())
                log.close()
                throw e
            }
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                log.write("crash", "msg" to error.stackTraceToString().take(4_000))
                crashHandler?.uncaughtException(thread, error)
            }
            registerReceiver(
                receiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
                    addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                    addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                },
                RECEIVER_EXPORTED,
            )
            wakeLock.acquire(MAX_TRIP_MS)
            log.write(
                "start",
                "app" to BuildConfig.VERSION_NAME,
                "sdk" to if (mode == Mode.DEMO || mode == Mode.MAPS) null else NavigationApi.getNavSDKVersion(),
                "phone" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "android" to Build.VERSION.SDK_INT,
                "mode" to mode.name,
                "always_speak" to settings.alwaysSpeak,
                "avoid_highways" to settings.avoidHighways,
                "maps" to mapsVersion(),
                "exempt" to power.isIgnoringBatteryOptimizations(packageName),
                "zepp_exempt" to power.isIgnoringBatteryOptimizations(ZEPP_PACKAGE),
                "to" to destination.title.takeIf { settings.logPosition },
                "lat" to destination.at.lat.takeIf { settings.logPosition },
                "lng" to destination.at.lng.takeIf { settings.logPosition },
            )
            say(R.string.nav_starting)
            ticker.scheduleAtFixedRate(::tick, 0, TICK_MS, TimeUnit.MILLISECONDS)
            if (mode == Mode.DEMO) return
            if (mode == Mode.MAPS) return followMaps()
            useApiKey(settings.apiKey)
            NavigationApi.getNavigator(application, object : NavigationApi.NavigatorListener {
                override fun onNavigatorReady(ready: Navigator) {
                    if (done) return
                    navigator = ready
                    onReady(ready)
                }

                override fun onError(@NavigationApi.ErrorCode code: Int) {
                    log.write("navigator_error", "code" to code)
                    fail(
                        when (code) {
                            NavigationApi.ErrorCode.NOT_AUTHORIZED -> getString(R.string.error_key)
                            NavigationApi.ErrorCode.TERMS_NOT_ACCEPTED -> getString(R.string.error_terms)
                            NavigationApi.ErrorCode.NETWORK_ERROR -> getString(R.string.error_network)
                            NavigationApi.ErrorCode.LOCATION_PERMISSION_MISSING -> getString(R.string.error_location)
                            else -> getString(R.string.error_other, code.toString())
                        },
                    )
                }
            })
        }

        private fun followMaps() {
            say(R.string.maps_waiting)
            try {
                gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0f, gpsListener, Looper.getMainLooper())
            } catch (e: SecurityException) {
                log.write("gps_error", "msg" to e.toString())
            } catch (e: IllegalArgumentException) {
                log.write("gps_error", "msg" to e.toString())
            }
            MapsListener.start(this@NavService, mapsClient)
        }

        private fun onMaps(notice: MapsNotice?, raw: Array<Pair<String, Any?>>) {
            if (done) return
            main.removeCallbacks(mapsGone)
            // Tiến độ đổi liên tục, còn chữ và hình thì ít: chỉ ghi nguyên văn khi chúng đổi.
            val shown = raw.filter { it.first !in MAPS_NOISY }.map { it.second }
            if (shown != mapsShown) {
                mapsShown = shown
                if (settings.logMaps) log.write("maps_raw", *raw)
            }
            log.write(
                "maps",
                "phase" to notice?.phase?.code,
                "d" to notice?.meters,
                "turn" to notice?.turn?.name,
                "exit" to notice?.exit,
                "left_m" to notice?.remainMeters,
                "left_s" to notice?.remainSeconds,
            )
            if (notice == null) return
            mapsGuide.onNotice(notice, speed, SystemClock.elapsedRealtime())
            if (notice.phase == Phase.ARRIVED && guidance.phase != Phase.ARRIVED) arrived()
        }

        private fun mapsVersion(): String? =
            runCatching { packageManager.getPackageInfo(MapsListener.MAPS_PACKAGE, 0).versionName }.getOrNull()

        private fun onReady(nav: Navigator) {
            nav.setTaskRemovedBehavior(Navigator.TaskRemovedBehavior.CONTINUE_SERVICE)
            nav.setHeadsUpNotificationEnabled(false)
            nav.addArrivalListener(arrivalListener)
            nav.addReroutingListener(reroutingListener)
            nav.addRouteChangedListener(routeListener)
            NavUpdatesService.onNavInfo = ::onNavInfo
            val options = NavigationUpdatesOptions.builder()
                .setNumNextStepsToPreview(1)
                .setGeneratedStepImagesType(NavigationUpdatesOptions.GeneratedStepImagesType.NONE)
                .setDisplayMetrics(DisplayMetrics().apply { density = 2f })
                .build()
            val registered = nav.registerServiceForNavUpdates(packageName, NavUpdatesService::class.java.name, options)
            log.write("feed", "registered" to registered)
            if (!registered) return fail(getString(R.string.error_other, "nav updates"))
            locations = NavigationApi.getRoadSnappedLocationProvider(application)?.also {
                it.addLocationListener(locationListener)
            }
            speak(on = true, vibrate = true)
            route(nav)
        }

        private fun route(nav: Navigator) {
            if (done) return
            attempts++
            val waypoint = Waypoint.builder()
                .setLatLng(destination.at.lat, destination.at.lng)
                .setTitle(destination.title)
                .build()
            val options = RoutingOptions()
                .travelMode(RoutingOptions.TravelMode.TWO_WHEELER)
                .avoidHighways(settings.avoidHighways)
            nav.setDestination(waypoint, options) { description ->
                val status = description?.routeStatus
                log.write("route", "status" to status?.name, "attempt" to attempts)
                if (done) return@setDestination
                when (status) {
                    Navigator.RouteStatus.OK -> {
                        nav.startGuidance()
                        if (mode == Mode.SIMULATE) {
                            nav.simulator.simulateLocationsAlongExistingRoute(SimulationOptions().speedMultiplier(1f))
                        }
                    }
                    // Vừa ra khỏi nhà thì hay thiếu GPS hoặc mạng, nên thử lại vài lần.
                    Navigator.RouteStatus.LOCATION_UNKNOWN,
                    Navigator.RouteStatus.NETWORK_ERROR,
                    Navigator.RouteStatus.ROUTING_TIMEOUT,
                    -> if (attempts < MAX_ATTEMPTS) {
                        say(R.string.nav_retry)
                        main.postDelayed({ route(nav) }, RETRY_MS)
                    } else {
                        fail(getString(R.string.error_route, status.name))
                    }
                    else -> fail(getString(R.string.error_route, status?.name ?: "?"))
                }
            }
        }

        /** Chạy trên luồng của [NavUpdatesService]. */
        private fun onNavInfo(info: NavInfo) {
            if (done || guidance.phase == Phase.ARRIVED) return
            val now = SystemClock.elapsedRealtime()
            guidance = when (info.navState) {
                NavState.ENROUTE -> Guidance(
                    phase = Phase.ENROUTE,
                    atMs = now,
                    step = info.currentStep?.let(::step),
                    meters = info.distanceToCurrentStepMeters,
                    next = info.remainingSteps?.firstOrNull()?.let(::step),
                    remainMeters = info.distanceToFinalDestinationMeters,
                    remainSeconds = info.timeToFinalDestinationSeconds,
                )
                NavState.REROUTING -> Guidance(Phase.REROUTING, now)
                else -> Guidance(Phase.WAITING, now)
            }
            log.write(
                "nav",
                "state" to info.navState,
                "maneuver" to info.currentStep?.maneuver,
                "step" to info.currentStep?.stepNumber,
                "d" to info.distanceToCurrentStepMeters,
                "exit" to info.currentStep?.roundaboutTurnNumber,
                "left_m" to info.distanceToFinalDestinationMeters,
                "left_s" to info.timeToFinalDestinationSeconds,
                "changed" to info.routeChanged,
            )
        }

        private fun step(info: StepInfo) = Step(
            turn = Turn.of(info.maneuver),
            road = info.simpleRoadName ?: info.fullRoadName,
            exit = info.roundaboutTurnNumber,
            fromPrevMeters = info.distanceFromPrevStepMeters,
        )

        private fun onLocation(location: Location) {
            speed = if (location.hasSpeed()) location.speed else 0f
            log.write(
                "loc",
                "v" to speed,
                "acc" to location.accuracy,
                "dir" to location.bearing,
                "lat" to location.latitude.takeIf { settings.logPosition },
                "lng" to location.longitude.takeIf { settings.logPosition },
            )
        }

        /**
         * Nhịp cố định 3 giây. Đo trên máy thật thì gửi mỗi giây làm Bluetooth ngắt nhiều lần,
         * còn 3 giây thì không, xem docs/link-test.md.
         */
        private fun tick() {
            // Lỗi ném ra từ đây sẽ làm ticker im lặng dừng hẳn.
            try {
                val now = SystemClock.elapsedRealtime()
                if (mode == Mode.DEMO) playDemo(now)
                if (mode == Mode.MAPS && guidance.phase != Phase.ARRIVED) guidance = mapsGuide.at(speed, now)
                val g = guidance
                val step = g.step
                val meters = g.meters
                val id = if (step != null) stepIds.of(step, meters) else 0
                feed.publish(NavPacket.encode(g, id, speed, now), NavPacket.encode(g, id, speed, now, withRoads = false))
                val silent = feed.silentMs
                val watchLost = silent == null || silent > WATCH_SILENT_MS
                main.post { if (!done) speak(settings.alwaysSpeak || watchLost, vibrate = watchLost) }
                if (ticks++ % BATTERY_EVERY == 0) logBattery()
                publishState(g, silent)
            } catch (e: Exception) {
                log.write("tick_error", "msg" to e.toString())
            }
        }

        private fun playDemo(now: Long) {
            if (guidance.phase == Phase.ARRIVED) return
            val moment = DemoTrip.at(now - startedAt, now)
            guidance = moment.guidance
            speed = moment.speed
            if (moment.guidance.phase == Phase.ARRIVED) main.post { arrived() }
        }

        private fun publishState(g: Guidance, silent: Long?) {
            if (done || state is State.Failed) return
            val watch = when {
                refused -> getString(R.string.watch_refused)
                silent == null -> getString(R.string.watch_none)
                silent > WATCH_SILENT_MS -> getString(R.string.watch_lost, silent / 1000)
                else -> getString(R.string.watch_ok, feed.acked, feed.sent)
            }
            val step = g.step
            val meters = g.meters
            val road = when {
                g.phase == Phase.ARRIVED -> getString(R.string.nav_arrived)
                g.phase == Phase.REROUTING -> getString(R.string.nav_rerouting)
                step == null -> message
                meters == null -> step.road ?: message
                else -> getString(
                    R.string.nav_status, meters, step.turn.name, step.road ?: "",
                    (g.remainMeters ?: 0) / 1000.0, (g.remainSeconds ?: 0) / 60,
                )
            }
            state = State.Running(destination.title, road, watch)
        }

        private var message = ""

        private fun say(text: Int) {
            message = getString(text)
            state = State.Running(destination.title, message, getString(R.string.watch_none))
        }

        /** [vibrate]: điện thoại rung thay khi đồng hồ không trả lời. */
        private fun speak(on: Boolean, vibrate: Boolean) {
            val nav = navigator ?: return
            if (audio == on to vibrate) return
            audio = on to vibrate
            log.write("voice", "on" to on, "vibrate" to vibrate)
            nav.setAudioGuidanceSettings(
                AudioGuidanceSettings.builder()
                    .setGuidanceMode(
                        if (on) AudioGuidanceSettings.GuidanceMode.VOICE_ALERTS_AND_GUIDANCE
                        else AudioGuidanceSettings.GuidanceMode.SILENT,
                    )
                    .setBluetoothAudioEnabled(true)
                    .setVibrationEnabled(vibrate)
                    .build(),
            )
        }

        private fun authorize(key: String?): Boolean {
            val ok = settings.pairing.check(key)
            if (!ok && !refused) log.write("pair_refused")
            refused = !ok
            return ok
        }

        private fun logBattery() {
            val battery = getSystemService(BatteryManager::class.java)
            log.write(
                "battery",
                "pct" to battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
                "charging" to battery.isCharging,
            )
        }

        private fun deviceName(intent: Intent): String? {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ) {
                return null
            }
            @Suppress("DEPRECATION")
            val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
            return runCatching { device?.name }.getOrNull()
        }

        private fun arrived() {
            guidance = Guidance(Phase.ARRIVED, SystemClock.elapsedRealtime())
            navigator?.stopGuidance()
            // Chờ đồng hồ kịp nhận tin "đã đến" rồi mới tắt.
            main.postDelayed({ if (!done) stopSelf() }, ARRIVED_LINGER_MS)
        }

        private fun fail(reason: String) {
            log.write("failed", "msg" to reason)
            state = State.Failed(reason, log.name, log.uri)
            stopSelf()
        }

        fun finish(why: String) {
            if (done) return
            done = true
            log.write("end", "why" to why, "sent" to feed.sent, "acked" to feed.acked)
            main.removeCallbacksAndMessages(null)
            ticker.shutdownNow()
            NavUpdatesService.onNavInfo = null
            if (mode == Mode.MAPS) {
                MapsListener.stop()
                gps.removeUpdates(gpsListener)
            }
            locations?.removeLocationListener(locationListener)
            navigator?.let { nav ->
                nav.unregisterServiceForNavUpdates()
                nav.removeArrivalListener(arrivalListener)
                nav.removeReroutingListener(reroutingListener)
                nav.removeRouteChangedListener(routeListener)
                if (mode == Mode.SIMULATE) nav.simulator.unsetUserLocation()
                nav.stopGuidance()
                nav.clearDestinations()
            }
            feed.close()
            server.close()
            unregisterReceiver(receiver)
            Thread.setDefaultUncaughtExceptionHandler(crashHandler)
            if (wakeLock.isHeld) wakeLock.release()
            log.close()
            if (state !is State.Failed) {
                state = State.Finished(getString(R.string.nav_finished, feed.acked, feed.sent, log.name), log.uri)
            }
        }
    }

    enum class Mode {
        /** Đọc thông báo dẫn đường của Google Maps. */
        MAPS,

        /** Navigation SDK tính đường, cần API key. */
        REAL,

        /** Navigation SDK tự chạy dọc tuyến đường thật. */
        SIMULATE,

        /** Chuyến đi giả, không gọi tới Google. */
        DEMO,
    }

    data class Destination(val title: String, val at: LatLng)

    sealed interface State {
        data object Idle : State
        class Running(val title: String, val road: String, val watch: String) : State
        class Finished(val text: String, val logUri: Uri) : State
        class Failed(val reason: String, val logName: String? = null, val logUri: Uri? = null) : State
    }

    companion object {
        private const val TAG = "MotoNav"
        private const val ACTION_STOP = "stop"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_LAT = "lat"
        private const val EXTRA_LNG = "lng"
        private const val EXTRA_MODE = "mode"
        private const val CHANNEL = "navigation"
        private const val NOTIFICATION_ID = 2
        private const val ZEPP_PACKAGE = "com.huami.watch.hmwatchmanager"
        private const val TICK_MS = 3_000L
        private const val BATTERY_EVERY = 20
        private const val WATCH_SILENT_MS = 10_000L
        private const val ARRIVED_LINGER_MS = 30_000L
        private const val MAPS_GONE_MS = 20_000L
        private val MAPS_NOISY = setOf("progress", "keys")
        private const val RETRY_MS = 5_000L
        private const val MAX_ATTEMPTS = 6
        private const val MAX_TRIP_MS = 6 * 3_600_000L

        @Volatile
        var state: State = State.Idle
            private set

        private var keyInUse: String? = null

        /** SDK chỉ cho đặt key một lần trong đời tiến trình. */
        fun useApiKey(key: String) {
            if (keyInUse != null) return
            NavigationApi.setApiKey(key)
            keyInUse = key
        }

        /** Key vừa đổi nhưng SDK vẫn giữ key cũ, phải mở lại app. */
        fun needsRestart(key: String) = keyInUse != null && keyInUse != key

        fun start(context: Context, destination: Destination, mode: Mode) {
            context.startForegroundService(
                Intent(context, NavService::class.java)
                    .putExtra(EXTRA_TITLE, destination.title)
                    .putExtra(EXTRA_LAT, destination.at.lat)
                    .putExtra(EXTRA_LNG, destination.at.lng)
                    .putExtra(EXTRA_MODE, mode.name),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NavService::class.java))
        }

        private fun destinationOf(intent: Intent): Destination? {
            if (!intent.hasExtra(EXTRA_LAT) || !intent.hasExtra(EXTRA_LNG)) return null
            val at = LatLng(intent.getDoubleExtra(EXTRA_LAT, 0.0), intent.getDoubleExtra(EXTRA_LNG, 0.0))
            return Destination(intent.getStringExtra(EXTRA_TITLE) ?: "", at)
        }
    }
}
