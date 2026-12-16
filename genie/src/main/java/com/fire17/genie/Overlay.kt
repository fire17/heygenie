package com.fire17.genie

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

   
                                                                                              
                                                                  
                                                                                               
                                                                               
                                                                                               
                                                                                         
                                                                                               
                                                             
                                                                                                
                                                        
   
object Overlay {
    private const val TAG = "GenieOverlay"
    private val main = Handler(Looper.getMainLooper())

    @Volatile var visible = false
        private set

    private var wm: WindowManager? = null
    private var wctx: Context? = null
    private var th: Th? = null
    private var glow: EdgeGlowView? = null
    private var panel: FrameLayout? = null
    private var stack: LinearLayout? = null
    private var card: LinearLayout? = null
    private var cardStatus: TextView? = null
    private var cardReply: TextView? = null
    private var sheet: LinearLayout? = null
    private var chip: TextView? = null
    private var pill: LinearLayout? = null
    private var live: LinearLayout? = null
    private var label: TextView? = null
    private var wave: WaveView? = null
    private var mic: IconView? = null
    private var liveMic: IconView? = null
    private var slot: IconView? = null
    private var modelChip: TextView? = null
    private var modelSheet: LinearLayout? = null
    private var aiRail: LinearLayout? = null
    private var liveMode = false
    private var hiding = false
    private var anims = mutableListOf<Animator>()

    fun canShow(ctx: Context): Boolean {
        if (!Settings.canDrawOverlays(ctx)) return false
        val km = ctx.getSystemService(KeyguardManager::class.java)
        return km?.isKeyguardLocked != true                                                                
    }

       
                                                                                          
                                                                                                   
       
    fun show(ctx: Context, from: String): Boolean = show(ctx, from, groupFirstDone = false)

       
                                                                                                                     
                                                                                                                         
                                                                                                                   
                                                                                                               
                                         
       
    private fun show(ctx: Context, from: String, groupFirstDone: Boolean): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { show(ctx, from, groupFirstDone) }; return canShow(ctx) }
        val app = ctx.applicationContext
        if (!canShow(app)) return false
        val listen = from != "speak" && from != "preview"
        if (listen && app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        if (listen && !groupFirstDone && VoiceService.live == null && Ask.groupMode(app) &&
            (try { Ask.openGroupFirst(app) } catch (_: Throwable) { false })) {
            schedule {
                if (!show(app, from, groupFirstDone = true)) {
                                                                                                                          
                    try {
                        app.startActivity(Intent(app, AssistActivity::class.java).putExtra("from", "overlay")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                    } catch (t: Throwable) { Log.w(TAG, "group-first fallback: ${t.javaClass.simpleName}") }
                }
            }
            return true
        }
        try {
            if (!visible || hiding) attach(app, animate = true)
        } catch (t: Throwable) {
            Log.w(TAG, "attach failed: ${t.javaClass.simpleName}: ${t.message}")
            detachNow(); return false
        }
        main.removeCallbacks(autoHide)
        if (listen) { glow?.let { g -> th?.let { t -> if (g.fade <= 0f || g.master <= 0f) { g.fade = 1f; flashGlow(g, t.sec("edge")) } } } }
        if (listen) talk(app, groupFirstDone = true)                                                   
        render(VoiceService.current)
        return true
    }

                                                                                                                      
    private var pendingStart: Runnable? = null
    private fun schedule(r: () -> Unit) {
        pendingStart?.let { main.removeCallbacks(it) }
        val run = Runnable { pendingStart = null; r() }
        pendingStart = run
        main.postDelayed(run, Ask.GROUP_FIRST_MS)
    }

                                                                                                    
    fun remote(ctx: Context, mode: String): Boolean {
        val app = ctx.applicationContext
        if (!canShow(app)) return false
        main.post {
            when (mode) {
                "hide" -> dismiss(app)
                "live" -> { show(app, "preview"); setLive(app, true, listen = false) }
                else -> show(app, "preview")
            }
        }
        return true
    }

    fun themeChanged(app: Context) = main.post {
        if (!visible || hiding) return@post
        val wasLive = liveMode
        detachNow()
        try { attach(app, animate = false); if (wasLive) setLive(app, true, listen = false); render(VoiceService.current) } catch (_: Throwable) { detachNow() }
    }

                                                                                        

    private fun talk(app: Context, groupFirstDone: Boolean = false) {
        Speaker.stop()                                            
        if (VoiceService.live != null) return
                                                                                                                        
        if (!groupFirstDone && Ask.groupMode(app) && (try { Ask.openGroupFirst(app) } catch (_: Throwable) { false })) {
            schedule { if (visible && !hiding) { talk(app, groupFirstDone = true); render(VoiceService.current) } }
            return
        }
        Ask.reset(app)                                                          
        if (!Ask.direct(app)) Ask.begin(app)                                                       
        VoiceService.publish(VoiceService.State(VoiceService.Phase.CONNECTING))
        try {
            VoiceService.start(app)
        } catch (t: Throwable) {
            Log.w(TAG, "voice start refused: ${t.javaClass.simpleName}")
            VoiceService.publish(VoiceService.State(VoiceService.Phase.ERROR, note = "לא הצלחתי לפתוח את המיקרופון. לחץ על המיקרופון ונסה שוב."))
        }
    }

                                                                                                               
    fun dismiss(app: Context) {
        if (!visible || hiding) return
        VoiceService.stop(app)
        Speaker.stop()
        hide()
    }

    private val autoHide = Runnable {
        val p = VoiceService.current.phase
        if (Speaker.busy) { rearmAutoHide(); return@Runnable }
        if (p == VoiceService.Phase.ANSWER || p == VoiceService.Phase.ENDED || p == VoiceService.Phase.ERROR) hide()
    }

    private fun rearmAutoHide() {
        main.removeCallbacks(autoHide)
        main.postDelayed(autoHide, th?.l("autoHideMs", 12_000L) ?: 12_000L)
    }

                                                                                                    
    fun micRefused(app: Context) = main.post {
        if (!visible) return@post
        detachNow()
        Ding.overlayClosed()
        try {
            app.startActivity(Intent(app, AssistActivity::class.java).putExtra("from", "overlay")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (t: Throwable) { Log.w(TAG, "fallback activity: ${t.javaClass.simpleName}") }
    }

                                                                                 

    private fun windowContext(app: Context): Context {
        if (Build.VERSION.SDK_INT < 30) return app
        val d = app.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return app
        return app.createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }

    private fun attach(app: Context, animate: Boolean) {
        detachNow()
        val c = windowContext(app)
        val w = c.getSystemService(WindowManager::class.java)
        val t = GenieTheme.get(app)
        wctx = c; wm = w; th = t; liveMode = false; hiding = false

                                                                    
        val g = EdgeGlowView(c, t)
        val glp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 0.8f                                                                    
            title = "GenieGlow"
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) { setFitInsetsTypes(0); layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        }
        w.addView(g, glp)
        glow = g

                                                        
        val root = buildPanel(c, app, t)
        val plp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM
            title = "GeniePanel"
            windowAnimations = 0
        }
        w.addView(root, plp)
        panel = root
        visible = true

                        
        val e = t.sec("edge"); val p = t.sec("pill"); val ch = t.sec("chip")
        g.master = 1f
        if (!animate) { g.reveal = 1f; g.invalidate(); return }
        flashGlow(g, e)
        val off = p.dp("inOffsetDp", 36f)
        listOf(pill to 0L, chip to ch.l("delayMs", 120L), aiRail to 180L).forEach { (v, delay) ->
            v ?: return@forEach
            v.alpha = 0f; v.translationY = off
                                                                                                                         
            val sx = if (v === pill) p.f("inScaleX", 1f).coerceIn(0.05f, 1f) else 1f
            v.scaleX = sx
            v.animate().alpha(1f).translationY(0f).scaleX(1f).setStartDelay(delay).setDuration(p.l("inMs", 420L))
                .setInterpolator(p.curve("inCurve", "emphasized")).start()
        }
    }

       
                                                                                                                   
                                                                                                                     
                                                                                                                
       
    private fun flashGlow(g: EdgeGlowView, e: Th) {
        g.reveal = 0f
        g.t0 = android.os.SystemClock.uptimeMillis()
        anims += ValueAnimator.ofFloat(0f, 1f).apply {
            duration = e.l("sweepMs", 900L); interpolator = e.curve("sweepCurve", "emphasized")
            addUpdateListener { g.reveal = it.animatedValue as Float; g.invalidate() }
            start()
        }
        val inMs = e.l("inMs", 0L)
        if (inMs > 0) {
            g.master = 0f
            anims += ValueAnimator.ofFloat(0f, 1f).apply {
                startDelay = e.l("inDelayMs", 0L); duration = inMs; interpolator = e.curve("inCurve", "linear")
                addUpdateListener { g.master = it.animatedValue as Float; g.invalidate() }
                start()
            }
        } else g.master = 1f
                                                                                                     
        val cv = e.sec("converge")
        g.conv = 0f
        if (cv.l("durMs", 0L) > 0) anims += ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = cv.l("atMs", 1300L); duration = cv.l("durMs", 300L); interpolator = cv.curve("curve", "linear")
            addUpdateListener { g.conv = it.animatedValue as Float; g.invalidate() }
            start()
        }
        val fadeAt = e.l("autoFadeMs", 0L)
        if (fadeAt > 0) anims += ValueAnimator.ofFloat(1f, 0f).apply {
            startDelay = fadeAt; duration = e.l("autoFadeDurMs", e.l("fadeOutMs", 380L))
            interpolator = e.curve("autoFadeCurve", "linear")
            addUpdateListener { if (!hiding) { g.fade = it.animatedValue as Float; g.invalidate() } }
            start()
        }
    }

    private fun hide() {
        val t = th ?: return detachNow()
        if (hiding) return
        hiding = true
        main.removeCallbacks(autoHide)
        Ding.overlayClosed()
        val g = glow
        val out = t.sec("edge").l("fadeOutMs", 380L)
        anims += ValueAnimator.ofFloat(g?.master ?: 0f, 0f).apply {
            duration = out
            addUpdateListener { g?.master = it.animatedValue as Float; g?.invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) { if (hiding) detachNow() }
            })
            start()
        }
        val p = t.sec("pill")
        panel?.animate()?.alpha(0f)?.translationY(p.dp("inOffsetDp", 36f) * 0.6f)?.setDuration(p.l("outMs", 220L))?.start()
    }

    private fun detachNow() {
        anims.forEach { try { it.cancel() } catch (_: Throwable) {} }
        anims.clear()
        val w = wm
        glow?.let { try { w?.removeViewImmediate(it) } catch (_: Throwable) {} }
        panel?.let { try { it.animate().cancel(); w?.removeViewImmediate(it) } catch (_: Throwable) {} }
        glow = null; panel = null; stack = null; card = null; cardStatus = null; cardReply = null; sheet = null
        chip = null; pill = null; live = null; label = null; wave = null; mic = null; liveMic = null; slot = null
        modelChip = null; modelSheet = null; aiRail = null
        visible = false; hiding = false; liveMode = false
        main.removeCallbacks(autoHide)
    }

                                                                                     

    private fun round(color: Int, radius: Float, stroke: Int = Color.TRANSPARENT, strokePx: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
        if (strokePx > 0 && Color.alpha(stroke) > 0) setStroke(strokePx, stroke)
    }

       
                                                                                                                
                                                                                                                   
                                                                                           
       
    private fun surface(s: Th, flat: Int, radius: Float): Drawable {
        val a = s.f("alpha", 1f)
        fun mulA(k: Int) = (k and 0x00FFFFFF) or ((Color.alpha(k) * a).toInt().coerceIn(0, 255) shl 24)
        val g = s.colors("gradient", IntArray(0))
        val fill = GradientDrawable().apply {
            cornerRadius = radius
            if (g.size >= 2) { orientation = GradientDrawable.Orientation.TOP_BOTTOM; colors = IntArray(g.size) { mulA(g[it]) } }
            else setColor(s.colorA("color", "alpha", flat))
        }
        val sc = s.color("strokeColor", Color.TRANSPARENT)
        val sw = s.dp("strokeDp", 1f)
        val bottom = s.s("strokeMode", "all") == "bottom" && Color.alpha(sc) > 0 && sw > 0f
        if (!bottom && Color.alpha(sc) > 0 && sw > 0f) fill.setStroke(kotlin.math.max(1, sw.toInt()), sc)
        val layers = mutableListOf<Drawable>()
        if (bottom) layers += GradientDrawable().apply { cornerRadius = radius; setColor(sc) }
        layers += fill
                                                                                                                      
        val rim = s.sec("rim")
        val rw = rim.dp("widthDp", 0f)
        if (rw > 0f && rim.dp("blurDp", 0f) > 0f) {
                                                                                                                 
                                                                                                            
            val rc = rim.color("color", 0x22FFFFFF)
            layers += RimDrawable(radius, rw, rim.dp("blurDp", 0f), rim.color("topColor", rc), rc,
                rim.f("endFrac", 0f).coerceIn(0f, 0.5f), rim.f("midAlpha", 1f).coerceIn(0f, 1f))
        } else if (rw > 0f) {
            val n = rim.i("steps", 4).coerceIn(1, 8)
            val rc = rim.color("color", 0x22FFFFFF)
            val per = (Color.alpha(rc) / n).coerceAtLeast(1)
            for (k in 1..n) layers += GradientDrawable().apply {
                cornerRadius = radius; setColor(Color.TRANSPARENT)
                setStroke(kotlin.math.max(1, (rw * k / n).toInt()), (rc and 0x00FFFFFF) or (per shl 24))
            }
        }
        val h = s.sec("handle")
        val hw = h.dp("widthDp", 0f)
        if (hw > 0f) layers += GradientDrawable().apply { setColor(h.color("color", 0xFF85848B.toInt())); cornerRadius = h.dp("heightDp", 2f) / 2 }
        val ld = LayerDrawable(layers.toTypedArray())
        if (bottom) for (i in 1 until layers.size - (if (hw > 0f) 1 else 0)) ld.setLayerInset(i, 0, 0, 0, kotlin.math.round(sw).toInt())
        if (hw > 0f) {
            val i = layers.size - 1
            ld.setLayerSize(i, hw.toInt(), kotlin.math.max(1, h.dp("heightDp", 2f).toInt()))
            ld.setLayerGravity(i, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            ld.setLayerInsetTop(i, h.dp("topDp", 6f).toInt())
        }
        return ld
    }

                                                                                                                         
    private class RimDrawable(val radius: Float, val w: Float, val blur: Float, val top: Int, val bottom: Int,
                              val endFrac: Float = 0f, val midAlpha: Float = 1f) : Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        private val path = android.graphics.Path()
        private val r = android.graphics.RectF()
        private var a = 255
        override fun draw(c: android.graphics.Canvas) {
            r.set(bounds)
            if (r.width() <= 0f || r.height() <= 0f) return
            val rr = kotlin.math.min(radius, kotlin.math.min(r.width(), r.height()) / 2)
            path.reset(); path.addRoundRect(r, rr, rr, android.graphics.Path.Direction.CW)
            p.strokeWidth = w * 2
            val vert = android.graphics.LinearGradient(0f, r.top, 0f, r.bottom, top, bottom, android.graphics.Shader.TileMode.CLAMP)
                                                                                                                         
            p.shader = if (endFrac > 0f && midAlpha < 1f) {
                val m = (255 * midAlpha).toInt() shl 24
                android.graphics.ComposeShader(vert, android.graphics.LinearGradient(r.left, 0f, r.right, 0f,
                    intArrayOf(Color.BLACK, m, m, Color.BLACK), floatArrayOf(0f, endFrac, 1f - endFrac, 1f),
                    android.graphics.Shader.TileMode.CLAMP), android.graphics.PorterDuff.Mode.DST_IN)
            } else vert
            p.alpha = a
            c.save(); c.clipPath(path); c.drawRoundRect(r, rr, rr, p); c.restore()
        }
        override fun setAlpha(alpha: Int) { a = alpha }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private fun buildPanel(c: Context, app: Context, t: Th): FrameLayout {
        val d = c.resources.displayMetrics.density
        fun px(v: Float) = (v * d).toInt()
        val fs = t.f("fontScale", 1f)
        val p = t.sec("pill"); val ch = t.sec("chip"); val cd = t.sec("card")
        val side = p.dp("sideMarginDp", 38f).toInt()

        val root = object : FrameLayout(c) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) { dismiss(app); return true }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            clipChildren = false; clipToPadding = false
                                                                        
            setOnClickListener { dismiss(app) }
        }

        val col = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false; clipToPadding = false
            setPadding(side, px(8f), side, p.dp("bottomMarginDp", 14f).toInt())
        }
        stack = col

                                                                                                                         
                                                                                                             
        val rail = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false; clipToPadding = false
        }
        val bs = px(50f)
        GeminiCommand.AIS.forEachIndexed { n, ai ->
            rail.addView(AiIconView(c, ai.id).apply {
                contentDescription = "Open ${ai.id}"
                background = round(0xF0141418.toInt(), bs / 2f, 0x59FFFFFF, maxOf(1, px(1f)))
                elevation = 4 * d
                setOnClickListener { dismiss(app); GeminiWidget.open(app, ai) }
            }, LinearLayout.LayoutParams(bs, bs).apply { if (n > 0) topMargin = px(10f) })
        }
        aiRail = rail
        col.addView(rail, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = px(12f); gravity = Gravity.RIGHT })

                                                              
        val cardV = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = round(cd.colorA("color", "alpha", 0xF21C1C22.toInt()), cd.dp("radiusDp", 26f))
            setPadding(px(20f), px(16f), px(20f), px(18f))
            visibility = View.GONE
            isClickable = true
            elevation = 6 * d
        }
        cardStatus = TextView(c).apply {
            setTextColor(cd.color("dimColor", 0xFFB4B6C6.toInt()))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * fs)
            textDirection = View.TEXT_DIRECTION_RTL
        }
        cardReply = TextView(c).apply {
            setTextColor(cd.color("textColor", Color.WHITE))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, cd.f("textSp", 20f) * fs)
            textDirection = View.TEXT_DIRECTION_RTL
            setLineSpacing(0f, 1.15f)
        }
        cardV.addView(cardStatus)
        val maxH = (c.resources.displayMetrics.heightPixels * cd.f("maxHeightFrac", 0.42f)).toInt()
        val sc = object : ScrollView(c) {
            override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
        }.apply { addView(cardReply) }
        cardV.addView(sc, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(6f) })
        card = cardV
        col.addView(cardV, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(12f) })

                             
        val sh = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = round(cd.colorA("color", "alpha", 0xF21C1C22.toInt()), cd.dp("radiusDp", 26f))
            setPadding(px(10f), px(10f), px(10f), px(10f))
            visibility = View.GONE
            isClickable = true
        }
        fun sheetRow(s: String, act: () -> Unit) = TextView(c).apply {
            text = s
            setTextColor(cd.color("textColor", Color.WHITE))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f * fs)
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(px(14f), px(14f), px(14f), px(14f))
            background = round(0x14FFFFFF, px(16f).toFloat())
            setOnClickListener { act() }
        }
        sh.addView(sheetRow("🎤  דבר עם ג׳יני") { sheet?.visibility = View.GONE; talk(app); render(VoiceService.current) })
                                                                                                                          
        val direct = Ask.direct(app)
        if (direct) sh.addView(sheetRow("🎙️  שיחה רציפה") { sheet?.visibility = View.GONE; setLive(app, true, listen = true) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8f) })
        sh.addView(sheetRow("📋  קליפבורד והיסטוריה") {
            dismiss(app)
            try { app.startActivity(Intent(app, ClipboardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) {}
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8f) })
        sh.addView(sheetRow("⚙️  הגדרות ג׳יני") {
            dismiss(app)
            try { app.startActivity(Intent(app, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) {}
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8f) })
        sheet = sh
        col.addView(sh, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(12f) })

                                                                                                                       
                                                                                                              
        val ms0 = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = round(cd.colorA("color", "alpha", 0xF21C1C22.toInt()), cd.dp("radiusDp", 26f))
            setPadding(px(10f), px(8f), px(10f), px(8f))
            visibility = View.GONE
            isClickable = true
        }
        modelSheet = ms0
        col.addView(ms0, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(8f) })
        modelChip = TextView(c).apply {
            setTextColor(cd.color("dimColor", 0xFFB4B6C6.toInt()))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * fs)
            textDirection = View.TEXT_DIRECTION_RTL
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            setPadding(px(12f), px(6f), px(12f), px(6f))
            background = round(0x24FFFFFF, px(14f).toFloat())
            visibility = View.GONE
            setOnClickListener { toggleModels(c, app, fs) }
        }
        col.addView(modelChip, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = px(8f); gravity = Gravity.START })

               
        val chipV = TextView(c).apply {
            text = if (direct) ch.s("text", "🧞 שיחה חיה עם ג׳יני")
                else ConnectionKey.chip(app)
            setTextColor(ch.color("textColor", 0xFFE2E2EA.toInt()))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, ch.f("textSp", 14f) * fs)
            gravity = Gravity.CENTER_VERTICAL
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(px(16f), 0, px(16f), 0)
            background = surface(ch, 0xEB1E1E24.toInt(), ch.dp("radiusDp", 20f))
            if (direct) setOnClickListener { setLive(app, true, listen = true) }
        }
        chip = chipV
        val cw = ch.dp("widthDp", 0f).toInt()
        if (cw > 0) chipV.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        col.addView(chipV, LinearLayout.LayoutParams(if (cw > 0) cw else -2, ch.dp("heightDp", 42f).toInt()).apply {
            bottomMargin = ch.dp("gapDp", 10f).toInt(); gravity = Gravity.START
        })

               
        val ph = p.dp("heightDp", 60f).toInt()
        val pillV = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = surface(p, 0xF0141418.toInt(), p.dp("radiusDp", 34f))
            val pad = p.dp("padDp", 8f).toInt()
            setPadding(pad, 0, pad, 0)
            isClickable = true
            elevation = 8 * d
        }
        val icon = p.color("iconColor", 0xFFECECF2.toInt())
        val btn = px(46f)
        pillV.addView(IconView(c, "plus", icon).apply {
            setOnClickListener { sheet?.let { it.visibility = if (it.visibility == View.VISIBLE) View.GONE else View.VISIBLE } }
        }, LinearLayout.LayoutParams(btn, btn))
        label = TextView(c).apply {
            text = p.s("label", "שאל את ג׳יני")
            setTextColor(p.color("hintColor", 0xFFC9CAD6.toInt()))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, p.f("textSp", 20f) * fs)
            textDirection = View.TEXT_DIRECTION_RTL
            maxLines = 1; ellipsize = TextUtils.TruncateAt.START
            setPadding(px(6f), 0, px(6f), 0)
            setOnClickListener { talk(app); render(VoiceService.current) }
        }
        pillV.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
        wave = WaveView(c, t).apply { visibility = View.GONE }
        pillV.addView(wave, LinearLayout.LayoutParams(px(70f), px(34f)).apply { marginEnd = px(4f) })
        val ms = p.dp("micSizeDp", 50f).toInt()
        mic = IconView(c, "mic", icon).apply {
            setOnClickListener {
                if (VoiceService.live != null) VoiceService.stop(app) else talk(app)
                render(VoiceService.current)
            }
        }
        pillV.addView(mic, LinearLayout.LayoutParams(ms, ms).apply { marginStart = px(2f) })
                                                                                                             
                                                                                             
        val slotDp = p.dp("waveSlotDp", 0f).toInt()
        if (direct || slotDp > 0) {
            val sz = if (slotDp > 0) slotDp else btn
            slot = IconView(c, "wave", icon).apply {
                setOnClickListener {
                    if (direct && kind == "wave") setLive(app, true, listen = true)
                    else { if (VoiceService.live != null) VoiceService.stop(app) else talk(app); render(VoiceService.current) }
                }
            }
            pillV.addView(slot, LinearLayout.LayoutParams(sz, sz).apply { marginStart = p.dp("slotGapDp", 4f).toInt() })
        }
        pill = pillV
        col.addView(pillV, LinearLayout.LayoutParams(-1, ph))

                                                                  
        val lv = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            visibility = View.GONE
            isClickable = true
        }
        val roundBtn = p.colorA("color", "alpha", 0xF0141418.toInt())
        fun liveBtn(kind: String, act: () -> Unit) = IconView(c, kind, icon).apply { disc = roundBtn; setOnClickListener { act() } }
        lv.addView(liveBtn("screen") { setLive(app, false, listen = false) }, LinearLayout.LayoutParams(ph, ph))
        lv.addView(BlobView(c, t), LinearLayout.LayoutParams(t.sec("blob").dp("widthDp", 150f).toInt(), ph).apply { marginStart = px(10f); marginEnd = px(10f) })
        liveMic = liveBtn("mic") {
            if (VoiceService.live != null) VoiceService.stop(app) else talk(app)
            render(VoiceService.current)
        }
        lv.addView(liveMic, LinearLayout.LayoutParams(ph, ph).apply { marginEnd = px(10f) })
        lv.addView(liveBtn("close") { dismiss(app) }, LinearLayout.LayoutParams(ph, ph))
        live = lv
        col.addView(lv, LinearLayout.LayoutParams(-1, ph))


        root.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        return root
    }

    private fun setLive(app: Context, on: Boolean, listen: Boolean) {
        if (!visible) return
        liveMode = on
        val p = th?.sec("pill")
        val dur = p?.l("inMs", 420L) ?: 420L
        val (inV, outV) = if (on) live to pill else pill to live
        outV?.visibility = View.GONE
        chip?.visibility = if (on) View.GONE else View.VISIBLE
        aiRail?.visibility = if (on) View.GONE else View.VISIBLE
        inV?.apply {
            visibility = View.VISIBLE; alpha = 0f; scaleX = 0.92f
            animate().alpha(1f).scaleX(1f).setDuration(dur).setInterpolator(p?.curve("inCurve", "emphasized")).start()
        }
        if (!on) { VoiceService.stop(app); Speaker.stop() }
        if (on && listen) talk(app)
        render(VoiceService.current)
    }

                                                                                                                  
    private fun toggleModels(c: Context, app: Context, fs: Float) {
        val sh = modelSheet ?: return
        if (sh.visibility == View.VISIBLE) { sh.visibility = View.GONE; return }
        val d = c.resources.displayMetrics.density
        fun px(v: Float) = (v * d).toInt()
        val cd = th?.sec("card")
        val cur = VoiceService.mouthModel() ?: Mouth.model(app)
        sh.removeAllViews()
        sh.addView(TextView(c).apply {
            text = "מודל לשיחה רציפה"
            setTextColor(cd?.color("dimColor", 0xFFB4B6C6.toInt()) ?: 0xFFB4B6C6.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * fs)
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(px(10f), px(4f), px(10f), px(6f))
        })
        for (m in Mouth.models(app)) sh.addView(TextView(c).apply {
            text = if (m == cur) "✓  $m" else m
            setTextColor(cd?.color("textColor", Color.WHITE) ?: Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * fs)
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.END
            setPadding(px(12f), px(10f), px(12f), px(10f))
            if (m == cur) background = round(0x14FFFFFF, px(12f).toFloat())
            setOnClickListener {
                sh.visibility = View.GONE
                                                                                                                    
                Mouth.setModel(app, m)
                VoiceService.switchModel(m)
                render(VoiceService.current)
            }
        })
        sh.visibility = View.VISIBLE
    }

                                                                                       

                                                              
    fun render(s: VoiceService.State) {
        if (!visible || hiding) return
        val t = th ?: return
        wctx?.let { dingStage(it.applicationContext, s, t) }
        val p = t.sec("pill")
        val listening = s.phase == VoiceService.Phase.CONNECTING || s.phase == VoiceService.Phase.LISTENING ||
            s.phase == VoiceService.Phase.GREETING
        glow?.listening = listening
        val accent = p.color("accent", 0xFF8A8FD8.toInt())
        val icon = p.color("iconColor", 0xFFECECF2.toInt())
                                                                                                                  
                                                                                                       
        val ls = t.sec("listening")
                                                                                                                    
                                                                                                               
        val sending = s.phase == VoiceService.Phase.SENDING && ls.j.has("spinner") && slot != null && wave?.visibility == View.VISIBLE
        val hearing = s.phase == VoiceService.Phase.LISTENING || sending
        val moved = hearing && slot != null && ls.s("micSlot", "") == "wave"
        val centred = hearing && (s.heard.isBlank() || sending || ls.f("hideLabel", 0f) > 1f) && ls.f("hideLabel", 0f) > 0f
        mic?.apply {
            visibility = if (moved) View.GONE else View.VISIBLE
            disc = if (listening) accent else Color.TRANSPARENT; tint = if (listening) p.color("accentIcon", 0xFF0E1024.toInt()) else icon; invalidate()
        }
                                                                                                                 
                                                                                             
        val spoke = moved && s.heard.isNotBlank() && !VoiceService.inSpeechNow
        slot?.apply {
            kind = if (sending) "spin" else if (moved) "mic" else "wave"
            disc = if (sending) Color.TRANSPARENT else if (moved) (if (spoke && ls.j.has("endAccent")) ls.color("endAccent", 0xFF233457.toInt()) else ls.color("accent", 0xFF233457.toInt())) else Color.TRANSPARENT
            discR = if (moved) ls.dp("micDp", 43f) / 2 else 0f
            tint = if (moved) (if (spoke && ls.j.has("endIcon")) ls.color("endIcon", 0xFFD3E3F7.toInt()) else ls.color("icon", 0xFFD3E3F7.toInt())) else icon
            invalidate()
        }
        liveMic?.apply { tint = if (listening) accent else icon; invalidate() }
        wave?.apply {
            visibility = if (hearing) View.VISIBLE else View.GONE
            frozen = sending
            if (centred != this.centred) {
                this.centred = centred
                val h = (34 * resources.displayMetrics.density).toInt()
                layoutParams = if (centred) LinearLayout.LayoutParams(0, h, 1f)
                    else LinearLayout.LayoutParams((70 * resources.displayMetrics.density).toInt(), h).apply { marginEnd = (4 * resources.displayMetrics.density).toInt() }
            }
        }
        label?.visibility = if (centred) View.GONE else View.VISIBLE

                                                                                                                   
        val mm = VoiceService.mouthModel()
        modelChip?.apply {
            visibility = if (mm != null) View.VISIBLE else View.GONE
            if (mm != null) text = "🎙️ מודל: $mm" + (if (VoiceService.mouthSwitching()) " · מחליף…" else "") + "  ▾"
        }
        if (mm == null) modelSheet?.visibility = View.GONE

        label?.apply {
            val said = s.heard.isNotBlank()
            text = when {
                said -> s.heard
                s.phase == VoiceService.Phase.CONNECTING -> "רגע…"
                s.phase == VoiceService.Phase.LISTENING -> "מקשיב…"
                else -> p.s("label", "שאל את ג׳יני")
            }
            setTextColor(if (said) p.color("textColor", 0xFFECECF2.toInt()) else p.color("hintColor", 0xFFC9CAD6.toInt()))
        }

        val status = when (s.phase) {
            VoiceService.Phase.SENDING -> if (s.note.isNotBlank()) s.note else "שולח לג׳יני…"
            VoiceService.Phase.SENT -> if (s.note.isNotBlank()) s.note else "נשלח לג׳יני ✓"
            VoiceService.Phase.ANSWER -> "🧞 ג׳יני"
            VoiceService.Phase.SPEAKING -> "🧞 ג׳יני"
            VoiceService.Phase.ERROR -> "משהו לא עבד"
            VoiceService.Phase.THINKING -> "חושב…"
            else -> ""
        }
        val body = when (s.phase) {
            VoiceService.Phase.ERROR -> s.note
            else -> s.reply
        }
        val showCard = status.isNotBlank() || (body.isNotBlank() && s.phase != VoiceService.Phase.LISTENING && s.phase != VoiceService.Phase.CONNECTING)
        card?.let { cv ->
            val was = cv.visibility == View.VISIBLE
            cardStatus?.text = status; cardStatus?.visibility = if (status.isBlank()) View.GONE else View.VISIBLE
            cardReply?.text = body; cardReply?.visibility = if (body.isBlank()) View.GONE else View.VISIBLE
            cv.visibility = if (showCard) View.VISIBLE else View.GONE
            if (showCard && !was) {
                cv.alpha = 0f; cv.translationY = p.dp("inOffsetDp", 36f) * 0.5f
                cv.animate().alpha(1f).translationY(0f).setDuration(p.l("inMs", 420L)).setInterpolator(p.curve("inCurve", "emphasized")).start()
            }
        }
        when (s.phase) {
            VoiceService.Phase.ANSWER, VoiceService.Phase.ENDED, VoiceService.Phase.ERROR -> rearmAutoHide()
            else -> main.removeCallbacks(autoHide)
        }
    }

                                                                                            

       
                                                                                                                    
                                                                                                                   
                                                                                                                        
       
    private fun dingStage(app: Context, s: VoiceService.State, t: Th) {
        val heard = s.heard.trim().let { if (it.length > 80) "…" + it.takeLast(79) else it }
        val hold = t.sec("ding").l("holdMs", 4500L)
        try {
            when (s.phase) {
                VoiceService.Phase.CONNECTING, VoiceService.Phase.GREETING ->
                    Ding.stage(app, "loading", "מקשיב…", "", 0L)
                VoiceService.Phase.LISTENING ->
                    Ding.stage(app, "loading", heard.ifEmpty { "מקשיב…" }, "", 0L)
                VoiceService.Phase.SENDING ->
                    Ding.stage(app, "loading", s.note.ifBlank { "שולח לג׳יני…" }, heard, 0L)
                VoiceService.Phase.SENT ->
                    Ding.stage(app, "success", s.note.ifBlank { "נשלח לג׳יני ✓" }, heard, hold)
                VoiceService.Phase.ANSWER, VoiceService.Phase.SPEAKING ->
                    if (s.reply.isNotBlank()) Ding.stage(app, "info", "🧞 ג׳יני", s.reply.trim(), t.l("autoHideMs", 12_000L))
                VoiceService.Phase.THINKING -> Ding.stage(app, "loading", "חושב…", heard, 0L)
                VoiceService.Phase.ERROR -> Ding.stage(app, "error", "משהו לא עבד", s.note, hold)
                VoiceService.Phase.ENDED -> Ding.overlayClosed()
            }
        } catch (e: Throwable) { Log.w(TAG, "ding stage: ${e.javaClass.simpleName}") }
    }
}
