package com.fire17.genie

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

                                                                                              
internal object HaloOverlay {
    private const val MAIN_WAIT_MS = 1500L
    private val main = Handler(Looper.getMainLooper())
                                                                                   
    private var web: WebView? = null
    private var manager: WindowManager? = null
    private var owner: Context? = null
    private var generation = 0L
    private var visualReady = false
    private var wasAttached = false
    private var startedAt = 0L
    private var lastReason: String? = null
    private var activeTicket: Ticket? = null
    private class Ticket(val deadline: Long) {
        val cancelled = AtomicBoolean(false)
        fun valid() = !cancelled.get() && SystemClock.uptimeMillis() < deadline
    }

                                                                                               
    fun command(ctx: Context, cmd: JSONObject): JSONObject {
        val fields = cmd.keys().asSequence().associateWith { cmd.opt(it) }
        val parsed = HaloPolicy.parse(fields)
        if (parsed.action == null) return status(ctx).put("ok", false).put("reason", parsed.reason ?: "invalid_command")
        return perform(ctx, parsed.action)
    }

    fun status(ctx: Context): JSONObject = perform(ctx, HaloPolicy.Action.STATUS)
    fun show(ctx: Context): JSONObject = perform(ctx, HaloPolicy.Action.SHOW)
    fun hide(ctx: Context): JSONObject = perform(ctx, HaloPolicy.Action.HIDE)

    private fun perform(ctx: Context, action: HaloPolicy.Action): JSONObject {
        val app = ctx.applicationContext ?: return failure("no_application_context")
        val ticket = Ticket(SystemClock.uptimeMillis() + MAIN_WAIT_MS)
        val operation = Callable {
            if (!ticket.valid()) failure("main_timeout")
            else when (action) {
                HaloPolicy.Action.SHOW -> showOnMain(app, ticket)
                HaloPolicy.Action.HIDE -> { removeOnMain(); result() }
                HaloPolicy.Action.STATUS -> { enforceSafety(); result() }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) return operation.call()
        val task = FutureTask(operation)
        if (!main.post(task)) return failure("main_unavailable")
        return try {
            task.get(MAIN_WAIT_MS, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            ticket.cancelled.set(true)
            task.cancel(false)
            main.removeCallbacks(task)
                                                                                    
            if (action == HaloPolicy.Action.SHOW) main.post {
                if (activeTicket === ticket) removeOnMain("main_timeout")
            }
            failure("main_timeout")
        }
    }

    private fun failure(reason: String): JSONObject = JSONObject()
        .put("ok", false).put("shown", false).put("attached", false)
        .put("ready", false).put("pending", false).put("reason", reason)

    private fun result(): JSONObject {
        val v = web
        val attached = v?.isAttachedToWindow == true
        val visible = v != null && attached && v.visibility == View.VISIBLE && v.windowVisibility == View.VISIBLE && v.isShown
        if (attached) wasAttached = true
        val state = HaloPolicy.State(attached, visible, visualReady, v != null)
        return JSONObject().put("ok", lastReason == null)
            .put("shown", state.shown).put("attached", attached)
            .put("ready", state.ready).put("pending", state.pending)
            .also { out -> lastReason?.let { out.put("reason", it) } }
    }

    private fun blocked(ctx: Context): String? = try {
        val power = ctx.getSystemService(PowerManager::class.java)
        val lock = ctx.getSystemService(KeyguardManager::class.java)
        when {
            !Settings.canDrawOverlays(ctx) -> "overlay_permission_missing"
            power == null || lock == null -> "device_state_unavailable"
            !power.isInteractive -> "screen_off"
            lock.isKeyguardLocked || lock.isDeviceLocked -> "phone_locked"
            else -> null
        }
    } catch (_: Exception) { "device_state_unavailable" }

    private fun current(v: WebView, gen: Long): Boolean =
        web === v && generation == gen && activeTicket?.cancelled?.get() != true

    private val safety = object : Runnable {
        override fun run() {
            enforceSafety()
            if (web != null) main.postDelayed(this, 500L)
        }
    }

    private fun enforceSafety() {
        if (web == null) return
        val app = owner
        val why = if (app == null) "device_state_unavailable" else blocked(app)
        if (why != null) removeOnMain(why)
        else if (wasAttached && web?.isAttachedToWindow != true) removeOnMain("detached")
        else if (!visualReady && SystemClock.uptimeMillis() - startedAt >= 6000L) removeOnMain("render_timeout")
        else if (web?.isAttachedToWindow == true) wasAttached = true
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun showOnMain(app: Context, ticket: Ticket): JSONObject {
        blocked(app)?.let {
            removeOnMain(it)
            return result()
        }
        if (web != null) { enforceSafety(); if (web != null) return result() }                                   
        removeOnMain()
        val systemMaximum = if (Build.VERSION.SDK_INT >= 31) {
            try { app.getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch }
            catch (_: Exception) { null }
        } else null
        val windowAlpha = HaloPolicy.opacity(Build.VERSION.SDK_INT, systemMaximum)
            ?: return failure("unsafe_opacity")
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            ?: return failure("window_manager_unavailable")
        val gen = ++generation
        activeTicket = ticket
        owner = app
        var candidate: WebView? = null
        try {
            val v = WebView(app)
            candidate = v
            v.setBackgroundColor(Color.TRANSPARENT)
            v.isVerticalScrollBarEnabled = false
            v.isHorizontalScrollBarEnabled = false
            v.isClickable = false
            v.settings.apply {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                allowFileAccessFromFileURLs = false
                allowUniversalAccessFromFileURLs = false
                blockNetworkLoads = true
                domStorageEnabled = false
                databaseEnabled = false
                cacheMode = WebSettings.LOAD_NO_CACHE
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                setGeolocationEnabled(false)
            }
            v.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = true
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
                    if (request != null && HaloPolicy.assetAllowed(request.url.toString())) null
                    else WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!current(v, gen) || url != HaloPolicy.PAGE_URL) return
                    v.postVisualStateCallback(gen, object : WebView.VisualStateCallback() {
                        override fun onComplete(requestId: Long) {
                            if (!current(v, gen) || requestId != gen) return
                            enforceSafety()
                            if (current(v, gen) && v.isAttachedToWindow && v.isShown) visualReady = true
                        }
                    })
                }
                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (current(v, gen) && request != null && HaloPolicy.assetAllowed(request.url.toString())) {
                        removeOnMain("asset_error")
                    }
                }
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (current(v, gen)) removeOnMain("renderer_gone")
                    return true
                }
            }
            val side = (app.resources.displayMetrics.density * 150).toInt().coerceAtLeast(1)
            val lp = WindowManager.LayoutParams(
                side, side, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = (16 * app.resources.displayMetrics.density).toInt()
                y = (app.resources.displayMetrics.heightPixels * 0.55f).toInt()
                this.alpha = windowAlpha
            }
            if (!ticket.valid()) { v.destroy(); return failure("main_timeout") }
            wm.addView(v, lp)
            manager = wm
            web = v
            visualReady = false
            wasAttached = v.isAttachedToWindow
            v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                    if (current(v, gen)) wasAttached = true
                }
                override fun onViewDetachedFromWindow(view: View) {
                    if (current(v, gen)) removeOnMain("detached")
                }
            })
            startedAt = SystemClock.uptimeMillis()
            lastReason = null
            if (!ticket.valid()) { removeOnMain("main_timeout"); return result() }
            v.resumeTimers()
            v.onResume()
            v.loadUrl(HaloPolicy.PAGE_URL)
            main.removeCallbacks(safety)
            main.postDelayed(safety, 500L)
            return result()                                                   
        } catch (_: Exception) {
            if (candidate === web) removeOnMain("show_failed")
            else {
                try { candidate?.let { wm.removeViewImmediate(it) } } catch (_: Exception) {}
                try { candidate?.destroy() } catch (_: Exception) {}
                owner = null
                activeTicket = null
                lastReason = "show_failed"
            }
            return failure("show_failed")
        }
    }

    private fun removeOnMain(reason: String? = null) {
        generation++
        val v = web
        val wm = manager
        web = null
        manager = null
        owner = null
        activeTicket = null
        visualReady = false
        wasAttached = false
        lastReason = reason
        main.removeCallbacks(safety)
        if (v != null) {
            try { v.stopLoading() } catch (_: Exception) {}
            try { wm?.removeViewImmediate(v) } catch (_: Exception) {}
            try { v.destroy() } catch (_: Exception) {}
        }
    }
}
