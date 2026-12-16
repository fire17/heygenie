package com.fire17.genie

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.PowerManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

   
                                                                                                 
                                                                                                             
                                                                                                                                   
                                                                                                    
                                                                                                
                                                                                                    
                                                                                                               
   
object Ask {
    const val WINDOW_MS = 240_000L
    private const val PREFS = "genie-mode"
                                                                                                            
                                                                                                  
    private const val KEY_DIRECT = "direct_debug_v5"
    private const val KEY_DIRECT_OLD = "direct"
                                                                                                            
                                                                                                                       
                                                                                                          
    private const val KEY_STREAM = "stream_mode_0543"
    private val main = Handler(Looper.getMainLooper())
    private val rnd = SecureRandom()
    @Volatile var pendingId: String? = null
        private set
                                                                                                                  
    private val speakOnce = SpeakDedupe(30_000L)
    @Volatile private var pendingAt = 0L
    @Volatile private var appCtx: Context? = null

                                                                                                   
                                                                                
    private const val KEY_PREFS = "genie.key"
    private val WA_PKGS = listOf("com.whatsapp", "com.whatsapp.w4b")
    private fun keyPrefs(ctx: Context) = ctx.getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE)
    fun speakReplies(ctx: Context) = keyPrefs(ctx).getBoolean("speakReplies", false)

                                                                                                 
    const val TAIL_MS = 6_000L
    private val parts = mutableListOf<String>()
    @Volatile private var partialText = ""
    @Volatile private var wakeAt = 0L
    @Volatile private var talking = false
    private val WAKE = Regex(
        "(היי|הי|hey|hi|hay)?[\\s,.!?…]*(ג['׳’`]?י?ני|genie|jeannie|jeanie|jinny|jenny|ginny|djinni|gini)",
        RegexOption.IGNORE_CASE,
    )

                                                                             
    fun isWakeOnly(s: String) = WAKE.replace(s, "").none { it.isLetterOrDigit() }

    private fun joined() = synchronized(parts) { parts.joinToString(" ") }

                                                                           
    fun reset(ctx: Context) {
        appCtx = ctx.applicationContext
        synchronized(parts) { parts.clear() }
        partialText = ""; wakeAt = 0L; talking = false
        main.removeCallbacks(noTail)
    }

       
                                                                                                
                                                                                           
       
    fun speaking() {
        talking = true
        main.removeCallbacks(noTail)
    }

                                                                                                                
    fun quiet() {
        talking = false
        if (wakeAt != 0L) { main.removeCallbacks(noTail); main.postDelayed(noTail, TAIL_MS) }
    }

                                                                                                         
                                                                                                              
    @Volatile private var turnId: String? = null
    @Volatile private var partialAt = 0L
    @Volatile private var partialSent = ""
    const val PARTIAL_MS = 1_500L
                                                                                                             
    const val STAGE_TTL_MS = 20_000L

    private fun stage(role: String, id: String, text: String? = null) {
        val o = JSONObject().put("kind", "turn").put("role", role).put("id", id)
            .put("ts", System.currentTimeMillis()).put("ttl", STAGE_TTL_MS)
        if (text != null) o.put("text", text)
        Outbox.enqueue(o)
    }

                                                                                                                 
    fun begin(ctx: Context) {
        appCtx = ctx.applicationContext
        val id = "g%08x".format(rnd.nextInt())
        turnId = id; partialAt = 0L; partialSent = ""
        stage("listening", id)
    }

                                                                                                               
    fun partial(delta: String) {
        partialText += delta
        val h = (joined() + " " + partialText).trim()
        if (h.isNotEmpty()) VoiceService.publish(VoiceService.current.copy(heard = h))
        val id = turnId ?: return
        val now = System.currentTimeMillis()
        if (h.isNotEmpty() && h != partialSent && now - partialAt >= PARTIAL_MS) {
            partialAt = now; partialSent = h
            stage("partial", id, h)
        }
    }

       
                                                                                                    
                                                                                                 
       
    fun segment(ctx: Context, said: String): Boolean {
        appCtx = ctx.applicationContext
        partialText = ""
        said.trim().takeIf { it.isNotEmpty() }?.let { synchronized(parts) { parts += it } }
        val all = joined()
        if (all.isBlank()) return false
        if (isWakeOnly(all)) {
            if (wakeAt == 0L) {
                wakeAt = System.currentTimeMillis()
                if (!talking) { main.removeCallbacks(noTail); main.postDelayed(noTail, TAIL_MS) }
            }
            VoiceService.publish(VoiceService.State(VoiceService.Phase.LISTENING, heard = all))
            return false
        }
                                                                                                                          
                                                                                                                
        if (GeminiWidget.voice(ctx, all)) {
            reset(ctx)
            VoiceService.publish(VoiceService.State(VoiceService.Phase.ENDED, heard = all, note = "פותח את Gemini…"))
            val app = ctx.applicationContext
            main.post { Overlay.dismiss(app) }
            return true
        }
        reset(ctx)
        send(ctx, all)
        return true
    }

    private val noTail: Runnable = Runnable {
        val heard = joined()
        val app = appCtx
        synchronized(parts) { parts.clear() }; partialText = ""; wakeAt = 0L
                                                                                           
        VoiceService.publish(VoiceService.State(VoiceService.Phase.ERROR, heard = heard,
            note = "שמעתי רק \"היי ג׳יני\". לחץ על המיקרופון ואמור מה לשלוח."))
        app?.let { VoiceService.stop(it) }
    }

                                                                                                        
    fun migrate(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.contains(KEY_DIRECT_OLD)) p.edit().remove(KEY_DIRECT_OLD).apply()
                                                                                                             
        if (p.contains(KEY_DIRECT)) p.edit().remove(KEY_DIRECT).apply()
    }

       
                                                                                                                  
                                                                                                                      
                                                                                                                          
       
    fun direct(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_STREAM, false)
    fun setDirect(ctx: Context, on: Boolean) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_STREAM, on).apply()

    @Volatile private var lastText = ""
    @Volatile private var lastAt = 0L

                                                                                             
    fun send(ctx: Context, text: String) {
        val said = text.trim()
        appCtx = ctx.applicationContext
                                                                 
        if (said.isEmpty() || isWakeOnly(said)) {
            VoiceService.publish(VoiceService.State(VoiceService.Phase.ERROR, heard = said,
                note = "לא שמעתי בקשה. לחץ על המיקרופון ואמור מה לשלוח."))
            return
        }
        val now = System.currentTimeMillis()
                                                                                         
        if (said == lastText && now - lastAt < 30_000) {
            VoiceService.publish(VoiceService.State(VoiceService.Phase.SENT, heard = said, note = "כבר שלחתי את זה לג׳יני ✓"))
            main.removeCallbacks(handoff); main.postDelayed(handoff, HANDOFF_MS)
            return
        }
        lastText = said; lastAt = now
        val id = turnId ?: "g%08x".format(rnd.nextInt())                                        
        turnId = null
        pendingId = id
        pendingAt = now
        Outbox.enqueue(
            JSONObject().put("kind", "turn").put("role", "ask").put("text", said)
                .put("id", id).put("ts", now),
        )
        VoiceService.publish(VoiceService.State(VoiceService.Phase.SENDING, heard = said))
        earcon()
        if (speakReplies(ctx)) Speaker.warm(ctx)
        arm()
        main.removeCallbacks(handoff)
        main.removeCallbacks(notDrained); main.postDelayed(notDrained, DRAIN_WAIT_MS)
    }

    private const val HANDOFF_MS = 1_500L
    private const val DRAIN_WAIT_MS = 3_000L

                                                                                                     
    private val notDrained: Runnable = Runnable {
        val c = VoiceService.current
        if (c.phase != VoiceService.Phase.SENDING) return@Runnable
        VoiceService.publish(c.copy(note = "נשמר ✓ יגיע לג׳יני כשהמחשב יתחבר"))
        main.postDelayed(handoff, HANDOFF_MS)
    }

                                                                                          
    private val handoff: Runnable = Runnable {
        main.removeCallbacks(notDrained)
        val app = appCtx ?: return@Runnable
        val ph = VoiceService.current.phase
        if (ph == VoiceService.Phase.LISTENING || ph == VoiceService.Phase.CONNECTING) return@Runnable                 
                                                                                                                     
                                                                                                               
        if (!groupMode(app)) openWhatsApp(app)
        Overlay.dismiss(app)
    }

       
                                                                                                               
                                                                                                      
       
    fun openWhatsApp(app: Context): Boolean {
        val uri = ConnectionKey.openUri(app)
        val tries = mutableListOf<Intent>()
        if (uri != null) {
            val u = Uri.parse(uri)
            WA_PKGS.forEach { tries += Intent(Intent.ACTION_VIEW, u).setPackage(it) }
            tries += Intent(Intent.ACTION_VIEW, u)
        }
        WA_PKGS.forEach { tries += Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(it) }
        for (i in tries) {
            try { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: Throwable) {}
        }
        return false
    }

       
                                                                                                                 
                                                                                                                     
                                                                                                           
                                                                                                                         
                                                           
       
                                                                                                                 
    fun groupMode(ctx: Context): Boolean = try { ConnectionKey.openTo(ctx)?.optString("open") == "group" } catch (_: Throwable) { false }

                                                                                                                             
    const val GROUP_FIRST_MS = 300L

    fun openGroupFirst(app: Context): Boolean {
        val t = ConnectionKey.openTo(app) ?: return false
        if (t.optString("open") != "group") return false
        val u = Uri.parse(t.optString("invite").ifEmpty { return false })
        for (i in WA_PKGS.map { Intent(Intent.ACTION_VIEW, u).setPackage(it) } + Intent(Intent.ACTION_VIEW, u)) {
            try { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: Throwable) {}
        }
        return false
    }

                                                                    
    fun onDrained(arr: JSONArray) {
        val id = pendingId ?: return
        for (i in 0 until arr.length()) {
            if (arr.optJSONObject(i)?.optString("id") == id) {
                val c = VoiceService.current
                if (c.phase == VoiceService.Phase.SENDING) {
                    VoiceService.publish(c.copy(phase = VoiceService.Phase.SENT, note = "נשלח לג׳יני ✓"))
                    main.removeCallbacks(notDrained)
                    main.removeCallbacks(handoff); main.postDelayed(handoff, HANDOFF_MS)
                }
                return
            }
        }
    }

    private fun earcon() = try {
        android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 80).apply {
            startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 160)
            main.postDelayed({ release() }, 400)
        }; Unit
    } catch (_: Throwable) {}

    private fun arm() { main.removeCallbacks(expire); main.postDelayed(expire, WINDOW_MS) }


                                                                                                   
    private val expire: Runnable = Runnable {
        pendingId = null
        val c = VoiceService.current
        when (c.phase) {
            VoiceService.Phase.SENDING -> VoiceService.publish(VoiceService.State(VoiceService.Phase.ENDED, heard = c.heard,
                reply = "המחשב לא היה זמין. השאלה שמורה ותישלח כשיתחבר."))
            VoiceService.Phase.SENT -> VoiceService.publish(VoiceService.State(VoiceService.Phase.ENDED, heard = c.heard))
            else -> {}
        }
    }

       
                                                                                                     
                                                                                                     
       
    fun onSpeak(ctx: Context, cmd: JSONObject): JSONObject {
        val text = cmd.optString("text").trim()
        if (text.isEmpty()) return JSONObject().put("error", "empty text")
        val kind = cmd.optString("kind", "reply").ifBlank { "reply" }
        if (pendingId == null || System.currentTimeMillis() - pendingAt > WINDOW_MS)
            return JSONObject().put("ok", false).put("spoken", false).put("ignored", "no pending ask")
        if (kind != "reply" && kind != "edit")
            return JSONObject().put("ok", false).put("spoken", false).put("ignored", "kind $kind")
        val app = ctx.applicationContext
                                                                                                                 
        if (!speakOnce.first(SpeakDedupe.key(cmd.optString("ask"), cmd.optString("id"), text)))
            return JSONObject().put("ok", true).put("spoken", false).put("duplicate", true)
                                                                                                                   
        if (!speakReplies(app)) {
            val on = app.getSystemService(PowerManager::class.java)?.isInteractive == true
            if (on) main.post {
                                                                                                                 
                val ding = try { Ding.enabled(app) && android.provider.Settings.canDrawOverlays(app) &&
                    app.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked != true } catch (_: Throwable) { false }
                if (ding) Ding.stage(app, "info", "🧞 ג׳יני", text.take(400), GenieTheme.get(app).l("autoHideMs", 12_000L))
                else try { android.widget.Toast.makeText(app, "🧞 " + text.take(140), android.widget.Toast.LENGTH_LONG).show() } catch (_: Throwable) {}
            }
            return JSONObject().put("ok", true).put("spoken", false).put("shown", on)
        }
                                                                                                                            
                                                                
        VoiceService.mouthSay(text.take(Mouth.MAX_SAY))?.let { return it.put("spoken", true).put("voice", "mouth") }
        val c = VoiceService.current
        val acc = if (c.phase == VoiceService.Phase.ANSWER && c.reply.isNotBlank()) c.reply + "\n\n" + text else text
        VoiceService.publish(VoiceService.State(VoiceService.Phase.ANSWER, heard = c.heard, reply = acc))
        show(app)
                                                                                                                         
                                                                          
        when (Cedar.say(app, text)) {
            Cedar.Said.CEDAR -> return JSONObject().put("ok", true).put("spoken", true).put("voice", "cedar")
                                                                                                                        
            Cedar.Said.QUEUED -> return JSONObject().put("ok", true).put("spoken", true).put("voice", "cedar").put("queued", true)
                                                                                                           
            Cedar.Said.STOPPED -> return JSONObject().put("ok", true).put("spoken", false).put("shown", true).put("stopped", true)
            Cedar.Said.FALLBACK -> {}
        }
        return if (Speaker.say(ctx, text)) JSONObject().put("ok", true).put("spoken", true).put("voice", "tts")
        else JSONObject().put("ok", true).put("spoken", false).put("shown", true).put("error", "tts unavailable")
    }

                                                                                                
    private fun show(app: Context) {
        if (AssistActivity.visible) return
        main.post {
            if (Overlay.visible || Overlay.show(app, "speak")) return@post
            if (!GenieInteractionService.showGenie("speak")) {
                try {
                    app.startActivity(
                        Intent(app, AssistActivity::class.java).putExtra("from", "speak")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    )
                } catch (_: Throwable) {}
            }
        }
    }
}

                                                                                                            
object Speaker {
    private var tts: TextToSpeech? = null
    private var latch: CountDownLatch? = null
    @Volatile private var ready = false
    private val pending = AtomicInteger(0)
    @Volatile private var quietUntil = 0L

                                                                                                                  
                                                                                                            
    val busy: Boolean get() = pending.get() > 0 || System.currentTimeMillis() < quietUntil || Cedar.busy

    fun warm(ctx: Context) { ensure(ctx) }

    @Synchronized
    private fun ensure(ctx: Context): CountDownLatch {
        latch?.let { if (tts != null) return it }
        val l = CountDownLatch(1)
        latch = l
        ready = false
        lateinit var engine: TextToSpeech
        engine = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                listOf(Locale("he", "IL"), Locale("iw", "IL"), Locale("he")).firstOrNull {
                    try { engine.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE } catch (_: Throwable) { false }
                }                                                                             
                engine.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                )
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) = done()
                    @Deprecated("") override fun onError(id: String?) = done()
                })
                ready = true
            }                                                                               
            l.countDown()
        }
        tts = engine
        return l
    }

                                                                                                  
    fun say(ctx: Context, text: String): Boolean {
        val l = ensure(ctx)
        if (!l.await(4, TimeUnit.SECONDS) || !ready) {
            synchronized(this) { try { tts?.shutdown() } catch (_: Throwable) {}; tts = null; latch = null }
            return false
        }
        val t = tts ?: return false
        pending.incrementAndGet()
        WakeService.hush()
        val r = try { t.speak(text, TextToSpeech.QUEUE_ADD, null, "genie-" + System.nanoTime()) } catch (_: Throwable) { TextToSpeech.ERROR }
        if (r != TextToSpeech.SUCCESS) { done(); return false }
        return true
    }

                                                                                   
    fun stop() {
        Cedar.stop()
        try { tts?.stop() } catch (_: Throwable) {}
        pending.set(0)
        quietUntil = System.currentTimeMillis() + 1_500
    }

    private fun done() {
        if (pending.decrementAndGet() <= 0) {
            pending.set(0)
            quietUntil = System.currentTimeMillis() + 1_500
        }
    }
}
