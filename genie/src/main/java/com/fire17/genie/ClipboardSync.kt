package com.fire17.genie

import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.PowerManager
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

   
                                                                                    
                                                                                    
                                                                                  
                                                        
  
                                                                                  
                                                                                 
                                                                                     
  
                                                                                                                
                                                                                                          
                                                                                               
   
object ClipboardSync {
    private const val PREFS = "genie-clipboard"
    private const val TTL = 30_000L
    private const val MAX_TEXT = 64 * 1024
    private const val MAX_SEQ = (1L shl 53) - 1                                                 
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var focused = WeakReference<Activity>(null)
    private var app: Context? = null
    private var database: Store? = null
                                                                                                                          
    private var echoSha = ""
    private var echoAt = 0L
    @Volatile private var lastLocalMs = 0L
    @Volatile private var captureState = "not_started"
                                                                                                  
    @Volatile var onSaved: (() -> Unit)? = null
    private val idPattern = Regex("[0-9a-f]{32}")
    private val digestPattern = Regex("[0-9a-f]{64}")
    private val fields = setOf("v", "id", "origin", "kind", "mime", "created_ms", "ttl_ms", "sensitive", "sha256", "data")
    private val journalFields = fields + "seq"                                                                      

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("enabled", true)                                                           
    fun filterSensitive(c: Context) = prefs(c).getBoolean("filter_sensitive", false)

    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("enabled", on).apply()
        if (on) main.post { capture() }
        else io.execute {
                                                                                                                           
            val db = store(c).writableDatabase
            db.beginTransaction()
            try {
                val n = db.compileStatement("UPDATE clips SET pending=0 WHERE pending=1").use { it.executeUpdateDelete() }
                if (n > 0) setMeta(db, "discarded", meta(db, "discarded") + n)
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }

    fun setFilterSensitive(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("filter_sensitive", on).apply()
    }

    @Synchronized fun attach(c: Context) {
        if (app != null) return
        app = c.applicationContext
        c.getSystemService(ClipboardManager::class.java).addPrimaryClipChangedListener {
            main.post { capture() }
        }
    }

    fun onFocus(activity: Activity, hasFocus: Boolean) {
        if (hasFocus) { focused = WeakReference(activity); capture() }
        else if (focused.get() === activity) focused.clear()
    }

    private fun unlocked(c: Context) = c.getSystemService(PowerManager::class.java).isInteractive &&
        !c.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun hasFocus() = focused.get()?.let { !it.isFinishing && !it.isDestroyed && it.hasWindowFocus() } == true
    private fun sha(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun capture() {
        val c = app ?: return
        if (!enabled(c)) { captureState = "disabled"; return }
        if (!unlocked(c)) { captureState = "locked_or_off"; return }
        if (!hasFocus()) { captureState = "needs_focused_window"; return }
        val clip = try { c.getSystemService(ClipboardManager::class.java).primaryClip } catch (_: SecurityException) { captureState = "platform_read_denied"; return }
            ?: run { captureState = "clipboard_empty_or_denied"; return }
        if (clip.itemCount != 1) { captureState = "multi_item_transfer_pending"; return }
                                                                                  
        val text = clip.getItemAt(0).text?.toString() ?: run { captureState = "image_transfer_pending"; return }
        val sensitive = clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
                                                                                                                      
                                                                                                                     
                                                                                                                    
                                                                                                                  
                                                                            
        val event = clip.description.timestamp
        ingest(c, text, sensitive, now = System.currentTimeMillis(), event = event)
    }

       
                                                                                                               
                                                                                                                          
                                                                                                                     
                                                                                                                  
                                                                           
       
    fun recordBackground(c: Context, text: String, createdMs: Long, sensitive: Boolean) {
        main.post {
            if (!enabled(c)) { captureState = "disabled"; return@post }
            if (!unlocked(c)) { captureState = "locked_or_off"; return@post }
            ingest(c, text, sensitive, now = minOf(createdMs, System.currentTimeMillis()), event = createdMs)
        }
    }

       
                                                                                                                  
                                                                                               
       
    private fun ingest(c: Context, text: String, sensitive: Boolean, now: Long, event: Long) {
        if (text.isEmpty() || text.indexOf('\u0000') >= 0) { captureState = "unsupported_text"; return }
        val needsRichTransfer = text.length > MAX_TEXT || text.toByteArray().size > MAX_TEXT
        if (sensitive && filterSensitive(c)) return
        val hash = sha(text)
                                                                                                                   
                                                                                                                  
        if (hash == echoSha && (event <= 0 || event in echoAt - 1_000..echoAt + 5_000)) {
            echoSha = ""; captureState = "echo"
            io.execute { try { setMeta(store(c).writableDatabase, "echo_event", event) } catch (_: Throwable) {} }
            return
        }
        echoSha = ""                                                                                      
        lastLocalMs = maxOf(lastLocalMs, now)                                                                              
        val frame = JSONObject().put("v", 1).put("id", UUID.randomUUID().toString().replace("-", ""))
            .put("origin", "phone").put("kind", "text").put("mime", "text/plain")
            .put("created_ms", now).put("ttl_ms", TTL).put("sensitive", sensitive).put("sha256", hash).put("data", text)
        io.execute {
                                                                                               
            if (enabled(c)) {
                try {
                    if (seen(store(c).writableDatabase, event, hash)) { captureState = "unchanged"; return@execute }
                    save(c, frame, pending = !needsRichTransfer, applied = false, richPending = needsRichTransfer, event = event)
                    captureState = if (needsRichTransfer) "saved_waiting_rich_transfer" else "saved"
                    main.post { onSaved?.invoke() }
                } catch (_: Throwable) { captureState = "history_write_failed" }
            }
        }
    }

                                                                                                                
    private fun seen(db: SQLiteDatabase, event: Long, hash: String): Boolean {
                                                                                                                  
                                                                                                         
        if (event <= 0) return db.rawQuery("SELECT sha FROM clips ORDER BY rowid DESC LIMIT 1", null).use { it.moveToFirst() && it.getString(0) == hash }
        if (meta(db, "echo_event") == event) return true
        return DatabaseUtils.longForQuery(db, "SELECT count(*) FROM clips WHERE event=? AND sha=?", arrayOf(event.toString(), hash)) > 0
    }

       
                                                                                                         
                                                                                                               
       
    fun recordScreenshot(c: Context, uri: String, takenMs: Long, bytes: Long) {
        if (!enabled(c)) return
        val frame = JSONObject().put("v", 1).put("id", UUID.randomUUID().toString().replace("-", ""))
            .put("origin", "phone").put("kind", "screenshot").put("mime", "image/*")
            .put("created_ms", takenMs).put("ttl_ms", TTL).put("sensitive", false)
            .put("sha256", sha(uri)).put("data", uri).put("bytes", bytes)
        io.execute {
            try { save(c, frame, pending = false, applied = false, richPending = true); main.post { onSaved?.invoke() } }
            catch (_: Throwable) { captureState = "history_write_failed" }
        }
    }

    @Synchronized private fun store(c: Context): Store {
        return database ?: Store(c.applicationContext).also { database = it }
    }

       
                                                                                                                    
                                                                                                               
                                                                                                                
       
    private class Store(c: Context) : SQLiteOpenHelper(c, "clipboard-history.sqlite3", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE clips(id TEXT PRIMARY KEY,body TEXT NOT NULL,created_ms INTEGER NOT NULL,sha TEXT NOT NULL,pending INTEGER NOT NULL,applied INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX clips_pending ON clips(pending)")
            onUpgrade(db, 1, 2)
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
                                                                                                            
            if (oldVersion != 1 || newVersion != 2) error("clipboard history migration required")
            db.execSQL("ALTER TABLE clips ADD COLUMN seq INTEGER")
            db.execSQL("ALTER TABLE clips ADD COLUMN event INTEGER NOT NULL DEFAULT 0")
                                                                                                                       
            db.execSQL("UPDATE clips SET seq=(SELECT count(*) FROM clips AS o WHERE o.pending=1 AND (o.created_ms<clips.created_ms OR (o.created_ms=clips.created_ms AND o.rowid<=clips.rowid)))" +
                " WHERE pending=1")
            db.execSQL("CREATE UNIQUE INDEX clips_seq ON clips(seq)")
            db.execSQL("CREATE INDEX clips_event ON clips(event)")
            db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY,value INTEGER NOT NULL)")
            db.execSQL("INSERT INTO meta(k,value) SELECT 'next_seq',coalesce(max(seq),0)+1 FROM clips")
        }
    }

    private fun meta(db: SQLiteDatabase, key: String): Long =
        db.rawQuery("SELECT value FROM meta WHERE k=?", arrayOf(key)).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    private fun setMeta(db: SQLiteDatabase, key: String, value: Long) {
        db.execSQL("INSERT OR REPLACE INTO meta(k,value) VALUES(?,?)", arrayOf<Any>(key, value))
    }

                                                                                                                                
    private fun nextSeq(db: SQLiteDatabase): Long =
        maxOf(meta(db, "next_seq"), DatabaseUtils.longForQuery(db, "SELECT coalesce(max(seq),0)+1 FROM clips", null))

    private fun save(c: Context, frame: JSONObject, pending: Boolean, applied: Boolean, richPending: Boolean = false, event: Long = 0) {
        val db = store(c).writableDatabase
        db.beginTransaction()
        try {
                                                                                                                     
            val journaled = pending && !richPending
            val seq = if (journaled) nextSeq(db) else 0L
            val values = ContentValues().apply {
                put("id", frame.getString("id")); put("body", frame.toString())
                put("created_ms", frame.getLong("created_ms")); put("sha", frame.getString("sha256"))
                put("pending", if (richPending) 2 else if (pending) 1 else 0); put("applied", if (applied) 1 else 0)
                if (journaled) put("seq", seq)
                put("event", event)
            }
            db.insertOrThrow("clips", null, values)
            if (journaled) setMeta(db, "next_seq", seq + 1)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    private fun onMain(action: () -> JSONObject): JSONObject {
        if (Looper.myLooper() == Looper.getMainLooper()) return action()
        val result = AtomicReference<JSONObject>()
        val done = CountDownLatch(1)
        val deadline = android.os.SystemClock.uptimeMillis() + 1500
        main.post {
            try {
                result.set(if (android.os.SystemClock.uptimeMillis() > deadline) failure("ui_timeout") else action())
            } catch (_: Throwable) { result.set(failure("clipboard_api_failed")) }
            finally { done.countDown() }
        }
        return if (done.await(2, TimeUnit.SECONDS)) result.get() else failure("ui_timeout")
    }

    private fun failure(reason: String) = JSONObject().put("ok", false).put("reason", reason)

    fun status(c: Context): JSONObject = JSONObject().put("v", 1).put("enabled", enabled(c))
        .put("read", "focused_window_only").put("background_read", ShizukuClipSource.listening())
        .put("shizuku", ShizukuClipSource.status(c))                                                
        .put("write", "unlocked_interactive_only").put("history_auto_delete", false)
        .put("filter_sensitive", filterSensitive(c)).put("kinds", org.json.JSONArray().put("text"))
        .put("rich_objects", "not_integrated").put("capture_state", captureState)
        .put("journal", journalStatus(c))

                                                                                    
    private fun journalStatus(c: Context): JSONObject = try {
        val db = store(c).readableDatabase
        JSONObject().put("unacked", DatabaseUtils.longForQuery(db, "SELECT count(*) FROM clips WHERE pending=1", null))
            .put("next_seq", nextSeq(db)).put("discarded", meta(db, "discarded"))
    } catch (_: Throwable) { JSONObject().put("error", "store_unavailable") }

    fun captureNow(): String { capture(); return captureState }

                                                                                       
    fun historyPage(c: Context, beforeRow: Long = Long.MAX_VALUE): org.json.JSONArray {
        val out = org.json.JSONArray()
        store(c).readableDatabase.rawQuery("SELECT rowid,body,pending FROM clips WHERE rowid<? ORDER BY rowid DESC LIMIT 20", arrayOf(beforeRow.toString())).use { cur ->
            while (cur.moveToNext()) out.put(JSONObject(cur.getString(1)).put("history_row", cur.getLong(0)).put("transfer_pending", cur.getInt(2)))
        }
        return out
    }

                                                                                                      
    private fun seqOf(v: Any?): Long? = when (v) { is Int -> v.toLong(); is Long -> v; else -> null }?.takeIf { it in 0..MAX_SEQ }

                                                                             
    private fun ref(frame: JSONObject, out: JSONObject): JSONObject {
        (frame.opt("id") as? String)?.takeIf { idPattern.matches(it) }?.let { out.put("id", it) }
        seqOf(frame.opt("seq"))?.let { out.put("seq", it) }
        return out
    }

       
                                                                                                                     
                                                                                                                  
                                                                                                                   
                                                                                                                   
                                                                                                  
       
    fun poll(c: Context, journal: Boolean = false): JSONObject? {
        if (!enabled(c)) return null
        val db = store(c).readableDatabase
        val cur = if (journal) db.rawQuery("SELECT seq,body FROM clips WHERE pending=1 ORDER BY seq ASC", null)
            else db.rawQuery("SELECT seq,body FROM clips WHERE pending=1 AND created_ms>? ORDER BY seq ASC", arrayOf((System.currentTimeMillis() - TTL).toString()))
        cur.use {
            while (it.moveToNext()) {
                val frame = try { JSONObject(it.getString(1)) } catch (_: Throwable) { continue }                                            
                if (frame.optString("origin") != "phone") continue
                if (filterSensitive(c) && frame.optBoolean("sensitive")) continue
                return if (journal && !it.isNull(0)) frame.put("seq", it.getLong(0)) else frame
            }
        }
        return null
    }

                                                                                                                         
    fun ack(c: Context, id: String, seq: Any? = null): JSONObject {
        if (!idPattern.matches(id)) return failure("invalid_id")
        val n = if (seq == null) null else seqOf(seq) ?: return failure("invalid_seq")
        val sql = if (n == null) "UPDATE clips SET pending=0 WHERE id=? AND pending=1" else "UPDATE clips SET pending=0 WHERE id=? AND seq=? AND pending=1"
        val changed = store(c).writableDatabase.compileStatement(sql).use {
            it.bindString(1, id); if (n != null) it.bindLong(2, n); it.executeUpdateDelete()
        }
        return JSONObject().put("ok", true).put("acked", changed == 1)
    }

       
                                                                                                            
                                                                                                              
                                                                      
       
    fun apply(c: Context, frame: JSONObject): JSONObject {
        fun fail(reason: String) = ref(frame, failure(reason))
        if (!enabled(c)) return fail("disabled")
        val keys = frame.keys().asSequence().toSet()
        if (keys != fields && keys != journalFields) return fail("invalid_fields")
        if (frame.has("seq") && seqOf(frame.opt("seq")) == null) return fail("invalid_seq")
        fun whole(key: String): Long? = when (val v = frame.opt(key)) { is Int -> v.toLong(); is Long -> v; else -> null }
        val created = whole("created_ms") ?: return fail("invalid_time")
        val ttl = whole("ttl_ms") ?: return fail("invalid_ttl")
        val id = frame.opt("id") as? String ?: return fail("invalid_id")
        val text = frame.opt("data") as? String ?: return fail("invalid_text")
        val sensitive = frame.opt("sensitive") as? Boolean ?: return fail("invalid_sensitive")
        val hash = frame.opt("sha256") as? String ?: return fail("invalid_digest")
        if (whole("v") != 1L || frame.opt("origin") != "mac" || frame.opt("kind") != "text" || frame.opt("mime") != "text/plain") return fail("unsupported_frame")
        if (!idPattern.matches(id) || !digestPattern.matches(hash)) return fail("invalid_identity")
        if (created < 0 || created > System.currentTimeMillis() + 3000 || ttl !in 1..TTL || System.currentTimeMillis() - created >= ttl) return fail("expired")
        if (text.isEmpty() || text.indexOf('\u0000') >= 0 || text.length > MAX_TEXT || text.toByteArray().size > MAX_TEXT || sha(text) != hash) return fail("invalid_text")
        if (sensitive && filterSensitive(c)) return fail("filtered")
        store(c).readableDatabase.rawQuery("SELECT sha,applied FROM clips WHERE id=?", arrayOf(id)).use {
            if (it.moveToFirst()) return if (it.getString(0) == hash && it.getInt(1) == 1) ref(frame, JSONObject().put("ok", true).put("already_applied", true)) else fail("id_collision")
        }
        val last = prefs(c).getLong("last_remote_ms", -1)
        if (created <= last) return fail("out_of_order")
        val result = onMain {
            if (!enabled(c)) fail("disabled")
            else if (!unlocked(c)) fail("locked_or_off")
            else if (System.currentTimeMillis() - created >= ttl) fail("expired")
            else if (created <= prefs(c).getLong("last_remote_ms", -1) || created <= lastLocalMs) fail("clipboard_conflict")
            else {
                val clip = ClipData.newPlainText("Genie sync", text)
                if (sensitive) clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                echoSha = hash; echoAt = System.currentTimeMillis()                                                         
                c.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                prefs(c).edit().putLong("last_remote_ms", created).apply()
                ref(frame, JSONObject().put("ok", true).put("applied", true))
            }
        }
        if (result.optBoolean("applied")) {
            prefs(c).edit().putLong("last_remote_ms", created).apply()
            try { save(c, frame, pending = false, applied = true) }
            catch (_: Throwable) { return fail("applied_history_failed").put("applied", true) }
        } else if (!result.has("id")) ref(frame, result)                                                 
        return result
    }
}
