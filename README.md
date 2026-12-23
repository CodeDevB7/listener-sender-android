# Listener Sender for Android (v2.2)

Modern Android Material 3 dark UI (native zero-overhead Views) to stream Android system audio to an iPad running Listener Dock.

## Highlights (v2.2)
- Material 3 (Material You) Dark UI with tonal surface cards, status chip, and active EQ filter chips
- Auto-Discovery (Bonjour/NSD with serialized resolve queue)
- Zero-drop 4-byte PCM alignment buffer & instant socket teardown on Stop
- Auto local volume mute to `0` while streaming (restored on Stop) + physical Volume buttons forwarded to iPad Control Center
- Debounced remote Volume slider & automatic `/status` sync when selecting an iPad
