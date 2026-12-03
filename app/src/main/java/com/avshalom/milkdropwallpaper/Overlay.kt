package com.avshalom.milkdropwallpaper

import android.opengl.GLES30
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Drawn on top of projectM's output (GL thread only):
 *  - touch ripples (projectM 4.1's own touch API is not implemented), plus a short audio
 *    pulse fed to projectM so the preset itself reacts to the touch;
 *  - readability dimming of the whole screen and of the status bar / dock areas.
 * The freeze copy is taken BEFORE these layers, so changing them never alters the frozen frame.
 */
class Overlay {
    private class Ripple(val x: Float, val y: Float, val start: Long, val strength: Float, val type: Int, val seed: Float)

    private val ripples = ArrayList<Ripple>()
    private var lastDragX = -1f
    private var lastDragY = -1f
    private var pulseFrames = 0
    private var pulseAmp = 0f

    // settings
    var touchEnabled = false
    var touchStrength = 1f
    var dim = 0f        // 0..1 over the whole screen
    var edges = 0f      // 0..1 extra darkening of status bar / dock
    var edgeHeight = 0.14f // band height as a fraction of the screen, same top and bottom
    /** TYPE_RIPPLE..TYPE_KALEIDO, or TYPE_RANDOM for a different effect on each touch. */
    var effectType = TYPE_RIPPLE

    private var dimProgram = 0
    private var rippleProgram = 0
    private var vao = 0

    /** x, y in surface pixels, y from the top (Android touch coordinates). */
    fun onTouch(action: Int, x: Float, y: Float, width: Int, height: Int) {
        if (!touchEnabled || width <= 0 || height <= 0) return
        val nx = x / width
        val ny = 1f - y / height // GL: y up
        when (action) {
            DOWN -> {
                add(nx, ny, 1f)
                lastDragX = x; lastDragY = y
                pulseFrames = 4
                pulseAmp = (0.35f + 0.3f * touchStrength).coerceAtMost(0.95f)
            }
            MOVE -> {
                // A trail of smaller ripples, one every ~60 px of movement.
                if (lastDragX < 0 || hypot(x - lastDragX, y - lastDragY) > 60f) {
                    add(nx, ny, 0.55f)
                    lastDragX = x; lastDragY = y
                }
            }
            UP -> lastDragX = -1f
        }
    }

    private var dragType = TYPE_RIPPLE

    private fun add(x: Float, y: Float, s: Float) {
        if (ripples.size >= MAX) ripples.removeAt(0)
        // A new touch picks the effect; the drag trail keeps the same one.
        if (s >= 1f) dragType = if (effectType == TYPE_RANDOM) (0..3).random() else effectType
        ripples.add(Ripple(x, y, SystemClock.elapsedRealtime(), s, dragType, Math.random().toFloat()))
    }

    /** Synthetic "kick" fed to projectM right after a touch; returns 0 when none is pending. */
    fun takePulse(buffer: ByteArray): Int {
        if (pulseFrames <= 0) return 0
        val decay = pulseFrames / 4f
        pulseFrames--
        for (i in buffer.indices) {
            val t = i / 44100.0
            val env = exp(-i / 300.0) * decay
            val v = (sin(2 * PI * 70 * t) * env * pulseAmp).toFloat()
            buffer[i] = (128 + (v * 127).toInt().coerceIn(-127, 127)).toByte()
        }
        return buffer.size
    }

    fun hasActiveRipples(): Boolean {
        val now = SystemClock.elapsedRealtime()
        ripples.removeAll { now - it.start > LIFE_MS }
        return ripples.isNotEmpty()
    }

    fun clearTouches() {
        ripples.clear()
        pulseFrames = 0
    }

    /** Draws onto the currently bound default framebuffer. */
    fun draw(width: Int, height: Int, withRipples: Boolean) {
        val drawRipples = withRipples && touchEnabled && hasActiveRipples()
        if (!drawRipples && dim <= 0f && edges <= 0f) return
        ensurePrograms()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glBindVertexArray(vao)
        GLES30.glEnable(GLES30.GL_BLEND)

        if (drawRipples) {
            val now = SystemClock.elapsedRealtime()
            val data = FloatArray(MAX * 4)
            val types = FloatArray(MAX * 2)
            ripples.forEachIndexed { i, r ->
                data[i * 4] = r.x
                data[i * 4 + 1] = r.y
                data[i * 4 + 2] = (now - r.start) / LIFE_MS.toFloat()
                data[i * 4 + 3] = r.strength
                types[i * 2] = r.type.toFloat()
                types[i * 2 + 1] = r.seed
            }
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE) // additive light
            GLES30.glUseProgram(rippleProgram)
            GLES30.glUniform4fv(GLES30.glGetUniformLocation(rippleProgram, "uR"), MAX, data, 0)
            GLES30.glUniform2fv(GLES30.glGetUniformLocation(rippleProgram, "uT"), MAX, types, 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(rippleProgram, "uCount"), ripples.size)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(rippleProgram, "uAspect"), width.toFloat() / height)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(rippleProgram, "uStrength"), 0.45f + 0.35f * touchStrength)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        if (dim > 0f || edges > 0f) {
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glUseProgram(dimProgram)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(dimProgram, "uDim"), dim)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(dimProgram, "uEdge"), edges)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(dimProgram, "uEdgeH"), edgeHeight)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(0)
        GLES30.glUseProgram(0)
    }

    fun release() {
        if (dimProgram != 0) GLES30.glDeleteProgram(dimProgram)
        if (rippleProgram != 0) GLES30.glDeleteProgram(rippleProgram)
        if (vao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        dimProgram = 0; rippleProgram = 0; vao = 0
    }

    private fun ensurePrograms() {
        if (vao != 0) return
        val v = IntArray(1)
        GLES30.glGenVertexArrays(1, v, 0)
        vao = v[0]
        dimProgram = program(VS, DIM_FS)
        rippleProgram = program(VS, RIPPLE_FS)
    }

    private fun program(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) WallpaperStatus.lastError = "overlay shader: " + GLES30.glGetShaderInfoLog(s)
            return s
        }
        val p = GLES30.glCreateProgram()
        val a = compile(GLES30.GL_VERTEX_SHADER, vs)
        val b = compile(GLES30.GL_FRAGMENT_SHADER, fs)
        GLES30.glAttachShader(p, a)
        GLES30.glAttachShader(p, b)
        GLES30.glLinkProgram(p)
        GLES30.glDeleteShader(a)
        GLES30.glDeleteShader(b)
        return p
    }

    companion object {
        const val DOWN = 0
        const val MOVE = 1
        const val UP = 2
        const val TYPE_RIPPLE = 0
        const val TYPE_RAYS = 1
        const val TYPE_SPARKS = 2
        const val TYPE_KALEIDO = 3
        const val TYPE_RANDOM = 4
        private const val MAX = 12
        private const val LIFE_MS = 1100L

        private const val VS = """#version 300 es
out vec2 uv;
void main() {
    vec2 p = vec2(float((gl_VertexID & 1) * 2 - 1), float((gl_VertexID >> 1) * 2 - 1));
    uv = p * 0.5 + 0.5;
    gl_Position = vec4(p, 0.0, 1.0);
}"""

        // Uniform dim plus a soft band under the status bar (top) and behind the dock (bottom).
        private const val DIM_FS = """#version 300 es
precision mediump float;
in vec2 uv;
uniform float uDim;
uniform float uEdge;
uniform float uEdgeH;
out vec4 color;
void main() {
    // Symmetric bands: darkest at the screen edge, fading out over uEdgeH.
    float top = 1.0 - smoothstep(0.0, uEdgeH, 1.0 - uv.y);
    float bottom = 1.0 - smoothstep(0.0, uEdgeH, uv.y);
    float edge = uEdge * 0.75 * max(top, bottom);
    float a = 1.0 - (1.0 - uDim) * (1.0 - edge);
    color = vec4(0.0, 0.0, 0.0, a);
}"""

        // Touch effects; per touch: uR = (x, y, age 0..1, strength), uT = (type, seed).
        //  0 ripple: expanding ring   1 rays: starburst of light beams
        //  2 sparks: particle burst   3 kaleido: ripple mirrored 6x around the screen centre
        private const val RIPPLE_FS = """#version 300 es
precision mediump float;
in vec2 uv;
uniform vec4 uR[12];
uniform vec2 uT[12];
uniform int uCount;
uniform float uAspect;
uniform float uStrength;
out vec4 color;

float hash(float n) { return fract(sin(n) * 43758.5453); }

float ripple(vec2 d, float t, float s) {
    float dist = length(d);
    float rad = 0.015 + t * 0.22 * s;
    float w = 0.008 + 0.018 * t;
    float ring = exp(-pow((dist - rad) / w, 2.0));
    float core = exp(-pow(dist / 0.025, 2.0)) * (1.0 - t);
    return ring * 0.9 + core * 0.5;
}

float rays(vec2 d, float t, float s, float seed) {
    float dist = length(d);
    float ang = atan(d.y, d.x);
    float beam = pow(abs(cos(ang * 4.0 + seed * 6.2832 + t * 0.6)), 60.0);
    float len = 0.05 + 0.4 * t * s;
    float fall = exp(-dist / len) * smoothstep(0.0, 0.015, dist);
    float core = exp(-pow(dist / 0.03, 2.0));
    return beam * fall * 1.8 + core * (1.0 - t) * 0.8;
}

float sparks(vec2 d, float t, float s, float seed) {
    float acc = 0.0;
    for (int k = 0; k < 12; k++) {
        float fk = float(k);
        float a = hash(fk * 12.9898 + seed * 78.233) * 6.2832;
        float sp = (0.10 + 0.20 * hash(fk * 4.1414 + seed * 17.13)) * s;
        vec2 p = vec2(cos(a), sin(a)) * sp * t;
        p.y -= 0.10 * t * t;
        float dd = length(d - p);
        acc += exp(-pow(dd / 0.006, 2.0)) * 1.5 + exp(-pow(dd / 0.018, 2.0)) * 0.35;
    }
    return acc;
}

void main() {
    vec3 acc = vec3(0.0);
    vec2 scale = vec2(uAspect, 1.0);
    for (int i = 0; i < 12; i++) {
        if (i >= uCount) break;
        vec4 r = uR[i];
        int type = int(uT[i].x + 0.5);
        float seed = uT[i].y;
        float t = clamp(r.z, 0.0, 1.0);
        float fade = (1.0 - t) * (1.0 - t);
        vec2 d = (uv - r.xy) * scale;
        if (type == 1) {
            acc += rays(d, t, r.w, seed) * fade * r.w * vec3(1.0, 0.85, 0.55);
        } else if (type == 2) {
            acc += sparks(d, t, r.w, seed) * fade * r.w * vec3(1.0, 0.7, 0.85);
        } else if (type == 3) {
            vec2 c = vec2(0.5, 0.5);
            vec2 q = (r.xy - c) * scale;
            vec2 pp = (uv - c) * scale;
            for (int m = 0; m < 6; m++) {
                float a = float(m) * 1.0472;
                vec2 qr = vec2(q.x * cos(a) - q.y * sin(a), q.x * sin(a) + q.y * cos(a));
                acc += ripple(pp - qr, t, r.w) * fade * r.w * 0.75 * vec3(0.55, 0.9, 1.0);
            }
        } else {
            acc += ripple(d, t, r.w) * fade * r.w * vec3(0.85 + 0.15 * sin(6.0 * t), 0.8, 1.0);
        }
    }
    color = vec4(acc * uStrength, 1.0);
}"""
    }
}
