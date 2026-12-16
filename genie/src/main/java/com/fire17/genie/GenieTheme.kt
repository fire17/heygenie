package com.fire17.genie

import android.animation.TimeInterpolator
import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import org.json.JSONObject

   
                                                                                                   
                                                                                                
                                                                                                
                                   
   
object GenieTheme {
    private const val PREFS = "genie-theme"
    private const val KEY = "override"
    @Volatile private var cached: JSONObject? = null

    fun json(ctx: Context): JSONObject {
        cached?.let { return it }
        val base = try {
            JSONObject(ctx.assets.open("genie-theme.json").bufferedReader().use { it.readText() })
        } catch (_: Throwable) { JSONObject() }
        val o = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.let { try { JSONObject(it) } catch (_: Throwable) { null } }
        val merged = if (o != null) merge(base, o) else base
        cached = merged
        return merged
    }

    fun get(ctx: Context) = Th(json(ctx), ctx.resources.displayMetrics.density)

                                                                                                
    fun push(ctx: Context, cmd: JSONObject): JSONObject {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (cmd.optBoolean("reset")) {
            sp.edit().remove(KEY).apply()
        } else {
            val t = cmd.optJSONObject("theme") ?: return JSONObject().put("error", "theme must be an object")
            val prev = sp.getString(KEY, null)?.let { try { JSONObject(it) } catch (_: Throwable) { null } } ?: JSONObject()
            sp.edit().putString(KEY, merge(prev, t).toString()).apply()
        }
        cached = null
        Overlay.themeChanged(ctx.applicationContext)
        Ding.themeChanged(ctx.applicationContext)
        return JSONObject().put("ok", true).put("theme", json(ctx))
    }

    private fun merge(a: JSONObject, b: JSONObject): JSONObject {
        val r = JSONObject(a.toString())
        for (k in b.keys()) {
            val bv = b.get(k)
            val av = r.opt(k)
            r.put(k, if (av is JSONObject && bv is JSONObject) merge(av, bv) else bv)
        }
        return r
    }

                                                                                            
    fun dir(spec: String): Int? = when (spec.trim().lowercase()) {
        "ltr" -> View.LAYOUT_DIRECTION_LTR
        "rtl" -> View.LAYOUT_DIRECTION_RTL
        else -> null
    }

    fun curve(spec: String): TimeInterpolator {
        val s = spec.trim().lowercase()
        return when {
            s == "linear" -> LinearInterpolator()
            s == "decelerate" -> PathInterpolator(0f, 0f, 0f, 1f)
            s == "accelerate" -> PathInterpolator(0.3f, 0f, 1f, 1f)
            s == "overshoot" -> OvershootInterpolator(1.3f)
            s.startsWith("cubic(") -> {
                val n = s.removePrefix("cubic(").removeSuffix(")").split(",").mapNotNull { it.trim().toFloatOrNull() }
                if (n.size == 4) PathInterpolator(n[0], n[1], n[2], n[3]) else PathInterpolator(0.2f, 0f, 0f, 1f)
            }
            else -> PathInterpolator(0.2f, 0f, 0f, 1f)                
        }
    }
}

                                                                                                    
class Th(val j: JSONObject, val density: Float) {
    fun sec(n: String) = Th(j.optJSONObject(n) ?: JSONObject(), density)
    fun f(n: String, d: Float) = j.optDouble(n, d.toDouble()).toFloat().let { if (it.isNaN()) d else it }
    fun l(n: String, d: Long) = j.optLong(n, d)
    fun i(n: String, d: Int) = j.optInt(n, d)
    fun dp(n: String, d: Float) = f(n, d) * density
    fun s(n: String, d: String) = j.optString(n, d).ifEmpty { d }
    fun color(n: String, d: Int): Int = try { Color.parseColor(j.optString(n)) } catch (_: Throwable) { d }
                                                                            
    fun colorA(n: String, alphaKey: String, d: Int): Int {
        val c = color(n, d)
        val a = (Color.alpha(c) * f(alphaKey, 1f)).toInt().coerceIn(0, 255)
        return (c and 0x00FFFFFF) or (a shl 24)
    }
    fun colors(n: String, d: IntArray): IntArray = try {
        val a = j.optJSONArray(n) ?: return d
        val out = IntArray(a.length()) { Color.parseColor(a.getString(it)) }
        if (out.size >= 2) out else if (out.size == 1) intArrayOf(out[0], out[0]) else d
    } catch (_: Throwable) { d }
                                                                                                       
    fun floats(n: String, size: Int): FloatArray? = try {
        val a = j.optJSONArray(n)
        if (a == null || a.length() != size) null else FloatArray(size) { a.getDouble(it).toFloat() }
    } catch (_: Throwable) { null }
    fun curve(n: String, d: String) = GenieTheme.curve(s(n, d))
}
