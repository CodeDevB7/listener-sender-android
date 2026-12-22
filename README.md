# Listener Sender — Android (Android 10+)

Aplikasi Android pendamping untuk mengirim suara internal HP (YouTube, Spotify, browser, musik, dll.) ke aplikasi **Listener** di iPad lewat Wi-Fi lokal (port `50005`).

## Cara Build `.apk` via GitHub CLI (`gh`)
Ekstrak zip ini ke folder lokal, buka terminal di dalamnya, lalu jalankan:
```bash
git init
git add .
git commit -m "Initial commit Listener Sender Android"
git branch -M main
gh repo create listener-sender-android --public --source=. --remote=origin --push
gh run watch
gh run download --name ListenerSender-Android-APK
```

## Cara Pakai
1. Kirim `ListenerSender.apk` ke HP Android lalu install.
2. Pastikan HP Android dan iPad ada di **Wi-Fi yang sama**, dan aplikasi **Listener** di iPad sudah terbuka.
3. Buka **Listener Sender**, masukkan **IP iPad** yang tampil di layar iPad (contoh: `192.168.1.15`).
4. Tekan **Mulai Stream ke iPad** → izinkan akses audio & popup *"Mulai mentransmisikan/merekam?"*.
5. Putar musik atau video di HP—suara langsung keluar lewat speaker iPad. Untuk berhenti, tekan **Berhenti Stream** di aplikasi atau langsung dari notifikasi.
