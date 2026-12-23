package com.local.listenersender

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media.VolumeProviderCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class AudioStreamService : Service() {

    companion object {
        const val ACTION_START = "com.local.listenersender.ACTION_START"
        const val ACTION_STOP = "com.local.listenersender.ACTION_STOP"
        const val ACTION_VOL_UP = "com.local.listenersender.ACTION_VOL_UP"
        const val ACTION_VOL_DOWN = "com.local.listenersender.ACTION_VOL_DOWN"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_IP = "extra_ip"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_COMPRESSED = "extra_compressed"
        const val EXTRA_AUTO_MUTE = "extra_auto_mute"

        private const val CHANNEL_ID = "listener_sender_channel"
        private const val NOTIF_ID = 1001
        private const val SAMPLE_RATE = 48000
        private const val CHUNK_BYTES = 4096
        private const val CONTROL_PORT = 50006
    }

    private var mediaProjection: MediaProjection? = null
    private var audioRecord: AudioRecord? = null
    private var streamThread: Thread? = null
    private var mediaSession: MediaSessionCompat? = null
    private var volumeProvider: VolumeProviderCompat? = null
    private val controlExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var activeSocket: Socket? = null

    private var targetIp: String = ""
    private var autoMuteEnabled: Boolean = true
    private var savedLocalVolume: Int = -1
    private var currentRemoteVolume: Int = 70

    @Volatile
    private var running = false
    private val stopping = AtomicBoolean(false)

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopStreaming()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppStrings.init(this)
        when (intent?.action) {
            ACTION_STOP -> {
                stopStreaming()
                return START_NOT_STICKY
            }
            ACTION_VOL_UP -> {
                adjustRemoteVolume(+6)
                return START_NOT_STICKY
            }
            ACTION_VOL_DOWN -> {
                adjustRemoteVolume(-6)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val ip = intent.getStringExtra(EXTRA_IP)?.trim().orEmpty()
                val port = intent.getIntExtra(EXTRA_PORT, 50005)
                val compressed = intent.getBooleanExtra(EXTRA_COMPRESSED, true)
                autoMuteEnabled = intent.getBooleanExtra(EXTRA_AUTO_MUTE, true)
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (ip.isEmpty() || resultCode != Activity.RESULT_OK || resultData == null) {
                    StreamState.update(false, AppStrings.t("err_invalid_ip"))
                    stopSelf()
                    return START_NOT_STICKY
                }

                stopping.set(false)
                targetIp = ip
                startForegroundWithNotification("Menghubungkan ke $ip:$port...")
                applyAutoMuteLocal()
                setupRemoteMediaSession()
                fetchInitialIpadVolume(ip)
                startStreaming(ip, port, compressed, resultCode, resultData)
            }
        }
        return START_NOT_STICKY
    }

    private fun applyAutoMuteLocal() {
        if (!autoMuteEnabled) return
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            savedLocalVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        } catch (_: Exception) {
        }
    }

    private fun restoreLocalVolume() {
        if (savedLocalVolume >= 0) {
            try {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.setStreamVolume(AudioManager.STREAM_MUSIC, savedLocalVolume, 0)
            } catch (_: Exception) {
            }
            savedLocalVolume = -1
        }
    }

    private fun setupRemoteMediaSession() {
        releaseRemoteMediaSession()
        val provider = object : VolumeProviderCompat(VOLUME_CONTROL_ABSOLUTE, 100, currentRemoteVolume) {
            override fun onSetVolumeTo(volume: Int) {
                setRemoteVolume(volume)
            }

            override fun onAdjustVolume(direction: Int) {
                if (direction > 0) adjustRemoteVolume(+6)
                else if (direction < 0) adjustRemoteVolume(-6)
            }
        }
        volumeProvider = provider

        mediaSession = MediaSessionCompat(this, "ListenerSenderRemoteSession").apply {
            setPlaybackToRemote(provider)
            setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setState(PlaybackStateCompat.STATE_PLAYING, 0, 1f)
                    .setActions(PlaybackStateCompat.ACTION_STOP)
                    .build()
            )
            isActive = true
        }
    }

    private fun releaseRemoteMediaSession() {
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Exception) {
        }
        mediaSession = null
        volumeProvider = null
    }

    private fun fetchInitialIpadVolume(ip: String) {
        controlExecutor.execute {
            try {
                val url = URL("http://$ip:$CONTROL_PORT/status")
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 1500
                conn.readTimeout = 1500
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val json = JSONObject(body)
                val volPercent = (json.optDouble("volume", 0.7) * 100.0).toInt().coerceIn(0, 100)
                currentRemoteVolume = volPercent
                volumeProvider?.currentVolume = volPercent
                StreamState.updateRemoteVolume(volPercent)
            } catch (_: Exception) {
            }
        }
    }

    private fun adjustRemoteVolume(deltaPercent: Int) {
        setRemoteVolume(currentRemoteVolume + deltaPercent)
    }

    private fun setRemoteVolume(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        currentRemoteVolume = clamped
        volumeProvider?.currentVolume = clamped
        StreamState.updateRemoteVolume(clamped)
        if (targetIp.isEmpty()) return

        val volFloat = String.format(java.util.Locale.US, "%.2f", clamped / 100.0f)
        val ip = targetIp
        controlExecutor.execute {
            try {
                val url = URL("http://$ip:$CONTROL_PORT/set?volume=$volFloat")
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 1200
                conn.readTimeout = 1200
                conn.requestMethod = "GET"
                conn.responseCode
                conn.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    private fun startForegroundWithNotification(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Listener Audio Stream",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)

        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIF_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val volDownIntent = PendingIntent.getService(
            this, 2,
            Intent(this, AudioStreamService::class.java).apply { action = ACTION_VOL_DOWN },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val volUpIntent = PendingIntent.getService(
            this, 3,
            Intent(this, AudioStreamService::class.java).apply { action = ACTION_VOL_UP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, AudioStreamService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Listener Sender")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_rew, "Vol -", volDownIntent)
            .addAction(android.R.drawable.ic_media_ff, "Vol +", volUpIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    private fun startStreaming(ip: String, port: Int, compressed: Boolean, resultCode: Int, resultData: Intent) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            StreamState.update(false, AppStrings.t("err_no_audio_perm"))
            stopSelf()
            return
        }

        val projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = projectionManager.getMediaProjection(resultCode, resultData)
        if (projection == null) {
            StreamState.update(false, AppStrings.t("err_projection"))
            stopSelf()
            return
        }

        projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
        mediaProjection = projection

        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBuf * 2, CHUNK_BYTES * 4)

        val recorder = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferSize)
            .setAudioPlaybackCaptureConfig(config)
            .build()

        audioRecord = recorder
        running = true
        val modeLabel = if (compressed) "ADPCM 4:1" else "PCM Lossless"
        StreamState.update(true, "${AppStrings.t("status_connecting")} ($modeLabel)")

        streamThread = Thread {
            val readBuf = ByteArray(CHUNK_BYTES)
            val workBuf = ByteArray(CHUNK_BYTES + 4)
            var remLen = 0
            val encoder = StereoIMAAdpcmEncoder()
            recorder.startRecording()

            while (running) {
                var socket: Socket? = null
                remLen = 0
                try {
                    socket = Socket()
                    socket.tcpNoDelay = true
                    socket.soTimeout = 5000
                    activeSocket = socket
                    socket.connect(InetSocketAddress(ip, port), 4500)
                    val out = socket.getOutputStream()

                    encoder.reset()
                    out.write(if (compressed) "ADP1".toByteArray() else "PCM1".toByteArray())
                    out.flush()

                    StreamState.update(true, "${AppStrings.t("status_connected")} ($modeLabel)")
                    updateNotification("${AppStrings.t("status_connected")} ($ip)")

                    while (running) {
                        val bytesRead = recorder.read(readBuf, 0, readBuf.size)
                        if (bytesRead <= 0) continue

                        // Carry over partial 4-byte stereo frames so PCM alignment never shifts
                        System.arraycopy(readBuf, 0, workBuf, remLen, bytesRead)
                        val total = remLen + bytesRead
                        val aligned = total - (total % 4)
                        remLen = total - aligned

                        if (aligned > 0) {
                            if (compressed) {
                                val encoded = encoder.encode(workBuf, aligned)
                                out.write(encoded)
                            } else {
                                out.write(workBuf, 0, aligned)
                            }
                        }

                        if (remLen > 0) {
                            System.arraycopy(workBuf, aligned, workBuf, 0, remLen)
                        }
                    }
                } catch (_: Exception) {
                    if (running) {
                        StreamState.update(true, "${AppStrings.t("status_reconnecting")} ($ip)")
                        updateNotification("${AppStrings.t("status_reconnecting")} ($ip)")
                        try {
                            Thread.sleep(2000)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                } finally {
                    activeSocket = null
                    try { socket?.close() } catch (_: Exception) {}
                }
            }
        }.apply {
            name = "ListenerAudioStreamThread"
            start()
        }
    }

    private fun stopStreaming() {
        if (!stopping.compareAndSet(false, true)) return
        running = false

        // Close active socket first to immediately unblock native socket I/O
        try { activeSocket?.close() } catch (_: Exception) {}
        activeSocket = null

        streamThread?.interrupt()
        streamThread = null

        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {}
        mediaProjection = null

        releaseRemoteMediaSession()
        restoreLocalVolume()

        StreamState.update(false, AppStrings.t("status_ready"))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopStreaming()
        controlExecutor.shutdownNow()
        super.onDestroy()
    }
}
