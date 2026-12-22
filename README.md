# Listener Sender — Android Wi-Fi Audio Sender for iPad

## What It Does
**Listener Sender** is a companion Android app (Android 10 / API 29+) that **captures internal system audio on your Android device** (YouTube, Spotify, browsers, local music players, games) and streams it wirelessly over local Wi-Fi to the **Listener** app on your iPad.

## How It Works
1. **Internal Audio Capture (`AudioPlaybackCapture`):** When you tap **Mulai Stream ke iPad**, the app requests standard Android *MediaProjection* permission (the same system prompt used for screen recording) to capture internal playback audio from other apps without requiring root.
2. **Background Foreground Service:** `AudioStreamService.kt` runs as a `mediaProjection` foreground service (compliant with Android 14+), keeping the audio stream alive while you switch apps or lock your phone. You can also stop streaming directly from the notification bar.
3. **TCP Streaming to iPad:** `AudioRecord` captures **48 kHz, Stereo, 16-bit PCM** audio in 4096-byte chunks (~21 ms) and streams it over TCP (`tcpNoDelay = true`) to the iPad's IP on port `50005`. If Wi-Fi drops briefly, the service automatically reconnects.
4. **No Android Studio Needed:** The GitHub Actions workflow (`.github/workflows/build-apk.yml`) uses `ubuntu-latest` with Gradle 8.7 to automatically build an installable `ListenerSender.apk`.

> **Android Limitation (Non-Root):** Apps with strict DRM protection (such as Netflix) and voice calls (phone/WhatsApp calls) block internal audio capture on Android by default, so their audio will not be streamed.

## Build `.apk` via GitHub CLI (`gh`)
Extract the archive to a local folder (make sure `settings.gradle.kts`, `app/`, and `.github/` are at the root), then run:
```bash
git init
git add .
git commit -m "Initial commit Listener Sender Android"
git branch -M main
gh repo create listener-sender-android --public --source=. --remote=origin --push
gh run watch
gh run download --name ListenerSender-Android-APK
```

## Usage
1. Transfer `ListenerSender.apk` to your Android phone and install it.
2. Make sure your Android phone and iPad are on the **same Wi-Fi network**, and the **Listener** app on your iPad is open in *Standby* mode.
3. Open **Listener Sender** and enter the **iPad IP address** shown on the iPad screen (e.g., `192.168.1.15`)—it will be saved automatically for future sessions.
4. Tap **Mulai Stream ke iPad** and grant the audio permission and *Start recording or casting?* prompt.
5. Play music or videos on your phone—the audio will play directly through your iPad's speakers. Tap **Berhenti Stream** in the app or notification to stop.
