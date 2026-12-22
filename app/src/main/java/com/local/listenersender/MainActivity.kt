package com.local.listenersender

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var etIpAddress: EditText
    private lateinit var etPort: EditText
    private lateinit var btnToggleStream: Button

    private val prefs by lazy { getSharedPreferences("listener_sender_prefs", Context.MODE_PRIVATE) }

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
            saveConfig(ip, port)

            val serviceIntent = Intent(this, AudioStreamService::class.java).apply {
                action = AudioStreamService.ACTION_START
                putExtra(AudioStreamService.EXTRA_IP, ip)
                putExtra(AudioStreamService.EXTRA_PORT, port)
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
        btnToggleStream = findViewById(R.id.btnToggleStream)

        etIpAddress.setText(prefs.getString("ipad_ip", ""))
        etPort.setText(prefs.getInt("ipad_port", 50005).toString())

        btnToggleStream.setOnClickListener {
            if (StreamState.isStreaming) {
                val stopIntent = Intent(this, AudioStreamService::class.java).apply {
                    action = AudioStreamService.ACTION_STOP
                }
                startService(stopIntent)
            } else {
                val ip = etIpAddress.text.toString().trim()
                if (ip.isEmpty()) {
                    Toast.makeText(this, "Masukkan IP iPad terlebih dahulu.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                ensurePermissionsAndStart()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        StreamState.setListener { streaming, status ->
            tvStatus.text = status
            tvStatus.setTextColor(if (streaming) Color.parseColor("#22C55E") else Color.WHITE)
            etIpAddress.isEnabled = !streaming
            etPort.isEnabled = !streaming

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
        super.onStop()
    }

    private fun saveConfig(ip: String, port: Int) {
        prefs.edit()
            .putString("ipad_ip", ip)
            .putInt("ipad_port", port)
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
