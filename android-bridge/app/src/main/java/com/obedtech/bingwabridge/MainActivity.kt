package com.obedtech.bingwabridge

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

class MainActivity : Activity() {
    private lateinit var etUrl: EditText
    private lateinit var etSecret: EditText
    private lateinit var etSender: EditText
    private lateinit var etPrefix: EditText
    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnToggle: Button
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { refresh(); h.postDelayed(this, 2000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        etUrl = findViewById(R.id.etUrl)
        etSecret = findViewById(R.id.etSecret)
        etSender = findViewById(R.id.etSender)
        etPrefix = findViewById(R.id.etPrefix)
        tvStatus = findViewById(R.id.tvStatus)
        tvLog = findViewById(R.id.tvLog)
        btnToggle = findViewById(R.id.btnToggle)

        etUrl.setText(Prefs.baseUrl(this))
        etSecret.setText(Prefs.secret(this))
        etSender.setText(Prefs.sender(this))
        etPrefix.setText(Prefs.prefix(this))

        findViewById<Button>(R.id.btnPerms).setOnClickListener { requestPerms() }
        findViewById<Button>(R.id.btnBattery).setOnClickListener {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
        findViewById<Button>(R.id.btnTest).setOnClickListener { testConnection() }
        btnToggle.setOnClickListener { toggle() }
    }

    override fun onResume() { super.onResume(); h.post(tick) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun save(): Boolean {
        val url = etUrl.text.toString().trim()
        if (!url.startsWith("https://")) { toast("Site URL must start with https://"); return false }
        val secret = etSecret.text.toString().filter { it.code in 33..126 }
        if (secret.isEmpty()) { toast("Enter the bridge secret"); return false }
        Prefs.save(this, url, secret, etSender.text.toString().trim(), etPrefix.text.toString().trim())
        return true
    }

    private fun requestPerms() {
        val p = mutableListOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.CALL_PHONE)
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(p.toTypedArray(), 1)
    }

    private fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun testConnection() {
        if (!save()) return
        Thread {
            // Same harmless check as the PowerShell test: a non-payment SMS is ignored, a wrong secret gives 403.
            val r = Api.request(this, "POST", "/api/bridge/sms", "{\"text\":\"test\"}")
            Prefs.log(this, "Test: HTTP ${r.code} ${r.body.take(80)}")
            runOnUiThread { toast(if (r.code == 200) "Connected. Secret is correct." else "HTTP ${r.code}: ${r.body.take(80)}") }
        }.start()
    }

    private fun toggle() {
        val svc = Intent(this, BridgeService::class.java)
        if (Prefs.enabled(this)) {
            Prefs.setEnabled(this, false)
            stopService(svc)
        } else {
            if (!save()) return
            if (!has(Manifest.permission.RECEIVE_SMS) || !has(Manifest.permission.CALL_PHONE)) {
                toast("Grant the permissions first (button 1)"); return
            }
            Prefs.setEnabled(this, true)
            ContextCompat.startForegroundService(this, svc)
        }
        refresh()
    }

    private fun refresh() {
        val on = Prefs.enabled(this)
        tvStatus.text = "Status: ${if (on) "RUNNING" else "STOPPED"}   Waiting to send: ${Queue.size(this)}"
        btnToggle.text = if (on) "4. Stop" else "4. Start"
        tvLog.text = Prefs.logText(this)
    }
}
