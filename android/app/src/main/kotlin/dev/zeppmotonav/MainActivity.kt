package dev.zeppmotonav

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.google.android.libraries.navigation.NavigationApi
import dev.zeppmotonav.NavService.Mode
import dev.zeppmotonav.NavService.State
import dev.zeppmotonav.nav.LatLng
import java.security.MessageDigest
import kotlin.concurrent.thread

/** Nhận điểm đến từ nút Chia sẻ của Google Maps, cho xác nhận rồi bắt đầu dẫn đường. */
class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var settings: Settings
    private lateinit var place: TextView
    private lateinit var status: TextView
    private lateinit var goButton: Button
    private lateinit var mapButton: Button
    private lateinit var simulateButton: Button
    private lateinit var demoButton: Button
    private lateinit var stopButton: Button
    private lateinit var shareButton: Button

    private var destination: NavService.Destination? = null

    /** Tăng lên mỗi lần nhận chia sẻ, để kết quả tìm chậm không ghi đè điểm đến mới hơn. */
    private var request = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        buildScreen()
        requestPermissions(wantedPermissions(), 0)
        if (savedInstanceState == null) receive(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    private fun buildScreen() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        fun label(size: Float) = TextView(this).apply {
            textSize = size
            setPadding(0, pad / 2, 0, pad / 2)
            column.addView(this)
        }
        fun button(text: Int, onClick: () -> Unit) = Button(this).apply {
            setText(text)
            setOnClickListener { onClick() }
            column.addView(this)
        }
        fun switch(text: Int, value: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
            setText(text)
            isChecked = value
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
            column.addView(this)
        }
        place = label(20f).apply { setText(R.string.no_destination) }
        goButton = button(R.string.go) { start(Mode.REAL) }
        mapButton = button(R.string.check_on_map) { showOnMap() }
        simulateButton = button(R.string.simulate) { start(Mode.SIMULATE) }
        demoButton = button(R.string.demo) { startDemo() }
        stopButton = button(R.string.stop) { NavService.stop(this) }
        status = label(16f).apply { setTextIsSelectable(true) }
        shareButton = button(R.string.share_log) { shareLog() }
        switch(R.string.always_speak, settings.alwaysSpeak) { settings.alwaysSpeak = it }
        switch(R.string.avoid_highways, settings.avoidHighways) { settings.avoidHighways = it }
        switch(R.string.log_position, settings.logPosition) { settings.logPosition = it }
        button(R.string.enter_key) { askKey() }
        button(R.string.forget_watch) {
            settings.forgetWatch()
            toast(R.string.watch_forgotten)
        }
        button(R.string.open_link_test) { startActivity(Intent(this, LinkTestActivity::class.java)) }
        label(14f).text = "Google Maps"
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(column)
        })
    }

    private fun receive(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val mine = ++request
        destination = null
        place.setText(R.string.resolving)
        thread {
            val result = runCatching { PlaceResolver.resolve(applicationContext, text) }.getOrNull()
            runOnUiThread {
                if (mine != request || isDestroyed) return@runOnUiThread
                destination = result?.destination
                place.text = when {
                    result == null -> getString(R.string.resolve_failed)
                    result.exact -> getString(R.string.destination, result.destination.title)
                    else -> getString(R.string.destination_guessed, result.destination.title)
                }
            }
        }
    }

    private fun showOnMap() {
        val target = destination ?: return
        val at = "${target.at.lat},${target.at.lng}"
        val view = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at(${Uri.encode(target.title)})"))
        try {
            startActivity(view)
        } catch (_: ActivityNotFoundException) {
            toast(R.string.no_map_app)
        }
    }

    private fun startDemo() {
        if (!hasLocation()) return
        NavService.start(this, NavService.Destination(getString(R.string.demo_title), LatLng(0.0, 0.0)), Mode.DEMO)
    }

    /** Service loại `location` không được chạy khi thiếu quyền, kể cả lúc chạy thử. */
    private fun hasLocation(): Boolean {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) return true
        requestPermissions(wantedPermissions(), 0)
        message(R.string.error_location)
        return false
    }

    private fun start(mode: Mode) {
        val target = destination ?: return
        if (settings.apiKey.isBlank()) return askKey()
        if (NavService.needsRestart(settings.apiKey)) return message(R.string.restart_needed)
        if (!hasLocation()) return
        NavService.useApiKey(settings.apiKey)
        if (NavigationApi.areTermsAccepted(application)) return NavService.start(this, target, mode)
        NavigationApi.showTermsAndConditionsDialog(this, getString(R.string.app_name)) { accepted ->
            if (accepted) NavService.start(this, target, mode) else message(R.string.error_terms)
        }
    }

    private fun refresh() {
        val state = NavService.state
        val running = state is State.Running
        val ready = destination != null && !running
        goButton.isEnabled = ready
        simulateButton.isEnabled = ready
        demoButton.isEnabled = !running
        mapButton.isEnabled = destination != null
        stopButton.isEnabled = running
        shareButton.isEnabled = logUri(state) != null
        status.text = when (state) {
            State.Idle -> getString(R.string.nav_idle)
            is State.Running -> listOf(state.title, state.road, state.watch).joinToString("\n\n")
            is State.Finished -> state.text
            is State.Failed -> state.reason
        }
        handler.postDelayed(::refresh, 1_000)
    }

    private fun logUri(state: State): Uri? = when (state) {
        is State.Finished -> state.logUri
        is State.Failed -> state.logUri
        else -> null
    }

    private fun shareLog() {
        val uri = logUri(NavService.state) ?: return
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, null))
    }

    /** Hiện sẵn tên gói và SHA-1 để khóa key vào đúng app này trong Google Cloud. */
    private fun askKey() {
        val sha1 = signingSha1()
        val input = EditText(this).apply {
            setHint(if (settings.apiKey.isBlank()) R.string.key_hint else R.string.key_hint_saved)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.enter_key)
            .setMessage(getString(R.string.key_help, packageName, sha1))
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val key = input.text.toString().trim()
                if (key.isNotEmpty()) settings.apiKey = key
                if (NavService.needsRestart(settings.apiKey)) message(R.string.restart_needed)
            }
            .setNeutralButton(R.string.copy_sha1) { _, _ ->
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SHA-1", sha1))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun signingSha1(): String {
        val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val cert = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return "?"
        return MessageDigest.getInstance("SHA-1").digest(cert.toByteArray())
            .joinToString(":") { "%02X".format(it) }
    }

    private fun wantedPermissions(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    private fun message(text: Int) {
        AlertDialog.Builder(this).setMessage(text).setPositiveButton(android.R.string.ok, null).show()
    }

    private fun toast(text: Int) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
