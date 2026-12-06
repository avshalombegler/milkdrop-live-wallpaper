package com.avshalom.milkdropwallpaper

/** JNI entry points (app/src/main/cpp/projectm_jni.cpp). Call only on the GL thread. */
object ProjectMNative {
    init {
        System.loadLibrary("mdwallpaper")
    }

    @JvmStatic external fun create(
        presetFiles: Array<String>,
        textureDir: String,
        width: Int,
        height: Int,
        presetSeconds: Double,
        softCutSeconds: Double,
    ): Long

    @JvmStatic external fun setPresets(handle: Long, presetFiles: Array<String>, hardCut: Boolean): Int
    @JvmStatic external fun setHardCut(handle: Long, enabled: Boolean, minSeconds: Double, sensitivity: Float)
    @JvmStatic external fun setPresetLocked(handle: Long, locked: Boolean)
    @JvmStatic external fun previousPreset(handle: Long, hardCut: Boolean)
    @JvmStatic external fun setFps(handle: Long, fps: Int)
    @JvmStatic external fun setMeshSize(handle: Long, width: Int, height: Int)
    @JvmStatic external fun playlistPosition(handle: Long): Int
    @JvmStatic external fun setBeatSensitivity(handle: Long, value: Float)
    @JvmStatic external fun setPresetDuration(handle: Long, seconds: Double)
    @JvmStatic external fun removeCurrent(handle: Long, hardCut: Boolean)
    @JvmStatic external fun destroy(handle: Long)
    @JvmStatic external fun resize(handle: Long, width: Int, height: Int)
    @JvmStatic external fun addPcmU8Mono(handle: Long, samples: ByteArray, count: Int)
    @JvmStatic external fun renderFrame(handle: Long)
    @JvmStatic external fun nextPreset(handle: Long, hardCut: Boolean)
    @JvmStatic external fun presetCount(handle: Long): Int
    @JvmStatic external fun currentPreset(handle: Long): String
}
