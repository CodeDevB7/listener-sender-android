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

    private val mainHandler = Handler(Looper.getMainLooper())
    private var listener: ((Boolean, String) -> Unit)? = null

    fun setListener(cb: ((Boolean, String) -> Unit)?) {
        listener = cb
        cb?.let {
            mainHandler.post { it(isStreaming, statusText) }
        }
    }

    fun update(streaming: Boolean, status: String) {
        isStreaming = streaming
        statusText = status
        listener?.let { cb ->
            mainHandler.post { cb(streaming, status) }
        }
    }
}
