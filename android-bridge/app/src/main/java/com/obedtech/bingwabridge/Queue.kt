package com.obedtech.bingwabridge

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Messages for the server (forwarded SMS, delivery results) are kept here until the server accepts them. */
object Queue {
    @Synchronized
    fun add(c: Context, path: String, body: String) {
        val a = Prefs.getArr(c, "queue")
        a.put(JSONObject().put("p", path).put("b", body))
        Prefs.putArr(c, "queue", a)
    }

    fun size(c: Context): Int = Prefs.getArr(c, "queue").length()

    /** Returns true when the queue is empty afterwards. */
    @Synchronized
    fun flush(c: Context): Boolean {
        val arr = Prefs.getArr(c, "queue")
        if (arr.length() == 0) return true
        val keep = JSONArray()
        var blocked = false
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (blocked) { keep.put(o); continue }
            val path = o.getString("p")
            val r = Api.request(c, "POST", path, o.getString("b"))
            when {
                r.code in 200..299 -> Prefs.log(c, "Sent $path: ${r.body.take(100)}")
                r.code == 400 -> Prefs.log(c, "Server rejected $path (400), dropped")
                else -> {
                    blocked = true
                    keep.put(o)
                    val why = if (r.code == 403) "403 wrong secret?" else "${r.code} ${r.body.take(60)}"
                    Prefs.log(c, "Will retry $path ($why)")
                }
            }
        }
        Prefs.putArr(c, "queue", keep)
        return !blocked
    }
}
