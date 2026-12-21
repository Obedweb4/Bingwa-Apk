package com.obedtech.bingwabridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import org.json.JSONObject

/** Polls the server for paid orders and dials their USSD code, one order at a time. */
class BridgeService : Service() {
    @Volatile private var running = false
    private var worker: Thread? = null
    private var wl: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("bridge", "Bingwa Bridge", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "bridge")
            .setContentTitle("Bingwa Bridge is running")
            .setContentText("Forwarding payments and delivering bundles")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }

        if (!running) {
            running = true
            wl = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bingwa:bridge").also { it.acquire() }
            worker = Thread { loop() }.also { it.start() }
            Prefs.log(this, "Service started")
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        worker?.interrupt()
        try { if (wl?.isHeld == true) wl?.release() } catch (_: Exception) {}
        Prefs.log(this, "Service stopped")
        super.onDestroy()
    }

    private fun loop() {
        while (running) {
            var gotOrder = false
            try {
                Queue.flush(this)
                val r = Api.request(this, "GET", "/api/bridge/next", null)
                when {
                    r.code == 200 -> {
                        val order = JSONObject(r.body).optJSONObject("order")
                        if (order != null) { gotOrder = true; handle(order) }
                    }
                    r.code == 403 -> { Prefs.log(this, "Server says 403: wrong bridge secret"); Thread.sleep(30000) }
                    else -> { Prefs.log(this, "Poll failed: ${r.code} ${r.body.take(60)}"); Thread.sleep(10000) }
                }
                Thread.sleep(if (gotOrder) 2000 else 5000)
            } catch (e: InterruptedException) {
                break
            } catch (e: Exception) {
                Prefs.log(this, "Loop error: ${e.message}")
                try { Thread.sleep(10000) } catch (_: InterruptedException) { break }
            }
        }
    }

    private fun handle(o: JSONObject) {
        val ref = o.optString("orderRef")
        val ussd = o.optString("ussd")
        Prefs.log(this, "Order $ref: ${o.optString("bundle")} -> ${o.optString("phone")}")
        if (ref.isEmpty()) return

        val prefix = Prefs.prefix(this)
        val shapeOk = Regex("^\\*[0-9*#]*#$").matches(ussd)
        if (!shapeOk || (prefix.isNotEmpty() && !ussd.startsWith(prefix))) {
            Prefs.log(this, "Refused code (does not look like an allowed USSD code)")
            report(ref, false, "Phone refused to dial: code not allowed")
            return
        }
        if (Prefs.wasDialed(this, ref)) {
            report(ref, false, "Already dialed once by the phone. Check the line, then deliver manually if needed")
            return
        }

        Prefs.markDialed(this, ref)
        when (val res = Ussd.dial(this, ussd)) {
            is UssdResult.Reply -> {
                val ok = !Ussd.looksFailed(res.text)
                Prefs.log(this, "USSD reply (${if (ok) "OK" else "FAILED"}): ${res.text.take(150)}")
                report(ref, ok, res.text)
            }
            is UssdResult.Failed -> {
                // The request was not processed, so a retry is safe.
                Prefs.unmarkDialed(this, ref)
                Prefs.log(this, "USSD failed to send, code ${res.code}")
                report(ref, false, "USSD request failed, code ${res.code}")
            }
            is UssdResult.Denied -> {
                Prefs.unmarkDialed(this, ref)
                Prefs.log(this, res.why)
                report(ref, false, res.why)
            }
            UssdResult.Timeout -> {
                Prefs.log(this, "No USSD reply in 45s")
                report(ref, false, "No USSD reply in 45s. Check the line before retrying by hand")
            }
        }
    }

    private fun report(ref: String, ok: Boolean, msg: String) {
        val body = JSONObject().put("orderRef", ref).put("ok", ok).put("message", msg.take(250)).toString()
        Queue.add(this, "/api/bridge/result", body)
        Queue.flush(this)
    }
}
