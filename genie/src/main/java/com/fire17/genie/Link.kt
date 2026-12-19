package com.fire17.genie

import android.content.Context
import android.util.Log
import computer.iroh.Endpoint
import computer.iroh.EndpointOptions
import computer.iroh.presetN0
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

   
                                                                                         
                                                                                   
  
                                                                                           
                                                                                        
                                                                                          
                                                                                           
                         
  
                                                                                         
                                                                              
  
                                                                                      
   
object Link {
    private const val TAG = "GenieLink"
    val ALPN: ByteArray = "genie/1".toByteArray(Charsets.UTF_8)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var running = false
                                                                                                      
    private val sessions = java.util.concurrent.atomic.AtomicInteger(0)
    val connected: Boolean get() = sessions.get() > 0
    @Volatile var lastHeardAt = 0L
        private set
    @Volatile private var endpoint: Endpoint? = null
    @Volatile private var generation = 0

                                                                                                        
    fun restart(ctx: Context) {
        generation++
        try { endpoint?.let { e -> scope.launch { try { e.close() } catch (_: Throwable) {} } } } catch (_: Throwable) {}
        if (!running) start(ctx)
    }

    fun start(ctx: Context) {
        if (running) return
        running = true
        val app = ctx.applicationContext
        Outbox.attach(app)
        Devices.attach(app)
        scope.launch {
            while (running) {
                val id = Identity.loadOrCreate(app)                                                    
                val gen = generation
                try {
                    val ep = Endpoint.bind(
                        EndpointOptions(preset = presetN0(), secretKey = id.secretKeyBytes, alpns = listOf(ALPN)),
                    )
                    endpoint = ep
                    Log.i(TAG, "listening ${id.nodeId.take(8)}")
                    acceptLoop(app, ep, id.pairingSecret, gen)
                    try { ep.close() } catch (_: Throwable) {}
                } catch (t: Throwable) {
                    Log.w(TAG, "bind/accept failed: ${t.javaClass.simpleName}")
                }
                delay(3000)
            }
        }
    }

    private suspend fun acceptLoop(ctx: Context, ep: Endpoint, pairing: String, gen: Int) {
        while (running && gen == generation) {
            val inc = try { ep.acceptNext() } catch (_: Throwable) { delay(200); continue }
            if (inc == null) { delay(200); continue }
            scope.launch {
                var counted = false
                try {
                    val accepting = inc.accept()
                    if (!accepting.alpn().contentEquals(ALPN)) return@launch
                    val conn = accepting.connect()
                    val bi = conn.acceptBi()
                    val recv = bi.recv()
                    val send = bi.send()

                    suspend fun readFrame(): ByteArray {
                        val h = recv.readExact(4u)
                        val n = ((h[0].toInt() and 0xff) shl 24) or ((h[1].toInt() and 0xff) shl 16) or
                            ((h[2].toInt() and 0xff) shl 8) or (h[3].toInt() and 0xff)
                        return if (n <= 0) ByteArray(0) else recv.readExact(n.toUInt())
                    }
                    suspend fun writeJson(o: JSONObject) {
                        val payload = byteArrayOf(0) + o.toString().toByteArray()
                        val n = payload.size
                        send.writeAll(byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) + payload)
                    }

                                                                                                                    
                                                                                                                        
                                                                                                                      
                    val first = try { JSONObject(String(readFrame())) } catch (_: Throwable) { null }
                    if (first != null && !first.has("auth") && (first.has("device_pair") || first.has("device_auth"))) {
                        suspend fun readCapped(max: Int): ByteArray? {
                            val h = recv.readExact(4u)
                            val n = ((h[0].toInt() and 0xff) shl 24) or ((h[1].toInt() and 0xff) shl 16) or
                                ((h[2].toInt() and 0xff) shl 8) or (h[3].toInt() and 0xff)
                            if (n < 0 || n > max) return null
                            return if (n == 0) ByteArray(0) else recv.readExact(n.toUInt())
                        }
                        Devices.session(conn, Devices.phoneId(ctx), first, { m -> readCapped(m) }, { o -> writeJson(o) })
                        return@launch
                    }
                    val given = first?.optString("auth") ?: ""
                    if (given != pairing) {
                        writeJson(JSONObject().put("error", "auth"))
                        return@launch
                    }
                    sessions.incrementAndGet(); counted = true
                    lastHeardAt = System.currentTimeMillis()
                    writeJson(
                        JSONObject().put("ok", true).put("app", "genie")
                            .put("version", BuildConfig.VERSION_NAME)
                            .put("has_credential", CredentialPort.hasDurable(ctx))
                            .put("voice_mode", CredentialPort.voiceMode(ctx))                                    
                            .put("watch_voice", WatchBridge.status(ctx))                                        
                            .put("clipboard", ClipboardSync.status(ctx)),
                    )
                    while (running && gen == generation) {
                        val cmd = try { JSONObject(String(readFrame())) } catch (e: Throwable) {
                            if (e is org.json.JSONException) { writeJson(JSONObject().put("error", "bad json")); continue }
                            throw e
                        }
                        lastHeardAt = System.currentTimeMillis()
                        writeJson(run(ctx, cmd))
                    }
                } catch (t: Throwable) {
                    Log.d(TAG, "session ended: ${t.javaClass.simpleName}")
                } finally {
                    if (counted) sessions.decrementAndGet()
                }
            }
        }
    }

    private fun run(ctx: Context, cmd: JSONObject): JSONObject = when (cmd.optString("cmd")) {
        "ping" -> JSONObject().put("ok", true).put("call", VoiceService.live != null).put("mouth", VoiceService.mouthState() != null)
            .put("voice_mode", CredentialPort.voiceMode(ctx)).put("watch_voice", WatchBridge.status(ctx))
                                                                                                                        
                                                                                                                            
        "poll" -> JSONObject().put("requests", Outbox.drain().also { Ask.onDrained(it) })
                                                                                                                           
            .put("clipboard", (try { ClipboardSync.poll(ctx, journal = cmd.opt("journal").let { it is Int && it == 1 }) } catch (_: Throwable) { null }) ?: JSONObject.NULL)
            .put("journal", 1)
                                                                                                
        "clipboard_status" -> ClipboardSync.status(ctx)
        "clipboard_set" -> try { cmd.optJSONObject("clip")?.let { ClipboardSync.apply(ctx, it) }
            ?: JSONObject().put("ok", false).put("reason", "missing_clip") }
            catch (_: Throwable) { JSONObject().put("ok", false).put("reason", "store_unavailable") }                         
        "clipboard_ack" -> try { ClipboardSync.ack(ctx, cmd.optString("id"), cmd.opt("seq")) }
            catch (_: Throwable) { JSONObject().put("ok", false).put("reason", "store_unavailable") }                      
                                                                                              
        "speak" -> Ask.onSpeak(ctx, cmd)
                                                                                                                         
                                                                                                                         
                                                                                                            
        "mouth_say" -> Mouth.say(cmd)
        "mouth_context" -> Mouth.context(cmd)
        "mouth_state" -> Mouth.stateOf(ctx)
                                                                                      
        "secret" -> { CredentialPort.deliver(cmd); JSONObject().put("ok", true) }
                                                                                           
        "credential" -> {
            if (cmd.optString("error").isBlank()) CredentialPort.keep(ctx, cmd)
            if (cmd.has("seq")) CredentialPort.deliver(cmd)
            JSONObject().put("ok", true)
        }
        "forget_credential" -> { CredentialPort.forget(ctx); JSONObject().put("ok", true) }
                                                                                                                         
                                                                                                                     
                                                                                                         
        "voice" -> CredentialPort.voice(ctx, cmd)
                                                                                                                              
                                                                                                                        
        "watch_voice" -> WatchBridge.voice(ctx, cmd)
        "halo" -> HaloOverlay.command(ctx, cmd)
                                                                                         
                                                                                                                           
        "theme" -> GenieTheme.push(ctx, cmd)
                                                                                              
        "overlay" -> JSONObject().put("ok", Overlay.remote(ctx, cmd.optString("mode", "show")))
            .put("canDraw", android.provider.Settings.canDrawOverlays(ctx))
        "persona" -> { Persona.set(ctx, cmd.optString("text")); JSONObject().put("ok", true) }
                                                                                                      
        "config" -> ConnectionKey.applyConfig(ctx, cmd)
                                                                                                                         
                                                                                                                 
        "event" -> Ding.event(ctx, cmd)
                                                                                                                           
                                                                                                                      
        "approval" -> Approvals.offer(ctx, cmd)
        "approval_poll" -> Approvals.poll(cmd)
        "approval_result" -> Approvals.result(cmd)
                                                                                                                          
                                                                                                    
        "canvas" -> CanvasActivity.push(ctx, cmd)
        "canvas_poll" -> CanvasActivity.poll(cmd)
        "canvas_close" -> CanvasActivity.closeCmd(cmd)
        "canvas_list" -> CanvasActivity.list()
        else -> JSONObject().put("error", "unknown cmd ${cmd.optString("cmd")}")
    }
}

   
                                                                                           
                                                                          
   
object Outbox {
    private const val MAX_AGE_MS = 6L * 60 * 60 * 1000
    private val pending = mutableListOf<JSONObject>()
    @Volatile private var file: File? = null
                                                                                                                         
    @Volatile var lastDrainAt = 0L
        private set

    @Synchronized
    fun attach(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "outbox.json")
        file = f
        try {
            if (!f.exists()) return
            val arr = JSONArray(f.readText())
            val now = System.currentTimeMillis()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (now - o.optLong("seq") <= MAX_AGE_MS) pending.add(o)
            }
        } catch (_: Throwable) {}
    }

    @Synchronized
    fun enqueue(o: JSONObject) {
        if (!o.has("seq")) o.put("seq", System.currentTimeMillis())
        pending.add(o)
                                                                                              
        save()
    }

    @Synchronized
    fun drain(): JSONArray {
        val out = JSONArray()
        val now = System.currentTimeMillis()
        lastDrainAt = now
                                                                                                       
        pending.forEach { if (!it.has("ttl") || now - it.optLong("seq") <= it.optLong("ttl")) out.put(it) }
        pending.clear()
        save()
        return out
    }

    private fun save() {
        val f = file ?: return
        try { f.writeText(JSONArray().also { a -> pending.forEach { a.put(it) } }.toString()) } catch (_: Throwable) {}
    }
}
