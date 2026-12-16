package com.fire17.genie

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log

   
                                                                                                                       
                                                                                                                     
                                                                                                                      
                                                                                                       
  
                                                                                                                      
                                                                                               
   
object GeminiWidget {
    const val TAG = "GenieWidgetHost"
                                                               
    const val HOST_ID = 0x6E1E
                                                                                         
    const val MIC_RELEASE_MS = 350L
    private const val PREFS = "gemini_widget_proto"
    private val main = Handler(Looper.getMainLooper())

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

                                                                                                  
    fun boundId(ctx: Context, want: String): Int = prefs(ctx).getInt("id_$want", 0)

    fun save(ctx: Context, want: String, id: Int) {
        prefs(ctx).edit().putInt("id_$want", id).apply()
        Log.i(TAG, "saved $want widget id=$id")
    }

    fun clear(ctx: Context, want: String) {
        prefs(ctx).edit().remove("id_$want").apply()
        Log.i(TAG, "cleared $want widget id")
    }

    fun packagesFor(want: String): List<String> = if (want == "chatgpt") listOf(GeminiCommand.CHATGPT) else GeminiCommand.GEMINI_PKGS

                                                                                                                    
    fun find(ctx: Context, want: String): AppWidgetProviderInfo? {
        val awm = AppWidgetManager.getInstance(ctx)
        val pm = ctx.packageManager
        for (pkg in packagesFor(want)) {
            val infos = try { awm.getInstalledProvidersForPackage(pkg, null) } catch (t: Throwable) {
                Log.w(TAG, "providers($pkg) failed: ${t.javaClass.simpleName}: ${t.message}"); emptyList()
            }
            Log.i(TAG, "providers($pkg): ${infos.size}")
            val mapped = infos.map { i ->
                val label = try { i.loadLabel(pm) ?: "" } catch (_: Throwable) { "" }
                Log.i(TAG, "  ${i.provider.flattenToShortString()} label=\"$label\" min=${i.minWidth}x${i.minHeight} " +
                    "configure=${i.configure?.flattenToShortString()} category=${i.widgetCategory}")
                i to GeminiCommand.Provider(i.provider.packageName, i.provider.className, label, i.minWidth, i.minHeight)
            }
            val p = GeminiCommand.pick(pkg, mapped.map { it.second }, want) ?: continue
            val hit = mapped.first { it.second == p }.first
            Log.i(TAG, "picked for $want: ${hit.provider.flattenToShortString()} (\"${p.label}\")")
            return hit
        }
        Log.i(TAG, "no $want widget provider found")
        return null
    }

                                                                                                           
    fun enabled(ctx: Context): Boolean {
        val id = boundId(ctx, "gemini")
        val info = if (id != 0) try { AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id) } catch (_: Throwable) { null } else null
        val ok = GeminiCommand.hookEnabled(id, info?.provider?.packageName in GeminiCommand.GEMINI_PKGS)
        Log.i(TAG, "hook enabled=$ok (id=$id provider=${info?.provider?.flattenToShortString()})")
        return ok
    }

       
                                                                                                                    
                                                                                                                     
       
    fun voice(ctx: Context, said: String): Boolean {
        if (!GeminiCommand.isOpenGemini(said) || !enabled(ctx)) return false
        val app = ctx.applicationContext
        Log.i(TAG, "voice: open-gemini matched; opening the hosted widget panel (auto Live) in ${MIC_RELEASE_MS}ms")
        main.postDelayed({
            try {
                app.startActivity(Intent(app, GeminiWidgetActivity::class.java)
                    .putExtra(GeminiWidgetActivity.EXTRA_AUTO, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                Log.i(TAG, "voice: panel start sent")
            } catch (t: Throwable) {
                Log.w(TAG, "voice: panel start refused (${t.javaClass.simpleName}); fallback")
                fallback(app)
            }
        }, MIC_RELEASE_MS)
        return true
    }

                                                                                               
    fun open(ctx: Context, ai: GeminiCommand.Ai): Boolean {
        val pm = ctx.packageManager
        for (target in GeminiCommand.openTargets(ai, pm.getLaunchIntentForPackage(ai.pkg) != null)) {
            val i = if (target == ai.web) Intent(Intent.ACTION_VIEW, Uri.parse(target)) else pm.getLaunchIntentForPackage(target) ?: continue
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Log.i(TAG, "button ${ai.id}: opened $target")
                return true
            } catch (t: Throwable) { Log.w(TAG, "button ${ai.id}: $target refused (${t.javaClass.simpleName})") }
        }
        Log.w(TAG, "button ${ai.id}: nothing opened")
        return false
    }

                                                                                                    
    fun fallback(ctx: Context): Boolean {
        for (pkg in listOf(GeminiCommand.BARD, GeminiCommand.GOOGLE)) {
            val i = ctx.packageManager.getLaunchIntentForPackage(pkg)
            if (i == null) { Log.i(TAG, "fallback: no launcher intent for $pkg"); continue }
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Log.i(TAG, "fallback: launched $pkg")
                return true
            } catch (t: Throwable) { Log.w(TAG, "fallback: $pkg refused (${t.javaClass.simpleName})") }
        }
        Log.w(TAG, "fallback: nothing launched")
        return false
    }
}
