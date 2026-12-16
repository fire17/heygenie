package com.fire17.genie

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject

   
                                                                                                                                                      
                                                                                                                                   
                                                                                                                   
                                                                                                               
  
                    
                                                                                                               
                                                                                                                  
                                                                                                         
                                                                                                            
                                                                                                             
                                                                        
                                                                                                                       
                                                                                                                     
   
object Ding {
    private const val TAG = "GenieDing"
    private const val PAGE = "file:///android_asset/ding/ding.html"
    private val main = Handler(Looper.getMainLooper())

    private val TYPE_RE = Regex("^[a-z0-9_]{1,32}$")
    private val WA_ME_RE = Regex("^https://wa\\.me/[0-9]{7,15}$")
    private val INVITE_RE = Regex("^https://chat\\.whatsapp\\.com/[A-Za-z0-9]{10,40}$")
    private val TONES = setOf("success", "error", "warning", "info")
    private val AVATAR_RE = Regex("^\\p{L}{1,2}$")

    private var wm: WindowManager? = null
    private var web: WebView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var attached = false
    private var ready = false
    private val pending = mutableListOf<String>()
    private var app: Context? = null
    private var gen = 0
    @Volatile private var stageOn = false
    private var lastStage = ""
    private var stageType = ""
    private var eventKey = ""
    private var eventChat: String? = null
    private var detailsId: String? = null                                                                                    
    private var touchable = false
    private var heightPx = 0

    private fun theme(ctx: Context) = GenieTheme.get(ctx).sec("ding")
    fun enabled(ctx: Context): Boolean = GenieTheme.json(ctx).optJSONObject("ding")?.optBoolean("enabled", true) ?: true

                                                                                                       

                                                                                                                          
                                                                                                                       
                                                                                                
    fun event(ctx: Context, cmd: JSONObject): JSONObject {
        val a = ctx.applicationContext
        val r = JSONObject().put("spoken", false)
        val type = cmd.optString("type")
        if (!TYPE_RE.matches(type)) return r.put("ok", false).put("error", "bad type")
        val title = clean(cmd.optString("title"), 80)
        if (title.isEmpty()) return r.put("ok", false).put("error", "empty title")
        val body = clean(cmd.optString("body"), 200)
        val icon = clean(cmd.optString("icon"), 8).takeIf { s -> s.none { it.isLetterOrDigit() } } ?: ""
        val toneIn = cmd.optString("tone").lowercase()
        val kind = if (toneIn in TONES) toneIn else "info"
        val sound = toneIn in TONES && !cmd.optBoolean("silent", false) && theme(a).j.optBoolean("eventSound", true)
        val ttl = cmd.optLong("ttl_ms", 6000L).coerceIn(1500L, 30000L)
        val chat = cmd.optString("chat").trim().takeIf { chatAllowed(a, it) }
        val why = when {
            !enabled(a) -> "ding off"
            !Settings.canDrawOverlays(a) -> "no overlay permission"
            a.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true -> "locked"
            a.getSystemService(PowerManager::class.java)?.isInteractive != true -> "screen off"
            stageOn -> "busy"
            else -> null
        }
        if (why != null) return r.put("ok", true).put("shown", false).put("reason", why)
        val key = "e" + System.currentTimeMillis().toString(36)
        val o = JSONObject().put("key", key).put("type", kind).put("title", if (icon.isEmpty()) title else "$icon $title")
            .put("duration", ttl)
        if (body.isNotEmpty()) o.put("desc", body)
        if (sound) o.put("tone", kind)
        if (cmd.optBoolean("loading", false)) o.put("type", "loading")
        if (cmd.has("progress")) cmd.optDouble("progress", Double.NaN).takeIf { it in 0.0..1.0 }?.let { o.put("progress", it) }
        clean(cmd.optString("meta"), 24).takeIf { it.isNotEmpty() }?.let { o.put("meta", it) }
        cmd.optString("avatar").trim().takeIf { AVATAR_RE.matches(it) }?.let { o.put("avatar", it.uppercase()) }
        main.post {
            if (stageOn) return@post
            eventKey = key; eventChat = chat; detailsId = null
            try { ensure(a, touch = true) } catch (t: Throwable) { Log.w(TAG, "event: ${t.javaClass.simpleName}"); return@post }
            js("genie.update(${o})")                                                                                               
        }
        return r.put("ok", true).put("shown", true).put("type", type)
    }

                                                                                                                            

                                                                                                                        
                                                                                                                    
    fun approvalToast(ctx: Context, id: String, title: String, hint: String, ttlMs: Long): Boolean {
        val a = ctx.applicationContext
        if (!Regex("^a[0-9a-f]{8}$").matches(id)) return false
        val why = when {
            !enabled(a) -> "ding off"
            !Settings.canDrawOverlays(a) -> "no overlay permission"
            a.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true -> "locked"
            a.getSystemService(PowerManager::class.java)?.isInteractive != true -> "screen off"
            stageOn -> "busy"
            else -> null
        }
        if (why != null) { Log.i(TAG, "request toast not shown: $why"); return false }
        val key = "p$id"
        val o = JSONObject().put("key", key).put("type", "warning").put("title", "🔐 " + clean(title, 80))
            .put("desc", clean(hint, 120)).put("duration", ttlMs.coerceIn(1500L, 60000L))
        if (theme(a).j.optBoolean("eventSound", true)) o.put("tone", "warning")
        main.post {
            if (stageOn) return@post
            eventKey = key; eventChat = null; detailsId = id
            try { ensure(a, touch = true) } catch (t: Throwable) { Log.w(TAG, "request: ${t.javaClass.simpleName}"); return@post }
            js("genie.update(${o})")
        }
        return true
    }

    private fun clean(s: String, max: Int): String =
        s.replace(Regex("[\\u0000-\\u001F\\u007F\\u2028\\u2029]+"), " ").trim().let { if (it.length > max) it.take(max - 1) + "…" else it }

                                                                                               
    private fun chatAllowed(ctx: Context, u: String): Boolean {
        if (WA_ME_RE.matches(u)) return true
        if (!INVITE_RE.matches(u)) return false
        val own = try { ConnectionKey.openTo(ctx)?.takeIf { it.optString("open") == "group" }?.optString("invite") } catch (_: Throwable) { null }
        return own != null && own == u
    }

    private fun onTap(key: String) {
        val a = app ?: return
        val req = detailsId
        if (req != null && key.isNotEmpty() && key == eventKey && key == "p$req") { detailsId = null; Approvals.openDetails(a, req); return }
        val u = eventChat
        if (key.isEmpty() || key != eventKey || u == null) return
        eventChat = null
        if (chatAllowed(a, u)) openChat(a, u)
    }

                                                                                                          
    private fun openChat(a: Context, u: String) {
        try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (t: Throwable) { Log.w(TAG, "chat: ${t.javaClass.simpleName}") }
    }

                                                                                                               

                                                                                                         
    fun stage(ctx: Context, type: String, title: String, desc: String, durationMs: Long) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { stage(ctx, type, title, desc, durationMs) }; return }
        val a = ctx.applicationContext
        if (!enabled(a)) return
        val sig = "$type|$title|$desc"
        if (stageOn && sig == lastStage) return
        val o = JSONObject().put("key", "stage").put("type", type).put("title", clean(title, 90))
            .put("duration", durationMs)
        val d = clean(desc, 160)
        if (d.isNotEmpty()) o.put("desc", d)
        val first = !stageOn
        stageOn = true; lastStage = sig; stageType = type
        eventKey = ""; eventChat = null; detailsId = null
        try { ensure(a, touch = true) } catch (t: Throwable) { Log.w(TAG, "stage: ${t.javaClass.simpleName}"); return }
        js(if (first) "genie.show($o)" else "genie.update($o)")
    }

                                                                                                                 
    fun overlayClosed() = main.post {
        if (!stageOn) return@post
        if (stageType == "loading") js("genie.dismiss('stage')")
    }

    fun themeChanged(ctx: Context) = main.post { if (web != null) js("genie.configure(${config(ctx.applicationContext)})") }

                                                                                          

    private fun windowContext(a: Context): Context {
        if (Build.VERSION.SDK_INT < 30) return a
        val d = a.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return a
        return a.createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }

    private fun flags(touch: Boolean): Int {
        var f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (!touch) f = f or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return f
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun ensure(a: Context, touch: Boolean) {
        app = a
        gen++
        val t = theme(a)
        val d = a.resources.displayMetrics.density
        if (web == null) {
            val c = windowContext(a)
            wm = c.getSystemService(WindowManager::class.java)
            ready = false
            web = WebView(c).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
                overScrollMode = WebView.OVER_SCROLL_NEVER
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.blockNetworkLoads = true
                settings.allowContentAccess = false
                settings.mediaPlaybackRequiresUserGesture = false                                             
                settings.textZoom = 100
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                                                                                                                            
                                                                             
                    override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                        main.post { rendererGone(view) }
                        return true
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onPermissionRequest(request: PermissionRequest) = request.deny()
                }
                addJavascriptInterface(Bridge(), "GenieDing")
                loadUrl(PAGE)
            }
            heightPx = (t.f("windowDp", 132f) * d).toInt()
        }
        val p = lp ?: WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags(touch), PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            title = "GenieDing"
            windowAnimations = 0
            y = t.dp("topDp", 0f).toInt()
        }.also { lp = it }
        val w = wm ?: return
        if (!attached) {
            p.flags = flags(touch); touchable = touch
            w.addView(web, p)
            attached = true
        } else if (touch != touchable) {
            p.flags = flags(touch); touchable = touch
            try { w.updateViewLayout(web, p) } catch (_: Throwable) {}
        }
    }

    private fun js(code: String) {
        val v = web ?: return
        if (!ready) { pending += code; return }
        v.evaluateJavascript("window.genie&&$code", null)
    }

                                                                                                                 
                                                                   
    private fun config(a: Context): JSONObject =
        JSONObject().put("volume", theme(a).f("volume", 0.5f).coerceIn(0f, 1f).toDouble())

    private fun onReady(ua: String) {
        val a = app ?: return
        ready = true
        Log.i(TAG, "ding ready (${Regex("Chrome/[0-9.]+").find(ua)?.value ?: "webview"})")
        web?.evaluateJavascript("window.genie&&genie.configure(${config(a)})", null)
        val q = pending.toList(); pending.clear()
        q.forEach { js(it) }
    }

                                                                                                                       
                                                                          
    private fun rendererGone(dead: WebView) {
        if (web !== dead) return
        try { wm?.removeViewImmediate(dead) } catch (_: Throwable) {}
        try { dead.destroy() } catch (_: Throwable) {}
        web = null; attached = false; ready = false; pending.clear()
        stageOn = false; lastStage = ""; stageType = ""; eventKey = ""; eventChat = null; detailsId = null
        Log.w(TAG, "ding renderer gone; window dropped")
    }

                                                                                                         
    private fun onIdle() {
        val g = gen
        main.postDelayed({
            if (g != gen || !attached) return@postDelayed
            web?.evaluateJavascript("window.genie?genie.count():0") { n ->
                if (g != gen || (n?.toIntOrNull() ?: 0) > 0) return@evaluateJavascript
                try { wm?.removeViewImmediate(web) } catch (_: Throwable) {}
                attached = false; stageOn = false; lastStage = ""; stageType = ""; eventKey = ""; eventChat = null; detailsId = null
            }
        }, 250)
    }

    private fun onSize(cssPx: Float) {
        val a = app ?: return
        val p = lp ?: return
        val d = a.resources.displayMetrics.density
        val want = ((cssPx + 28f) * d).toInt().coerceIn((60 * d).toInt(), (a.resources.displayMetrics.heightPixels * 0.45f).toInt())
        if (kotlin.math.abs(want - p.height) < (4 * d).toInt() && want <= p.height) return
        p.height = want; heightPx = want
        if (attached) try { wm?.updateViewLayout(web, p) } catch (_: Throwable) {}
    }

    private class Bridge {
        @JavascriptInterface fun ready(ua: String) { main.post { onReady(ua) } }
        @JavascriptInterface fun idle() { main.post { onIdle() } }
        @JavascriptInterface fun tap(key: String) { main.post { onTap(key) } }
        @JavascriptInterface fun size(px: Float) { main.post { onSize(px) } }
    }
}
