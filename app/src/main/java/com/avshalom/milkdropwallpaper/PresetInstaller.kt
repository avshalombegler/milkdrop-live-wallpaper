package com.avshalom.milkdropwallpaper

import android.content.Context
import android.content.res.AssetManager
import java.io.File

/**
 * projectM loads presets and textures from real files, so the bundled assets are
 * copied once per app version into the app's private storage.
 */
object PresetInstaller {
    private const val ROOT = "projectm"

    fun presetDir(ctx: Context) = File(ctx.filesDir, "$ROOT/presets")
    fun textureDir(ctx: Context) = File(ctx.filesDir, "$ROOT/textures")

    @Synchronized
    fun ensure(ctx: Context) {
        val marker = File(ctx.filesDir, "$ROOT/.version")
        val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toString()
        if (marker.exists() && marker.readText() == version && presetDir(ctx).exists()) return

        File(ctx.filesDir, ROOT).deleteRecursively()
        copyTree(ctx.assets, "presets", presetDir(ctx))
        copyTree(ctx.assets, "textures", textureDir(ctx))
        marker.parentFile?.mkdirs()
        marker.writeText(version)
        // Presets removed from this build: drop them from favorites / hidden so counts stay right.
        PresetLibrary.pruneMissing(ctx)
    }

    private fun copyTree(assets: AssetManager, path: String, dest: File) {
        val children = assets.list(path) ?: emptyArray()
        if (children.isEmpty()) {
            // A file (or an empty folder, which assets cannot represent anyway).
            try {
                assets.open(path).use { input ->
                    dest.parentFile?.mkdirs()
                    dest.outputStream().use { input.copyTo(it) }
                }
            } catch (_: Exception) {
            }
            return
        }
        dest.mkdirs()
        for (child in children) copyTree(assets, "$path/$child", File(dest, child))
    }
}
