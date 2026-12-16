package com.fire17.genie

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.fire17.genie.Ui.add
import com.fire17.genie.Ui.dp

   
                                                                                                                 
                                                                                                                       
                                                                                                                         
                                                                                                                    
                                                                                      
   
class GeminiWidgetActivity : Activity() {
    companion object {
        const val EXTRA_AUTO = "auto_live"
        private const val REQ_BIND = 41
        private const val REQ_CONFIGURE = 42
        private const val TRIES = 12
        private const val TRY_MS = 250L
                                                                                                    
        private const val CAME_UP_MS = 2_500L
    }

    private val tag = GeminiWidget.TAG
    private lateinit var awm: AppWidgetManager
    private lateinit var host: AppWidgetHost
    private val hosted = mutableMapOf<String, AppWidgetHostView>()
    private val main = Handler(Looper.getMainLooper())
    private var pendingWant: String? = null
    private var pendingId = 0
    private var auto = false
    private var clickedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        awm = AppWidgetManager.getInstance(this)
        host = AppWidgetHost(applicationContext, GeminiWidget.HOST_ID)
        pendingWant = savedInstanceState?.getString("pw"); pendingId = savedInstanceState?.getInt("pid") ?: 0
        build()
        auto = savedInstanceState == null && intent.getBooleanExtra(EXTRA_AUTO, false)
        if (auto) autoLive()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_AUTO, false)) { auto = true; autoLive() }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("pw", pendingWant); out.putInt("pid", pendingId)
    }

    override fun onStart() {
        super.onStart()
        try { host.startListening() } catch (t: Throwable) { Log.w(tag, "startListening failed: ${t.javaClass.simpleName}: ${t.message}") }
    }

    override fun onPause() {
        super.onPause()
        if (clickedAt != 0L) Log.i(tag, "auto: Genie paused ${System.currentTimeMillis() - clickedAt}ms after the click (something came up)")
    }

    override fun onStop() {
        super.onStop()
        try { host.stopListening() } catch (_: Throwable) {}
        if (auto && clickedAt != 0L) { Log.i(tag, "auto: done, closing the panel"); finish() }
    }

    private fun build() {
        hosted.clear()
        val col = Ui.column(this)
        col.add(Ui.text(this, "Gemini Live דרך ג׳יני", 30f, Ui.GOLD, bold = true))
        col.add(Ui.text(this, "ג׳יני נשאר העוזר שלך. כאן יושב הווידג׳ט הרשמי של Gemini; הכפתור Live שלו עובד מכאן, ואפשר גם לומר \"היי ג׳יני, פתח ג׳מיני\".", 18f, Ui.DIM), top = dp(6))
        section(col, "gemini", "Gemini")
        section(col, "chatgpt", "ChatGPT")
        col.add(Ui.button(this, "🎙️  פתח Gemini Live", Ui.OK) { auto = false; autoLive() }, top = dp(18))
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(col) })
    }

    private fun section(col: LinearLayout, want: String, name: String) {
        val id = GeminiWidget.boundId(this, want)
        val info = if (id != 0) try { awm.getAppWidgetInfo(id) } catch (_: Throwable) { null } else null
        if (id != 0 && info == null) { Log.i(tag, "$want: stored id=$id no longer bound; forgetting it"); GeminiWidget.clear(this, want) }
        if (info != null) {
            Log.i(tag, "$want: hosting id=$id ${info.provider.flattenToShortString()}")
            val v = host.createView(this, id, info)                                                                            
            val wDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt() - 40
            val hDp = if (want == "gemini") 180 else 120
            try {
                if (Build.VERSION.SDK_INT >= 31) v.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp.toFloat(), hDp.toFloat())))
                else @Suppress("DEPRECATION") v.updateAppWidgetSize(Bundle(), wDp, hDp, wDp, hDp)
            } catch (t: Throwable) { Log.w(tag, "$want: size hint failed: ${t.javaClass.simpleName}") }
            hosted[want] = v
            col.add(v, h = dp(hDp), top = dp(14))
            return
        }
        val p = GeminiWidget.find(this, want)
        if (p == null) {
            if (want == "gemini") col.add(Ui.text(this, "לא מצאתי ווידג׳ט של Gemini בטלפון.", 18f, Ui.DIM), top = dp(14))
            return
        }
        col.add(Ui.button(this, "➕  הצג כאן את הווידג׳ט של $name", Ui.GOLD) { bind(want, p) }.apply { textSize = 18f }, top = dp(14))
    }

                                                                                                                         
    private fun bind(want: String, p: AppWidgetProviderInfo) {
        val id = host.allocateAppWidgetId()
        val ok = try { awm.bindAppWidgetIdIfAllowed(id, p.provider) } catch (t: Throwable) {
            Log.w(tag, "bind $want: bindAppWidgetIdIfAllowed threw ${t.javaClass.simpleName}: ${t.message}"); false
        }
        Log.i(tag, "bind $want: id=$id provider=${p.provider.flattenToShortString()} allowed=$ok")
        if (ok) { configureOrSave(want, id, p); return }
        pendingWant = want; pendingId = id
        Log.i(tag, "bind $want: asking the one-time consent (ACTION_APPWIDGET_BIND)")
        try {
            startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, p.provider), REQ_BIND)
        } catch (t: Throwable) {
            Log.w(tag, "bind $want: consent screen refused ${t.javaClass.simpleName}"); host.deleteAppWidgetId(id); pendingWant = null
        }
    }

    private fun configureOrSave(want: String, id: Int, p: AppWidgetProviderInfo?) {
        if (p?.configure != null) {
            pendingWant = want; pendingId = id
            Log.i(tag, "bind $want: provider has a configure activity ${p.configure.flattenToShortString()}")
            try { host.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIGURE, null); return }
            catch (t: Throwable) { Log.w(tag, "bind $want: configure refused ${t.javaClass.simpleName}; keeping the widget unconfigured") }
        }
        val old = GeminiWidget.boundId(this, want)
        if (old != 0 && old != id) host.deleteAppWidgetId(old)
        GeminiWidget.save(this, want, id)
        pendingWant = null
        build()
    }

    @Deprecated("Activity result API is fine for a prototype")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val want = pendingWant ?: return
        val id = pendingId
        Log.i(tag, "result req=$req res=$res for $want id=$id")
        if (res != RESULT_OK) {
            Log.i(tag, "$want: consent/configure declined; widget id $id released")
            host.deleteAppWidgetId(id); pendingWant = null; build(); return
        }
        if (req == REQ_BIND) configureOrSave(want, id, awm.getAppWidgetInfo(id)) else configureOrSave(want, id, null)
    }

                                                                                                         

    private fun kids(v: View): List<View> = (v as? ViewGroup)?.let { g -> (0 until g.childCount).map { g.getChildAt(it) } } ?: emptyList()
    private fun label(v: View): CharSequence? = v.contentDescription?.takeIf { it.isNotBlank() } ?: (v as? TextView)?.text

    private fun dump(v: View, depth: Int = 0) {
        val id = if (v.id != View.NO_ID) try { resources.getResourceEntryName(v.id) } catch (_: Throwable) { "#${v.id}" } else "-"
        Log.i(tag, "  ".repeat(depth) + "${v.javaClass.simpleName} id=$id clickable=${v.isClickable} desc=\"${v.contentDescription ?: ""}\" " +
            "text=\"${(v as? TextView)?.text ?: ""}\" shown=${v.isShown}")
        kids(v).forEach { dump(it, depth + 1) }
    }

    private fun autoLive() {
        val v = hosted["gemini"]
        Log.i(tag, "auto: start (hosted gemini=${v != null})")
        if (v == null) { Log.i(tag, "auto: no hosted Gemini widget -> fallback"); GeminiWidget.fallback(this); return }
        var tries = 0
        main.post(object : Runnable {
            override fun run() {
                val t = GeminiCommand.findClickTarget(v, ::kids, ::label, { it.isClickable && it.isEnabled }, GeminiCommand::isLiveLabel)
                if (t != null) {
                    Log.i(tag, "auto: Live target ${t.javaClass.simpleName} desc=\"${t.contentDescription ?: ""}\" text=\"${(t as? TextView)?.text ?: ""}\" after ${tries + 1} look(s)")
                    clickedAt = System.currentTimeMillis()
                    val handled = t.performClick()
                    Log.i(tag, "auto: performClick handled=$handled (Gemini's PendingIntent fired if its click listener ran)")
                    main.postDelayed({
                        if (!isFinishing && hasWindowFocus()) {
                            Log.w(tag, "auto: Genie still in front ${CAME_UP_MS}ms after the click: nothing came up -> fallback")
                            GeminiWidget.fallback(this@GeminiWidgetActivity)
                        }
                    }, CAME_UP_MS)
                    return
                }
                if (++tries < TRIES) { main.postDelayed(this, TRY_MS); return }
                Log.w(tag, "auto: no Live button after $tries looks; hosted tree:")
                dump(v)
                GeminiWidget.fallback(this@GeminiWidgetActivity)
            }
        })
    }
}
