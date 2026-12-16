package com.fire17.genie

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

   
                                                                                                                            
                                                                                                                              
                                                                                                                             
                                                                                                                        
                                                                                          
                                                                                                                          
                                                                                                                 
                                                                                                                        
                                                                                                                    
                                                                                                              
                                                                                                             
                                                                                                                    
                                                                                                                    
                                                                                               
                                                                
                                                                                                                      
                                                                                                            
                                                                                                
   
object CanvasActivity {
    const val CSP = "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; form-action 'none'; base-uri 'none'"
    private const val MAX_HTML = 1_000_000
    private const val MAX_REPLY = 2048
    private const val REPLY_GAP_MS = 1000L
    private const val MAX_WIDGETS = 4
    private const val MAX_DATA = 65_536
    private const val OUT_GAP_MS = 2000L                                                            
    private const val OUT_BURST = 5                                                 
    private const val OUT_BURST_WINDOW_MS = 60_000L
    private val ID_RE = Regex("^[A-Za-z0-9_-]{1,40}$")
    private val AGENT_RE = Regex("^[A-Za-z0-9_.:-]{1,40}$")
    private const val NO_SCROLL = "<style>html,body{overflow:hidden!important;overscroll-behavior:none;height:100%}</style>"
                                                       
    private const val BG = "#0C0C0D"
    private const val BAR = "#151517"
    private const val LINE = "#2A2A2E"
    private const val FG = "#F4F4F5"
    private const val MUTED = "#A1A1AA"
    private const val BADGE = "#5EEAD4"

    private val main = Handler(Looper.getMainLooper())
    private val replies = mutableListOf<JSONObject>()
    private val widgets = LinkedHashMap<String, W>()
    private var wm: WindowManager? = null
    private var metrics: DisplayMetrics? = null

    private class W(val id: String, val agent: String, val root: FrameLayout, val card: LinearLayout, val dot: TextView,
                    val web: WebView, val title: TextView, val p: WindowManager.LayoutParams, var hPx: Int, var wPx: Int) {
        var minimized = false
        var expanded = false
        var moved = false
        var lastReply = 0L
        var lastOut = 0L
        var outBurst = 0
        var anim: ValueAnimator? = null
        var html = ""
        var data = ""
        var loaded = false
        var autoSize = false
        var lastSize = 0L
    }

    fun enabled(ctx: Context): Boolean = GenieTheme.json(ctx).optJSONObject("canvas")?.optBoolean("enabled", true) ?: true

                                                                                                                               
    fun push(ctx: Context, cmd: JSONObject): JSONObject {
        val a = ctx.applicationContext
        val r = JSONObject().put("spoken", false)
        val id = cmd.optString("id"); val agent = cmd.optString("agent")
        val html = cmd.optString("html"); val title = cmd.optString("title").take(60)
        val icon = cmd.optString("icon").take(4)
        val hDp = cmd.optInt("height", 220).coerceIn(90, 620)
        val wPct = cmd.optInt("width", 100).coerceIn(40, 100)
        val scroll = cmd.optBoolean("scroll", false)
        val data = cmd.optString("data").take(MAX_DATA)
        val autoSize = cmd.optBoolean("autosize", false)
        if (!ID_RE.matches(id) || !AGENT_RE.matches(agent)) return r.put("ok", false).put("error", "bad id/agent")
        if (html.isEmpty() || html.length > MAX_HTML) return r.put("ok", false).put("error", "bad size")
        if (!enabled(a)) return r.put("ok", true).put("shown", false).put("reason", "canvas off")
        if (!Settings.canDrawOverlays(a)) return r.put("ok", true).put("shown", false).put("reason", "no overlay permission")
        main.post { try { show(a, id, agent, title, icon, html, data, hDp, wPct, scroll, autoSize) } catch (_: Throwable) { close(id) } }
        return r.put("ok", true).put("shown", true)
    }

                                                                                           
    fun poll(cmd: JSONObject): JSONObject = synchronized(replies) {
        val id = cmd.optString("id")
        val out = JSONArray()
        replies.filter { it.optString("id") == id }.forEach { out.put(it) }
        replies.removeAll { it.optString("id") == id }
        JSONObject().put("ok", true).put("replies", out)
    }

                                                                                      
    fun closeCmd(cmd: JSONObject): JSONObject {
        val id = cmd.optString("id")
        main.post { if (id.isEmpty()) widgets.keys.toList().forEach { close(it, reflow = false) } else close(id) }
        return JSONObject().put("ok", true)
    }

                                                                                 
    fun list(): JSONObject {
        val out = JSONArray()
        widgets.values.toList().forEach { out.put(JSONObject().put("id", it.id).put("agent", it.agent).put("minimized", it.minimized)) }
        return JSONObject().put("ok", true).put("widgets", out)
    }

    private fun windowContext(a: Context): Context {
        if (Build.VERSION.SDK_INT < 30) return a
        val d = a.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return a
        return a.createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }

    private fun page(html: String, scroll: Boolean) = "<!doctype html><html dir=\"rtl\"><head><meta charset=\"utf-8\">" +
        "<meta http-equiv=\"Content-Security-Policy\" content=\"$CSP\">" +
        "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" + (if (scroll) "" else NO_SCROLL) +
        "</head><body>" + html + "</body></html>"

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, metrics!!).toInt()

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun show(a: Context, id: String, agent: String, title: String, icon: String, html: String, data: String, hDp: Int, wPct: Int, scroll: Boolean, autoSize: Boolean = false) {
        val c = windowContext(a)
        val m = c.resources.displayMetrics
        metrics = m
        val w = wm ?: c.getSystemService(WindowManager::class.java)?.also { wm = it } ?: return
        val label = "${title.ifEmpty { "תצוגה" }} · מאת $agent"
        val glyph = icon.ifEmpty { title.trim().take(1).ifEmpty { "◆" } }

                                                                                        
        widgets[id]?.let { old ->
            if (old.agent == agent) {
                old.title.text = label; old.dot.text = glyph
                old.web.isVerticalScrollBarEnabled = scroll
                                                                                                                         
                                                              
                val same = data.isNotEmpty() && html == old.html
                if (!same) { old.html = html; old.loaded = false; old.web.loadDataWithBaseURL(null, page(html, scroll), "text/html", "utf-8", null) }
                old.data = data; old.autoSize = autoSize
                if (same) feed(old)
                old.hPx = dp(hDp.toFloat() + 40f)
                if (!old.minimized && !old.expanded) reflow()
                return
            }
            close(id, reflow = false)
        }
        while (widgets.size >= MAX_WIDGETS) close(widgets.keys.first(), reflow = false)

        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.parseColor(BG)); cornerRadius = dp(22f).toFloat(); setStroke(dp(1f), Color.parseColor(LINE)) }
            clipToOutline = true
            elevation = dp(14f).toFloat()
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        val bar = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(9f), dp(12f), dp(9f)); setBackgroundColor(Color.parseColor(BAR))
        }
        val badge = TextView(c).apply {
            text = "CANVAS"; setTextColor(Color.parseColor(BG)); textSize = 9f; typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f; setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
            background = GradientDrawable().apply { setColor(Color.parseColor(BADGE)); cornerRadius = dp(6f).toFloat() }
        }
        val who = TextView(c).apply {
            text = label; setTextColor(Color.parseColor(MUTED)); textSize = 12f; maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(8f), 0, dp(8f), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val xBtn = TextView(c).apply { text = "✕"; setTextColor(Color.parseColor(MUTED)); textSize = 14f; setPadding(dp(6f), 0, dp(2f), 0) }
        bar.addView(badge); bar.addView(who); bar.addView(xBtn)
                                                                                      
        listOf<View>(badge, who, xBtn).forEach { it.isClickable = false; it.isFocusable = false }

        val v = WebView(c).apply {
            setBackgroundColor(Color.parseColor(BG))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = scroll; isHorizontalScrollBarEnabled = false
            overScrollMode = if (scroll) View.OVER_SCROLL_IF_CONTENT_SCROLLS else View.OVER_SCROLL_NEVER
        }
        v.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            domStorageEnabled = false
            databaseEnabled = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            blockNetworkLoads = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            textZoom = 100
        }
        android.webkit.CookieManager.getInstance().setAcceptCookie(false)
        v.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean = true
            override fun onPageFinished(v: WebView?, url: String?) { widgets[id]?.let { it.loaded = true; feed(it) } }
                                                                                                                       
                                                                                             
            override fun onRenderProcessGone(v: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                main.post { widgets[id]?.let { gone(it) } }
                return true
            }
            override fun shouldInterceptRequest(v: WebView?, req: WebResourceRequest?): WebResourceResponse? {
                val s = req?.url?.scheme ?: ""
                return if (s == "data" || s == "blob") null else WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
        }
        v.addJavascriptInterface(Bridge(id, agent), "GenieCanvas")
        v.loadDataWithBaseURL(null, page(html, scroll), "text/html", "utf-8", null)
        card.addView(bar); card.addView(v)

                                                                            
        val dot = TextView(c).apply {
            text = glyph; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.parseColor(FG))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor(BG)); setStroke(dp(1.5f), Color.parseColor(BADGE)) }
            elevation = dp(10f).toFloat(); visibility = View.GONE; alpha = 0f
            layoutParams = FrameLayout.LayoutParams(dp(52f), dp(52f), Gravity.CENTER)
        }
        val root = FrameLayout(c).apply { setPadding(dp(4f), dp(4f), dp(4f), dp(4f)); clipToPadding = false }
        root.addView(card); root.addView(dot)

        val full = m.widthPixels - dp(16f)
        val wPx = (full * wPct / 100).coerceAtLeast(dp(170f))
        val hPx = dp(hDp.toFloat() + 40f)
        val p = WindowManager.LayoutParams(
            wPx, hPx, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = (m.widthPixels - wPx) / 2; y = -hPx }
        val wd = W(id, agent, root, card, dot, v, who, p, hPx, wPx)
        wd.html = html; wd.data = data; wd.autoSize = autoSize

        val slop = ViewConfiguration.get(c).scaledTouchSlop
        val longMs = ViewConfiguration.getLongPressTimeout().toLong()
        fun grab(target: View, onTap: (Float) -> Unit, onLong: (() -> Unit)?) {
            var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var drag = false; var longDone = false
            val longRun = Runnable { if (!drag) { longDone = true; onLong?.invoke() } }
            target.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = e.rawX; sy = e.rawY; ox = p.x; oy = p.y; drag = false; longDone = false
                        wd.anim?.cancel(); if (onLong != null) main.postDelayed(longRun, longMs); true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - sx).toInt(); val dy = (e.rawY - sy).toInt()
                        if (!drag && (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop)) { drag = true; main.removeCallbacks(longRun) }
                        if (drag) {
                            p.x = (ox + dx).coerceIn(-p.width / 2, m.widthPixels - p.width / 2)
                            p.y = (oy + dy).coerceIn(0, m.heightPixels - dp(60f))
                            try { w.updateViewLayout(root, p) } catch (_: Throwable) {}
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        main.removeCallbacks(longRun)
                        if (drag) wd.moved = true else if (!longDone) onTap(e.x)
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> { main.removeCallbacks(longRun); true }
                    else -> true
                }
            }
        }
                                                                                 
        grab(bar, { tx ->
            val onX = if (bar.layoutDirection == View.LAYOUT_DIRECTION_RTL) tx < xBtn.right + dp(8f) else tx > xBtn.left - dp(8f)
            if (onX) close(id) else setMin(wd, true)
        }, { wd.expanded = !wd.expanded; wd.moved = false; reflow() })
                                                 
        grab(dot, { setMin(wd, false) }, null)

        w.addView(root, p)
        widgets[id] = wd
        card.scaleX = 0.92f; card.scaleY = 0.92f; card.alpha = 0f
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380).setInterpolator(OvershootInterpolator(1.1f)).start()
        reflow()
    }

                                                                                                                         
                                                                                                                     
    private fun feed(wd: W) {
        if (!wd.loaded || wd.data.isEmpty()) return
        wd.web.evaluateJavascript("window.genieData&&window.genieData(" + JSONObject.quote(wd.data) + ")", null)
    }

    private fun setMin(wd: W, min: Boolean) {
        if (wd.minimized == min) return
        wd.minimized = min; wd.expanded = false
        if (min) {
            wd.card.animate().scaleX(0.3f).scaleY(0.3f).alpha(0f).setDuration(220).withEndAction { wd.card.visibility = View.GONE }.start()
            wd.dot.visibility = View.VISIBLE; wd.dot.scaleX = 0.4f; wd.dot.scaleY = 0.4f
            wd.dot.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(90).setDuration(320).setInterpolator(OvershootInterpolator(1.6f)).start()
        } else {
            wd.dot.animate().alpha(0f).scaleX(0.4f).scaleY(0.4f).setStartDelay(0).setDuration(160).withEndAction { wd.dot.visibility = View.GONE }.start()
            wd.card.visibility = View.VISIBLE
            wd.card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(360).setInterpolator(OvershootInterpolator(1.1f)).start()
        }
        wd.moved = false
        reflow()
    }

                                                                                                                                
    private fun reflow() {
        val m = metrics ?: return
        val gap = dp(8f); val left = dp(8f); val right = m.widthPixels - dp(8f)
        var y = dp(52f)
        var rowX = left; var rowH = 0
        val dotSize = dp(60f)
        var dy = (m.heightPixels * 0.30f).toInt()
        for (wd in widgets.values) {
            val target = IntArray(4)
            when {
                wd.minimized -> { target[0] = right - dotSize; target[1] = dy; target[2] = dotSize; target[3] = dotSize; if (!wd.moved) dy += dotSize + gap }
                wd.expanded -> { target[0] = left; target[1] = dp(48f); target[2] = right - left; target[3] = (m.heightPixels * 0.72f).toInt() }
                else -> {
                    val half = wd.wPx <= (right - left) * 0.56f
                    if (half && rowX != left && rowX + wd.wPx <= right) {
                        target[0] = rowX; target[1] = y; rowX += wd.wPx + gap; rowH = maxOf(rowH, wd.hPx)
                    } else {
                        if (rowH > 0) { y += rowH + gap; rowH = 0 }
                        target[0] = if (half) left else (m.widthPixels - wd.wPx) / 2; target[1] = y
                        rowX = if (half) left + wd.wPx + gap else left; rowH = wd.hPx
                        if (!half) { y += wd.hPx + gap; rowH = 0; rowX = left }
                    }
                    target[2] = wd.wPx; target[3] = wd.hPx
                }
            }
            if (wd.moved) { target[0] = wd.p.x; target[1] = wd.p.y }
            animateTo(wd, target)
        }
    }

    private fun animateTo(wd: W, t: IntArray) {
        val w = wm ?: return
        wd.anim?.cancel()
        val s = intArrayOf(wd.p.x, wd.p.y, wd.p.width, wd.p.height)
        if (s.contentEquals(t)) return
        wd.anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = OvershootInterpolator(0.9f)
            addUpdateListener { va ->
                val f = va.animatedValue as Float
                wd.p.x = (s[0] + (t[0] - s[0]) * f).toInt(); wd.p.y = (s[1] + (t[1] - s[1]) * f).toInt()
                wd.p.width = maxOf(1, (s[2] + (t[2] - s[2]) * f).toInt()); wd.p.height = maxOf(1, (s[3] + (t[3] - s[3]) * f).toInt())
                try { w.updateViewLayout(wd.root, wd.p) } catch (_: Throwable) {}
            }
            start()
        }
    }

                                                                                                                       
    private fun gone(wd: W) {
        widgets.remove(wd.id)
        wd.anim?.cancel()
        try { wm?.removeView(wd.root) } catch (_: Throwable) {}
        try { wd.web.destroy() } catch (_: Throwable) {}
        reflow()
    }

    private fun close(id: String, reflow: Boolean = true) {
        val wd = widgets.remove(id) ?: return
        wd.anim?.cancel()
        wd.web.let { it.stopLoading(); it.clearCache(true); it.clearHistory(); it.removeJavascriptInterface("GenieCanvas"); it.destroy() }
        try { wm?.removeView(wd.root) } catch (_: Throwable) {}
        if (reflow) reflow()
    }

                                                                                                                            
                                                                                                                            
                                                                                                                              
    private fun applySize(id: String, hDp: Int, wPct: Int) {
        val wd = widgets[id] ?: return
        if (!wd.autoSize) return
        val now = System.currentTimeMillis()
        if (now - wd.lastSize < 125) return
        wd.lastSize = now
        val m = metrics ?: return
        val h = dp(hDp.coerceIn(90, 620).toFloat() + 40f)
        val w = ((m.widthPixels - dp(16f)) * wPct.coerceIn(40, 100) / 100).coerceAtLeast(dp(170f))
        if (h == wd.hPx && w == wd.wPx) return
        wd.hPx = h; wd.wPx = w
        if (!wd.minimized && !wd.expanded) reflow()
    }

    private class Bridge(private val id: String, private val agent: String) {
                                                                                                                          
        @JavascriptInterface fun reply(text: String?) {
            val wd = widgets[id] ?: return
            val now = System.currentTimeMillis()
            if (now - wd.lastReply < REPLY_GAP_MS) return
            val t = (text ?: "").replace(Regex("[\\u0000-\\u001F\\u007F]+"), " ").trim().take(MAX_REPLY)
            if (t.isEmpty()) return
            if (now - wd.lastOut < OUT_GAP_MS || wd.outBurst >= OUT_BURST) return
            wd.lastReply = now
            synchronized(replies) {
                if (replies.size >= 50) replies.removeAt(0)
                replies.add(JSONObject().put("id", id).put("agent", agent).put("text", t).put("t", now))
            }
                                                                                                                            
                                                                                                                              
                                                                                                    
            wd.lastOut = now; wd.outBurst++
            main.postDelayed({ widgets[id]?.let { it.outBurst = maxOf(0, it.outBurst - 1) } }, OUT_BURST_WINDOW_MS)
            Outbox.enqueue(JSONObject().put("kind", "canvas_reply").put("wid", id).put("agent", agent).put("text", t).put("ts", now))
        }

                                                                                                      
        @JavascriptInterface fun size(hDp: Int, wPct: Int) { main.post { applySize(id, hDp, wPct) } }
    }
}
