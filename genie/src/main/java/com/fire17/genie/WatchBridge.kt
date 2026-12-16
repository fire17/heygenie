package com.fire17.genie

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import org.json.JSONObject
import java.util.concurrent.TimeUnit

   
                                                                                                                       
                                                                                                                        
                                                                                                                       
                                                                                                                   
                                                                                                                       
                                                                                                                
  
                                                                                                                        
                                                                                        
                                                              
   
object WatchBridge {
    private const val TAG = "GenieWatch"
    private const val ACCOUNT = "watch-voice.enc"
                                                                                                                 
    const val PATH = "/genie/watch-voice"

                                                         
    class Stored(val url: String, val key: String) {
        override fun toString() = "Stored(len ${key.length})"
    }

       
                                                                                                             
                                                                                                                        
                                                                                                                            
                                                                                                    
       
    fun voice(ctx: Context, cmd: JSONObject): JSONObject {
        val r = JSONObject()
        return when (cmd.optString("mode")) {
            "none" -> {
                Vault.clear(ctx, ACCOUNT)
                val n = nodes(ctx)
                val f = push(ctx, null)
                Log.i(TAG, "watch voice cleared (forwarded=$f, nodes=$n)")
                r.put("ok", true).put("mode", "none").put("forwarded", f).put("nodes", n)
            }
            "proxy" -> {
                val url = cmd.optString("url")
                val k = cmd.optString("key")
                val bad = CredentialPort.proxyCheck(url, k)
                val len = k.length
                when {
                    bad != null -> r.put("ok", false).put("reason", bad)
                    !Vault.put(ctx, ACCOUNT, JSONObject().put("url", url).put("key", k).toString()) ->
                        r.put("ok", false).put("reason", "store_unavailable")
                    else -> {
                        val n = nodes(ctx)
                        val f = push(ctx, Stored(url, k))
                        Log.i(TAG, "watch voice stored (len $len, forwarded=$f, nodes=$n)")
                        r.put("ok", true).put("mode", "proxy").put("forwarded", f).put("nodes", n)
                    }
                }
            }
            else -> r.put("ok", false).put("reason", "bad_mode")
        }
    }

                                                                                    
    fun stored(ctx: Context): Stored? {
        val o = try { JSONObject(Vault.get(ctx, ACCOUNT) ?: return null) } catch (_: Throwable) { return null }
        return Stored(o.optString("url"), o.optString("key")).takeIf { CredentialPort.proxyCheck(it.url, it.key) == null }
    }

                                                                    
    fun status(ctx: Context): String = if (stored(ctx) != null) "set" else "none"

       
                                                                                                                       
                                                                                                                       
                                                                           
       
    fun resync(ctx: Context) {
        val app = ctx.applicationContext
        Thread({
            val s = stored(app) ?: return@Thread
            val f = push(app, s)
            Log.i(TAG, "watch voice re-synced (forwarded=$f)")
        }, "genie-watch-resync").start()
    }

                                                                                         
    private fun push(ctx: Context, s: Stored?): Boolean = try {
        val req = PutDataMapRequest.create(PATH).apply {
            dataMap.putString("mode", if (s == null) "none" else "proxy")
            if (s != null) {
                dataMap.putString("url", s.url)
                dataMap.putString("key", s.key)
            }
            dataMap.putLong("at", System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()
        Tasks.await(Wearable.getDataClient(ctx).putDataItem(req), 4, TimeUnit.SECONDS)
        true
    } catch (t: Throwable) {
                                                                                                                            
        Log.w(TAG, "watch put failed: ${t.javaClass.simpleName}")
        false
    }

    private fun nodes(ctx: Context): Int = try {
        Tasks.await(Wearable.getNodeClient(ctx).connectedNodes, 3, TimeUnit.SECONDS).size
    } catch (_: Throwable) { 0 }
}
