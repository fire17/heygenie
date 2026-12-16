package com.fire17.genie

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.json.JSONObject
import rikka.shizuku.Shizuku

   
                                                                                                  
                                                                                                             
                                                                                                     
                                                                                                               
  
                                                                                                               
                                                                                                                    
                                                                               
   
object ShizukuClipSource {
    private const val PREFS = "genie-shizuku"
    private const val KEY = "shizuku_clip_enabled"
    private const val SHELL_UID = 2000
    const val REQ = 72                                                                                     
    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var hooked = false
    @Volatile private var service: IGenieClipService? = null
    @Volatile private var lastClipMs = 0L
    @Volatile private var count = 0L
    @Volatile private var state = "off"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(c: Context) = BuildConfig.SHIZUKU_UI && prefs(c).getBoolean(KEY, false)
    fun listening() = service != null

                                                                                                       
    private inline fun <T> safe(fallback: T, block: () -> T): T = try { block() } catch (_: Throwable) { fallback }
    fun available() = safe(false) { Shizuku.pingBinder() && !Shizuku.isPreV11() }
    private fun shell() = safe(false) { Shizuku.getUid() == SHELL_UID }
    fun permitted() = safe(false) { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }                                           

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, ShizukuClipService::class.java.name))
            .tag("genie-clipboard").processNameSuffix("clip").daemon(false).debuggable(false)
            .version(BuildConfig.VERSION_CODE)
    }

    private val callback = object : IGenieClipCallback.Stub() {
        override fun onClip(text: String?, createdMs: Long, sensitive: Boolean) {
            val c = app ?: return
                                                                                                                          
            if (Binder.getCallingUid() != SHELL_UID || text == null || !enabled(c)) return
            count++; lastClipMs = createdMs
            ClipboardSync.recordBackground(c, text, createdMs, sensitive)
        }
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val c = app ?: return
            if (binder == null || !binder.pingBinder() || !enabled(c)) { unbind("worker_unreachable"); return }
            val s = IGenieClipService.Stub.asInterface(binder)
            val ok = safe(false) { s.start(callback); s.ping() }
            if (!ok) { unbind("worker_not_listening"); return }                                                    
            service = s; state = "listening"
        }
        override fun onServiceDisconnected(name: ComponentName?) { service = null; state = "worker_disconnected" }
    }

    private val onBinder = Shizuku.OnBinderReceivedListener { bind() }
    private val onDead = Shizuku.OnBinderDeadListener { service = null; state = "shizuku_stopped" }
    private val onResult = Shizuku.OnRequestPermissionResultListener { code, result ->
        main.post {
            val c = app
            if (code == REQ && c != null) {
                if (result == PackageManager.PERMISSION_GRANTED) setEnabled(c, true) else state = "permission_denied"
            }
        }
    }

                                                                                                         
    @Synchronized fun start(c: Context) {
        if (!BuildConfig.SHIZUKU_UI || hooked) return
        hooked = true
        app = c.applicationContext
        Shizuku.addBinderDeadListener(onDead, main)
        Shizuku.addRequestPermissionResultListener(onResult)
        Shizuku.addBinderReceivedListenerSticky(onBinder, main)                                                   
    }

       
                                                                                                                    
                                                                 
       
    fun toggle(c: Context): String {
        start(c)
        if (enabled(c)) { setEnabled(c, false); return "off" }
        if (!available()) return "shizuku_not_running"
        if (!shell()) return "not_shell_backend"
        if (!permitted()) {
            if (safe(true) { Shizuku.shouldShowRequestPermissionRationale() }) return "denied_in_shizuku"                              
            safe(Unit) { Shizuku.requestPermission(REQ) }
            return "asking"
        }
        setEnabled(c, true)
        return "on"
    }

    private fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY, on).apply()
        if (on) bind() else unbind("off")
    }

    private fun bind() {
        val c = app ?: return
        if (!enabled(c) || service != null) return
        when {
            !available() -> state = "shizuku_not_running"
            !shell() -> state = "not_shell_backend"                                          
            !permitted() -> state = "not_permitted"
            else -> { state = "binding"; safe(Unit) { Shizuku.bindUserService(args, conn) } }
        }
    }

                                                                                                                             
    private fun unbind(why: String) {
        val s = service
        service = null
        safe(Unit) { s?.stop() }
        if (available()) safe(Unit) { Shizuku.unbindUserService(args, conn, true) }                                  
        state = why
    }

    fun status(c: Context): JSONObject = if (!BuildConfig.SHIZUKU_UI) JSONObject().put("compiled", false)
        else JSONObject().put("compiled", true).put("enabled", enabled(c)).put("available", available())
        .put("permitted", permitted()).put("bound", listening()).put("last_clip_ms", lastClipMs)
        .put("count", count).put("state", state)
}
