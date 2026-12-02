package com.avshalom.milkdropwallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.max

/**
 * Placeholder visual (spectrum bars) used until projectM is wired in.
 * Shared by the in-app preview and the live wallpaper.
 */
class SpectrumRenderer(bandCount: Int) {

    private val display = FloatArray(bandCount)
    private val target = FloatArray(bandCount)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(4f, 0f, 0f, Color.BLACK)
    }
    private val hsv = FloatArray(3)

    /** Pulls the newest levels from [probe] and eases the bars toward them. */
    fun update(probe: AudioProbe, dtSec: Float) {
        probe.snapshot(target)
        val decay = 1.6f * dtSec
        for (i in display.indices) {
            val t = target[i]
            display[i] = if (t > display[i]) display[i] + (t - display[i]) * 0.6f
            else max(t, display[i] - decay)
        }
    }

    fun draw(
        c: Canvas,
        baselineFraction: Float,
        heightFraction: Float,
        status: List<String> = emptyList(),
        statusTopFraction: Float = 0.1f,
    ) {
        val w = c.width.toFloat()
        val h = c.height.toFloat()
        c.drawColor(Color.rgb(8, 6, 16))

        val n = display.size
        val gap = w * 0.004f
        val bw = (w - gap * (n + 1)) / n
        val base = h * baselineFraction
        val maxH = h * heightFraction
        for (i in 0 until n) {
            val v = display[i]
            hsv[0] = 280f - 280f * i / n
            hsv[1] = 0.85f
            hsv[2] = 0.35f + 0.65f * v
            barPaint.color = Color.HSVToColor(hsv)
            val left = gap + i * (bw + gap)
            val bh = max(2f, v * maxH)
            barPaint.alpha = 255
            c.drawRect(left, base - bh, left + bw, base, barPaint)
            barPaint.alpha = 60 // reflection
            c.drawRect(left, base, left + bw, base + bh * 0.35f, barPaint)
        }

        if (status.isNotEmpty()) {
            textPaint.textSize = w * 0.032f
            var y = h * statusTopFraction
            for (line in status) {
                c.drawText(line, w * 0.04f, y, textPaint)
                y += textPaint.textSize * 1.3f
            }
        }
    }
}
