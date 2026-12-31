package dev.zeppmotonav

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings as SystemSettings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.zeppmotonav.LinkTestService.State
import dev.zeppmotonav.link.LinkServer

class LinkTestActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var startButtons: List<Button>
    private lateinit var stopButton: Button
    private lateinit var shareButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        fun button(text: Int, onClick: () -> Unit) = Button(this).apply {
            setText(text)
            setOnClickListener { onClick() }
            column.addView(this)
        }
        startButtons = listOf(
            button(R.string.start_long) { LinkTestService.start(this, LinkTestService.LONG_TEST) },
            button(R.string.start_sparse) {
                LinkTestService.start(this, LinkTestService.SPARSE_TEST, LinkTestService.SPARSE_PERIOD_MS)
            },
            button(R.string.start_short) { LinkTestService.start(this, LinkTestService.SHORT_TEST) },
        )
        stopButton = button(R.string.stop) { LinkTestService.stop(this) }
        shareButton = button(R.string.share_log) { shareLog() }
        button(R.string.battery_settings) {
            startActivity(
                Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        }
        status = TextView(this).apply {
            textSize = 16f
            setTextIsSelectable(true)
        }
        column.addView(status)
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(column)
        })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    private fun refresh() {
        val state = LinkTestService.state
        val running = state is State.Running
        startButtons.forEach { it.isEnabled = !running }
        stopButton.isEnabled = running
        shareButton.isEnabled = state is State.Finished
        status.text = describe(state) + "\n\n" + batteryLine()
        handler.postDelayed(::refresh, 1_000)
    }

    private fun describe(state: State): String = when (state) {
        State.Idle -> getString(R.string.idle)
        is State.Failed -> getString(R.string.start_failed, LinkServer.PORT, state.reason)
        is State.Running ->
            if (state.test.hasContact) getString(R.string.running) + "\n\n" + state.test.summary().toText()
            else getString(R.string.waiting)
        is State.Finished ->
            getString(R.string.finished, state.logName) + "\n\n" + state.summary.toText()
    }

    private fun batteryLine(): String {
        val exempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        return getString(if (exempt) R.string.battery_ok else R.string.battery_warn)
    }

    private fun shareLog() {
        val state = LinkTestService.state as? State.Finished ?: return
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, state.logUri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, null))
    }
}
