package com.fire17.genie

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Log

   
                                                                 
                                                                                                        
                                                                                                           
                                                                                                         
                                                                                                               
                                                                                                       
   
object ScreenshotWatch {
    private const val TAG = "GenieShots"
    private const val PREFS = "genie-screenshots"
    @Volatile private var observer: ContentObserver? = null
    private var thread: HandlerThread? = null

    fun permission() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    fun granted(c: Context) = c.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED
    fun enabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)

                                                                                                                      
    fun setEnabled(c: Context, on: Boolean) {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on)
        if (on) p.putLong("since_s", System.currentTimeMillis() / 1000)
        p.apply()
        if (on) start(c) else stop(c)
    }

    @Synchronized fun start(c: Context) {
        if (observer != null || !enabled(c) || !granted(c)) return
        val app = c.applicationContext
        val t = HandlerThread("genie-screenshots").also { it.start() }
        thread = t
        val o = object : ContentObserver(Handler(t.looper)) {
            override fun onChange(selfChange: Boolean, uri: Uri?) { scan(app) }
        }
        app.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, o)
        observer = o
        Log.i(TAG, "watching new screenshots")
    }

    @Synchronized fun stop(c: Context) {
        observer?.let { c.applicationContext.contentResolver.unregisterContentObserver(it) }
        observer = null
        thread?.quitSafely(); thread = null
    }

                                                                                                                  
    private fun scan(c: Context) {
        if (!enabled(c) || !granted(c)) return
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val since = prefs.getLong("since_s", Long.MAX_VALUE)
        val lastId = prefs.getLong("last_id", -1)
        val cols = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.RELATIVE_PATH, MediaStore.Images.Media.SIZE)
        val sel = "${MediaStore.Images.Media.DATE_ADDED}>=? AND ${MediaStore.Images.Media._ID}>? AND ${MediaStore.MediaColumns.IS_PENDING}=0"
        try {
            c.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols, sel,
                arrayOf(since.toString(), lastId.toString()), "${MediaStore.Images.Media._ID} ASC")?.use { cur ->
                var maxId = lastId
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    maxId = maxOf(maxId, id)
                    val path = cur.getString(2) ?: ""
                    if (!path.contains("Screenshot", ignoreCase = true)) continue                                    
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    ClipboardSync.recordScreenshot(c, uri.toString(), cur.getLong(1) * 1000, cur.getLong(3))
                }
                if (maxId != lastId) prefs.edit().putLong("last_id", maxId).apply()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "scan failed: ${t.javaClass.simpleName}")                                               
        }
    }
}
