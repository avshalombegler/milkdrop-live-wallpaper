# MilkDrop Live Wallpaper

An Android live wallpaper that plays **MilkDrop presets** (rendered with
[projectM](https://github.com/projectM-visualizer/projectm)) in time with the music
playing on your phone, and **freezes on the last frame** the moment playback stops.

<p>
  <img src="docs/screenshots/home-screen.png" width="200" alt="Live wallpaper on the home screen with the preset widgets">
  <img src="docs/screenshots/fullscreen.png" width="200" alt="Full-screen visualizer">
  <img src="docs/screenshots/app-home.png" width="200" alt="App: Home tab">
  <img src="docs/screenshots/app-presets.png" width="200" alt="App: Presets tab">
  <img src="docs/screenshots/app-apps.png" width="200" alt="App: Apps tab (per-app allowlist)">
  <img src="docs/screenshots/app-settings.png" width="200" alt="App: Settings tab">
</p>

## Features

**Wallpaper**
- 500 MilkDrop presets from [Cream of the Crop](https://github.com/projectM-visualizer/presets-cream-of-the-crop), 50 per category, plus the standard texture pack.
- 943 presets from **Isosceles Mashups 2024** as their own category.
- Category-weighted playback: a category is picked first (weighted by the square root of its size), then a preset from it, so a large category gets more time without taking over.
- Reacts to the system audio mix while an **allowed app** plays (Spotify, YouTube Music, a local player…); per-app allowlist; apps you never use can be removed from the list.
- **Instant freeze** on pause / stop: no rendering, audio capture off. The frozen frame survives unlock and rotation.
- 30 or 60 fps, vsync-driven. Works on the lock screen too.
- Tap the frame on the app's Home card for a **full-screen** view.

**Preset switching**
- Timer (15 s – 5 min), on a new track, and on a **drop** (beat-based hard cut; the timer then becomes the maximum).
- **Lock** the current preset, go back to the **previous** one, **favorite** it or **never show** it again.
- Favorites-only mode and category filters.
- Presets that stay black are skipped automatically.

**Home screen**
- Touch effects that do not interfere with the launcher: ripple, light rays, kaleidoscope, or random. Taps fire only on empty space.
- Readability: dim the whole wallpaper and/or darken symmetric bands behind the status bar and dock.

**Battery**
- Freezes in battery saver, below a chosen battery level (not while charging), when the phone gets hot (30 fps cap when warm), and optionally on the lock screen.

**Controls and app**
- Widgets: 1x1 *next preset*, 3x1 and 4x1 button rows (a row grows from 3 to 5 buttons when widened), and a Quick Settings tile.
- Jetpack Compose app with Material 3 dynamic colors (Material You), English and Hebrew (RTL).
- Five switchable launcher icons:

  <img src="docs/screenshots/icons.png" width="420" alt="Launcher icons: vortex, kaleidoscope, tunnel, rosette, neon squares">

## How it works

```
 Music app ──► MediaSession ──► PlaybackWatcher ──┐  (playing? which app? new track?)
                                                   ├──► MilkdropWallpaperService (Engine)
 PowerPolicy (lock, saver, battery, heat) ─────────┘            │
                                                                ▼
 Visualizer(session 0) ──► 8-bit waveform ──►  GlRenderer  (own EGL / OpenGL ES 3 thread)
                                                   │  projectM via JNI  → frame
                                                   │  freeze copy       → texture + thumbnail
                                                   └─ Overlay           → touch effects, dimming
 Widgets / Tile / App ──► WallpaperCommands (in-process) ──► next · previous · lock · hide · reload
```

| Piece | Where |
|---|---|
| Audio capture (`android.media.audiofx.Visualizer` on the output mix) | `AudioProbe.kt` |
| Which app is playing, track changes, allowlist | `PlaybackMonitor.kt`, `PlaybackWatcher.kt` |
| Live wallpaper engine | `MilkdropWallpaperService.kt` |
| EGL context, render loop, freeze / thumbnail, dark-preset skip | `GlRenderer.kt` |
| Touch effects and dimming (GLSL) | `Overlay.kt` |
| JNI bridge to libprojectM 4.1 + playlist | `app/src/main/cpp/projectm_jni.cpp` |
| Battery / heat / lock-screen rules | `PowerPolicy.kt` |
| Presets, favorites, hidden, categories | `PresetInstaller.kt`, `PresetLibrary.kt` |
| Widgets, Quick Settings tile | `Widgets.kt`, `WidgetUpdater.kt` |
| Compose UI | `ui/` |
| Diagnostics (audio capture test, sessions, engine status, report, icon picker) | `DiagnosticsActivity.kt` |

Notes from building it:
- projectM 4.1's touch API is a stub, so touch effects are drawn by the app over projectM's output, plus a short synthetic audio pulse.
- Overlays are drawn after the freeze copy, so dimming or touch effects never change the frozen frame.

## Build

Every push to `main` builds a release APK (signed with the project key from GitHub Secrets) with GitHub Actions and publishes it as a pre-release
(**Releases → Build N**). The workflow first downloads the presets and textures into
`app/src/main/assets` (`scripts/fetch_presets.sh`, `PER_CATEGORY=50` by default). Without the secrets (forks, local builds) release builds fall back to the committed debug key.

Local build: JDK 17, Android SDK + NDK, then

```bash
bash scripts/fetch_presets.sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Requirements: Android 10+ (API 29), OpenGL ES 3, arm64.

## Permissions and privacy

| Permission | Why |
|---|---|
| Microphone (`RECORD_AUDIO`) | Required by Android's `Visualizer` API, which reads the sound the phone is **already playing** (the output mix). The microphone is never opened; the data is a low-resolution waveform (1024 × 8-bit samples, 20 times a second) that is drawn and discarded. |
| Notification access | The only way Android exposes active media sessions: which player is playing or paused, and track changes. The listener service is empty; notifications are never read. |
| Internet | **Not requested.** The app cannot send anything off the device. |

## First run

1. Open **MilkDrop Wallpaper** and allow the microphone and notification access (see above). On Android 13+, an APK installed from a browser or file manager may first need *App info → ⋮ → Allow restricted settings* before notification access can be granted.
2. Tap **Set as live wallpaper**.
3. On MIUI / HyperOS, set battery saver to *No restrictions* for the app.

## Credits

- [projectM](https://github.com/projectM-visualizer/projectm) (LGPL 2.1), using the prebuilt Android packages from [projectm-android-builds](https://protyposis.github.io/projectm-android-builds/).
- Presets: [presets-cream-of-the-crop](https://github.com/projectM-visualizer/presets-cream-of-the-crop); textures: [presets-milkdrop-texture-pack](https://github.com/projectM-visualizer/presets-milkdrop-texture-pack), by their respective authors (see those repositories for licensing).
- Isosceles Mashups 2024 preset pack by Jason Fletcher (Isosceles), curator of Cream of the Crop and co-author of NestDrop; see [`extras/isosceles-mashups-2024`](extras/isosceles-mashups-2024/README.md).
- Original MilkDrop by Ryan Geiss.
