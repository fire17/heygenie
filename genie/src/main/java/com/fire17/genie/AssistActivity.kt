package com.fire17.genie

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.fire17.genie.Ui.add
import com.fire17.genie.Ui.dp

   
                                                                                    
                                                                                        
                                                                                      
   
class AssistActivity : Activity() {

    private lateinit var orb: TextView
    private lateinit var status: TextView
    private lateinit var heard: TextView
    private lateinit var reply: TextView
    private var pulse: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = Ui.column(this)
        status = Ui.text(this, "", 40f, Ui.GOLD, bold = true)
        orb = Ui.text(this, "🧞", 72f).apply {
            background = Ui.disc(this@AssistActivity, 0xFF1D2B4F.toInt())
            gravity = Gravity.CENTER
        }
        val orbBox = FrameLayout(this).apply {
            addView(orb, FrameLayout.LayoutParams(dp(190), dp(190), Gravity.CENTER))
        }
        heard = Ui.text(this, "", 22f, Ui.DIM)
        reply = Ui.text(this, "", 32f, Ui.INK, bold = true)
        val replyScroll = ScrollView(this).apply { addView(reply) }

        root.add(status, top = dp(8))
        root.add(orbBox, h = dp(220), top = dp(16))
        root.add(heard, top = dp(12))
        root.add(replyScroll, h = 0, top = dp(12), weight = 1f)
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        buttons.add(Ui.button(this, "🎤  דבר שוב", Ui.GOLD) { talk() })
        buttons.add(Ui.button(this, "✕  סגור", Ui.RED, Ui.INK) { close() }, top = dp(14))
                                                                                                                                 
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { close() }
        }
        root.add(buttons, top = dp(12))
        setContentView(root)
        if (groupFirst(intent)) return
        if (intent?.getStringExtra("from") != "speak") talk()
    }

       
                                                                                                                     
                                                                                                                
                                                                                                                      
                                                                                                     
       
    private fun groupFirst(i: Intent?): Boolean {
        val from = i?.getStringExtra("from")
        if (from == "speak" || from == "overlay" || VoiceService.live != null || !Ask.groupMode(this) || !Overlay.canShow(this)) return false
        if (!Overlay.show(applicationContext, "assist")) return false
        finish()
        return true
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
                                                                                               
                                                                                
        if (groupFirst(intent)) return
        if (intent?.getStringExtra("from") != "speak") talk()
    }

    override fun onResume() {
        super.onResume()
        visible = true
        VoiceService.listener = { render(it) }
        render(VoiceService.current)
    }

    override fun onPause() {
        super.onPause()
        visible = false
        VoiceService.listener = null
    }

       
                                                                                                                        
                                                                                                                    
                                                                                                                       
       
    @Deprecated("Activity.onBackPressed; the API-33 callback needs androidx, and this app has none")
    override fun onBackPressed() {
        close()
    }

    private fun talk() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        Speaker.stop()                                            
        if (VoiceService.live == null) {
            Ask.reset(this)                                                          
            if (!Ask.direct(this)) Ask.begin(this)                                            
            VoiceService.publish(VoiceService.State(VoiceService.Phase.CONNECTING))
            VoiceService.start(this)
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) talk()
        else render(VoiceService.State(VoiceService.Phase.ERROR, note = "צריך לאשר את המיקרופון כדי שג'יני ישמע אותך."))
    }

    private fun close() {
        VoiceService.stop(this)
        Speaker.stop()
        finish()
    }

    private fun render(s: VoiceService.State) {
        val (label, breathing) = when (s.phase) {
            VoiceService.Phase.CONNECTING -> "רגע, מתחבר…" to true
            VoiceService.Phase.GREETING -> "ג'יני כאן" to true
            VoiceService.Phase.LISTENING -> "מקשיב…" to true
            VoiceService.Phase.THINKING -> "חושב…" to true
            VoiceService.Phase.SPEAKING -> "ג'יני מדבר" to true
            VoiceService.Phase.ENDED -> "השיחה הסתיימה" to false
            VoiceService.Phase.ERROR -> "משהו לא עבד" to false
            VoiceService.Phase.SENDING -> "שולח לג׳יני…" to true
            VoiceService.Phase.SENT -> "ג׳יני קיבל, מחכה לתשובה…" to true
            VoiceService.Phase.ANSWER -> "ג׳יני עונה" to false
        }
        status.text = label
        heard.text = if (s.heard.isNotBlank()) "אמרת: ${s.heard}" else ""
        reply.text = when {
            s.phase == VoiceService.Phase.ERROR -> s.note
            s.phase == VoiceService.Phase.SENT && s.note.isNotBlank() -> s.note
            s.reply.isNotBlank() -> s.reply
            s.phase == VoiceService.Phase.ENDED -> "לחץ \"דבר שוב\" כדי לדבר עם ג'יני"
            else -> ""
        }
        breathe(breathing, if (s.phase == VoiceService.Phase.LISTENING) 650L else 1100L)
    }

    companion object {
        @Volatile var visible = false
            private set
    }

    private fun breathe(on: Boolean, period: Long) {
        pulse?.cancel()
        orb.scaleX = 1f; orb.scaleY = 1f
        if (!on) return
        pulse = ObjectAnimator.ofPropertyValuesHolder(
            orb,
            android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.14f),
            android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 1.14f),
        ).apply {
            duration = period
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }
}
