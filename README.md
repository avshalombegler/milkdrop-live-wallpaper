# MilkDrop Live Wallpaper (Android)

An audio-reactive Android live wallpaper. The goal is MilkDrop presets rendered with
[projectM](https://github.com/projectM-visualizer/projectm): the wallpaper moves while
music plays and freezes when nothing plays. A per-app allowlist chooses which players
it reacts to.

## Status: stage 1 – device probe

The current build is a **feasibility probe**. It does not include projectM yet. It checks,
on the real phone, the two things everything else depends on:

1. **`Visualizer(0)`**: can a normal app read the global output mix on this device/ROM?
2. **MediaSession**: can the app see which app is playing (for the allowlist and freeze logic)?

It contains:
- A diagnostic screen with live readings, a spectrum preview, the app allowlist and a
  "share report" button.
- A simple test live wallpaper (spectrum bars, ~30 fps cap) that freezes on its last frame
  when no allowed app is playing, with optional debug text.

## Build

Every push to `main` builds a debug APK with GitHub Actions and publishes it as a
pre-release (`Releases` → newest `Build N`). The debug key is committed on purpose, so each
build installs over the previous one.

Local build (optional): JDK 17 + Android SDK, then `./gradlew assembleDebug`.

## Testing the probe

1. Install the APK and open **MilkDrop Wallpaper Probe**.
2. Grant microphone (Visualizer needs it, nothing is recorded) and notification access.
3. Play music in Spotify / YouTube Music / a local player and watch section 2 and 3.
4. Tap **Set as live wallpaper**, go to the home screen, play and pause music.
5. **Share diagnostic report**.

On HyperOS/MIUI also consider: battery saver → No restrictions, and Autostart on.

## Controls

- **Widget 1x1**: next preset.
- **Button row widget (3x1, resizable)**: favorite, never show again, next preset.
- **Quick Settings tile**: next preset.
- Switching while frozen shows the new preset immediately as the frozen image.

## Roadmap

1. Probe (this build)
2. projectM via its Android AAR, rendered with EGL / OpenGL ES in the `WallpaperService`
3. Preset management, fps / resolution settings, idle fade-out
4. Optional AudioPlaybackCapture mode (true per-app audio filtering, needs consent)
