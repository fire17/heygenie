package com.fire17.genie.watch

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable

   
                                                                                                                 
                                                                                                                   
                                                
  
                                                                                                                  
                                                                                                                      
                                                                                                                    
                                                                           
   
class MainActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var talk: Talk
    private lateinit var status: TextView
    private lateinit var orb: TextView
    private lateinit var reply: TextView
    private lateinit var replyScroll: ScrollView

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        talk = Talk(this) { render() }

        val w = resources.displayMetrics.widthPixels
                                                                                                                              
        val inset = if (resources.configuration.isScreenRound) (w * 0.146f).toInt() else dp(8)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(inset, dp(14), inset, dp(6))
        }
        status = TextView(this).apply {
            textDirection = View.TEXT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setTextColor(INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
        }
        val size = (w * 0.42f).toInt().coerceAtLeast(dp(84))
        orb = TextView(this).apply {
            text = "🧞"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.42f)
            isClickable = true
            isFocusable = true
            contentDescription = "דבר עם ג׳יני"
            setOnClickListener { tap() }
        }
        reply = TextView(this).apply {
            textDirection = View.TEXT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setTextColor(DIM)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setLineSpacing(0f, 1.1f)
        }
        replyScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(reply)
        }
        col.addView(status, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        col.addView(orb, LinearLayout.LayoutParams(size, size).apply { topMargin = dp(6) })
        col.addView(replyScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(6) })
        setContentView(FrameLayout(this).apply { setBackgroundColor(Color.BLACK); addView(col) })

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }
    }

    override fun onStart() {
        super.onStart()
        WatchKey.changed = { main.post { render() } }
        render()
        syncFromPhone()
    }

                                                                                                                                
    override fun onStop() {
        talk.stop()
        WatchKey.changed = null
        main.removeCallbacks(pulse)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onStop()
    }

    @Deprecated("Activity.onBackPressed; the API-33 callback needs androidx, and this app has none")
    override fun onBackPressed() {
        back()
    }

                                                                                                         
    private fun back() {
        talk.stop()
        finish()
    }

    private fun tap() {
        if (talk.live) { talk.stop(); return }
        if (WatchKey.get(this) == null) { render(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        talk.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) main.post { talk.start() }
        else status.text = Talk.NO_MIC
    }

       
                                                                                                                        
                                                                                                
       
    private fun syncFromPhone() {
        Wearable.getDataClient(this).dataItems.addOnSuccessListener { items ->
            try {
                var changed = false
                for (item in items) {
                    if (item.uri.path != WatchKey.PATH) continue
                    val had = WatchKey.get(this) != null
                    KeyListener.take(this, DataMapItem.fromDataItem(item).dataMap)
                    changed = changed || had != (WatchKey.get(this) != null)
                }
                if (changed) render()
            } finally {
                items.release()
            }
        }
    }

    private fun render() {
        val s = talk.state
        val hasKey = WatchKey.get(this) != null
        val live = talk.live
        status.text = when {
            !hasKey && !live -> if (s.note == Talk.REVOKED) Talk.REVOKED else Talk.NO_KEY
            s.phase == Talk.Phase.CONNECTING -> "מתחבר…"
            s.phase == Talk.Phase.LISTENING -> "מקשיב…"
            s.phase == Talk.Phase.SPEAKING -> "ג׳יני מדבר…"
            s.phase == Talk.Phase.ERROR -> s.note
            else -> "הקש כדי לדבר"
        }
        status.setTextColor(if (s.phase == Talk.Phase.ERROR || !hasKey) RED else INK)
        orb.isEnabled = hasKey || live
        orb.alpha = if (orb.isEnabled) 1f else 0.35f
        orb.text = if (live) "🎤" else "🧞"
        orb.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (live) GOLD else NAVY)
            setStroke(dp(3), if (live) Color.WHITE else GOLD)
        }
        if (reply.text.toString() != s.reply) {
            reply.text = s.reply
            replyScroll.post { replyScroll.fullScroll(View.FOCUS_DOWN) }
        }
                                                                                                    
        if (live) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        main.removeCallbacks(pulse)
        if (live) main.post(pulse) else { orb.scaleX = 1f; orb.scaleY = 1f }
    }

                                                                    
    private val pulse = object : Runnable {
        override fun run() {
            if (!talk.live) return
            val k = 1f + (talk.level * 3f).coerceAtMost(0.12f)
            orb.scaleX = k; orb.scaleY = k
            main.postDelayed(this, 80)
        }
    }

    companion object {
        private const val INK = 0xFFFFFFFF.toInt()
        private const val DIM = 0xFFB8C2D9.toInt()
        private const val GOLD = 0xFFF5C542.toInt()
        private const val NAVY = 0xFF0A1020.toInt()
        private const val RED = 0xFFE5484D.toInt()
    }
}
