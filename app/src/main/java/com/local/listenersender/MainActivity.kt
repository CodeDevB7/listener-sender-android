package com.local.listenersender

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var vStatusDot: View
    private lateinit var tvStatus: TextView
    private lateinit var tvLangBtn: TextView
    private lateinit var tvDiscHeader: TextView
    private lateinit var tvLabelIp: TextView
    private lateinit var tvLabelPort: TextView
    private lateinit var tvRemoteHeader: TextView
    private lateinit var etIpAddress: EditText
    private lateinit var etPort: EditText
    private lateinit var swCompressed: SwitchMaterial
    private lateinit var swAutoMuteLocal: SwitchMaterial
    private lateinit var btnToggleStream: MaterialButton
    private lateinit var llDiscoveredDevices: LinearLayout
    private lateinit var tvNoDevices: TextView
    private lateinit var tvRescan: TextView
    private lateinit var btnRemoteMute: MaterialButton
    private lateinit var sbRemoteVolume: SeekBar
    private lateinit var tvRemoteVol: TextView
    private lateinit var llEqPresets: LinearLayout

    private val prefs by lazy { getSharedPreferences("listener_sender_prefs", Context.MODE_PRIVATE) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val remoteExecutor = Executors.newSingleThreadExecutor()
    private var pendingVolRunnable: Runnable? = null

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var isResolving = false

    private val discoveredMap = LinkedHashMap<String, Pair<String, Int>>()
    private val eqButtons = LinkedHashMap<String, MaterialButton>()
    private var activePreset = "Flat"
    private var remoteMuted = false
    private val eqPresets = listOf("Flat", "Bass Boost", "Vocal", "Warm", "Treble")

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        if (audioGranted) {
            requestScreenCapture()
        } else {
            Toast.makeText(this, AppStrings.t("toast_need_perm"), Toast.LENGTH_LONG).show()
        }
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val ip = etIpAddress.text.toString().trim()
            val port = etPort.text.toString().trim().toIntOrNull() ?: 50005
            val compressed = swCompressed.isChecked
            val autoMute = swAutoMuteLocal.isChecked
            saveConfig(ip, port, compressed, autoMute)

            val serviceIntent = Intent(this, AudioStreamService::class.java).apply {
                action = AudioStreamService.ACTION_START
                putExtra(AudioStreamService.EXTRA_IP, ip)
                putExtra(AudioStreamService.EXTRA_PORT, port)
                putExtra(AudioStreamService.EXTRA_COMPRESSED, compressed)
                putExtra(AudioStreamService.EXTRA_AUTO_MUTE, autoMute)
                putExtra(AudioStreamService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(AudioStreamService.EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
        } else {
            Toast.makeText(this, AppStrings.t("toast_capture_cancel"), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        vStatusDot = findViewById(R.id.vStatusDot)
        tvStatus = findViewById(R.id.tvStatus)
        tvLangBtn = findViewById(R.id.tvLangBtn)
        tvDiscHeader = findViewById(R.id.tvDiscHeader)
        tvLabelIp = findViewById(R.id.tvLabelIp)
        tvLabelPort = findViewById(R.id.tvLabelPort)
        tvRemoteHeader = findViewById(R.id.tvRemoteHeader)
        etIpAddress = findViewById(R.id.etIpAddress)
        etPort = findViewById(R.id.etPort)
        swCompressed = findViewById(R.id.swCompressed)
        swAutoMuteLocal = findViewById(R.id.swAutoMuteLocal)
        btnToggleStream = findViewById(R.id.btnToggleStream)
        llDiscoveredDevices = findViewById(R.id.llDiscoveredDevices)
        tvNoDevices = findViewById(R.id.tvNoDevices)
        tvRescan = findViewById(R.id.tvRescan)
        btnRemoteMute = findViewById(R.id.btnRemoteMute)
        sbRemoteVolume = findViewById(R.id.sbRemoteVolume)
        tvRemoteVol = findViewById(R.id.tvRemoteVol)
        llEqPresets = findViewById(R.id.llEqPresets)

        etIpAddress.setText(prefs.getString("ipad_ip", ""))
        etPort.setText(prefs.getInt("ipad_port", 50005).toString())
        swCompressed.isChecked = prefs.getBoolean("compressed", true)
        swAutoMuteLocal.isChecked = prefs.getBoolean("auto_mute", true)

        val hasSavedLang = AppStrings.init(this)
        if (!StreamState.isStreaming) {
            StreamState.update(false, AppStrings.t("status_ready"))
        }
        setupRemoteControls()
        applyLanguage()

        tvLangBtn.setOnClickListener { showLanguagePicker(cancelable = true) }
        if (!hasSavedLang) {
            showLanguagePicker(cancelable = false)
        }

        tvRescan.setOnClickListener {
            restartDiscovery()
        }

        btnToggleStream.setOnClickListener {
            if (StreamState.isStreaming) {
                val stopIntent = Intent(this, AudioStreamService::class.java).apply {
                    action = AudioStreamService.ACTION_STOP
                }
                startService(stopIntent)
            } else {
                val ip = etIpAddress.text.toString().trim()
                if (ip.isEmpty()) {
                    Toast.makeText(this, AppStrings.t("toast_need_ip"), Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                ensurePermissionsAndStart()
            }
        }

        val savedIp = etIpAddress.text.toString().trim()
        if (savedIp.isNotEmpty()) {
            syncRemoteStatus(savedIp)
        }
    }

    private fun showLanguagePicker(cancelable: Boolean) {
        val checkedIdx = AppStrings.supportedCodes.indexOf(AppStrings.currentLang).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(AppStrings.t("choose_lang_title"))
            .setCancelable(cancelable)
            .setSingleChoiceItems(AppStrings.supportedLabels, checkedIdx) { dialog, which ->
                val code = AppStrings.supportedCodes.getOrElse(which) { "en" }
                AppStrings.setLanguage(this, code)
                applyLanguage()
                if (!StreamState.isStreaming) {
                    StreamState.update(false, AppStrings.t("status_ready"))
                }
                dialog.dismiss()
            }
            .show()
    }

    private fun applyLanguage() {
        tvLangBtn.text = AppStrings.currentLang.uppercase(Locale.US)
        tvDiscHeader.text = AppStrings.t("disc_header")
        tvRescan.text = AppStrings.t("btn_rescan")
        tvNoDevices.text = AppStrings.t("no_devices")
        tvLabelIp.text = AppStrings.t("label_ip")
        tvLabelPort.text = AppStrings.t("label_port")
        swCompressed.text = AppStrings.t("sw_adpcm")
        swAutoMuteLocal.text = AppStrings.t("sw_automute")
        tvRemoteHeader.text = AppStrings.t("remote_header")
        updateMuteButtonUI()
        btnToggleStream.text = if (StreamState.isStreaming) AppStrings.t("btn_stop") else AppStrings.t("btn_start")
        if (!StreamState.isStreaming) {
            tvStatus.text = AppStrings.t("status_ready")
        }
    }

    override fun onDestroy() {
        pendingVolRunnable?.let { mainHandler.removeCallbacks(it) }
        remoteExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (StreamState.isStreaming && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    startService(Intent(this, AudioStreamService::class.java).apply {
                        action = AudioStreamService.ACTION_VOL_UP
                    })
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    startService(Intent(this, AudioStreamService::class.java).apply {
                        action = AudioStreamService.ACTION_VOL_DOWN
                    })
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun setupRemoteControls() {
        btnRemoteMute.setOnClickListener {
            remoteMuted = !remoteMuted
            updateMuteButtonUI()
            sendRemoteCommand("muted=${if (remoteMuted) 1 else 0}")
        }

        sbRemoteVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                tvRemoteVol.text = "$progress%"
                if (fromUser) {
                    StreamState.updateRemoteVolume(progress)
                    pendingVolRunnable?.let { mainHandler.removeCallbacks(it) }
                    val volStr = String.format(Locale.US, "%.2f", progress / 100.0f)
                    val task = Runnable { sendRemoteCommand("volume=$volStr") }
                    pendingVolRunnable = task
                    mainHandler.postDelayed(task, 60L)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        val dp = resources.displayMetrics.density
        for (preset in eqPresets) {
            val btn = MaterialButton(this).apply {
                text = preset
                isAllCaps = false
                textSize = 12f
                cornerRadius = (18 * dp).toInt()
                insetTop = 0
                insetBottom = 0
                minimumWidth = 0
                minWidth = 0
                setPadding((14 * dp).toInt(), (6 * dp).toInt(), (14 * dp).toInt(), (6 * dp).toInt())
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (36 * dp).toInt()
                )
                lp.marginEnd = (8 * dp).toInt()
                layoutParams = lp
                setOnClickListener {
                    activePreset = preset
                    updateEqButtonsUI()
                    val encoded = URLEncoder.encode(preset, "UTF-8")
                    sendRemoteCommand("preset=$encoded")
                }
            }
            eqButtons[preset] = btn
            llEqPresets.addView(btn)
        }
        updateEqButtonsUI()
    }

    private fun updateMuteButtonUI() {
        btnRemoteMute.text = if (remoteMuted) AppStrings.t("btn_unmute") else AppStrings.t("btn_mute")
        btnRemoteMute.backgroundTintList = ColorStateList.valueOf(
            Color.parseColor(if (remoteMuted) "#EF4444" else "#1E293B")
        )
    }

    private fun updateEqButtonsUI() {
        for ((preset, btn) in eqButtons) {
            val selected = (preset == activePreset)
            btn.backgroundTintList = ColorStateList.valueOf(
                Color.parseColor(if (selected) "#40D6FF" else "#1E293B")
            )
            btn.setTextColor(if (selected) Color.parseColor("#05080F") else Color.parseColor("#E2E8F0"))
        }
    }

    private fun syncRemoteStatus(ip: String) {
        remoteExecutor.execute {
            try {
                val url = URL("http://$ip:50006/status")
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 1200
                conn.readTimeout = 1200
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val json = JSONObject(body)
                val volPercent = (json.optDouble("volume", 0.7) * 100.0).toInt().coerceIn(0, 100)
                val muted = json.optBoolean("muted", false)
                val preset = json.optString("preset", "Flat")

                runOnUiThread {
                    sbRemoteVolume.progress = volPercent
                    tvRemoteVol.text = "$volPercent%"
                    remoteMuted = muted
                    updateMuteButtonUI()
                    if (eqButtons.containsKey(preset)) {
                        activePreset = preset
                        updateEqButtonsUI()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun sendRemoteCommand(query: String) {
        val ip = etIpAddress.text.toString().trim()
        if (ip.isEmpty()) return
        remoteExecutor.execute {
            try {
                val url = URL("http://$ip:50006/set?$query")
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

    override fun onStart() {
        super.onStart()
        startDiscovery()
        StreamState.setListener { streaming, status, remoteVol ->
            tvStatus.text = status
            val dotColor = if (streaming) Color.parseColor("#38EB8F") else Color.parseColor("#40D6FF")
            vStatusDot.backgroundTintList = ColorStateList.valueOf(dotColor)

            etIpAddress.isEnabled = !streaming
            etPort.isEnabled = !streaming
            swCompressed.isEnabled = !streaming
            swAutoMuteLocal.isEnabled = !streaming

            if (sbRemoteVolume.progress != remoteVol) {
                sbRemoteVolume.progress = remoteVol
                tvRemoteVol.text = "$remoteVol%"
            }

            if (streaming) {
                btnToggleStream.text = AppStrings.t("btn_stop")
                btnToggleStream.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EF4444"))
                btnToggleStream.setTextColor(Color.WHITE)
            } else {
                btnToggleStream.text = AppStrings.t("btn_start")
                btnToggleStream.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#40D6FF"))
                btnToggleStream.setTextColor(Color.parseColor("#05080F"))
            }
        }
    }

    override fun onStop() {
        StreamState.setListener(null)
        stopDiscovery()
        super.onStop()
    }

    private fun restartDiscovery() {
        stopDiscovery()
        discoveredMap.clear()
        renderDiscoveredDevices()
        startDiscovery()
    }

    private fun startDiscovery() {
        try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("listener_nsd_lock").apply {
                setReferenceCounted(true)
                acquire()
            }
            nsdManager = getSystemService(Context.NSD_SERVICE) as NsdManager
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (service.serviceType.contains("_listenerspeaker")) {
                        enqueueResolve(service)
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) {
                    runOnUiThread {
                        discoveredMap.remove(service.serviceName)
                        renderDiscoveredDevices()
                    }
                }
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            discoveryListener = listener
            nsdManager?.discoverServices("_listenerspeaker._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    // Serialized NSD resolve queue prevents FAILURE_ALREADY_ACTIVE when multiple devices advertise simultaneously
    private fun enqueueResolve(service: NsdServiceInfo) {
        synchronized(resolveQueue) {
            resolveQueue.addLast(service)
            if (!isResolving) {
                resolveNextLocked()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNextLocked() {
        val next = resolveQueue.pollFirst()
        if (next == null) {
            isResolving = false
            return
        }
        isResolving = true
        try {
            nsdManager?.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    synchronized(resolveQueue) { resolveNextLocked() }
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val host = serviceInfo.host?.hostAddress
                    val port = serviceInfo.port
                    if (host != null) {
                        runOnUiThread {
                            discoveredMap[serviceInfo.serviceName] = Pair(host, port)
                            renderDiscoveredDevices()
                        }
                    }
                    synchronized(resolveQueue) { resolveNextLocked() }
                }
            })
        } catch (_: Exception) {
            synchronized(resolveQueue) { resolveNextLocked() }
        }
    }

    private fun renderDiscoveredDevices() {
        llDiscoveredDevices.removeAllViews()
        if (discoveredMap.isEmpty()) {
            tvNoDevices.visibility = View.VISIBLE
            return
        }
        tvNoDevices.visibility = View.GONE
        val dp = resources.displayMetrics.density
        for ((name, addr) in discoveredMap) {
            val btn = MaterialButton(this).apply {
                text = "$name   (${addr.first}:${addr.second})"
                isAllCaps = false
                textSize = 13f
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                cornerRadius = (14 * dp).toInt()
                insetTop = 0
                insetBottom = 0
                setTextColor(Color.parseColor("#F8FAFC"))
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1A2438"))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (42 * dp).toInt()
                )
                lp.bottomMargin = (6 * dp).toInt()
                layoutParams = lp
                setOnClickListener {
                    if (!StreamState.isStreaming) {
                        etIpAddress.setText(addr.first)
                        etPort.setText(addr.second.toString())
                        syncRemoteStatus(addr.first)
                        Toast.makeText(this@MainActivity, "${AppStrings.t("toast_selected")} $name", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            llDiscoveredDevices.addView(btn)
        }
    }

    private fun stopDiscovery() {
        synchronized(resolveQueue) {
            resolveQueue.clear()
            isResolving = false
        }
        try {
            discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) }
        } catch (_: Exception) {}
        discoveryListener = null
        try {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        } catch (_: Exception) {}
        multicastLock = null
    }

    private fun saveConfig(ip: String, port: Int, compressed: Boolean, autoMute: Boolean) {
        prefs.edit()
            .putString("ipad_ip", ip)
            .putInt("ipad_port", port)
            .putBoolean("compressed", compressed)
            .putBoolean("auto_mute", autoMute)
            .apply()
    }

    private fun ensurePermissionsAndStart() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            requestScreenCapture()
        }
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }
}
