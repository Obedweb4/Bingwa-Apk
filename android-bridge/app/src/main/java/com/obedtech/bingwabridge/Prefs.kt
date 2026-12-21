package com.obedtech.bingwabridge

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** All settings and small persistent lists live here. The secret is never logged. */
object Prefs {
    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences("bridge", Context.MODE_PRIVATE)

    fun baseUrl(c: Context): String = sp(c).getString("url", "") ?: ""
    fun secret(c: Context): String = (sp(c).getString("secret", "") ?: "").filter { it.code in 33..126 }
    fun sender(c: Context): String = sp(c).getString("sender", "MPESA") ?: "MPESA"
    fun prefix(c: Context): String = sp(c).getString("prefix", "*180*") ?: "*180*"
    fun enabled(c: Context): Boolean = sp(c).getBoolean("enabled", false)

    fun save(c: Context, url: String, secret: String, sender: String, prefix: String) {
        sp(c).edit()
            .putString("url", url)
            .putString("secret", secret)
            .putString("sender", sender)
            .putString("prefix", prefix)
            .apply()
    }

    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("enabled", v).apply()

    @Synchronized
    fun getArr(c: Context, key: String): JSONArray =
        try { JSONArray(sp(c).getString(key, "[]")) } catch (e: Exception) { JSONArray() }

    @Synchronized
    fun putArr(c: Context, key: String, arr: JSONArray) {
        sp(c).edit().putString(key, arr.toString()).apply()
    }

    // Orders this phone has already dialed. Stops a retried order from being sent twice.
    @Synchronized
    fun wasDialed(c: Context, ref: String): Boolean {
        val a = getArr(c, "dialed")
        for (i in 0 until a.length()) if (a.optString(i) == ref) return true
        return false
    }

    @Synchronized
    fun markDialed(c: Context, ref: String) {
        val a = getArr(c, "dialed")
        a.put(ref)
        while (a.length() > 500) a.remove(0)
        putArr(c, "dialed", a)
    }

    @Synchronized
    fun unmarkDialed(c: Context, ref: String) {
        val a = getArr(c, "dialed")
        val n = JSONArray()
        for (i in 0 until a.length()) if (a.optString(i) != ref) n.put(a.optString(i))
        putArr(c, "dialed", n)
    }

    @Synchronized
    fun log(c: Context, msg: String) {
        val ts = SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(Date())
        val a = getArr(c, "log")
        a.put("$ts  $msg")
        while (a.length() > 60) a.remove(0)
        putArr(c, "log", a)
    }

    fun logText(c: Context): String {
        val a = getArr(c, "log")
        val sb = StringBuilder()
        for (i in a.length() - 1 downTo 0) sb.append(a.optString(i)).append('\n')
        return sb.toString()
    }
}
