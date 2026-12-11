# LAN Screen Cast (Android)

Broadcast your Android phone's screen **and sound** over your local Wi-Fi (or phone Hotspot) directly to a **live webpage** viewable in any browser on your laptop, desktop, smart TV, tablet, or another phone — with no receiver app required.

## Features

- **Browser-based webpage viewer (`GET /`)**: Responsive dark-mode HTML5 viewer with true full-laptop scaling (`Contain`, `Fill`, `Stretch`, `1:1`), auto-hiding Fullscreen HUD, sound toggle & volume slider, 90° rotation, pause/resume, snapshot download, and automatic reconnect.
- **Remote Control from Browser (`POST /api/control`)**: Optional Android Accessibility Service (`RemoteControlService`) lets you tap, swipe/drag, scroll with trackpad/mouse wheel, type text, and press Back/Home/Recents/Volume directly from the laptop webpage.
- **Audio Broadcasting (`WS /ws/audio`)**: Supports **Device Audio** (internal app playback on Android 10+), **Microphone**, **Device + Mic** mixed, or **Off**, streamed as low-latency 44.1 kHz 16-bit PCM over WebSocket and played via the browser's Web Audio API (click **Enable Sound** on the webpage to start audio).
  - *Note*: Per Android OS rules, internal audio capture requires the `RECORD_AUDIO` permission and Android 10+, and apps that disallow capture (such as DRM streaming apps) output silence.
- **MJPEG HTTP Stream (`GET /stream.mjpg`)**: Standard `multipart/x-mixed-replace` stream compatible with Chrome, Safari, Firefox, Edge, VLC, and OBS.
- **Android 8–15 Ready**: Uses `MediaProjection` + `VirtualDisplay` + `ImageReader` inside a `mediaProjection` (and `microphone` when mic is active) Foreground Service (`targetSdk 35`) with rotation resizing and notification Stop action.
- **QR Code & URL Sharing**: Automatically detects your Wi-Fi / Hotspot LAN IPv4 address (`wlan*` / `ap*`), renders a scannable QR code, and supports Copy & Share.
- **Optional PIN Protection**: Set a PIN in the app to lock both video and audio endpoints behind a prompt (`POST /api/auth` with session cookie).
- **Zero-Viewer Power Saving**: Skips JPEG encoding after the initial frame whenever 0 viewers are connected, and holds a low-latency `WifiLock` while active.

## Project Structure

- `app/src/main/java/com/lancast/screenbroadcaster/MainActivity.kt` — Permission (`POST_NOTIFICATIONS`, `RECORD_AUDIO`) & `MediaProjection` consent flow + Compose host
- `app/src/main/java/com/lancast/screenbroadcaster/service/ScreenCastService.kt` — Foreground service & network interface watcher
- `app/src/main/java/com/lancast/screenbroadcaster/capture/ScreenCapturer.kt` — `VirtualDisplay` + `ImageReader` JPEG frame pipeline
- `app/src/main/java/com/lancast/screenbroadcaster/capture/AudioCapturer.kt` — `AudioPlaybackCaptureConfiguration` + `AudioRecord` PCM capture & mixer
- `app/src/main/java/com/lancast/screenbroadcaster/network/LanHttpServer.kt` — Embedded `ServerSocket` HTTP/MJPEG & RFC 6455 WebSocket audio server
- `app/src/main/java/com/lancast/screenbroadcaster/network/ViewerHtml.kt` — Self-contained HTML5/JS viewer webpage + Web Audio API player
- `app/src/main/java/com/lancast/screenbroadcaster/network/FrameBroadcaster.kt` — Thread-safe latest-frame broadcaster
- `app/src/main/java/com/lancast/screenbroadcaster/network/AudioBroadcaster.kt` — Per-client bounded queue PCM audio fan-out broadcaster
- `app/src/main/java/com/lancast/screenbroadcaster/network/NetworkUtils.kt` — Wi-Fi / Hotspot LAN IP discovery & `WifiLock`
- `app/src/main/java/com/lancast/screenbroadcaster/ui/MainScreen.kt` — Material 3 Compose UI & stream/audio controls

## How to Build & Run

1. Open the `LanScreenCast` folder in **Android Studio** (JDK 17 & Android SDK 35).
2. Let Gradle sync dependencies, then click **Run** to install on your Android device (Android 8.0+ / API 26+).
3. Connect both your Android phone and your viewing device (laptop/TV/etc.) to the **same Wi-Fi network** (or connect your laptop to the phone's Wi-Fi Hotspot).
4. Pick an **Audio Source** (`Device Audio`, `Microphone`, `Device + Mic`, or `Off`), tap **Start Broadcast**, accept the permissions/screen capture prompt, open `http://<phone-ip>:8080` (or scan the QR code) in a browser, and click **Enable Sound** on the webpage.

## Unit Tests

Run local JVM tests in Android Studio or via Gradle once Android SDK / JDK 17 are installed:

```bash
./gradlew testDebugUnitTest
```
