package com.obedtech.bingwabridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import org.json.JSONObject

/** Forwards Till payment SMS (from the configured sender) to the server. The server ignores anything that is not a payment. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!Prefs.enabled(c) || Prefs.baseUrl(c).isBlank() || Prefs.secret(c).isEmpty()) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(i) ?: return
        if (msgs.isEmpty()) return

        val sender = msgs[0].originatingAddress ?: ""
        val want = Prefs.sender(c).trim()
        if (want.isNotEmpty() && !sender.equals(want, ignoreCase = true)) return

        val text = msgs.joinToString("") { it.messageBody ?: "" }
        Queue.add(c, "/api/bridge/sms", JSONObject().put("text", text).toString())
        Prefs.log(c, "SMS from $sender queued")

        val pending = goAsync()
        Thread {
            try { Queue.flush(c) } finally { pending.finish() }
        }.start()
    }
}
