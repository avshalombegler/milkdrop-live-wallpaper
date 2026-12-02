package com.avshalom.milkdropwallpaper

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.PowerManager

/**
 * Decides when the wallpaper must stay frozen even though music is playing:
 * lock screen (optional), battery saver, low battery, and phone temperature.
 * Everything is event-driven (system broadcasts / thermal listener), nothing polls.
 */
class PowerPolicy(
    private val ctx: Context,
    /** pauseReason == null means "allowed to animate"; warm == cap at 30 fps. */
    private val onChange: (pauseReason: String?, warm: Boolean) -> Unit,
) {
    private val power = ctx.getSystemService(PowerManager::class.java)
    private val keyguard = ctx.getSystemService(KeyguardManager::class.java)
    private var started = false
    private var lastReason: String? = "init"
    private var lastWarm = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = evaluate()
    }

    private val thermalListener = PowerManager.OnThermalStatusChangedListener { evaluate() }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> evaluate() }

    fun start() {
        if (started) return
        started = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            ctx.registerReceiver(receiver, filter)
        }
        power.addThermalStatusListener(ctx.mainExecutor, thermalListener)
        Prefs.register(ctx, prefsListener)
        lastReason = "init"
        evaluate()
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            ctx.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
        power.removeThermalStatusListener(thermalListener)
        Prefs.unregister(ctx, prefsListener)
    }

    /** Re-check now (e.g. when the wallpaper becomes visible on the lock screen). */
    fun evaluate() {
        if (!started) return
        val thermal = power.currentThermalStatus
        val warm = thermal >= PowerManager.THERMAL_STATUS_MODERATE
        val reason = when {
            !Prefs.animateOnLockScreen(ctx) && keyguard.isKeyguardLocked -> "lock screen"
            Prefs.pauseInBatterySaver(ctx) && power.isPowerSaveMode -> "battery saver"
            Prefs.pauseWhenHot(ctx) && thermal >= PowerManager.THERMAL_STATUS_SEVERE -> "phone is hot"
            lowBattery() -> "battery below ${Prefs.lowBatteryPercent(ctx)}%"
            else -> null
        }
        if (reason != lastReason || warm != lastWarm) {
            lastReason = reason
            lastWarm = warm
            onChange(reason, warm && Prefs.pauseWhenHot(ctx))
        }
    }

    private fun lowBattery(): Boolean {
        val limit = Prefs.lowBatteryPercent(ctx)
        if (limit <= 0) return false
        val bm = ctx.getSystemService(BatteryManager::class.java)
        if (bm.isCharging) return false
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return pct in 0 until limit
    }
}
