package com.fire17.genie

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

   
                                                                                           
                                     
  
                                           
                                                                                             
                                                                                    
                                                                                         
                                                                              
  
                                                                               
                                                              
  
                                                                                                                 
                                                                                                                  
                                                                                                                     
                                                                                                          
   
object CredentialPort {
    private const val TAG = "GenieCred"
    private const val ACCOUNT = "credential.enc"
    private const val PROXY_ACCOUNT = "voice-proxy.enc"

                                                                                                           
    const val PROXY_URL = "wss://31-97-114-221.sslip.io/v1/realtime"
                                                                                                               
    private val APK_RE = Regex("apk_[A-Za-z0-9_\\-]{16,124}")
    private const val OPENAI_URL = "wss://api.openai.com/v1/realtime"

    class Refused(val sayable: String) : Exception(sayable)

                                                          
    class Proxy(val url: String, val key: String) {
        override fun toString() = "Proxy(len ${key.length})"
    }

                                                                                               
    class RealtimeTarget(val url: String, val bearer: String, val proxy: Boolean) {
        override fun toString() = "RealtimeTarget(proxy=$proxy)"
    }

                                                                                                                         
    fun proxyCheck(url: String, key: String): String? = when {
        url != PROXY_URL -> "bad_url"
        !APK_RE.matches(key) -> "bad_key"
        else -> null
    }

       
                                                                                                              
                                                                                   
       
    fun voice(ctx: Context, cmd: JSONObject): JSONObject {
        val r = JSONObject()
        return when (cmd.optString("mode")) {
            "none" -> { clearProxy(ctx); Log.i(TAG, "voice proxy cleared"); r.put("ok", true).put("mode", "none") }
            "proxy" -> {
                val url = cmd.optString("url")
                val k = cmd.optString("key")
                val bad = proxyCheck(url, k)
                val n = k.length
                when {
                    bad != null -> r.put("ok", false).put("reason", bad)
                    !Vault.put(ctx, PROXY_ACCOUNT, JSONObject().put("url", url).put("key", k).toString()) ->
                        r.put("ok", false).put("reason", "store_unavailable")
                    else -> { Log.i(TAG, "voice proxy stored (len $n)"); r.put("ok", true).put("mode", "proxy") }
                }
            }
            else -> r.put("ok", false).put("reason", "bad_mode")
        }
    }

                                                                                               
    fun proxy(ctx: Context): Proxy? {
        val o = try { JSONObject(Vault.get(ctx, PROXY_ACCOUNT) ?: return null) } catch (_: Throwable) { return null }
        val url = o.optString("url"); val k = o.optString("key")
        return if (proxyCheck(url, k) == null) Proxy(url, k) else null
    }

    fun clearProxy(ctx: Context) = Vault.clear(ctx, PROXY_ACCOUNT)

                                                                                                       
    fun voiceMode(ctx: Context): String = if (proxy(ctx) != null) "proxy" else "mac"

                                                                                                                    
    suspend fun realtime(ctx: Context, model: String): RealtimeTarget {
        proxy(ctx)?.let { return RealtimeTarget(it.url + "?model=" + model, it.key, true) }
        return RealtimeTarget("$OPENAI_URL?model=$model", mint(ctx, model), false)
    }

       
                                                                                                                        
                                                                                                                       
                                                                                                               
       
    fun proxyRefusal(ctx: Context, code: Int?): String? = when (code) {
        401 -> { clearProxy(ctx); "מפתח הקול בוטל — צריך מפתח חדש" }
        403 -> "השרת סירב לחיבור הקול"
        400, 426 -> "בקשת הקול לא תקינה — צריך לעדכן את ג׳יני"
        502, 503, 504 -> "השירות לא זמין כרגע, נסה שוב"
        else -> null
    }

    fun proxyRetryable(code: Int?) = code == 502 || code == 503 || code == 504

    private val waiting = mutableMapOf<Long, CompletableDeferred<JSONObject>>()

    private suspend fun ask(ctx: Context, request: JSONObject, timeoutMs: Long): JSONObject {
        Outbox.attach(ctx)
        val seq = System.currentTimeMillis()
        val gate = CompletableDeferred<JSONObject>()
        synchronized(this) { waiting[seq] = gate }
        Outbox.enqueue(request.put("seq", seq))
        val answer = withTimeoutOrNull(timeoutMs) { gate.await() }
        synchronized(this) { waiting.remove(seq) }
        return answer ?: throw Refused("המחשב של תמי לא ענה — ייתכן שהוא כבוי")
    }

    fun deliver(answer: JSONObject) {
        val gate = synchronized(this) { waiting.remove(answer.optLong("seq")) } ?: return
        gate.complete(answer)
    }

    fun keep(ctx: Context, answer: JSONObject) {
        val value = answer.optString("value")
        if (value.isBlank()) return
        Vault.put(
            ctx, ACCOUNT,
            JSONObject().put("value", value).put("expires_at", answer.optLong("expires_at")).toString(),
        )
        Log.i(TAG, "durable credential stored (len ${value.length}, expires ${answer.optLong("expires_at")})")
    }

    fun forget(ctx: Context) = Vault.clear(ctx, ACCOUNT)

    fun hasDurable(ctx: Context): Boolean = account(ctx) != null

                                                                                
    fun durableExpiry(ctx: Context): Long = try {
        JSONObject(Vault.get(ctx, ACCOUNT) ?: "{}").optLong("expires_at")
    } catch (_: Throwable) { 0L }

    private fun account(ctx: Context): String? {
        val o = try { JSONObject(Vault.get(ctx, ACCOUNT) ?: return null) } catch (_: Throwable) { return null }
        val exp = o.optLong("expires_at")
        if (exp > 0 && exp * 1000L <= System.currentTimeMillis()) {
            Vault.clear(ctx, ACCOUNT)
            return null
        }
        return o.optString("value").takeIf { it.isNotBlank() }
    }

    @Volatile private var rejected = false

    private fun mintHere(token: String, model: String): String? = try {
        val c = (java.net.URL("https://api.openai.com/v1/realtime/client_secrets")
            .openConnection() as javax.net.ssl.HttpsURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            connectTimeout = 8_000
            readTimeout = 12_000
            doOutput = true
        }
        c.outputStream.use {
            it.write(
                JSONObject().put("session", JSONObject().put("type", "realtime").put("model", model))
                    .toString().toByteArray(),
            )
        }
        if (c.responseCode in 200..299) {
            JSONObject(c.inputStream.bufferedReader().readText()).optString("value").takeIf { it.isNotBlank() }
        } else {
            if (c.responseCode == 401 || c.responseCode == 403) rejected = true
            null
        }
    } catch (_: Throwable) {
        null
    }

    suspend fun mint(ctx: Context, model: String): String {
        account(ctx)?.let { token ->
            withContext(Dispatchers.IO) { mintHere(token, model) }?.let { return it }
            if (rejected) { rejected = false; forget(ctx) }
        }
        val durable = try { ask(ctx, JSONObject().put("kind", "credential"), 12_000) } catch (_: Throwable) { null }
        if (durable != null && durable.optString("value").isNotBlank() && durable.optString("error").isBlank()) {
            keep(ctx, durable)
            account(ctx)?.let { token ->
                withContext(Dispatchers.IO) { mintHere(token, model) }?.let { return it }
            }
        }
        val answer = ask(ctx, JSONObject().put("kind", "mint_secret").put("model", model), 25_000)
        answer.optString("error").takeIf { it.isNotBlank() }?.let { throw Refused(it) }
        return answer.optString("value").takeIf { it.isNotBlank() }
            ?: throw Refused("המחשב שלח אישור ריק")
    }
}
