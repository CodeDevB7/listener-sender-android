# Listener Sender v2.0 — Android Wi-Fi Audio Sender for iPad

## What It Does
**Listener Sender v2.0** is an Android 10+ (API 29+) companion app that discovers your iPad on Wi-Fi automatically, streams internal Android system audio to the iPad **Listener** dock, supports 4:1 bandwidth-saving compression, and lets you remotely control your iPad's volume, mute, and 5-band EQ presets.

## How It Works
1. **Auto-Discovery (`NsdManager`):** Scans for `_listenerspeaker._tcp.` on local Wi-Fi so you can tap your iPad from a list without typing IP addresses manually.
2. **Bandwidth Saver & Lossless Modes:** Toggle between **ADPCM 4:1** (~384 kbps, lighter on Wi-Fi and battery) and **Lossless PCM** (~1.5 Mbps, 48 kHz Stereo 16-bit).
3. **Internal Audio Capture (`AudioPlaybackCapture`):** Runs inside an Android 14-compliant `mediaProjection` foreground service (`AudioStreamService.kt`) with a notification stop button and automatic reconnect.
4. **Remote Control Panel:** Sends lightweight HTTP requests to port `50006` on the iPad to adjust volume, toggle mute, or switch EQ presets (*Flat, Bass Boost, Vocal, Warm, Treble*) directly from your phone.

## Build & Release via GitHub CLI (`gh`)
Push to `main` to build an artifact, or push a version tag (`v2.0.0`) to automatically publish `ListenerSender.apk` to **GitHub Releases**:
```bash
git add .
git commit -m "Upgrade Listener Sender Android to v2.0"
git push
git tag v2.0.0
git push origin v2.0.0
gh run watch
```
