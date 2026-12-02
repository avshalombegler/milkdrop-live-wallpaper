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
import android.widget.Switch
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Diagnostic screen: tests Visualizer(0) and MediaSession on this device, and hosts the app allowlist. */
class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val probe = AudioProbe()
    private lateinit var monitor: PlaybackMonitor

    private lateinit var permText: TextView
    private lateinit var visText: TextView
    private lateinit var playbackText: TextView
    private lateinit var appsBox: LinearLayout
    private lateinit var wallpaperText: TextView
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
        refreshApps()
        if (::categoriesBox.isInitialized) refreshSettings()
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

        buildSettings(root)

        root.addView(header("1. Permissions"))
        permText = body()
        root.addView(permText)
        root.addView(button("Grant microphone (needed by Visualizer)") {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
        })
        root.addView(button("Open notification access (to see which app plays)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })

        root.addView(header("2. Visualizer on output mix (session 0)"))
        visText = body()
        root.addView(visText)
        spectrum = SpectrumView(this, probe)
        root.addView(spectrum, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(160)))
        root.addView(button("Restart Visualizer") { startProbe() })

        root.addView(header("3. What is playing"))
        playbackText = body()
        root.addView(playbackText)

        root.addView(header("4. Apps the wallpaper listens to"))
        root.addView(body().apply {
            text = "Play something in an app once if it is missing here; it will be added automatically."
        })
        appsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(appsBox)
        root.addView(button("Refresh app list") { refreshApps() })

        root.addView(header("5. MilkDrop wallpaper"))
        root.addView(button("Set MilkDrop live wallpaper") { openWallpaperPicker(MilkdropWallpaperService::class.java) })
        wallpaperText = body()
        root.addView(wallpaperText)
        root.addView(button("Next preset") {
            if (!WallpaperCommands.send(WallpaperCommands.Cmd.NEXT_PRESET)) addLog("Next preset: wallpaper not running")
        })
        presetsText = body()
        root.addView(presetsText)
        root.addView(button("Restore hidden presets") {
            PresetLibrary.clearHidden(this@MainActivity)
            WallpaperCommands.send(WallpaperCommands.Cmd.RELOAD_PRESETS)
            addLog("Hidden presets restored")
        })
        root.addView(body().apply {
            text = "Home-screen widgets: long-press the home screen > Widgets > MilkDrop Wallpaper."
        })

        root.addView(header("Test bars wallpaper (stage 1)"))
        root.addView(Switch(this).apply {
            text = "Show debug text on the test wallpaper"
            isChecked = Prefs.debugOverlay(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setDebugOverlay(this@MainActivity, on) }
        })
        root.addView(button("Set test bars wallpaper") { openWallpaperPicker(SpectrumWallpaperService::class.java) })

        root.addView(header("6. Report"))
        root.addView(button("Share diagnostic report") { shareReport() })
        root.addView(button("Copy report to clipboard") { copyReport() })

        return ScrollView(this).apply { addView(root) }
    }

    // ---------- settings ----------

    private lateinit var categoriesBox: LinearLayout
    private lateinit var favoritesOnlySwitch: Switch

    private fun buildSettings(root: LinearLayout) {
        root.addView(header("Settings"))

        root.addView(Switch(this).apply {
            text = "Change preset when a new track starts"
            isChecked = Prefs.switchOnNewTrack(this@MainActivity)
            setPadding(0, dp(6), 0, dp(6))
            setOnCheckedChangeListener { _, on -> Prefs.setSwitchOnNewTrack(this@MainActivity, on) }
        })

        favoritesOnlySwitch = Switch(this).apply {
            isChecked = Prefs.favoritesOnly(this@MainActivity)
            setPadding(0, dp(6), 0, dp(6))
            setOnCheckedChangeListener { _, on ->
                Prefs.setFavoritesOnly(this@MainActivity, on)
                applyPresetSettings()
            }
        }
        root.addView(favoritesOnlySwitch)

        root.addView(body().apply { text = "Preset duration"; typeface = Typeface.DEFAULT })
        val durations = intArrayOf(15, 30, 60, 120, 300)
        root.addView(android.widget.RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val current = Prefs.presetDurationSec(this@MainActivity)
            durations.forEachIndexed { i, sec ->
                addView(android.widget.RadioButton(this@MainActivity).apply {
                    id = 1000 + i
                    text = if (sec < 60) "${sec}s" else "${sec / 60}m"
                    isChecked = sec == current
                })
            }
            setOnCheckedChangeListener { _, checkedId ->
                val sec = durations.getOrNull(checkedId - 1000) ?: return@setOnCheckedChangeListener
                Prefs.setPresetDurationSec(this@MainActivity, sec)
                WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
            }
        })

        root.addView(body().apply { text = "Categories"; typeface = Typeface.DEFAULT })
        categoriesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(categoriesBox)
        refreshSettings()

        // ----- visual quality
        root.addView(header("Visual quality"))
        root.addView(label("Frame rate (60 fps uses roughly twice the GPU power)"))
        root.addView(radioRow(listOf("30 fps" to 30, "60 fps" to 60), Prefs.fps(this)) {
            Prefs.setFps(this, it)
            WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
        })
        root.addView(label("Beat sensitivity"))
        val sens = listOf("Low" to 50, "Normal" to 100, "High" to 150, "Max" to 200)
        root.addView(radioRow(sens, (Prefs.beatSensitivity(this) * 100).toInt()) {
            Prefs.setBeatSensitivity(this, it / 100f)
            WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
        })
        root.addView(switchRow("Skip presets that stay black", Prefs.autoSkipDark(this)) {
            Prefs.setAutoSkipDark(this, it)
            WallpaperCommands.send(WallpaperCommands.Cmd.APPLY_SETTINGS)
        })

        // ----- battery & behavior (the wallpaper listens to these settings by itself)
        root.addView(header("Battery & behavior"))
        root.addView(switchRow("Animate on the lock screen", Prefs.animateOnLockScreen(this)) {
            Prefs.setAnimateOnLockScreen(this, it)
        })
        root.addView(switchRow("Freeze in battery saver mode", Prefs.pauseInBatterySaver(this)) {
            Prefs.setPauseInBatterySaver(this, it)
        })
        root.addView(switchRow(
            "Protect from heat (30 fps when warm, freeze when hot)", Prefs.pauseWhenHot(this),
        ) { Prefs.setPauseWhenHot(this, it) })
        root.addView(label("Freeze when battery is below (not while charging)"))
        root.addView(radioRow(listOf("Never" to 0, "15%" to 15, "20%" to 20, "30%" to 30), Prefs.lowBatteryPercent(this)) {
            Prefs.setLowBatteryPercent(this, it)
        })
    }

    private fun label(t: String) = TextView(this).apply {
        text = t
        textSize = 14f
        setPadding(0, dp(8), 0, 0)
    }

    private fun switchRow(t: String, checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = t
        isChecked = checked
        setPadding(0, dp(6), 0, dp(6))
        setOnCheckedChangeListener { _, on -> onChange(on) }
    }

    private var nextRadioId = 2000

    private fun radioRow(options: List<Pair<String, Int>>, current: Int, onChange: (Int) -> Unit) =
        android.widget.RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val ids = HashMap<Int, Int>()
            for ((text, value) in options) {
                val rid = nextRadioId++
                ids[rid] = value
                addView(android.widget.RadioButton(this@MainActivity).apply {
                    id = rid
                    this.text = text
                    isChecked = value == current
                })
            }
            setOnCheckedChangeListener { _, checkedId -> ids[checkedId]?.let(onChange) }
        }

    private fun refreshSettings() {
        val favCount = PresetLibrary.favorites(this).size
        favoritesOnlySwitch.text = "Favorites only ($favCount favorites)" +
            if (Prefs.favoritesOnly(this) && PresetLibrary.selection(this).favoritesFallback)
                "\nNo favorites in the selected categories yet - playing all of them" else ""

        categoriesBox.removeAllViews()
        val disabled = Prefs.disabledCategories(this)
        val cats = try {
            PresetInstaller.ensure(this)
            PresetLibrary.categories(this)
        } catch (e: Exception) {
            emptyMap()
        }
        if (cats.isEmpty()) {
            categoriesBox.addView(body().apply { text = "(presets are installed when the wallpaper starts)" })
        }
        for ((cat, count) in cats) {
            categoriesBox.addView(Switch(this).apply {
                text = "$cat ($count)"
                isChecked = cat !in disabled
                setPadding(0, dp(4), 0, dp(4))
                setOnCheckedChangeListener { _, on ->
                    Prefs.setCategoryEnabled(this@MainActivity, cat, on)
                    applyPresetSettings()
                }
            })
        }
    }

    /** Pushes playlist-related settings to the running wallpaper right away. */
    private fun applyPresetSettings() {
        WallpaperCommands.send(WallpaperCommands.Cmd.RELOAD_PRESETS)
        refreshSettings()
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
        permText.text = "Microphone (RECORD_AUDIO): ${yesNo(hasMic())}\n" +
            "Notification access:         ${yesNo(notif)}"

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
        visText.text = visualizerSummary()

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
            refreshApps()
        }
        playbackText.text = "isMusicActive(): ${monitor.isMusicActive()}\n" +
            "Media sessions:\n$sessionsText\n" +
            "Wallpaper decision: ${if (decision.playing) "LIVE" else "FROZEN"} (${decision.source}) [${decision.method}]"
        wallpaperText.text = WallpaperStatus.summary()
        presetsText.text = "Favorites: ${PresetLibrary.favorites(this).size}   " +
            "Hidden: ${PresetLibrary.hidden(this).size}"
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

    private fun refreshApps() {
        if (!::appsBox.isInitialized) return
        appsBox.removeAllViews()
        val blocked = Prefs.blocked(this)
        val apps = PlaybackMonitor.mediaApps(this)
        if (apps.isEmpty()) {
            appsBox.addView(body().apply { text = "(no media apps found yet)" })
        }
        for ((pkg, label) in apps) {
            appsBox.addView(Switch(this).apply {
                text = "$label\n$pkg"
                isChecked = pkg !in blocked
                setPadding(0, dp(4), 0, dp(4))
                setOnCheckedChangeListener { _, on ->
                    Prefs.setAllowed(this@MainActivity, pkg, on)
                    addLog("Allowlist: $pkg -> ${if (on) "listen" else "ignore"}")
                }
            })
        }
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
        val blocked = Prefs.blocked(this@MainActivity)
        PlaybackMonitor.mediaApps(this@MainActivity).forEach { (pkg, label) ->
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
