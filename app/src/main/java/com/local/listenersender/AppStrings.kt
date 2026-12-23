package com.local.listenersender

import android.content.Context

object AppStrings {
    private const val PREF_NAME = "listener_sender_prefs"
    private const val KEY_LANG = "app_language_v2_2"

    val supportedCodes = listOf("id", "en", "de", "ja")
    val supportedLabels = arrayOf("Indonesia", "English", "Deutsch", "日本語")

    @Volatile
    var currentLang: String = "id"
        private set

    fun init(context: Context): Boolean {
        val saved = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANG, null)
        return if (saved != null && supportedCodes.contains(saved)) {
            currentLang = saved
            true
        } else {
            currentLang = "id"
            false
        }
    }

    fun setLanguage(context: Context, code: String) {
        val valid = if (supportedCodes.contains(code)) code else "en"
        currentLang = valid
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANG, valid)
            .apply()
    }

    fun t(key: String): String {
        return table[currentLang]?.get(key) ?: table["en"]?.get(key) ?: key
    }

    val table: Map<String, Map<String, String>> = mapOf(
        "id" to mapOf(
            "choose_lang_title" to "Pilih Bahasa",
            "status_ready" to "Siap mengirim audio",
            "status_connecting" to "Menghubungkan ke iPad...",
            "status_reconnecting" to "Menyambung ulang...",
            "status_connected" to "Terhubung ke iPad",
            "disc_header" to "IPAD TERDETEKSI (BONJOUR)",
            "btn_rescan" to "Scan Ulang",
            "no_devices" to "Memindai iPad di Wi-Fi lokal...",
            "label_ip" to "IP IPAD",
            "label_port" to "PORT",
            "sw_adpcm" to "Hemat Bandwidth (ADPCM 4:1 • ~384 kbps)",
            "sw_automute" to "Auto Volume HP ke 0 (Tombol Vol → iPad)",
            "btn_start" to "Mulai Stream ke iPad",
            "btn_stop" to "Berhenti Stream",
            "remote_header" to "REMOTE IPAD (CONTROL CENTER VOLUME & EQ)",
            "btn_mute" to "Mute",
            "btn_unmute" to "Unmute",
            "toast_need_ip" to "Pilih iPad atau masukkan IP terlebih dahulu.",
            "toast_need_perm" to "Izin audio dibutuhkan untuk menangkap suara HP.",
            "toast_capture_cancel" to "Izin tangkap audio dibatalkan.",
            "toast_selected" to "Dipilih:",
            "err_invalid_ip" to "Izin atau IP tidak valid",
            "err_no_audio_perm" to "Izin audio belum diberikan",
            "err_projection" to "Gagal memulai MediaProjection"
        ),
        "en" to mapOf(
            "choose_lang_title" to "Choose Language",
            "status_ready" to "Ready to stream audio",
            "status_connecting" to "Connecting to iPad...",
            "status_reconnecting" to "Reconnecting...",
            "status_connected" to "Connected to iPad",
            "disc_header" to "DETECTED IPADS (BONJOUR)",
            "btn_rescan" to "Rescan",
            "no_devices" to "Scanning local Wi-Fi for iPads...",
            "label_ip" to "IPAD IP",
            "label_port" to "PORT",
            "sw_adpcm" to "Bandwidth Saver (ADPCM 4:1 • ~384 kbps)",
            "sw_automute" to "Auto Mute Phone to 0 (Vol Keys → iPad)",
            "btn_start" to "Start Streaming to iPad",
            "btn_stop" to "Stop Streaming",
            "remote_header" to "IPAD REMOTE (CONTROL CENTER VOLUME & EQ)",
            "btn_mute" to "Mute",
            "btn_unmute" to "Unmute",
            "toast_need_ip" to "Select an iPad or enter its IP first.",
            "toast_need_perm" to "Audio permission is required to capture phone audio.",
            "toast_capture_cancel" to "Audio capture permission canceled.",
            "toast_selected" to "Selected:",
            "err_invalid_ip" to "Invalid permission or IP",
            "err_no_audio_perm" to "Audio permission not granted",
            "err_projection" to "Failed to start MediaProjection"
        ),
        "de" to mapOf(
            "choose_lang_title" to "Sprache wählen",
            "status_ready" to "Bereit zum Audio-Streaming",
            "status_connecting" to "Verbindung zum iPad wird hergestellt...",
            "status_reconnecting" to "Verbindung wird wiederhergestellt...",
            "status_connected" to "Mit iPad verbunden",
            "disc_header" to "ERKANNTE IPADS (BONJOUR)",
            "btn_rescan" to "Neu suchen",
            "no_devices" to "Suche nach iPads im lokalen WLAN...",
            "label_ip" to "IPAD-IP",
            "label_port" to "PORT",
            "sw_adpcm" to "Datensparmodus (ADPCM 4:1 • ~384 kbps)",
            "sw_automute" to "Smartphone stummschalten (Lautstärketasten → iPad)",
            "btn_start" to "Streaming zum iPad starten",
            "btn_stop" to "Streaming stoppen",
            "remote_header" to "IPAD-FERNBEDIENUNG (KONTROLLZENTRUM & EQ)",
            "btn_mute" to "Stumm",
            "btn_unmute" to "Ton ein",
            "toast_need_ip" to "Bitte zuerst ein iPad auswählen oder eine IP-Adresse eingeben.",
            "toast_need_perm" to "Audioberechtigung für die Tonaufnahme erforderlich.",
            "toast_capture_cancel" to "Tonaufnahme wurde abgebrochen.",
            "toast_selected" to "Ausgewählt:",
            "err_invalid_ip" to "Ungültige Berechtigung oder IP-Adresse",
            "err_no_audio_perm" to "Audioberechtigung nicht erteilt",
            "err_projection" to "MediaProjection konnte nicht gestartet werden"
        ),
        "ja" to mapOf(
            "choose_lang_title" to "言語を選択",
            "status_ready" to "送信待機中",
            "status_connecting" to "iPadに接続中...",
            "status_reconnecting" to "再接続中...",
            "status_connected" to "iPadに接続済み",
            "disc_header" to "検出された iPad（Bonjour）",
            "btn_rescan" to "再検索",
            "no_devices" to "ローカルWi-FiでiPadを検索中...",
            "label_ip" to "iPad の IPアドレス",
            "label_port" to "ポート",
            "sw_adpcm" to "省データモード（ADPCM 4:1 • 約384 kbps）",
            "sw_automute" to "端末を自動消音（音量ボタン→iPad）",
            "btn_start" to "iPadへストリーミング開始",
            "btn_stop" to "ストリーミング停止",
            "remote_header" to "iPad リモコン（コントロールセンター音量・EQ）",
            "btn_mute" to "ミュート",
            "btn_unmute" to "ミュート解除",
            "toast_need_ip" to "先にiPadを選択するか、IPアドレスを入力してください。",
            "toast_need_perm" to "音声をキャプチャするにはマイク権限が必要です。",
            "toast_capture_cancel" to "音声キャプチャがキャンセルされました。",
            "toast_selected" to "選択済み:",
            "err_invalid_ip" to "権限またはIPアドレスが無効です",
            "err_no_audio_perm" to "マイク権限が許可されていません",
            "err_projection" to "MediaProjectionの開始に失敗しました"
        )
    )
}
