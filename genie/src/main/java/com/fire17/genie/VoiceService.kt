package com.fire17.genie

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

   
                                                                                              
                                                                                      
                                                                                               
                                                     
                                                                                             
                       
                                                                                         
                                                                
                                                                                           
  
                                                                                        
                                                                       
  
                                                                                                                   
                                                                                                                   
                                                                                                                       
                                                                                                                     
                                                                                                                      
                                                                                                             
                                                      
   
class VoiceService : Service() {

    enum class Phase { CONNECTING, GREETING, LISTENING, THINKING, SPEAKING, ENDED, ERROR, SENDING, SENT, ANSWER }

    data class State(val phase: Phase, val reply: String = "", val heard: String = "", val note: String = "")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: WebSocket? = null
    private var mic: AudioRecord? = null
    private var speaker: AudioTrack? = null
    private var micJob: Job? = null
    @Volatile private var opening = false
    @Volatile private var greeted = false
    @Volatile private var reply = StringBuilder()
    @Volatile private var lastActivity = System.currentTimeMillis()
    @Volatile private var audibleUntil = 0L
                                                                                                        
    @Volatile private var askMode = true
    @Volatile private var asked = false
    @Volatile private var inSpeech = false
        set(v) { field = v; inSpeechNow = v }
                                                                           
    @Volatile private var model = MODEL
    @Volatile private var socketModel = ""                                                            
    @Volatile private var socketProxy = false                                                                     
    @Volatile private var linkUp: Boolean? = null                                                                     
    @Volatile private var gen = 0                                                                                
    @Volatile private var ready = false                                                        
    @Volatile private var sessionAt = 0L
    @Volatile private var rebuilding = false
    @Volatile private var stopping = false
    @Volatile private var failures = 0
    @Volatile private var responding = false
    @Volatile private var respSrc = "mouth"                                                                    
    @Volatile private var sayLine: String? = null
    private val says = ArrayDeque<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopping = true
            notifyForeground("סוגר…")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!notifyForeground("מתחבר…")) {
                                                                                               
                                                                                              
            publish(State(Phase.ERROR, note = "לא הצלחתי לפתוח את המיקרופון מעל המסך. פותח את ג׳יני…"))
            Overlay.micRefused(applicationContext)
            stopSelf()
            return START_NOT_STICKY
        }
        live = this
        if (opening) return START_NOT_STICKY
        opening = true
        askMode = !(intent?.getBooleanExtra(EXTRA_DIRECT, false) ?: false)
        model = if (askMode) MODEL else Mouth.model(this)
        if (!askMode) Mouth.newSession()
        publish(State(Phase.CONNECTING))
        scope.launch { connect() }
        scope.launch { idleWatch() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        opening = false
        stopping = true
        gen++
        if (!askMode && greeted) { Mouth.state("closed", model); Mouth.quiet() }
        synchronized(says) { says.clear() }
        try { socket?.close(1000, "done") } catch (_: Throwable) {}
        micJob?.cancel()
        try { mic?.stop(); mic?.release() } catch (_: Throwable) {}
        try { speaker?.pause(); speaker?.flush(); speaker?.release() } catch (_: Throwable) {}
        releaseRoute()
        scope.cancel()
        if (live === this) live = null
        level = 0f
        val last = current
                                                                                                     
        if (last.phase != Phase.ERROR && !asked) publish(State(Phase.ENDED, reply = last.reply, heard = last.heard))
        super.onDestroy()
    }

                                                                                 

    private suspend fun connect() {
        val m = model
                                                                                                                         
                                                                                                                       
        val target = try {
            CredentialPort.realtime(this, m)
        } catch (e: CredentialPort.Refused) {
            if (rebuilding && failures < MAX_REBUILDS) { rebuilding = false; reconnect("mint") } else fail(e.sayable)
            return
        } catch (t: Throwable) {
            if (rebuilding && failures < MAX_REBUILDS) { rebuilding = false; reconnect("mint") } else fail("לא הצלחתי להתחבר. נסה שוב בעוד רגע.")
            return
        }
        if (stopping) return
        val client = OkHttpClient.Builder()
            .pingInterval(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder()
            .url(target.url)
            .header("Authorization", "Bearer ${target.bearer}")
            .build()
        ready = false
        socketModel = m
        socketProxy = target.proxy
        val g = ++gen
        socket = client.newWebSocket(request, Ears(g))
    }

       
                                                                                                                     
                                                                                                                    
       
    private fun reconnect(why: String) {
        if (rebuilding || stopping) return
        rebuilding = true
        val planned = why == "cap" || why == "model"                                                        
        if (!planned) failures++
        Log.i(TAG, "mouth rebuild ($why, failures $failures)")
        Mouth.state("reconnecting", model, why)
        gen++
        val old = socket
        socket = null; ready = false; responding = false
        sayLine?.let { l -> synchronized(says) { says.addFirst(l) } }; sayLine = null
        try { old?.close(1000, "rebuild") } catch (_: Throwable) {}
        scope.launch {
            if (!planned) delay(1_000L * failures)
            if (!stopping) connect()
        }
    }

                                                                                                
    private fun lost(why: String): Boolean {
        if (askMode || !greeted || stopping || failures >= MAX_REBUILDS) return false
        rebuilding = false
        reconnect(why)
        return true
    }

    private fun fail(sayable: String) {
        Log.w(TAG, "fail: $sayable")
        publish(State(Phase.ERROR, note = sayable))
        Handler(Looper.getMainLooper()).post { stopSelf() }
    }

    private inner class Ears(private val g: Int) : WebSocketListener() {
        override fun onOpen(ws: WebSocket, response: Response) {
            if (g != gen) return
            ws.send(sessionUpdate().toString())
        }

        override fun onMessage(ws: WebSocket, text: String) {
            if (g != gen) return
            val e = try { JSONObject(text) } catch (_: Throwable) { return }
            when (e.optString("type")) {
                "session.updated" -> {
                    if (!greeted) {
                        greeted = true
                        ready = true
                        sessionAt = System.currentTimeMillis()
                        startMic()
                        lastActivity = System.currentTimeMillis()
                                                                                                                    
                        publish(State(Phase.LISTENING))
                        if (!askMode) { Mouth.state("open", socketModel); tellLink(ws, force = true); pumpSay() }
                    } else if (!askMode && !ready) {
                                                                                                                    
                        ready = true; rebuilding = false; failures = 0
                        sessionAt = System.currentTimeMillis()
                        Mouth.recap()?.let { ws.send(contextItem(it).toString()) }
                        tellLink(ws, force = true)
                        Mouth.state("reconnected", socketModel)
                        publish(current)                                                                 
                        pumpSay()
                    }
                                                                                                                      
                    if (!askMode && ready && socketModel != model) reconnect("model")
                }
                "input_audio_buffer.speech_started" -> {
                    lastActivity = System.currentTimeMillis()
                    inSpeech = true
                    if (askMode) Ask.speaking()
                                                                                                                      
                    if (!askMode && responding && respSrc == "say") sayLine = null
                                                                                            
                                                                           
                    if (System.currentTimeMillis() < audibleUntil) flushSpeaker()
                    publish(current.copy(phase = Phase.LISTENING))
                }
                "input_audio_buffer.speech_stopped" -> {
                    lastActivity = System.currentTimeMillis()
                    inSpeech = false
                    if (askMode) Ask.quiet()
                    publish(current.copy(phase = if (askMode) Phase.LISTENING else Phase.THINKING))
                }
                "conversation.item.input_audio_transcription.completed" -> {
                    val said = e.optString("transcript").trim()
                    if (askMode) {
                        if (said.isEmpty() || asked) return
                                                                                                      
                        if (Ask.segment(this@VoiceService, said)) {
                            asked = true
                            micJob?.cancel()
                            try { mic?.stop() } catch (_: Throwable) {}
                            Handler(Looper.getMainLooper()).post { stopSelf() }
                        }
                        return
                    }
                                                                                                                              
                    if (said.isNotEmpty()) {
                        publish(current.copy(heard = said))
                        Mouth.heard(said)
                    }
                }
                "conversation.item.input_audio_transcription.delta" ->
                    if (askMode && !asked) Ask.partial(e.optString("delta"))
                "conversation.item.input_audio_transcription.failed" ->
                    if (askMode && !asked) fail("לא הצלחתי להבין. לחץ \"דבר שוב\" ונסה שוב.")
                "response.created" -> {
                    reply = StringBuilder()
                    responding = true
                    respSrc = e.optJSONObject("response")?.optJSONObject("metadata")?.optString("src")?.takeIf { it.isNotBlank() } ?: "mouth"
                }
                "response.output_audio.delta", "response.audio.delta" -> {
                    lastActivity = System.currentTimeMillis()
                    play(e.optString("delta"))
                }
                "response.output_audio_transcript.delta", "response.audio_transcript.delta" -> {
                    reply.append(e.optString("delta"))
                                                                                                                              
                    val line = sayLine
                    if (respSrc == "say" && line != null && Cedar.offScript(line, reply.toString()) == true) offScriptSay(line)
                    else publish(current.copy(phase = Phase.SPEAKING, reply = reply.toString()))
                }
                "response.output_audio_transcript.done", "response.audio_transcript.done" -> {
                    val said = e.optString("transcript").ifBlank { reply.toString() }.trim()
                    if (said.isNotEmpty()) {
                        publish(current.copy(reply = said))
                        Mouth.spoke(said, respSrc)
                    }
                }
                "response.done" -> {
                    lastActivity = System.currentTimeMillis()
                    if (!askMode) {
                        responding = false
                        if (respSrc == "say") sayLine = null
                        relayCalls(ws, e.optJSONObject("response"))
                        pumpSay()
                    }
                    scope.launch {
                                                                                         
                        val wait = audibleUntil - System.currentTimeMillis()
                        if (wait > 0) delay(wait)
                        if (current.phase == Phase.SPEAKING || current.phase == Phase.GREETING ||
                            current.phase == Phase.THINKING) publish(current.copy(phase = Phase.LISTENING))
                    }
                }
                "error" -> {
                    val msg = e.optJSONObject("error")?.optString("message").orEmpty()
                    Log.w(TAG, "server error: ${msg.take(160)}")
                                                                                               
                    if (msg.contains("no active response", true)) return
                                                                                                                 
                    if (!askMode && msg.contains("active response", true)) {
                        sayLine?.let { l -> synchronized(says) { says.addFirst(l) } }; sayLine = null
                        return
                    }
                    if (!greeted) fail("השירות לא זמין כרגע. נסה שוב בעוד רגע.")
                }
            }
        }

        override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
            if (g != gen) return
            val code = response?.code
            Log.w(TAG, "socket failure: ${t.javaClass.simpleName} $code (proxy=$socketProxy)")
                                                                                                                       
            if (socketProxy) {
                val line = CredentialPort.proxyRefusal(this@VoiceService, code)                                     
                if (line != null) {
                    if (CredentialPort.proxyRetryable(code) && lost("drop")) return
                    fail(line)
                    return
                }
            } else if (code == 401 || code == 403) CredentialPort.forget(this@VoiceService)
            if (lost("drop")) return
            fail("החיבור נותק. לחץ \"דבר שוב\".")
        }

                                                                                                                    
                                                                                                                    
                                                                                     
        override fun onClosing(ws: WebSocket, code: Int, reason: String) {
            if (g != gen) return
            if (code == 1012) lost("restart")
        }

        override fun onClosed(ws: WebSocket, code: Int, reason: String) {
            if (g != gen) return
            if (code == 1012 && lost("restart")) return
            if (lost("closed")) return
            Handler(Looper.getMainLooper()).post { stopSelf() }
        }
    }

                                                                                          

    private fun contextItem(text: String) = JSONObject().put("type", "conversation.item.create").put("item", Cedar.item("system", text))

                                                                                                                           
    private fun pumpSay() {
        if (askMode || responding || !ready || rebuilding || stopping) return
        val ws = socket ?: return
        val line = synchronized(says) { says.removeFirstOrNull() } ?: return
        sayLine = line
        responding = true; respSrc = "say"
        ws.send(JSONObject().put("type", "conversation.item.create")
            .put("item", Cedar.item("system", Cedar.TAG_OPEN + line + Cedar.TAG_CLOSE)).toString())
        ws.send(JSONObject().put("type", "response.create").put("response", JSONObject()
            .put("instructions", Cedar.sayInstructions(line))
            .put("metadata", JSONObject().put("src", "say"))).toString())
        lastActivity = System.currentTimeMillis()
    }

                                                                                                                   
    private fun offScriptSay(line: String) {
        Log.w(TAG, "mouth off script: cut, TextToSpeech reads the line")
        sayLine = null
        respSrc = "offscript"
        try { socket?.send(JSONObject().put("type", "response.cancel").toString()) } catch (_: Throwable) {}
        flushSpeaker()
                                                                                                                          
        if (!CedarGuard.covered(line, reply.toString())) scope.launch { Speaker.say(this@VoiceService, line) }
    }

       
                                                                                                                         
                                                                                                                     
       
    private fun relayCalls(ws: WebSocket, r: JSONObject?) {
        val out = r?.optJSONArray("output") ?: return
        var calls = 0
        for (i in 0 until out.length()) {
            val it = out.optJSONObject(i) ?: continue
            if (it.optString("type") != "function_call") continue
            val callId = it.optString("call_id")
            val name = it.optString("name")
            val text = try { JSONObject(it.optString("arguments")).optString("text") } catch (_: Throwable) { "" }.trim()
            val ok = name == "relay" && text.isNotEmpty()
            if (ok) Mouth.tool(name, text.take(2_000), callId)
            ws.send(JSONObject().put("type", "conversation.item.create").put("item", JSONObject()
                .put("type", "function_call_output").put("call_id", callId)
                .put("output", JSONObject().put("ok", ok).put("note", if (ok) "queued for Genie, not yet delivered" else "unknown tool").toString())).toString())
            calls++
        }
        if (calls > 0 && r.optString("status") == "completed") {
            responding = true; respSrc = "mouth"
            ws.send(JSONObject().put("type", "response.create").toString())
        }
    }

    fun enqueueSay(text: String): JSONObject {
                                                                                                                            
        synchronized(says) { says.addLast(text) }
        pumpSay()
        return JSONObject().put("ok", true).put("open", true).put("queued", true).put("model", model).put("sid", Mouth.sid)
            .put("ready", ready)
    }

    fun addContext(text: String): JSONObject {
        Mouth.remember("[context] " + text.take(600))
        val ws = socket
        if (ws != null && ready) ws.send(contextItem("[CONTEXT] $text").toString())
        return JSONObject().put("ok", true).put("open", true).put("sent", ws != null && ready).put("sid", Mouth.sid)
    }

       
                                                                                                                  
                                                                                                                      
                                                                                       
       
    fun changeModel(m: String) {
        if (askMode || stopping || !Mouth.validModel(m) || m == model) return
        model = m
        if (ready && !rebuilding) reconnect("model")
        publish(current)
    }

       
                                                                                                                       
                                                                                                                            
       
    private fun tellLink(ws: WebSocket, force: Boolean = false) {
        val up = Mouth.macLive()
        if (!force && linkUp == up) return
        linkUp = up
        ws.send(contextItem(Mouth.linkContext(up)).toString())
    }

    fun stateJson(): JSONObject = JSONObject().put("open", true).put("streaming", true).put("model", model)
        .put("sid", Mouth.sid).put("ready", ready).put("since", sessionAt).put("queued", synchronized(says) { says.size })

    private suspend fun idleWatch() {
        while (scope.isActive) {
            delay(2_000)
            val now = System.currentTimeMillis()
            val quietFor = now - maxOf(lastActivity, audibleUntil)
                                                                                                                     
            if (!askMode && greeted && ready && !rebuilding && sessionAt > 0 && now - sessionAt > STREAM_CAP_MS &&
                ((!inSpeech && !responding && now > audibleUntil) || now - sessionAt > STREAM_CAP_HARD_MS)) reconnect("cap")
                                                                                                             
            if (!askMode && greeted && ready && !rebuilding && !responding) socket?.let { tellLink(it) }
                                                                                                                     
            if (greeted && !inSpeech && !asked && quietFor > (if (askMode) ASK_IDLE_MS else STREAM_IDLE_MS)) {
                Log.i(TAG, "idle — ending the call")
                Handler(Looper.getMainLooper()).post { stopSelf() }
                return
            }
        }
    }

                                                                               

    private fun startMic() {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, FRAME * 8),
            )
        } catch (_: SecurityException) {
            fail("אין הרשאת מיקרופון. פתח את ג'יני והפעל את המיקרופון.")
            return
        } catch (_: Throwable) {
            fail("לא הצלחתי לפתוח את המיקרופון.")
            return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            fail("המיקרופון תפוס או לא זמין.")
            return
        }
        mic = rec
        try {
            android.media.audiofx.AcousticEchoCanceler.create(rec.audioSessionId)?.enabled = true
            android.media.audiofx.NoiseSuppressor.create(rec.audioSessionId)?.enabled = true
        } catch (_: Throwable) {}
        rec.startRecording()
        openSpeaker()
        micJob = scope.launch {
            val buf = ByteArray(FRAME)
            while (mic?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                level = rms(buf, n)
                val b64 = Base64.encodeToString(buf.copyOf(n), Base64.NO_WRAP)
                                                                                                                       
                if (ready) socket?.send(JSONObject().put("type", "input_audio_buffer.append").put("audio", b64).toString())
            }
        }
    }

    private fun openSpeaker() {
        val am = getSystemService(AudioManager::class.java)
        try {
            am?.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= 31) {
                am?.availableCommunicationDevices
                    ?.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let { am.setCommunicationDevice(it) }
            } else {
                @Suppress("DEPRECATION")
                am?.isSpeakerphoneOn = true
            }
        } catch (_: Throwable) {}
        val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        speaker = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setBufferSizeInBytes(maxOf(min, FRAME * 16))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also { it.play() }
    }

    private fun releaseRoute() {
        val am = getSystemService(AudioManager::class.java) ?: return
        try {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            am.mode = AudioManager.MODE_NORMAL
        } catch (_: Throwable) {}
    }

    private fun play(b64: String) {
        if (b64.isEmpty()) return
        val pcm = try { Base64.decode(b64, Base64.DEFAULT) } catch (_: Throwable) { return }
        val ms = pcm.size * 1000L / (RATE * 2)
        audibleUntil = maxOf(audibleUntil, System.currentTimeMillis()) + ms
        try { speaker?.write(pcm, 0, pcm.size) } catch (_: Throwable) {}
    }

    private fun flushSpeaker() {
        try { speaker?.pause(); speaker?.flush(); speaker?.play() } catch (_: Throwable) {}
        audibleUntil = 0L
    }

                                                                                 

    private fun sessionUpdate(): JSONObject {
        val input = JSONObject()
            .put("format", JSONObject().put("type", "audio/pcm").put("rate", RATE))
            .put("noise_reduction", JSONObject().put("type", "far_field"))
            .put(
                "turn_detection",
                JSONObject().put("type", "server_vad")
                                                                                                         
                    .put("create_response", !askMode)
                    .put("interrupt_response", !askMode)
                    .put("threshold", 0.5)
                    .put("prefix_padding_ms", 300)
                                                                                                 
                                                                                             
                                                                                           
                    .put("silence_duration_ms", if (askMode) 1600 else 1200),
            )
            .put(
                "transcription",
                                                                                                     
                                                                                                    
                JSONObject().put("model", "gpt-4o-transcribe").put(
                    "prompt",
                                                                                                                       
                    "Conversational Hebrew and English, mixed freely within a sentence. " +
                        "The speaker is talking to his assistant, Genie, about software, " +
                        "apps, builds, agents and messages. " +
                        "Common words: ג'יני, היי ג'יני, תמי, וואטסאפ, בילד, סשן, סוכן, תודה, כן, לא, " +
                        "בבקשה, רגע, hey genie, WhatsApp, build, session, agent, send, open.",
                ),
            )
        val output = JSONObject()
            .put("voice", VOICE)
            .put("speed", 0.95)
            .put("format", JSONObject().put("type", "audio/pcm").put("rate", RATE))
        val session = JSONObject()
            .put("type", "realtime")
            .put("output_modalities", JSONArray().put("audio"))
                                                                                                            
            .put("instructions", (if (askMode) Persona.get(this) else Mouth.PERSONA) + LANG_RULE)
            .put("audio", JSONObject().put("input", input).put("output", output))
        if (!askMode) session.put("tools", Mouth.tools()).put("tool_choice", "auto")
        return JSONObject().put("type", "session.update").put("session", session)
    }

                                                                                    

                                                                                             
    private fun rms(b: ByteArray, n: Int): Float {
        var acc = 0.0
        var i = 0
        while (i + 1 < n) {
            val v = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xFF)).toShort() / 32768.0
            acc += v * v; i += 2
        }
        return if (n < 2) 0f else Math.sqrt(acc / (n / 2)).toFloat()
    }

    private fun notifyForeground(what: String): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "ג'יני — שיחה", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, AssistActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n: Notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("ג'יני מקשיב")
            .setContentText(what)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        return try {
            startForeground(11, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); true
        } catch (t: Throwable) {
            Log.w(TAG, "startForeground(mic) refused: ${t.javaClass.simpleName}"); false
        }
    }

    companion object {
        private const val TAG = "GenieVoice"
        const val STOP = "com.fire17.genie.STOP"
        private const val CHANNEL = "genie-voice"
        const val MODEL = "gpt-realtime"
        private const val VOICE = "cedar"
                                                                                          
                                                                                     
        private const val LANG_RULE =
            "\n- שפה: ענה בשפה שבה הוא דיבר — עברית לעברית, English to English; " +
                "אם ערבב, ענה בשפה העיקרית שלו. זה גובר על כל הוראה אחרת על שפה."
        private const val RATE = 24_000
        private const val FRAME = 1920                              
        private const val IDLE_END_MS = 45_000L                                                                
        private const val ASK_IDLE_MS = 20_000L
                                                                                                                       
        private const val STREAM_IDLE_MS = 10 * 60_000L
                                                                                                                          
        private const val STREAM_CAP_MS = 55 * 60_000L
        private const val STREAM_CAP_HARD_MS = 58 * 60_000L
        private const val MAX_REBUILDS = 4
        const val EXTRA_DIRECT = "direct"

        @Volatile var live: VoiceService? = null
            private set
        @Volatile var current: State = State(Phase.ENDED)
            private set
        @Volatile var listener: ((State) -> Unit)? = null
                                                                                            
        @Volatile var level = 0f
                                                                                                             
        @Volatile var inSpeechNow = false

        private val main = Handler(Looper.getMainLooper())

        fun publish(s: State) {
            current = s
            main.post { listener?.invoke(s); Overlay.render(s) }
        }

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, VoiceService::class.java).putExtra(EXTRA_DIRECT, Ask.direct(ctx)))
        }

        fun stop(ctx: Context) {
            if (live == null) return
            ctx.startService(Intent(ctx, VoiceService::class.java).setAction(STOP))
        }

                                                                                                                             
        fun mouthSay(text: String): JSONObject? = live?.takeIf { !it.askMode && it.greeted && !it.stopping }?.enqueueSay(text)

                                                                                                             
        fun mouthContext(text: String): JSONObject? = live?.takeIf { !it.askMode && it.greeted && !it.stopping }?.addContext(text)

        fun mouthState(): JSONObject? = live?.takeIf { !it.askMode && it.greeted && !it.stopping }?.stateJson()

                                                                                                       
        fun mouthModel(): String? = live?.takeIf { !it.askMode && !it.stopping }?.model

                                                                                             
        fun mouthSwitching(): Boolean = live?.let { !it.askMode && it.greeted && (it.rebuilding || it.socketModel != it.model) } ?: false

                                                                                                                  
        fun switchModel(m: String) { live?.takeIf { !it.askMode && !it.stopping }?.changeModel(m) }
    }
}
