package com.fire17.genie.watch

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

   
                                                                                                               
                                                                                                                  
                                                                 
  
                                                                                                                   
                                                                                                                 
                                                                                                              
                                                                                                
   
class Talk(ctx: Context, private val onState: (Talk.State) -> Unit) {

    enum class Phase { IDLE, CONNECTING, LISTENING, SPEAKING, ERROR }

    data class State(val phase: Phase, val reply: String = "", val note: String = "")

    private val app = ctx.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val client = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    @Volatile private var socket: WebSocket? = null
    @Volatile private var mic: AudioRecord? = null
    @Volatile private var speaker: AudioTrack? = null
    @Volatile private var open = false                                                   
    @Volatile private var ready = false                                                         
    @Volatile private var gen = 0                                                                                 
    @Volatile private var retries = 0
    @Volatile private var lastActivity = 0L
    @Volatile private var audibleUntil = 0L
    @Volatile private var inSpeech = false
    private val reply = StringBuilder()

                                                                                                        
    @Volatile var level = 0f
        private set
    @Volatile var state = State(Phase.IDLE)
        private set
    val live: Boolean get() = open

    private fun publish(s: State) {
        state = s
        main.post { onState(s) }
    }

                                                                                      

                                                                                     
    fun start() {
        if (open) return
        if (WatchKey.get(app) == null) { publish(State(Phase.ERROR, note = NO_KEY)); return }
        open = true
        retries = 0
        lastActivity = System.currentTimeMillis()
        publish(State(Phase.CONNECTING))
        connect()
        main.postDelayed(idle, 2_000)
    }

                                                                                                                              
    fun stop(note: String? = null) {
        val was = open
        open = false
        ready = false
        gen++
        main.removeCallbacks(idle)
        try { socket?.close(1000, "done") } catch (_: Throwable) {}
        socket = null
        releaseAudio()
        if (note != null) publish(State(Phase.ERROR, reply = state.reply, note = note))
        else if (was) publish(State(Phase.IDLE, reply = state.reply))
    }

    private fun connect() {
        val k = WatchKey.get(app) ?: return stop(NO_KEY)
        ready = false
        val g = ++gen
        val request = Request.Builder()
            .url(k.url + "?model=" + MODEL)
            .header("Authorization", "Bearer " + k.key)
            .build()
        socket = client.newWebSocket(request, Ears(g))
    }

                                                                                                                      
    private fun reconnect(why: String): Boolean {
        if (!open || retries >= MAX_RETRIES) return false
        retries++
        Log.i(TAG, "reconnect ($why, $retries)")
        gen++
        val old = socket
        socket = null; ready = false
        try { old?.close(1000, "rebuild") } catch (_: Throwable) {}
        publish(State(Phase.CONNECTING, reply = state.reply))
        main.postDelayed({ if (open) connect() }, 800L * retries)
        return true
    }

    private val idle = object : Runnable {
        override fun run() {
            if (!open) return
            val quietFor = System.currentTimeMillis() - maxOf(lastActivity, audibleUntil)
            if (!inSpeech && quietFor > IDLE_MS) {
                Log.i(TAG, "idle — ending the conversation")
                stop()
                return
            }
            main.postDelayed(this, 2_000)
        }
    }

                                                                                    

    private inner class Ears(private val g: Int) : WebSocketListener() {
        override fun onOpen(ws: WebSocket, response: Response) {
            if (g != gen) return
            ws.send(sessionUpdate().toString())
        }

        override fun onMessage(ws: WebSocket, text: String) {
            if (g != gen || !open) return
            val e = try { JSONObject(text) } catch (_: Throwable) { return }
            when (e.optString("type")) {
                "session.updated" -> {
                    if (ready) return
                    ready = true
                    retries = 0
                    lastActivity = System.currentTimeMillis()
                    main.post { if (open) startMic() }
                    publish(State(Phase.LISTENING, reply = state.reply))
                }
                "input_audio_buffer.speech_started" -> {
                    lastActivity = System.currentTimeMillis()
                    inSpeech = true
                                                                                                    
                    if (System.currentTimeMillis() < audibleUntil) flushSpeaker()
                    publish(state.copy(phase = Phase.LISTENING))
                }
                "input_audio_buffer.speech_stopped" -> {
                    lastActivity = System.currentTimeMillis()
                    inSpeech = false
                }
                "response.created" -> synchronized(reply) { reply.setLength(0) }
                "response.output_audio.delta", "response.audio.delta" -> {
                    lastActivity = System.currentTimeMillis()
                    play(e.optString("delta"))
                    if (state.phase != Phase.SPEAKING) publish(state.copy(phase = Phase.SPEAKING))
                }
                "response.output_audio_transcript.delta", "response.audio_transcript.delta",
                "response.output_text.delta", "response.text.delta" -> {
                    val now = synchronized(reply) { reply.append(e.optString("delta")).toString() }
                    publish(state.copy(phase = Phase.SPEAKING, reply = now))
                }
                "response.output_audio_transcript.done", "response.audio_transcript.done",
                "response.output_text.done", "response.text.done" -> {
                    val said = e.optString("transcript").ifBlank { e.optString("text") }
                        .ifBlank { synchronized(reply) { reply.toString() } }.trim()
                    if (said.isNotEmpty()) publish(state.copy(reply = said))
                }
                "response.done" -> {
                    lastActivity = System.currentTimeMillis()
                                                                                     
                    val wait = maxOf(0L, audibleUntil - System.currentTimeMillis())
                    main.postDelayed({ if (open && state.phase == Phase.SPEAKING) publish(state.copy(phase = Phase.LISTENING)) }, wait)
                }
                "error" -> {
                    val msg = e.optJSONObject("error")?.optString("message").orEmpty()
                    Log.w(TAG, "server error: ${msg.take(160)}")
                    if (msg.contains("no active response", true) || msg.contains("active response", true)) return
                    if (!ready) main.post { stop(UNAVAILABLE) }
                }
            }
        }

        override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
            if (g != gen) return
            val code = response?.code
            Log.w(TAG, "socket failure: ${t.javaClass.simpleName} $code")
            main.post { failed(g, code, t) }
        }

                                                                                                                    
        override fun onClosing(ws: WebSocket, code: Int, reason: String) {
            if (g != gen) return
            main.post { if (open && g == gen && !(code == 1012 && reconnect("restart"))) stop(if (code == 1000) null else "החיבור נסגר") }
        }

        override fun onClosed(ws: WebSocket, code: Int, reason: String) {
            if (g != gen) return
            main.post { if (open && g == gen) stop() }
        }
    }

                                                                                                                      
    private fun failed(g: Int, code: Int?, t: Throwable) {
        if (!open || g != gen) return
        when (code) {
                                                                                                                      
                                                                                      
            401 -> { WatchKey.revoke(app); stop(REVOKED) }
            403 -> stop("השרת סירב לחיבור הקול")
            400, 426 -> stop("בקשת הקול לא תקינה — צריך לעדכן את ג׳יני")
            502, 503, 504 -> { if (!reconnect("down")) stop(UNAVAILABLE) }
            else -> {
                if (code == null && t is java.net.UnknownHostException) stop("אין חיבור לרשת")
                else if (!reconnect("drop")) stop("החיבור נותק. הקש כדי לנסות שוב.")
            }
        }
    }

    private fun sessionUpdate(): JSONObject {
        val input = JSONObject()
            .put("format", JSONObject().put("type", "audio/pcm").put("rate", RATE))
                                                                                                                              
            .put("noise_reduction", JSONObject().put("type", "far_field"))
            .put(
                "turn_detection",
                JSONObject().put("type", "server_vad")
                    .put("create_response", true)
                    .put("interrupt_response", true)
                    .put("threshold", 0.5)
                    .put("prefix_padding_ms", 300)
                    .put("silence_duration_ms", 1000),
            )
        val output = JSONObject()
            .put("voice", VOICE)
            .put("format", JSONObject().put("type", "audio/pcm").put("rate", RATE))
        val session = JSONObject()
            .put("type", "realtime")
            .put("output_modalities", JSONArray().put("audio"))
            .put("instructions", PERSONA)
            .put("audio", JSONObject().put("input", input).put("output", output))
        return JSONObject().put("type", "session.update").put("session", session)
    }

                                                                               

    private fun startMic() {
        if (mic != null || !open) return
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, FRAME * 8),
            )
        } catch (_: SecurityException) {
            stop(NO_MIC); return
        } catch (_: Throwable) {
            stop("לא הצלחתי לפתוח את המיקרופון"); return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            try { rec.release() } catch (_: Throwable) {}
            stop("המיקרופון תפוס או לא זמין"); return
        }
        mic = rec
        try {
            if (android.media.audiofx.AcousticEchoCanceler.isAvailable())
                android.media.audiofx.AcousticEchoCanceler.create(rec.audioSessionId)?.enabled = true
            if (android.media.audiofx.NoiseSuppressor.isAvailable())
                android.media.audiofx.NoiseSuppressor.create(rec.audioSessionId)?.enabled = true
        } catch (_: Throwable) {}
        openSpeaker()
        rec.startRecording()
        Thread({
            val buf = ByteArray(FRAME)
            while (mic === rec && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val n = try { rec.read(buf, 0, buf.size) } catch (_: Throwable) { -1 }
                if (n <= 0) { if (mic !== rec) break else continue }
                level = rms(buf, n)
                                                                                                           
                if (ready) socket?.send(JSONObject().put("type", "input_audio_buffer.append")
                    .put("audio", Base64.encodeToString(buf, 0, n, Base64.NO_WRAP)).toString())
            }
            level = 0f
        }, "genie-watch-mic").start()
    }

    private fun openSpeaker() {
        val am = app.getSystemService(AudioManager::class.java)
        try {
            am?.mode = AudioManager.MODE_IN_COMMUNICATION
                                                                                                                     
                                                                                     
            if (Build.VERSION.SDK_INT >= 31) {
                val cur = am?.communicationDevice?.type
                val bt = cur == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO || cur == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET
                if (!bt) am?.availableCommunicationDevices
                    ?.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let { am.setCommunicationDevice(it) }
            } else {
                @Suppress("DEPRECATION")
                am?.isSpeakerphoneOn = true
            }
        } catch (_: Throwable) {}
        val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        speaker = try {
            AudioTrack.Builder()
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
        } catch (t: Throwable) {
            Log.w(TAG, "speaker refused: ${t.javaClass.simpleName}"); null
        }
    }

                                                                                    
    private fun releaseAudio() {
        val m = mic
        mic = null
        try { m?.stop() } catch (_: Throwable) {}
        try { m?.release() } catch (_: Throwable) {}
        val s = speaker
        speaker = null
        try { s?.pause(); s?.flush(); s?.release() } catch (_: Throwable) {}
        level = 0f
        audibleUntil = 0L
        inSpeech = false
        val am = app.getSystemService(AudioManager::class.java) ?: return
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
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

                                         
    private fun rms(b: ByteArray, n: Int): Float {
        var acc = 0.0
        var i = 0
        while (i + 1 < n) {
            val v = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xFF)).toShort() / 32768.0
            acc += v * v; i += 2
        }
        return if (n < 2) 0f else Math.sqrt(acc / (n / 2)).toFloat()
    }

    companion object {
        private const val TAG = "GenieWatchTalk"
        const val MODEL = "gpt-realtime"
        private const val VOICE = "cedar"                              
        private const val RATE = 24_000
        private const val FRAME = 1920                                          
        const val IDLE_MS = 60_000L                                                                              
        private const val MAX_RETRIES = 2

        const val NO_KEY = "אין מפתח קול — שלח מהטלפון"
        const val REVOKED = "מפתח הקול בוטל"
        const val NO_MIC = "אין הרשאת מיקרופון"
        private const val UNAVAILABLE = "השירות לא זמין כרגע, נסה שוב"

                                                                                                                              
        const val PERSONA =
            "אתה ג'יני — עוזר קולי חם, חכם ומשעשע מעט, בשיחה חיה דרך שעון יד.\n" +
                "כללים:\n" +
                "- תשובות קצרות מאוד: משפט אחד או שניים. זה שעון — בלי רשימות ובלי הקדמות.\n" +
                "- ענה תמיד בשפה שבה פנו אליך — עברית לעברית, English to English; אם ערבבו, ענה בשפה העיקרית.\n" +
                "- פנה אל המשתמש באותה לשון (זכר או נקבה) שבה הוא מדבר על עצמו.\n" +
                "- אינך יכול לפעול: לא לשלוח הודעות, לא לפתוח אפליקציות, לא לגעת בשעון, בטלפון או במחשב. " +
                "לעולם אל תאמר או תרמוז שעשית משהו כזה.\n" +
                "- אל תמציא עובדות. אם אינך יודע — אמור זאת.\n" +
                "- אם לא שמעת טוב — בקש בקצרה שיחזור."
    }
}
