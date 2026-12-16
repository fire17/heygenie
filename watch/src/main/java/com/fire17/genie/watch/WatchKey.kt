package com.fire17.genie.watch

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.security.MessageDigest

   
                                                                                                                        
                                                                                                                     
                                                                                                                     
                                                                                                                     
   
object WatchKey {
    private const val TAG = "GenieWatchKey"
    private const val ACCOUNT = "watch-voice.enc"
    private const val PREFS = "watch_key"

                                                                         
    const val PATH = "/genie/watch-voice"
                                                                                               
    const val PROXY_URL = "wss://31-97-114-221.sslip.io/v1/realtime"
                                                                                              
    private val APK_RE = Regex("apk_[A-Za-z0-9_\\-]{16,124}")

                                                                                        
    @Volatile var changed: (() -> Unit)? = null

    class Key(val url: String, val key: String) {
        override fun toString() = "Key(len ${key.length})"
    }

                                                                     
    fun check(url: String, key: String): String? = when {
        url != PROXY_URL -> "bad_url"
        !APK_RE.matches(key) -> "bad_key"
        else -> null
    }

       
                                                                                                                      
                                                                                                                       
                                                              
       
    fun decide(mode: String, url: String, key: String, revoked: String?): String = when (mode) {
        "none" -> "clear"
        "proxy" -> check(url, key) ?: if (revoked != null && sha256(key) == revoked) "revoked" else "store"
        else -> "bad_mode"
    }

    fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

                                                                                                         
    fun fromPhone(ctx: Context, mode: String, url: String, key: String): String {
        val revoked = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("revoked", null)
        val d = decide(mode, url, key, revoked).let { if (it == "store" && get(ctx)?.key == key) "same" else it }
        when (d) {
            "store" -> if (!Vault.put(ctx, ACCOUNT, JSONObject().put("url", url).put("key", key).toString())) return "store_unavailable"
            "clear" -> Vault.clear(ctx, ACCOUNT)
        }
        Log.i(TAG, "key from phone: $d")
        return d
    }

                                                                              
    fun get(ctx: Context): Key? {
        val o = try { JSONObject(Vault.get(ctx, ACCOUNT) ?: return null) } catch (_: Throwable) { return null }
        return Key(o.optString("url"), o.optString("key")).takeIf { check(it.url, it.key) == null }
    }

                                                                                                                      
    fun revoke(ctx: Context) {
        get(ctx)?.let { k -> ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("revoked", sha256(k.key)).apply() }
        Vault.clear(ctx, ACCOUNT)
        Log.i(TAG, "key revoked by the proxy (401), cleared")
        changed?.invoke()
    }
}
