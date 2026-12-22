package com.local.listenersender

import android.os.Handler
import android.os.Looper

object StreamState {
    @Volatile
    var isStreaming: Boolean = false
        private set

    @Volatile
    var statusText: String = "Siap mengirim audio"
        private set

    @Volatile
    var remoteVolumePercent: Int = 100
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private var listener: ((Boolean, String, Int) -> Unit)? = null

    fun setListener(cb: ((Boolean, String, Int) -> Unit)?) {
        listener = cb
        cb?.let {
            mainHandler.post { it(isStreaming, statusText, remoteVolumePercent) }
        }
    }

    fun update(streaming: Boolean, status: String) {
        isStreaming = streaming
        statusText = status
        listener?.let { cb ->
            mainHandler.post { cb(streaming, status, remoteVolumePercent) }
        }
    }

    fun updateRemoteVolume(percent: Int) {
        remoteVolumePercent = percent.coerceIn(0, 100)
        listener?.let { cb ->
            mainHandler.post { cb(isStreaming, statusText, remoteVolumePercent) }
        }
    }
}
