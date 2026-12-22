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
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var etIpAddress: EditText
    private lateinit var etPort: EditText
    private lateinit var swCompressed: Switch
    private lateinit var swAutoMuteLocal: Switch
    private lateinit var btnToggleStream: Button
    private lateinit var llDiscoveredDevices: LinearLayout
    private lateinit var tvNoDevices: TextView
    private lateinit var tvRescan: TextView
    private lateinit var btnRemoteMute: Button
    private lateinit var sbRemoteVolume: SeekBar
    private lateinit var tvRemoteVol: TextView
    private lateinit var llEqPresets: LinearLayout

    private val prefs by lazy { getSharedPreferences("listener_sender_prefs", Context.MODE_PRIVATE) }
    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val discoveredMap = LinkedHashMap<String, Pair<String, Int>>()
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
            Toast.makeText(this, "Izin audio dibutuhkan untuk menangkap suara HP.", Toast.LENGTH_LONG).show()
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
            Toast.makeText(this, "Izin tangkap audio dibatalkan.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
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

        setupRemoteControls()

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
                    Toast.makeText(this, "Pilih iPad atau masukkan IP terlebih dahulu.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                ensurePermissionsAndStart()
            }
        }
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
            btnRemoteMute.text = if (remoteMuted) "Unmute" else "Mute"
            btnRemoteMute.backgroundTintList = ColorStateList.valueOf(
                Color.parseColor(if (remoteMuted) "#EF4444" else "#1E293B")
            )
            sendRemoteCommand("muted=${if (remoteMuted) 1 else 0}")
        }

        sbRemoteVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                tvRemoteVol.text = "$progress%"
                if (fromUser) {
                    StreamState.updateRemoteVolume(progress)
                    val vol = progress / 100.0f
                    sendRemoteCommand("volume=$vol")
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        for (preset in eqPresets) {
            val btn = Button(this).apply {
                text = preset
                isAllCaps = false
                textSize = 12f
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1E293B"))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.marginEnd = 16
                layoutParams = lp
                setOnClickListener {
                    val encoded = URLEncoder.encode(preset, "UTF-8")
                    sendRemoteCommand("preset=$encoded")
                    Toast.makeText(this@MainActivity, "EQ iPad -> $preset", Toast.LENGTH_SHORT).show()
                }
            }
            llEqPresets.addView(btn)
        }
    }

    private fun sendRemoteCommand(query: String) {
        val ip = etIpAddress.text.toString().trim()
        if (ip.isEmpty()) return
        Thread {
            try {
                val url = URL("http://$ip:50006/set?$query")
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 1500
                conn.readTimeout = 1500
                conn.requestMethod = "GET"
                conn.responseCode
                conn.disconnect()
            } catch (_: Exception) {
            }
        }.start()
    }

    override fun onStart() {
        super.onStart()
        startDiscovery()
        StreamState.setListener { streaming, status, remoteVol ->
            tvStatus.text = status
            tvStatus.setTextColor(if (streaming) Color.parseColor("#22C55E") else Color.WHITE)
            etIpAddress.isEnabled = !streaming
            etPort.isEnabled = !streaming
            swCompressed.isEnabled = !streaming
            swAutoMuteLocal.isEnabled = !streaming
            if (sbRemoteVolume.progress != remoteVol) {
                sbRemoteVolume.progress = remoteVol
                tvRemoteVol.text = "$remoteVol%"
            }

            if (streaming) {
                btnToggleStream.text = "Berhenti Stream"
                btnToggleStream.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EF4444"))
                btnToggleStream.setTextColor(Color.WHITE)
            } else {
                btnToggleStream.text = "Mulai Stream ke iPad"
                btnToggleStream.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#00D2FF"))
                btnToggleStream.setTextColor(Color.BLACK)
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
                        resolveService(service)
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

    @Suppress("DEPRECATION")
    private fun resolveService(service: NsdServiceInfo) {
        try {
            nsdManager?.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val host = serviceInfo.host?.hostAddress ?: return
                    val port = serviceInfo.port
                    runOnUiThread {
                        discoveredMap[serviceInfo.serviceName] = Pair(host, port)
                        renderDiscoveredDevices()
                    }
                }
            })
        } catch (_: Exception) {
        }
    }

    private fun renderDiscoveredDevices() {
        llDiscoveredDevices.removeAllViews()
        if (discoveredMap.isEmpty()) {
            tvNoDevices.visibility = View.VISIBLE
            return
        }
        tvNoDevices.visibility = View.GONE
        for ((name, addr) in discoveredMap) {
            val btn = Button(this).apply {
                text = "$name  (${addr.first}:${addr.second})"
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1E293B"))
                setOnClickListener {
                    if (!StreamState.isStreaming) {
                        etIpAddress.setText(addr.first)
                        etPort.setText(addr.second.toString())
                        Toast.makeText(this@MainActivity, "Dipilih: $name", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            llDiscoveredDevices.addView(btn)
        }
    }

    private fun stopDiscovery() {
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
