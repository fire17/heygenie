package com.fire17.genie

import android.content.Context
import android.graphics.Color
import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest

   
                                                                                              
                                                              
  
                                                                                            
                                                                                               
                                                                               
  
                                                                                             
                                       
   
object ConnectionKey {

    const val PREFIX = "genie1:"
    private const val VAULT_NAME = "genie-key"
    private const val PREFS = "genie.key"
    private const val K_SPEAK = "speakReplies"
    private const val K_WA_MANUAL = "waManual"
    private const val K_CONFIG_AT = "cfgAt"
    private const val K_OPEN = "o"

                                                                                             
    class Key(
        val raw: String,
        val kid: String,
        val name: String,
        val emoji: String,
        val color: String,
        val host: String,
        val relay: String?,
        val alpn: String,
        val secret: String,
        val target: String,
        val voiceMode: String,
        val voiceUrl: String?,
        val claimDeadline: Long,
        val label: String?,
                                                                                                             
        val whatsapp: String?,
                                                                                                                    
        val open: JSONObject? = null,
    ) {
        val colorInt: Int get() = try { Color.parseColor(color) } catch (_: Throwable) { Ui.GOLD }
        fun expired(nowSec: Long = System.currentTimeMillis() / 1000) = claimDeadline in 1 until nowSec
    }

                                                                            
    sealed class Parsed {
        class Ok(val key: Key) : Parsed()
        class Bad(val why: String) : Parsed()
    }

    private val ZERO_WIDTH = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\uFEFF\\s]")
    private val HEX8 = Regex("^[0-9a-f]{8}$")
    private val HEX64 = Regex("^[0-9a-fA-F]{64}$")
    private val COLOR = Regex("^#[0-9a-fA-F]{6}$")
    private val B64U43 = Regex("^[A-Za-z0-9_-]{43}$")

    fun parse(text: String?): Parsed {
        val bad = Parsed.Bad("המפתח לא תקין")
        val t = (text ?: "").replace(ZERO_WIDTH, "")
        if (Regex("^genie[2-9][0-9]*:").containsMatchIn(t)) return Parsed.Bad("צריך לעדכן את ג'יני")
        if (!t.startsWith(PREFIX)) return bad
        val o = try {
            val body = t.removePrefix(PREFIX).trimEnd('=')
            JSONObject(String(Base64.decode(body, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), Charsets.UTF_8))
        } catch (_: Throwable) { return bad }
        fun str(k: String) = o.optString(k, "").takeIf { o.has(k) && !o.isNull(k) }
        val k = str("k"); val n = str("n"); val e = str("e"); val c = str("c"); val h = str("h")
        val a = str("a"); val s = str("s"); val tg = str("t"); val vm = str("vm")
        if (o.optInt("v", -1) != 1) return bad
        if (k == null || !HEX8.matches(k)) return bad
        if (n.isNullOrBlank() || e.isNullOrBlank()) return bad
        if (c == null || !COLOR.matches(c)) return bad
        if (h == null || !HEX64.matches(h)) return bad
        if (a.isNullOrBlank() || tg.isNullOrBlank()) return bad
        if (s == null || !B64U43.matches(s)) return bad
        if (vm !in setOf("proxy", "ticket", "none")) return bad
        if (!o.has("x")) return bad
        val wa = str("w")?.filter { it.isDigit() }?.takeIf { it.length in 7..15 }
        return Parsed.Ok(
            Key(t, k, n, e, c, h.lowercase(), str("r"), a, s, tg, vm!!, str("vu"),
                o.optLong("x", 0), str("l"), wa, openTarget(o.optJSONObject("o"))),
        )
    }

                                                                                   
    fun install(ctx: Context, key: Key): Boolean {
        if (!Vault.put(ctx, VAULT_NAME, key.raw)) return false
        prefs(ctx).edit()
            .putString("k", key.kid).putString("n", key.name).putString("e", key.emoji)
            .putString("c", key.color).putString("h", key.host).putString("r", key.relay)
            .putString("a", key.alpn).putString("t", key.target).putString("vm", key.voiceMode)
            .putString("vu", key.voiceUrl).putLong("x", key.claimDeadline)
            .putString("l", key.label).putString("w", key.whatsapp)
            .putString(K_OPEN, key.open?.toString())
            .apply()
        return true
    }

                                                                                             
    fun remove(ctx: Context) {
        Vault.clear(ctx, VAULT_NAME)
        val keep = prefs(ctx).all.filterKeys { it == K_SPEAK || it == K_WA_MANUAL }
        prefs(ctx).edit().clear().apply {
            keep.forEach { (k, v) -> if (v is Boolean) putBoolean(k, v) else putString(k, v as String?) }
        }.apply()
    }

    fun installed(ctx: Context) = prefs(ctx).getString("k", null) != null

       
                                                                                                                     
                                                                                                        
                                                                                                          
       
    private val INVITE = Regex("^https://chat\\.whatsapp\\.com/[A-Za-z0-9]{10,40}$")

       
                                                                                                       
                                                                                                     
                                                                                                          
       
    fun openTarget(o: JSONObject?): JSONObject? {
        o ?: return null
        return when (o.optString("open")) {
            "dm" -> o.optString("phone").filter { it.isDigit() }.takeIf { it.length in 7..15 }
                ?.let { JSONObject().put("open", "dm").put("phone", it) }
            "group" -> o.optString("invite").trim().takeIf { INVITE.matches(it) }
                ?.let { JSONObject().put("open", "group").put("invite", it) }
            else -> null
        }
    }

                                                                                                                
    fun openTo(ctx: Context): JSONObject? =
        prefs(ctx).getString(K_OPEN, null)?.let { try { openTarget(JSONObject(it)) } catch (_: Throwable) { null } }
            ?: whatsappNumber(ctx)?.let { JSONObject().put("open", "dm").put("phone", it) }

                                                                                            
    fun openUri(ctx: Context): String? = openTo(ctx)?.let {
        if (it.optString("open") == "group") it.optString("invite") else "https://wa.me/" + it.optString("phone")
    }

    fun applyConfig(ctx: Context, cmd: JSONObject): JSONObject {
        fun str(k: String) = cmd.optString(k, "").trim().takeIf { cmd.has(k) && !cmd.isNull(k) && it.isNotEmpty() }
        val e = prefs(ctx).edit()
        val set = org.json.JSONArray()
        str("name")?.takeIf { it.length <= 40 }?.let { e.putString("n", it); set.put("name") }
        str("emoji")?.takeIf { it.length <= 16 }?.let { e.putString("e", it); set.put("emoji") }
        str("whatsapp")?.filter { it.isDigit() }?.takeIf { it.length in 7..15 }?.let { e.putString("w", it); set.put("whatsapp") }
        openTarget(cmd.optJSONObject("open"))?.let { e.putString(K_OPEN, it.toString()); set.put("open") }
        str("target")?.takeIf { it.length <= 80 }?.let { e.putString("t", it); set.put("target") }
                                                                                                                 
        realtimeList(cmd.optJSONArray("realtime_models"))?.let { e.putString(K_RT_MODELS, it.toString()); set.put("realtime_models") }
        e.putLong(K_CONFIG_AT, System.currentTimeMillis()).apply()
        return JSONObject().put("ok", true).put("set", set)
    }

    private const val K_RT_MODELS = "rtModels"
    private val RT_MODEL = Regex("^gpt-realtime[a-z0-9.\\-]{0,40}$")

                                                                                                                       
    fun realtimeList(a: org.json.JSONArray?): org.json.JSONArray? {
        a ?: return null
        val out = (0 until a.length()).map { a.optString(it).trim() }.filter { RT_MODEL.matches(it) }.distinct().take(12)
        return if (out.isEmpty()) null else org.json.JSONArray(out)
    }

                                                                                    
    fun realtimeModels(ctx: Context): List<String> = try {
        prefs(ctx).getString(K_RT_MODELS, null)?.let { s -> realtimeList(org.json.JSONArray(s))?.let { a -> (0 until a.length()).map { a.getString(it) } } }
    } catch (_: Throwable) { null } ?: emptyList()

                                                                                                           
    fun disconnect(ctx: Context) = remove(ctx)

                                                                                                  
    fun configured(ctx: Context) = prefs(ctx).getLong(K_CONFIG_AT, 0L) > 0L

                                                                       
    fun rawKey(ctx: Context): String? = Vault.get(ctx, VAULT_NAME)

                                                                                        
    fun current(ctx: Context): Key? = (parse(rawKey(ctx)) as? Parsed.Ok)?.key

    fun kid(ctx: Context): String? = prefs(ctx).getString("k", null)
    fun genieName(ctx: Context): String = prefs(ctx).getString("n", null) ?: "ג'יני"
    fun genieEmoji(ctx: Context): String = prefs(ctx).getString("e", null) ?: "🧞"
    fun genieColor(ctx: Context): Int =
        prefs(ctx).getString("c", null)?.let { try { Color.parseColor(it) } catch (_: Throwable) { null } } ?: Ui.GOLD
    fun hostLabel(ctx: Context): String? = prefs(ctx).getString("l", null)
    fun target(ctx: Context): String? = prefs(ctx).getString("t", null)

                                             
    fun chip(ctx: Context): String = "→ ${genieName(ctx)}"

                                                                                                                          
    fun whatsappNumber(ctx: Context): String? =
        prefs(ctx).getString("w", null)?.takeIf { it.isNotBlank() }
            ?: prefs(ctx).getString(K_WA_MANUAL, null)?.takeIf { it.isNotBlank() }

    fun setWhatsappNumber(ctx: Context, number: String?) {
        val d = number?.filter { it.isDigit() }?.takeIf { it.length in 7..15 }
        prefs(ctx).edit().putString(K_WA_MANUAL, d).apply()
    }

                                                                                                          
    fun speakReplies(ctx: Context) = prefs(ctx).getBoolean(K_SPEAK, false)
    fun setSpeakReplies(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_SPEAK, on).apply()

       
                                                                                         
                                                                          
       
    fun checkCode(secret: String, phoneIdHex: String): String {
        val d = MessageDigest.getInstance("SHA-256")
            .digest("genie-check|$secret|${phoneIdHex.lowercase()}".toByteArray(Charsets.UTF_8))
        val alpha = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val bits = ((d[0].toInt() and 0xFF) shl 16) or ((d[1].toInt() and 0xFF) shl 8) or (d[2].toInt() and 0xFF)
        return (0 until 4).map { alpha[(bits shr (19 - 5 * it)) and 31] }.joinToString("")
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
