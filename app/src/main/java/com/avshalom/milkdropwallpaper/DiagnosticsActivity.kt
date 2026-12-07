package com.avshalom.milkdropwallpaper

import android.Manifest
import android.app.Activity
import android.app.WallpaperManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Advanced diagnostics (opened from Settings > Advanced): Visualizer, media sessions, engine status, report. */
class DiagnosticsActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val probe = AudioProbe()
    private lateinit var monitor: PlaybackMonitor

    private lateinit var permText: TextView
    private lateinit var visText: TextView
    private lateinit var playbackText: TextView
    private lateinit var wallpaperText: TextView
    private lateinit var benchText: TextView
    private lateinit var presetsText: TextView
    private lateinit var spectrum: SpectrumView

    private val log = ArrayDeque<String>()
    private var lastSessionsSummary = ""
    private var lastCallbacks = 0L
    private var lastRateCheck = 0L
    private var measuredHz = 0f
    private var loggedFirstData = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        monitor = PlaybackMonitor(this)
        setContentView(buildUi())
        addLog("App started. ${deviceInfo()}")
    }

    override fun onResume() {
        super.onResume()
        startProbe()
        handler.post(refresher)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresher)
        probe.stop()
        spectrum.running = false
    }

    // ---------- UI ----------

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }

        buildIconPicker(root)

        root.addView(header("Motion grid (mesh)"))
        root.addView(body().apply {
            text = "Resolution of the grid presets warp the image on. 32x24 is projectM's default " +
                "(landscape-shaped); the others fit a tall screen. Takes effect immediately."
        })
        root.addView(RadioGroup(this).apply {
            addView(RadioButton(this@DiagnosticsActivity).apply {
                id = 999
                text = "Auto per preset (default): 48x96 / 32x64 / 24x48 by per_pixel line count"
            })
            MeshSizes.all.forEachIndexed { i, size ->
                addView(RadioButton(this@DiagnosticsActivity).apply {
                    id = 1000 + i
                    text = "${size.label}  (${size.points} points)" + if (i == 0) "  projectM default" else ""
                })
            }
            check(Prefs.meshIndex(this@DiagnosticsActivity).let { if (it in MeshSizes.all.indices) 1000 + it else 999 })
            setOnCheckedChangeListener { _, id ->
                Prefs.setMeshIndex(this@DiagnosticsActivity, if (id == 999) MeshSizes.AUTO else id - 1000)
                WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
            }
        })
        root.addView(button("Measure grid cost") {
            if (WallpaperCommands.send(WallpaperCommands.Cmd.BENCHMARK_MESH)) {
                addLog("Mesh benchmark armed: play music, go to the home screen for ~3.5 min, then come back.")
            } else {
                addLog("Mesh benchmark: the MilkDrop wallpaper is not running.")
            }
        })
        benchText = body().apply { typeface = android.graphics.Typeface.MONOSPACE; textSize = 11f }
        root.addView(benchText)

        root.addView(header("Full-screen view"))
        root.addView(Switch(this).apply {
            text = "Fade into full screen (experimental)"
            isChecked = Prefs.smoothFullScreenEntry(this@DiagnosticsActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setSmoothFullScreenEntry(this@DiagnosticsActivity, on) }
        })
        root.addView(body().apply {
            text = "Off: a direct cut. On: fades in the preview image, then cross-fades to the live wallpaper."
        })

        root.addView(header("Permissions"))
        permText = body()
        root.addView(permText)
        root.addView(button("Grant microphone (needed by Visualizer)") {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
        })
        root.addView(button("Open notification access (to see which app plays)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })

        root.addView(header("Visualizer on output mix (session 0)"))
        visText = body()
        root.addView(visText)
        spectrum = SpectrumView(this, probe)
        root.addView(spectrum, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(160)))
        root.addView(button("Restart Visualizer") { startProbe() })

        root.addView(header("What is playing"))
        playbackText = body()
        root.addView(playbackText)

        root.addView(header("MilkDrop wallpaper"))
        root.addView(button("Set MilkDrop live wallpaper") { openWallpaperPicker(MilkdropWallpaperService::class.java) })
        wallpaperText = body()
        root.addView(wallpaperText)
        root.addView(button("Next preset") {
            if (!WallpaperCommands.send(WallpaperCommands.Cmd.NEXT_PRESET)) addLog("Next preset: wallpaper not running")
        })
        presetsText = body()
        root.addView(presetsText)
        root.addView(button("Restore hidden presets") {
            PresetLibrary.clearHidden(this@DiagnosticsActivity)
            WallpaperCommands.send(WallpaperCommands.Cmd.RELOAD_PRESETS)
            addLog("Hidden presets restored")
        })
        root.addView(body().apply {
            text = "Home-screen widgets: long-press the home screen > Widgets > MilkDrop Wallpaper."
        })

        root.addView(header("Preset cleanup"))
        val reviewText = body()
        fun updateReviewText() {
            val n = PresetLibrary.hiddenInstalled(this@DiagnosticsActivity).size
            reviewText.text = "$n hidden presets in this build. While review is on, the wallpaper plays " +
                "only them and the hide button (home card, widget) restores the current one instead."
        }
        root.addView(Switch(this).apply {
            text = "Review: play only hidden presets"
            isChecked = Prefs.reviewHidden(this@DiagnosticsActivity)
            setOnCheckedChangeListener { _, on ->
                Prefs.setReviewHidden(this@DiagnosticsActivity, on)
                WallpaperCommands.send(WallpaperCommands.Cmd.RELOAD_PRESETS)
                WidgetUpdater.updateAll(this@DiagnosticsActivity)
                updateReviewText()
                if (on && PresetLibrary.hiddenInstalled(this@DiagnosticsActivity).isEmpty()) {
                    addLog("Review: no hidden presets, playing the normal selection")
                }
            }
        })
        updateReviewText()
        root.addView(reviewText)
        root.addView(button("Export hidden list") { shareHiddenList() })
        root.addView(button("Copy hidden list to clipboard") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("hidden presets", hiddenListText()))
            addLog("Hidden list copied to clipboard")
        })

        root.addView(header("Test bars wallpaper (stage 1)"))
        root.addView(Switch(this).apply {
            text = "Show debug text on the test wallpaper"
            isChecked = Prefs.debugOverlay(this@DiagnosticsActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setDebugOverlay(this@DiagnosticsActivity, on) }
        })
        root.addView(button("Set test bars wallpaper") { openWallpaperPicker(SpectrumWallpaperService::class.java) })

        root.addView(header("Report"))
        root.addView(button("Share diagnostic report") { shareReport() })
        root.addView(button("Copy report to clipboard") { copyReport() })

        return ScrollView(this).apply { addView(root) }
    }

    // ---------- app icon ----------

    private fun buildIconPicker(root: LinearLayout) {
        root.addView(header(getString(R.string.icon_title)))
        root.addView(TextView(this).apply {
            text = getString(R.string.icon_note)
            textSize = 13f
        })
        val rows = mutableListOf<Pair<AppIcons.Option, android.widget.RadioButton>>()
        val current = AppIcons.current(this)
        for (o in AppIcons.options) {
            val radio = android.widget.RadioButton(this).apply {
                text = getString(o.label)
                textSize = 16f
                isChecked = o == current
                isClickable = false
                isFocusable = false
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
                addView(android.widget.ImageView(this@DiagnosticsActivity).apply {
                    setImageResource(o.preview)
                }, LinearLayout.LayoutParams(dp(48), dp(48)))
                addView(radio, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(16)
                })
                isClickable = true
                setOnClickListener {
                    if (AppIcons.current(this@DiagnosticsActivity) == o) return@setOnClickListener
                    AppIcons.select(this@DiagnosticsActivity, o)
                    rows.forEach { (opt, rb) -> rb.isChecked = opt == o }
                    addLog("App icon -> ${o.alias}")
                    android.widget.Toast.makeText(this@DiagnosticsActivity, R.string.icon_changed, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            rows.add(o to radio)
            root.addView(row)
        }
    }

    private fun header(t: String) = TextView(this).apply {
        text = t
        textSize = 18f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(18), 0, dp(6))
    }

    private fun body() = TextView(this).apply {
        textSize = 14f
        typeface = Typeface.MONOSPACE
        setTextIsSelectable(true)
    }

    private fun button(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ---------- logic ----------

    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun startProbe() {
        if (!hasMic()) {
            addLog("Visualizer not started: microphone permission missing")
            return
        }
        val ok = probe.start()
        addLog(
            if (ok) "Visualizer(0) started: captureSize=${probe.captureSize}, maxRate=${probe.maxCaptureRateHz}Hz" +
                (probe.lastError?.let { " (warning: $it)" } ?: "")
            else "Visualizer(0) FAILED: ${probe.lastError}"
        )
        lastCallbacks = probe.waveCallbacks
        lastRateCheck = SystemClock.elapsedRealtime()
        spectrum.running = ok
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            addLog("Microphone permission: ${if (hasMic()) "granted" else "denied"}")
            if (hasMic()) startProbe()
        }
    }

    private val refresher = object : Runnable {
        override fun run() {
            refreshStatus()
            handler.postDelayed(this, 500)
        }
    }

    private fun refreshStatus() {
        val notif = monitor.hasNotificationAccess()
        permText.setStable("Microphone (RECORD_AUDIO): ${yesNo(hasMic())}\n" +
            "Notification access:         ${yesNo(notif)}")

        val now = SystemClock.elapsedRealtime()
        if (now - lastRateCheck >= 1000) {
            measuredHz = (probe.waveCallbacks - lastCallbacks) * 1000f / (now - lastRateCheck)
            lastCallbacks = probe.waveCallbacks
            lastRateCheck = now
        }
        if (probe.everNonZero && !loggedFirstData) {
            loggedFirstData = true
            addLog("First non-silent audio data received from Visualizer(0)")
        }
        visText.setStable(visualizerSummary())

        val decision = monitor.decide()
        val sessions = monitor.sessions()
        val sessionsText = when {
            sessions == null -> "  (needs notification access)"
            sessions.isEmpty() -> "  (no media sessions)"
            else -> sessions.joinToString("\n") { "  ${it.pkg}: ${PlaybackMonitor.stateName(it.state)}" }
        }
        if (sessionsText != lastSessionsSummary) {
            lastSessionsSummary = sessionsText
            addLog("Sessions changed:\n$sessionsText")
        }
        playbackText.setStable("isMusicActive(): ${monitor.isMusicActive()}\n" +
            "Media sessions:\n$sessionsText\n" +
            "Wallpaper decision: ${if (decision.playing) "LIVE" else "FROZEN"} (${decision.source}) [${decision.method}]")
        wallpaperText.setStable(WallpaperStatus.summary())
        benchText.setStable(WallpaperStatus.meshBenchmark)
        presetsText.setStable("Favorites: ${PresetLibrary.favorites(this).size}   " +
            "Hidden: ${PresetLibrary.hidden(this).size}")
    }

    private fun visualizerSummary(): String {
        val verdict = when {
            !hasMic() -> "WAITING: grant microphone permission"
            !probe.running -> "FAIL: Visualizer(0) could not start -> ${probe.lastError}"
            probe.waveCallbacks == 0L -> "WAIT: started, no callbacks yet"
            probe.everNonZero -> "OK: real audio data is arriving"
            else -> "SILENT: callbacks arrive but data is all zero. Play music; if it stays silent, session 0 is blocked here."
        }
        return "Running:        ${probe.running}\n" +
            "Capture size:   ${probe.captureSize}\n" +
            "Max rate:       ${probe.maxCaptureRateHz} Hz\n" +
            "Measured rate:  %.1f Hz\n".format(measuredHz) +
            "Callbacks:      wave=${probe.waveCallbacks} fft=${probe.fftCallbacks}\n" +
            "RMS level:      %.3f\n".format(probe.rms) +
            "Ever non-zero:  ${probe.everNonZero}\n" +
            "=> $verdict"
    }


    private fun openWallpaperPicker(service: Class<*>) {
        val component = ComponentName(this, service)
        val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
        try {
            startActivity(direct)
        } catch (e: Exception) {
            addLog("Direct wallpaper intent failed (${e.javaClass.simpleName}), opening chooser")
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            } catch (e2: Exception) {
                addLog("Live wallpaper chooser not available: ${e2.message}")
            }
        }
    }

    // ---------- report ----------

    /**
     * Status text that refreshes twice a second: only touch the view when the text changed,
     * and never let it get shorter. Otherwise a line disappearing shrinks the page, and when
     * scrolled to the bottom the ScrollView jumps up by that line.
     */
    private fun TextView.setStable(value: CharSequence) {
        if (text.toString() == value.toString()) return
        text = value
        if (height > minimumHeight) minimumHeight = height
    }

    private fun addLog(line: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        log.addLast("[$ts] $line")
        while (log.size > 150) log.removeFirst()
    }

    private fun deviceInfo() =
        "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT}, build ${Build.DISPLAY}"

    private fun report(): String = buildString {
        appendLine("=== MilkDrop Wallpaper report ===")
        appendLine("App version: ${packageManager.getPackageInfo(packageName, 0).versionName}")
        appendLine("Device: ${deviceInfo()}")
        appendLine()
        appendLine("--- Permissions ---")
        appendLine(permText.text)
        appendLine()
        appendLine("--- Visualizer ---")
        appendLine(visText.text)
        appendLine()
        appendLine("--- Playback ---")
        appendLine(playbackText.text)
        appendLine()
        appendLine("--- MilkDrop wallpaper ---")
        appendLine(WallpaperStatus.summary())
        appendLine(presetsText.text)
        appendLine()
        appendLine("--- Allowlist ---")
        val blocked = Prefs.blocked(this@DiagnosticsActivity)
        PlaybackMonitor.mediaApps(this@DiagnosticsActivity).forEach { (pkg, label) ->
            appendLine("  [${if (pkg in blocked) " " else "x"}] $label ($pkg)")
        }
        appendLine()
        appendLine("--- Event log ---")
        log.forEach { appendLine(it) }
    }

    private fun shareReport() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "MilkDrop Wallpaper Probe report")
            putExtra(Intent.EXTRA_TEXT, report())
        }
        startActivity(Intent.createChooser(send, "Share report"))
    }

    /** One relative preset path per line, the format of extras/excluded-presets.txt. */
    private fun hiddenListText(): String {
        val list = PresetLibrary.hiddenInstalled(this)
        return buildString {
            appendLine("# MilkDrop Wallpaper - hidden presets (${list.size}), build ${packageManager.getPackageInfo(packageName, 0).longVersionCode}")
            list.forEach { appendLine(it) }
        }
    }

    private fun shareHiddenList() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "MilkDrop Wallpaper hidden presets")
            putExtra(Intent.EXTRA_TEXT, hiddenListText())
        }
        startActivity(Intent.createChooser(send, "Export hidden presets"))
    }

    private fun copyReport() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("probe report", report()))
        addLog("Report copied to clipboard")
    }

    private fun yesNo(b: Boolean) = if (b) "YES" else "NO"

    companion object {
        private const val REQ_MIC = 1
    }
}

/** Live preview of the spectrum inside the diagnostic screen. */
class SpectrumView(ctx: Context, private val probe: AudioProbe) : View(ctx) {
    private val renderer = SpectrumRenderer(probe.bandCount)
    private var last = SystemClock.elapsedRealtime()

    var running = false
        set(value) {
            field = value
            if (value) postInvalidateOnAnimation()
        }

    init {
        setBackgroundColor(Color.BLACK)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.elapsedRealtime()
        renderer.update(probe, ((now - last).coerceIn(1, 100)) / 1000f)
        last = now
        renderer.draw(canvas, baselineFraction = 0.8f, heightFraction = 0.75f)
        if (running) postInvalidateOnAnimation()
    }
}
