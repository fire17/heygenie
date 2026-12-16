package com.fire17.genie

import android.annotation.TargetApi
import android.content.AttributionSource
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.HandlerThread
import android.os.Process

   
                                                                                                                 
                                                                                                        
                                                                                                           
                                                                                                    
                                                                         
                                                                                                                 
   
class ShizukuClipService() : IGenieClipService.Stub() {
    private companion object {
        const val SHELL = "com.android.shell"
        const val SHELL_UID = 2000
        const val MAX_TEXT = 64 * 1024
        const val SENSITIVE = "android.content.extra.IS_SENSITIVE"
    }

    private var context: Context? = null
                                                                                                               
    constructor(context: Context) : this() { this.context = context }

    private val handler = Handler(HandlerThread("genie-clip").apply { start() }.looper)
    @Volatile private var callback: IGenieClipCallback? = null
    @Volatile private var manager: ClipboardManager? = null
    private val listener = ClipboardManager.OnPrimaryClipChangedListener { forward() }

                                                                                                                
    override fun ping(): Boolean = Process.myUid() == SHELL_UID && manager != null

    @Synchronized override fun start(cb: IGenieClipCallback?) {
        if (Process.myUid() != SHELL_UID || cb == null) return
        callback = cb
        if (manager != null) return
        manager = try { shellClipboard() } catch (_: Throwable) { null }
        try { manager?.addPrimaryClipChangedListener(listener) } catch (_: Throwable) { manager = null }
    }

                                                                                              
    @Synchronized override fun stop() {
        callback = null
        try { manager?.removePrimaryClipChangedListener(listener) } catch (_: Throwable) {}
        manager = null
    }

                                                                                                         
    override fun destroy() {
        stop()
        System.exit(0)
    }

                                                                                                                 
                                                                                                             
    private fun shellClipboard(): ClipboardManager {
        val base = context ?: error("no Context: Shizuku server older than v13")
        val pkg = try { base.createPackageContext(SHELL, 0) } catch (_: Throwable) { base }
        val shell = object : ContextWrapper(pkg) {
            override fun getOpPackageName() = SHELL
            override fun getPackageName() = SHELL
            @TargetApi(31) override fun getAttributionSource(): AttributionSource =
                AttributionSource.Builder(Process.myUid()).setPackageName(SHELL).build()
        }
        val ctor = ClipboardManager::class.java.getDeclaredConstructor(Context::class.java, Handler::class.java)
        ctor.isAccessible = true
        return ctor.newInstance(shell, handler)
    }

    private fun forward() {
        val cb = callback ?: return
        val clip = try { manager?.primaryClip } catch (_: Throwable) { null } ?: return
        if (clip.itemCount != 1) return
                                                                                                                     
        val sensitive = clip.description.extras?.getBoolean(SENSITIVE, false) == true
        val text = clip.getItemAt(0).text?.toString() ?: return
        if (text.isEmpty() || text.indexOf('\u0000') >= 0 || text.toByteArray(Charsets.UTF_8).size > MAX_TEXT) return
                                                                                                                         
                                                                                                                      
        val stamp = clip.description.timestamp.takeIf { it > 0 } ?: System.currentTimeMillis()
        try { cb.onClip(text, stamp, sensitive) } catch (_: Throwable) { stop() }                            
    }
}
