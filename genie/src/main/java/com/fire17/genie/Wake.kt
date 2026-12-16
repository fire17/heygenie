package com.fire17.genie

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

   
                                            
  
                                                                                              
                                                                                         
                                                                                              
                                                                                   
  
                                                                                               
                                                                                            
                                                                            
   
object Wake {
                                                                                                          
                                                                                                          
                                                                                                             
    const val THRESHOLD = 0.10f
    const val BOOST = 2.0f
    fun threshold(ctx: Context) = try { GenieTheme.get(ctx).sec("wake").f("threshold", THRESHOLD) } catch (_: Throwable) { THRESHOLD }
    fun boost(ctx: Context) = try { GenieTheme.get(ctx).sec("wake").f("boost", BOOST) } catch (_: Throwable) { BOOST }
                                                                                            
    fun gain(ctx: Context) = try { GenieTheme.get(ctx).sec("wake").f("gain", 1f).coerceIn(0.25f, 8f) } catch (_: Throwable) { 1f }
                                                                                        
    const val COOLDOWN_MS = 8_000L

    private const val PREFS = "genie-wake"
    private const val KEY_ON = "on"

    fun enabled(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, true)                                                             

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        if (on) { clearOff(ctx); start(ctx, "toggle") } else ctx.stopService(Intent(ctx, WakeService::class.java))
    }

       
                                                                                                                  
                                                                                                                  
                                                                                                                    
       
    fun postOff(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(OFF_CH, "ג׳יני — האזנה כבויה", NotificationManager.IMPORTANCE_LOW))
        val on = PendingIntent.getForegroundService(
            ctx, 6, Intent(ctx, WakeService::class.java).setAction(WakeService.ACTION_ON),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            ctx, 7, Intent(ctx, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(ctx, OFF_CH)
            .setContentTitle("ההאזנה ל\"היי ג׳יני\" כבויה")
            .setContentText("עד שתחזיר אותה")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "הפעל", on).build())
            .build()
        try { nm.notify(OFF_ID, n) } catch (_: Throwable) {}
    }

    fun clearOff(ctx: Context) {
        try { ctx.getSystemService(NotificationManager::class.java)?.cancel(OFF_ID) } catch (_: Throwable) {}
    }

                                                                                   
    fun start(ctx: Context, why: String): Boolean {
        if (!enabled(ctx)) return false
        if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            nudge(ctx); return false
        }
        return try {
            ctx.startForegroundService(Intent(ctx, WakeService::class.java).putExtra("why", why))
            true
        } catch (t: Throwable) {
            Log.w(WakeService.TAG, "start refused ($why): ${t.javaClass.simpleName}")
            nudge(ctx); false
        }
    }

                                                                                                     
    fun nudge(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(NUDGE_CH, "ג׳יני — הפעלה", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, 3, Intent(ctx, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(ctx, NUDGE_CH)
            .setContentTitle("לחץ כדי להפעיל את ג׳יני")
            .setContentText("ההאזנה ל\"היי ג׳יני\" כבויה כרגע")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(NUDGE_ID, n) } catch (_: Throwable) {}
    }

    fun clearNudge(ctx: Context) {
        try { ctx.getSystemService(NotificationManager::class.java)?.cancel(NUDGE_ID) } catch (_: Throwable) {}
    }

    private const val NUDGE_CH = "genie-wake-nudge"
    private const val NUDGE_ID = 23
    private const val OFF_CH = "genie-wake-off"
    private const val OFF_ID = 24
}

class WakeService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null
    @Volatile private var mic: AudioRecord? = null
    @Volatile private var worker: Thread? = null
    @Volatile private var pausedUntil = 0L
    @Volatile private var cooldownUntil = 0L
    @Volatile private var silencedUntil = 0L
    @Volatile private var shownText = ""
    private var isFg = false
    private var am: AudioManager? = null

    private val recCb = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            val mine = mic?.audioSessionId ?: return
            val c = configs.firstOrNull { it.clientAudioSessionId == mine } ?: return
            if (c.isClientSilenced) {
                                                                                         
                Log.i(TAG, "silenced — backing off")
                silencedUntil = System.currentTimeMillis() + 5_000
                main.post { closeMic() }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            reconcile()
            main.postDelayed(this, 400)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        am = getSystemService(AudioManager::class.java)
        me = this
        try { am?.registerAudioRecordingCallback(recCb, main) } catch (_: Throwable) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> pausedUntil = System.currentTimeMillis() + PAUSE_MS
            ACTION_RESUME -> pausedUntil = 0L
            ACTION_OFF -> {
                                                                                                         
                Log.i(TAG, "off from the notification: stays off until he turns it back on")
                Wake.setEnabled(this, false)
                Wake.postOff(this)
                if (!isFg) foreground("ג׳יני כבוי")                                                               
                stopSelf(); return START_NOT_STICKY
            }
            ACTION_ON -> {
                Log.i(TAG, "on from the notification")
                Wake.setEnabled(this, true)                                                            
                pausedUntil = 0L
            }
        }
        if (intent?.action == ACTION_PAUSE || intent?.action == ACTION_RESUME) shownText = ""
        if (!isFg && !foreground()) { stopSelf(); return START_NOT_STICKY }
        if (!Wake.enabled(this)) { stopSelf(); return START_NOT_STICKY }
        Wake.clearNudge(this)
        running = true
        main.removeCallbacks(tick)
        main.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        if (me === this) me = null
        main.removeCallbacks(tick)
        closeMic()
        try { am?.unregisterAudioRecordingCallback(recCb) } catch (_: Throwable) {}
        try { stream?.release(); spotter?.release() } catch (_: Throwable) {}
        stream = null; spotter = null
        super.onDestroy()
    }

                                                                                          

    private fun busyReason(): String? {
        val now = System.currentTimeMillis()
        return when {
            now < pausedUntil -> "paused"
            VoiceService.live != null -> "talking"
            Speaker.busy -> "talking"                                                          
            Mouth.busy -> "talking"                                                                   
            now < cooldownUntil -> "cooldown"
            now < silencedUntil -> "silenced"
            (am?.mode ?: AudioManager.MODE_NORMAL) != AudioManager.MODE_NORMAL -> "call"
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> "nomic"
            else -> null
        }
    }

    private fun reconcile() {
        val busy = busyReason()
        if (busy == null && mic == null) openMic()
        if (busy != null && mic != null) closeMic()
        val text = when (busy) {
            null -> if (mic != null) LISTEN_TEXT else "ג׳יני מתכונן…"
            "paused" -> "ג׳יני בהשהיה — לחץ \"המשך\""
            "talking", "cooldown" -> "ג׳יני בשיחה"
            "call" -> "ג׳יני ממתין — יש שיחה"
            "nomic" -> "צריך לאשר מיקרופון לג׳יני"
            else -> "ג׳יני ממתין למיקרופון"
        }
        if (text != shownText) foreground(text)
    }

    private fun ensureSpotter(): Boolean {
        if (spotter != null) return true
        return try {
            val d = "kws"
            val e = "epoch-12-avg-2-chunk-16-left-64.int8.onnx"
            val cfg = KeywordSpotterConfig(
                featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80, dither = 0f),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = "$d/encoder-$e", decoder = "$d/decoder-$e", joiner = "$d/joiner-$e",
                    ),
                    tokens = "$d/tokens.txt",
                    numThreads = 1,
                    provider = "cpu",
                ),
                maxActivePaths = 4,
                keywordsFile = "$d/keywords.txt",
                keywordsScore = Wake.boost(this),
                keywordsThreshold = Wake.threshold(this),
                numTrailingBlanks = 1,
            )
            val k = KeywordSpotter(assets, cfg)
            spotter = k
            stream = k.createStream("")
            Log.i(TAG, "spotter ready th=${Wake.threshold(this)} boost=${Wake.boost(this)} gain=${Wake.gain(this)}")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "spotter init failed: ${t.javaClass.simpleName}: ${t.message}")
            false
        }
    }

    private fun openMic() {
        if (!ensureSpotter()) return
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, CHUNK * 2 * 4),
            )
        } catch (t: Throwable) {
            Log.w(TAG, "AudioRecord: ${t.javaClass.simpleName}")
            silencedUntil = System.currentTimeMillis() + 5_000
            return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release(); silencedUntil = System.currentTimeMillis() + 5_000; return
        }
        try { rec.startRecording() } catch (_: Throwable) {
            rec.release(); silencedUntil = System.currentTimeMillis() + 5_000; return
        }
                                                                                                               
                                                                                                
        try {
            if (android.media.audiofx.AutomaticGainControl.isAvailable())
                android.media.audiofx.AutomaticGainControl.create(rec.audioSessionId)?.enabled = true
            android.media.audiofx.NoiseSuppressor.create(rec.audioSessionId)?.enabled = false
        } catch (_: Throwable) {}
        mic = rec
        val k = spotter!!
        val s = stream!!
        try { k.reset(s) } catch (_: Throwable) {}
        worker = Thread({ listen(rec, k, s) }, "genie-wake").apply { priority = Thread.NORM_PRIORITY; start() }
        Log.i(TAG, "listening")
    }

    private fun closeMic() {
        val rec = mic ?: return
        mic = null
        try { rec.stop() } catch (_: Throwable) {}
        try { worker?.join(500) } catch (_: Throwable) {}
        worker = null
        try { rec.release() } catch (_: Throwable) {}
    }

    private fun listen(rec: AudioRecord, k: KeywordSpotter, s: OnlineStream) {
        val pcm = ShortArray(CHUNK)
        val f = FloatArray(CHUNK)
        val g = Wake.gain(this)
        while (mic === rec) {
            val n = try { rec.read(pcm, 0, CHUNK) } catch (_: Throwable) { -1 }
            if (n <= 0) { if (mic !== rec) break else { Thread.sleep(20); continue } }
            for (i in 0 until n) f[i] = (pcm[i] / 32768f * g).coerceIn(-1f, 1f)
            try {
                s.acceptWaveform(if (n == CHUNK) f else f.copyOf(n), RATE)
                while (k.isReady(s)) {
                    k.decode(s)
                    val kw = k.getResult(s).keyword
                    if (kw.isNotBlank()) {
                        k.reset(s)
                        Log.i(TAG, "WAKE: $kw")
                        main.post { onWake() }
                        return
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "decode: ${t.javaClass.simpleName}")
                silencedUntil = System.currentTimeMillis() + 5_000
                main.post { if (mic === rec) closeMic() }                                        
                return
            }
        }
    }

                                                                                        

    private fun onWake() {
        cooldownUntil = System.currentTimeMillis() + Wake.COOLDOWN_MS
        closeMic()                                                                          
        chime()
                                                                                                                       
                                                                                                         
                                                                                                    
        if (Overlay.show(this, "wake")) { foreground("שמעתי! ג׳יני כאן"); return }
        if (!GenieInteractionService.showGenie()) {
                                                                                         
            try {
                startActivity(
                    Intent(this, AssistActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            } catch (t: Throwable) {
                Log.w(TAG, "open assist: ${t.javaClass.simpleName}")
            }
        }
        foreground("שמעתי! ג׳יני כאן")
    }

    private fun chime() {
        try {
            ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90).apply {
                startTone(ToneGenerator.TONE_PROP_ACK, 180)
                main.postDelayed({ release() }, 400)
            }
        } catch (_: Throwable) {}
        try {
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Throwable) {}
    }

                                                                                      

    private fun foreground(text: String = LISTEN_TEXT): Boolean {
        shownText = text
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "ג׳יני — האזנה", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 4, Intent(this, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val paused = System.currentTimeMillis() < pausedUntil
        val act = PendingIntent.getService(
            this, 5, Intent(this, WakeService::class.java).setAction(if (paused) ACTION_RESUME else ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, if (paused) "המשך" else "השהה לשעה", act).build())
            .addAction(Notification.Action.Builder(null, "כבה", PendingIntent.getService(
                this, 8, Intent(this, WakeService::class.java).setAction(ACTION_OFF),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )).build())
            .build()
        if (isFg) {
                                                                                                
                                                                                         
            try { nm.notify(NOTE_ID, n) } catch (_: Throwable) {}
            return true
        }
        return try {
            startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            isFg = true
            true
        } catch (t: Throwable) {
            Log.w(TAG, "startForeground(mic) refused: ${t.javaClass.simpleName}")
            Wake.nudge(this)
            false
        }
    }

    companion object {
        const val TAG = "GenieWake"
        const val ACTION_PAUSE = "com.fire17.genie.WAKE_PAUSE"
        const val ACTION_RESUME = "com.fire17.genie.WAKE_RESUME"
        const val ACTION_OFF = "com.fire17.genie.WAKE_OFF"
        const val ACTION_ON = "com.fire17.genie.WAKE_ON"
        private const val CHANNEL = "genie-wake"
        private const val NOTE_ID = 22
        private const val RATE = 16_000
        private const val CHUNK = 1600          
        private const val PAUSE_MS = 60 * 60 * 1000L
        const val LISTEN_TEXT = "ג׳יני מקשיב — אמור: היי ג׳יני"

        @Volatile var running = false
            private set
        @Volatile private var me: WakeService? = null

                                                                                                           
        fun hush() { val s = me ?: return; s.main.post { s.reconcile() } }
    }
}

   
                                                                                         
                                                                                               
                                                                                                
                                                                                         
                                                       
   
class WakeBoot : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val a = intent.action ?: return
        if (a != Intent.ACTION_BOOT_COMPLETED && a != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!Wake.enabled(ctx)) return
        val app = ctx.applicationContext
        val pending = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({
            try { if (!WakeService.running) Wake.nudge(app) } finally { pending.finish() }
        }, 9_000)
    }
}
