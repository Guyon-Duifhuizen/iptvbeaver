<p align="center">
  <img src="assets/app-icon.png" alt="IPTVBeaver app icon" width="128" height="128" />
</p>

<h1 align="center">IPTVBeaver</h1>

An ad-free, fast Android IPTV player built for massive M3U / `m3u_plus` playlists with **Starred Groups**, **Starred Channels**, instant SQLite search, **Media3 (ExoPlayer)** playback, and **Google Cast (Chromecast)** support.

## Features
- **Streaming M3U / `m3u_plus` Parser:** Streams large playlists line-by-line into an indexed Room SQLite database without running out of memory.
- **Starred Groups & Starred Channels:** Pin your favorite groups and channels to the top and to the dedicated **Starred** tab. Stars are stored in separate tables so refreshing your playlist never wipes them.
- **Fast Search & Filtering:** Filter groups by **Starred**, **Live TV**, **Movies**, **Series**, or search across all channels globally.
- **ExoPlayer (Media3) Playback:** Supports `.ts`, `.m3u8`, `.mp4`, and `.mkv` streams with a configurable User-Agent, inline player for quick channel zapping, fullscreen landscape mode, and a **TS ↔ HLS** format toggle.
- **Picture-in-Picture & Background Audio:** Leaving the app automatically shrinks playback into a floating mini video window with Play/Pause, Expand, and Audio-Only controls. Closing the mini window or turning off the screen keeps audio playing seamlessly in the background with lock-screen and notification controls (tap to enlarge back to video).
- **Chromecast + Local Cast Proxy:** Automatically converts `.ts` links to `.m3u8` (HLS) for Chromecast and runs a lightweight local Wi-Fi HTTP proxy to inject CORS headers and User-Agent. Includes an external player handoff button as a fallback.

## Building

```bash
gradle assembleRelease
```

The compact R8-minified APK is generated at `app/build/outputs/apk/release/app-release.apk`.

### Release Signing
To produce update-compatible release APKs across machines, place `iptvbeaver-release.jks` and `keystore.properties` (both gitignored) in the repository root before running `gradle assembleRelease`, or pass `IPTVBEAVER_KEYSTORE_PATH`, `IPTVBEAVER_KEYSTORE_PASSWORD`, `IPTVBEAVER_KEY_ALIAS`, and `IPTVBEAVER_KEY_PASSWORD` as environment variables. If omitted, release builds fall back to the local debug keystore.

### Releases & Obtainium Updates
Pushing a version tag (e.g. `git tag v1.8.2 && git push origin v1.8.2`) or manually triggering the **Release Signed Android APK** workflow (`.github/workflows/release-apk.yml`) automatically builds, release-signs (using GitHub Actions secrets), verifies, and attaches `IPTVBeaver-vX.Y.Z.apk` to a GitHub Release so Obtainium can update the app directly from `https://github.com/Guyon-Duifhuizen/iptvbeaver`.


