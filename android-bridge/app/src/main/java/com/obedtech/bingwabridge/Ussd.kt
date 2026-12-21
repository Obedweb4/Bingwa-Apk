package com.obedtech.bingwabridge

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

sealed class UssdResult {
    data class Reply(val text: String) : UssdResult()
    data class Failed(val code: Int) : UssdResult()
    data class Denied(val why: String) : UssdResult()
    object Timeout : UssdResult()
}

object Ussd {
    private val failWords = listOf(
        "invalid", "not allowed", "insufficient", "failed", "unable", "error",
        "incorrect", "not eligible", "declined", "not registered", "cannot", "can't", "unsuccessful"
    )

    /** Reads the USSD reply text. Edit failWords once you have seen your real success and failure replies. */
    fun looksFailed(text: String): Boolean {
        val t = text.lowercase()
        return failWords.any { t.contains(it) }
    }

    fun dial(c: Context, code: String, timeoutMs: Long = 45000): UssdResult {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED)
            return UssdResult.Denied("Phone permission missing")
        val tm = c.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val latch = CountDownLatch(1)
        val out = AtomicReference<UssdResult?>(null)
        try {
            tm.sendUssdRequest(code, object : TelephonyManager.UssdResponseCallback() {
                override fun onReceiveUssdResponse(telephonyManager: TelephonyManager, request: String, response: CharSequence) {
                    out.set(UssdResult.Reply(response.toString())); latch.countDown()
                }
                override fun onReceiveUssdResponseFailed(telephonyManager: TelephonyManager, request: String, failureCode: Int) {
                    out.set(UssdResult.Failed(failureCode)); latch.countDown()
                }
            }, Handler(Looper.getMainLooper()))
        } catch (e: SecurityException) {
            return UssdResult.Denied("Not allowed to send USSD: ${e.message}")
        } catch (e: Exception) {
            return UssdResult.Denied("USSD error: ${e.message}")
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return out.get() ?: UssdResult.Timeout
    }
}
