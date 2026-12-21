package com.obedtech.bingwabridge

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL

object Api {
    data class Resp(val code: Int, val body: String)

    /** code = -1 means the network call itself failed. */
    fun request(c: Context, method: String, path: String, json: String?): Resp {
        val base = Prefs.baseUrl(c).trim().trimEnd('/')
        if (!base.startsWith("https://")) return Resp(-1, "Site URL must start with https://")
        return try {
            val conn = URL(base + path).openConnection() as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("Authorization", "Bearer " + Prefs.secret(c))
            conn.setRequestProperty("Accept", "application/json")
            if (json != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            conn.disconnect()
            Resp(code, body)
        } catch (e: Exception) {
            Resp(-1, e.message ?: e.javaClass.simpleName)
        }
    }
}
