package com.avshalom.milkdropwallpaper

import android.media.audiofx.Visualizer
import android.os.SystemClock
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Wraps android.media.audiofx.Visualizer attached to audio session 0 (the global output mix).
 * This is the piece whose behaviour differs between devices/ROMs, so it records
 * everything needed to diagnose it.
 */
class AudioProbe(val bandCount: Int = 48) {

    private var visualizer: Visualizer? = null
    private val targets = FloatArray(bandCount)

    @Volatile var lastError: String? = null; private set
    @Volatile var running = false; private set
    @Volatile var captureSize = 0; private set
    @Volatile var maxCaptureRateHz = 0f; private set
    @Volatile var waveCallbacks = 0L; private set
    @Volatile var fftCallbacks = 0L; private set
    @Volatile var rms = 0f; private set
    @Volatile var everNonZero = false; private set
    @Volatile var lastLoudAt = 0L; private set

    fun start(): Boolean {
        stop()
        lastError = null
        try {
            val v = Visualizer(0)
            v.setEnabled(false)
            val range = Visualizer.getCaptureSizeRange()
            v.setCaptureSize(range[1].coerceAtMost(1024))
            captureSize = v.captureSize
            val rate = Visualizer.getMaxCaptureRate()
            maxCaptureRateHz = rate / 1000f
            val listenerStatus = v.setDataCaptureListener(listener, rate, true, true)
            if (listenerStatus != Visualizer.SUCCESS) {
                lastError = "setDataCaptureListener returned $listenerStatus"
            }
            val enableStatus = v.setEnabled(true)
            if (enableStatus != Visualizer.SUCCESS) {
                lastError = "setEnabled(true) returned $enableStatus"
                v.release()
                return false
            }
            visualizer = v
            running = true
            return true
        } catch (t: Throwable) {
            lastError = "${t.javaClass.simpleName}: ${t.message}"
            running = false
            return false
        }
    }

    fun stop() {
        visualizer?.let {
            try {
                it.setEnabled(false)
            } catch (_: Throwable) {
            }
            try {
                it.release()
            } catch (_: Throwable) {
            }
        }
        visualizer = null
        running = false
    }

    /** Copies the latest band levels (0..1) into [out]. */
    fun snapshot(out: FloatArray) {
        synchronized(targets) {
            targets.copyInto(out, 0, 0, minOf(out.size, targets.size))
        }
    }

    private val waveLock = Any()
    private var wave = ByteArray(0)
    @Volatile var waveSeq = 0L; private set

    /** Copies the latest raw 8-bit mono waveform into [out]; returns the sample count. */
    fun copyWave(out: ByteArray): Int = synchronized(waveLock) {
        val n = minOf(out.size, wave.size)
        wave.copyInto(out, 0, 0, n)
        n
    }

    fun isLoudRecently(windowMs: Long = 2000): Boolean =
        SystemClock.elapsedRealtime() - lastLoudAt < windowMs

    private val listener = object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
            if (waveform == null || waveform.isEmpty()) return
            synchronized(waveLock) {
                if (wave.size != waveform.size) wave = ByteArray(waveform.size)
                waveform.copyInto(wave)
                waveSeq++
            }
            var sum = 0.0
            var nonZero = false
            for (b in waveform) {
                // 8-bit unsigned PCM, 128 == silence
                val s = (b.toInt() and 0xFF) - 128
                if (s != 0) nonZero = true
                sum += (s * s).toDouble()
            }
            val r = (sqrt(sum / waveform.size) / 128.0).toFloat()
            rms = r
            waveCallbacks++
            if (nonZero) everNonZero = true
            if (r > SILENCE_RMS) lastLoudAt = SystemClock.elapsedRealtime()
        }

        override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
            if (fft == null || fft.size < 4) return
            fftCallbacks++
            val bins = fft.size / 2 // bin k: re = fft[2k], im = fft[2k+1], for 1 <= k < bins
            val levels = FloatArray(bandCount)
            for (b in 0 until bandCount) {
                val lo = bandEdge(b, bins)
                val hi = max(lo + 1, bandEdge(b + 1, bins)).coerceAtMost(bins)
                var m = 0f
                var k = lo
                while (k < hi) {
                    val re = fft[2 * k].toFloat()
                    val im = fft[2 * k + 1].toFloat()
                    m = max(m, hypot(re, im))
                    k++
                }
                // magnitude is roughly 0..181; map to 0..1 on a dB-like curve
                levels[b] = (20f * log10(m + 1f) / 45f).coerceIn(0f, 1f)
            }
            synchronized(targets) { levels.copyInto(targets) }
        }
    }

    private fun bandEdge(band: Int, bins: Int): Int {
        // log-spaced edges from bin 1 to bin `bins`
        val e = bins.toDouble().pow(band.toDouble() / bandCount).toInt()
        return e.coerceIn(1, bins)
    }

    companion object {
        const val SILENCE_RMS = 0.01f
    }
}
