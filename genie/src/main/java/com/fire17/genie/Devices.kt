package com.fire17.genie

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import computer.iroh.Connection
import computer.iroh.SecretKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

   
                                                                                                                  
                                                                                                                     
                                                                                                                 
  
                                                                                                                     
                                                                                                                 
                                                                                                                    
                                                                               
                                                                                                                      
                                                                                                  
                                                                                                                         
                                                                                                                   
                                                                                                               
                                                                          
  
                                                                                         
                                                                    
   
object Devices {
    private const val TAG = "GenieDevices"
    const val CODE_TTL_MS = 5 * 60_000L
    const val CONFIRM_MS = 3 * 60_000L
    const val MAX_FRAME = 128 * 1024                                                       
    private const val MAX_WRONG = 5                                                 
    private const val PAGE = 50
    private const val MAX_QUEUE = 500                                                               
    private const val MAX_LIVE = 2                            
    private const val SEEN_EVERY_MS = 10_000L
    private const val LEDGER_KEEP = 2000L

    private val main = Handler(Looper.getMainLooper())
    private val rng = SecureRandom()
    @Volatile private var app: Context? = null
    private var database: Store? = null
                                                                                                    
    @Volatile var onChange: (() -> Unit)? = null

    private class Code(val code: String, val until: Long) { var wrong = 0; var used = false }

                                                                                                        
    class Offer internal constructor(val deviceId: String, val label: String, val check: String, internal val code: String) {
        internal val decision = CompletableDeferred<Boolean>()
        @Volatile internal var confirmed = false
    }

    class Device(
        val id: String, val label: String, val createdMs: Long, val lastSeenMs: Long, val revoked: Boolean, val enabled: Boolean,
        val sends: Long, val denied: Long, val limited: Long, val unseen: Long, val inbox: Long, val waiting: Long,
    )

    class Item(val id: Long, val kind: String, val data: String, val createdMs: Long, val seen: Boolean)

                                                                                                                
    private var code: Code? = null
    private var offer: Offer? = null
    private val limits = HashMap<String, DeviceWire.RateLimiter>()
    private val live = HashMap<String, MutableSet<Connection>>()
    private val seenAt = HashMap<String, Long>()

    @Volatile private var phone: String? = null

    fun attach(c: Context) { if (app == null) app = c.applicationContext }

                                                                                                                      
    fun phoneId(c: Context): String = phone ?: DeviceWire.hex(SecretKey.fromBytes(Identity.loadOrCreate(c).secretKeyBytes).public().toBytes())
        .also { phone = it }

    private fun now() = System.currentTimeMillis()
    private fun changed() { main.post { onChange?.invoke() } }
    private fun err(reason: String) = JSONObject().put("error", reason)
    private fun fail(reason: String) = JSONObject().put("ok", false).put("reason", reason)

                    

                                                                                                                          
    @Synchronized fun startPairing(): String {
        refuseOpenOffer()
        val c = DeviceWire.newCode(rng)
        code = Code(c, now() + CODE_TTL_MS)
        changed()
        return c
    }

                                                                                                                               
    @Synchronized fun cancelPairing() {
        code = null
        refuseOpenOffer()
        changed()
    }

    private fun refuseOpenOffer() {
        val o = offer ?: return
        if (o.decision.isCompleted) return
        o.decision.complete(false)
        offer = null
    }

                                                                                 
    @Synchronized fun pairingCode(): Pair<String, Long>? = code?.takeIf { !it.used && now() < it.until }?.let { it.code to it.until }

    @Synchronized fun pendingOffer(): Offer? = offer?.takeIf { !it.decision.isCompleted }

                                                                                             
    @Synchronized fun decide(deviceId: String, yes: Boolean) {
        val o = offer ?: return
        if (o.deviceId != deviceId || o.decision.isCompleted) return
        o.confirmed = yes
        if (!yes) offer = null
        o.decision.complete(yes)
        changed()
    }

                                                                                                              
    @Synchronized private fun makeOffer(phoneId: String, deviceId: String, given: String, label: String): Any {
        val c = code
        if (c == null || c.used) return "no_pairing"
        if (now() >= c.until) { code = null; changed(); return "expired" }
        if (offer?.decision?.isCompleted == false) return "busy"
        if (!MessageDigest.isEqual(given.toByteArray(Charsets.UTF_8), c.code.toByteArray(Charsets.UTF_8))) {
            if (++c.wrong >= MAX_WRONG) { code = null; changed() }
            return "bad_code"
        }
        c.used = true
        val o = Offer(deviceId, label, DeviceWire.checkCode(phoneId, deviceId, c.code), c.code)
        offer = o
        changed()
        return o
    }

    @Synchronized private fun drop(o: Offer) {
        if (offer === o) offer = null
        o.decision.complete(false)
        changed()
    }

       
                                                                                                                 
                                                                                                               
                                                                                                                           
       
    fun completePairing(endpointId: String, code: String): String? {
        val o = synchronized(this) {
            val o = offer ?: return null
            if (o.deviceId != endpointId || o.code != code || !o.confirmed) return null
            offer = null
            o
        }
        val token = DeviceWire.newToken(rng)
        val db = store().writableDatabase
        db.beginTransaction()
        try {
            val t = now()
            val n = db.compileStatement("UPDATE devices SET label=?,token_sha256=?,revoked=0,enabled=1,last_seen_ms=? WHERE id=?").use {
                it.bindString(1, o.label); it.bindString(2, DeviceWire.sha256Hex(token)); it.bindLong(3, t); it.bindString(4, endpointId)
                it.executeUpdateDelete()
            }
            if (n == 0) db.insertOrThrow("devices", null, ContentValues().apply {
                put("id", endpointId); put("label", o.label); put("token_sha256", DeviceWire.sha256Hex(token))
                put("created_ms", t); put("last_seen_ms", t)
            })
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        closeSessions(endpointId)
        ledger(endpointId, "paired")
        changed()
        return token
    }

                                                                                                                        
    private fun abandon(id: String) {
        try { store().writableDatabase.execSQL("UPDATE devices SET revoked=1,token_sha256='' WHERE id=?", arrayOf(id)) } catch (_: Throwable) {}
        ledger(id, "token_undelivered")
        changed()
    }

                    

                                                                                                                
    fun verify(endpointId: String, token: String): String? {
        val db = store().readableDatabase
        db.rawQuery("SELECT token_sha256,revoked,enabled FROM devices WHERE id=?", arrayOf(endpointId)).use {
            if (!it.moveToFirst()) return "unknown_device"
            if (it.getInt(1) != 0) return "revoked"
            if (it.getInt(2) == 0) return "disabled"
            if (!DeviceWire.validToken(token)) return "bad_token"
            val want = it.getString(0).toByteArray(Charsets.UTF_8)
            return if (MessageDigest.isEqual(DeviceWire.sha256Hex(token).toByteArray(Charsets.UTF_8), want)) null else "bad_token"
        }
    }

                                                                                                                              
    private fun state(id: String): String? = try {
        store().readableDatabase.rawQuery("SELECT revoked,enabled FROM devices WHERE id=?", arrayOf(id)).use {
            when { !it.moveToFirst() -> "unknown_device"; it.getInt(0) != 0 -> "revoked"; it.getInt(1) == 0 -> "disabled"; else -> null }
        }
    } catch (_: Throwable) { "store_unavailable" }

                                                                                                                     
    fun revoke(id: String) {
        try { store().writableDatabase.execSQL("UPDATE devices SET revoked=1,token_sha256='' WHERE id=?", arrayOf(id)) } catch (_: Throwable) {}
        closeSessions(id, "revoked")
        ledger(id, "revoked")
        changed()
    }

                                                                                                                     
    fun setEnabled(id: String, on: Boolean) {
        try { store().writableDatabase.execSQL("UPDATE devices SET enabled=? WHERE id=?", arrayOf<Any>(if (on) 1 else 0, id)) } catch (_: Throwable) {}
        if (!on) closeSessions(id, "disabled")
        ledger(id, if (on) "enabled" else "disabled")
        changed()
    }

    fun list(): List<Device> {
        val out = mutableListOf<Device>()
        store().readableDatabase.rawQuery(
            "SELECT id,label,created_ms,last_seen_ms,revoked,enabled,sends,denied,limited," +
                "(SELECT count(*) FROM inbox WHERE device=devices.id AND seen=0),(SELECT count(*) FROM inbox WHERE device=devices.id)," +
                "(SELECT count(*) FROM outbox WHERE device=devices.id AND acked=0) FROM devices ORDER BY revoked ASC,last_seen_ms DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) out.add(Device(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3), c.getInt(4) != 0,
                c.getInt(5) != 0, c.getLong(6), c.getLong(7), c.getLong(8), c.getLong(9), c.getLong(10), c.getLong(11)))
        }
        return out
    }

    fun device(id: String): Device? = list().firstOrNull { it.id == id }

    fun liveCount(id: String): Int = synchronized(live) { live[id]?.size ?: 0 }

                                                                                          
    fun inboxPage(id: String, beforeId: Long = Long.MAX_VALUE): List<Item> {
        val out = mutableListOf<Item>()
        store().readableDatabase.rawQuery("SELECT id,kind,data,created_ms,seen FROM inbox WHERE device=? AND id<? ORDER BY id DESC LIMIT 30",
            arrayOf(id, beforeId.toString())).use { c ->
            while (c.moveToNext()) out.add(Item(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getInt(4) != 0))
        }
        return out
    }

    fun markSeen(id: String) {
        try { store().writableDatabase.execSQL("UPDATE inbox SET seen=1 WHERE device=? AND seen=0", arrayOf(id)) } catch (_: Throwable) {}
    }

                                                                                                                        
    fun clearInbox(id: String) {
        try { store().writableDatabase.execSQL("DELETE FROM inbox WHERE device=?", arrayOf(id)) } catch (_: Throwable) {}
        ledger(id, "inbox_cleared")
        changed()
    }

       
                                                                                                                   
                                                                                                                       
       
    fun postToDevice(id: String, kind: String, data: String): Long? {
        if (!DeviceWire.validKind(kind) || !DeviceWire.validData(data)) return null
        return try {
            val db = store().writableDatabase
            val ok = db.rawQuery("SELECT revoked FROM devices WHERE id=?", arrayOf(id)).use { it.moveToFirst() && it.getInt(0) == 0 }
            if (!ok) return null
            if (DatabaseUtils.longForQuery(db, "SELECT count(*) FROM outbox WHERE device=? AND acked=0", arrayOf(id)) >= MAX_QUEUE) return null
            db.insertOrThrow("outbox", null, ContentValues().apply {
                put("device", id); put("kind", kind); put("data", data); put("created_ms", now())
            }).also { changed() }
        } catch (_: Throwable) { null }
    }

                                                    

       
                                                                                                                  
                                                                                                    
       
    suspend fun session(conn: Connection, phoneId: String, first: JSONObject,
                        read: suspend (Int) -> ByteArray?, write: suspend (JSONObject) -> Unit) {
                                                                                                                  
        val remote = try { DeviceWire.hex(conn.remoteId().toBytes()) } catch (_: Throwable) { "" }
        if (!DeviceWire.isEndpointId(remote)) { refuse(conn, write, err("bad_endpoint")); return }
        first.optJSONObject("device_pair")?.let { pair(conn, phoneId, remote, it, read, write); return }
        val auth = first.optJSONObject("device_auth") ?: run { refuse(conn, write, err("bad_frame")); return }
        val why = try { verify(remote, auth.opt("token") as? String ?: "") } catch (_: Throwable) { "store_unavailable" }
        if (why != null) { ledger(remote, "auth_denied:$why"); refuse(conn, write, err(why)); return }
        if (!join(remote, conn)) { refuse(conn, write, err("busy")); return }
        val lim = synchronized(limits) { limits.getOrPut(remote) { DeviceWire.RateLimiter() } }
        try {
            ledger(remote, "auth_ok")
            seen(remote, force = true)
            write(JSONObject().put("ok", true).put("app", "genie").put("role", "device").put("version", BuildConfig.VERSION_NAME)
                .put("device_id", remote).put("allow", JSONArray(listOf("status", "pwa_send", "pwa_inbox", "pwa_ack")))
                .put("limits", JSONObject().put("requests_per_s", 20).put("sends_per_min", 100)
                    .put("max_data_bytes", DeviceWire.MAX_DATA_BYTES).put("max_frame_bytes", MAX_FRAME).put("page", PAGE)))
            while (true) {
                val raw = read(MAX_FRAME) ?: run { refuse(conn, write, err("frame_too_large")); return }
                state(remote)?.let { refuse(conn, write, err(it)); return }
                                                                                                        
                if (!lim.request(SystemClock.elapsedRealtime())) { bump(remote, "limited"); write(fail("rate_limited")); continue }
                val cmd = try { JSONObject(String(raw, Charsets.UTF_8)) } catch (_: Throwable) { write(fail("bad_json")); continue }
                seen(remote)
                write(dispatch(remote, cmd, lim))
            }
        } finally { detach(remote, conn) }
    }

    private suspend fun pair(conn: Connection, phoneId: String, remote: String, req: JSONObject,
                             read: suspend (Int) -> ByteArray?, write: suspend (JSONObject) -> Unit) {
        val given = (req.opt("code") as? String)?.trim()?.uppercase() ?: ""
        val label = DeviceWire.cleanLabel(req.opt("label") as? String)
        val o = when (val r = makeOffer(phoneId, remote, given, label)) {
            is Offer -> r
            else -> { ledger(remote, "pair_failed:$r"); refuse(conn, write, err("pair_failed").put("reason", r)); return }
        }
        ledger(remote, "pair_offered")
        write(JSONObject().put("ok", true).put("pairing", "confirm_on_phone").put("check", o.check).put("confirm_ms", CONFIRM_MS))
        val yes = withTimeoutOrNull(CONFIRM_MS) { o.decision.await() } ?: false
        if (!yes) {
            val why = if (o.decision.isCompleted) "rejected" else "timeout"
            drop(o)
            ledger(remote, "pair_$why")
            refuse(conn, write, err("pair_failed").put("reason", why))
            return
        }
        val token = try { completePairing(remote, o.code) } catch (_: Throwable) { null }
            ?: run { refuse(conn, write, err("pair_failed").put("reason", "cancelled")); return }
                                                                                                                    
        try { write(JSONObject().put("ok", true).put("paired", true).put("device_id", remote).put("token", token)) }
        catch (t: Throwable) { abandon(remote); throw t }
                                                                                                                        
                                                                                                         
        withTimeoutOrNull(10_000L) { try { while (true) read(MAX_FRAME) ?: break } catch (_: Throwable) {} }
        try { conn.close(0L, "paired".toByteArray(Charsets.UTF_8)) } catch (_: Throwable) {}
    }

                                                                                                         
    private suspend fun refuse(conn: Connection, write: suspend (JSONObject) -> Unit, reply: JSONObject) {
        try { write(reply) } catch (_: Throwable) {}
        delay(400)
        try { conn.close(0L, (reply.optString("reason").ifEmpty { reply.optString("error") }).toByteArray(Charsets.UTF_8)) } catch (_: Throwable) {}
    }

                                                                                                            
    private fun dispatch(id: String, cmd: JSONObject, lim: DeviceWire.RateLimiter): JSONObject {
        return try {
            when (cmd.opt("cmd")) {
                                                                                                            
                                                                                                                      
                "status" -> JSONObject().put("ok", true).put("app", "genie").put("version", BuildConfig.VERSION_NAME)
                    .put("connected", true).put("inbox", waiting(id)).put("sent", stored(id))
                "pwa_send" -> if (!lim.send(SystemClock.elapsedRealtime())) { bump(id, "limited"); fail("rate_limited") } else send(id, cmd)
                "pwa_inbox" -> inbox(id, cmd)
                "pwa_ack" -> ack(id, cmd)
                else -> { bump(id, "denied"); fail("not_allowed") }
            }
        } catch (_: Throwable) { fail("store_unavailable") }
    }

    private fun stored(id: String): Long =
        DatabaseUtils.longForQuery(store().readableDatabase, "SELECT count(*) FROM inbox WHERE device=?", arrayOf(id))

    private fun waiting(id: String): Long =
        DatabaseUtils.longForQuery(store().readableDatabase, "SELECT count(*) FROM outbox WHERE device=? AND acked=0", arrayOf(id))

                                                                                                                     
    private fun send(id: String, cmd: JSONObject): JSONObject {
        val kind = cmd.opt("kind") as? String ?: return fail("invalid_kind")
        if (!DeviceWire.validKind(kind)) return fail("invalid_kind")
        val data = cmd.opt("data") as? String ?: return fail("invalid_data")
        if (!DeviceWire.validData(data)) return fail("data_too_large")
        val db = store().writableDatabase
        if (DatabaseUtils.longForQuery(db, "SELECT count(*) FROM inbox WHERE device=?", arrayOf(id)) >= MAX_QUEUE) return fail("inbox_full")
        val row = db.insertOrThrow("inbox", null, ContentValues().apply {
            put("device", id); put("kind", kind); put("data", data); put("created_ms", now())
        })
        bump(id, "sends")
        changed()
        return JSONObject().put("ok", true).put("id", row)
    }

                                                                                                               
    private fun inbox(id: String, cmd: JSONObject): JSONObject {
        val after = DeviceWire.whole(cmd.opt("after"), absent = 0L) ?: return fail("invalid_after")
        val items = JSONArray()
        var more = false
        store().readableDatabase.rawQuery("SELECT id,kind,data,created_ms FROM outbox WHERE device=? AND acked=0 AND id>? ORDER BY id ASC LIMIT ${PAGE + 1}",
            arrayOf(id, after.toString())).use { c ->
            while (c.moveToNext()) {
                if (items.length() == PAGE) { more = true; break }
                items.put(JSONObject().put("id", c.getLong(0)).put("kind", c.getString(1)).put("data", c.getString(2)).put("created_ms", c.getLong(3)))
            }
        }
        return JSONObject().put("ok", true).put("items", items).put("more", more)
    }

                                                                       
    private fun ack(id: String, cmd: JSONObject): JSONObject {
        val item = DeviceWire.whole(cmd.opt("id"), absent = -1L)?.takeIf { it > 0 } ?: return fail("invalid_id")
        val n = store().writableDatabase.compileStatement("UPDATE outbox SET acked=1 WHERE id=? AND device=? AND acked=0").use {
            it.bindLong(1, item); it.bindString(2, id); it.executeUpdateDelete()
        }
        return JSONObject().put("ok", true).put("acked", n == 1)
    }

    private fun join(id: String, conn: Connection): Boolean = synchronized(live) {
        val s = live.getOrPut(id) { mutableSetOf() }
        if (s.size >= MAX_LIVE) false else { s.add(conn); main.post { onChange?.invoke() }; true }
    }

    private fun detach(id: String, conn: Connection) {
        synchronized(live) { live[id]?.let { it.remove(conn); if (it.isEmpty()) live.remove(id) } }
        changed()
    }

                                                                                             
    private fun closeSessions(id: String, why: String = "replaced") {
        val open = synchronized(live) { live[id]?.toList() } ?: return
        for (c in open) try { c.close(0L, why.toByteArray(Charsets.UTF_8)) } catch (_: Throwable) {}
    }

    private fun seen(id: String, force: Boolean = false) {
        val t = now()
        val due = synchronized(seenAt) { (force || t - (seenAt[id] ?: 0L) >= SEEN_EVERY_MS).also { if (it) seenAt[id] = t } }
        if (due) try { store().writableDatabase.execSQL("UPDATE devices SET last_seen_ms=? WHERE id=?", arrayOf<Any>(t, id)) } catch (_: Throwable) {}
    }

                                                                                     
    private fun bump(id: String, column: String) {
        if (column !in setOf("sends", "denied", "limited")) return
        try { store().writableDatabase.execSQL("UPDATE devices SET $column=$column+1 WHERE id=?", arrayOf(id)) } catch (_: Throwable) {}
    }

                                                                                                          
    private fun ledger(id: String, event: String) {
        try {
            val db = store().writableDatabase
            val row = db.insertOrThrow("ledger", null, ContentValues().apply { put("ts", now()); put("device", id); put("event", event) })
            if (row % 100 == 0L) db.execSQL("DELETE FROM ledger WHERE id<=?", arrayOf<Any>(row - LEDGER_KEEP))
        } catch (_: Throwable) { Log.d(TAG, "ledger write failed") }
    }

    @Synchronized private fun store(): Store {
        val c = app ?: error("Devices not attached")
        return database ?: Store(c).also { database = it }
    }

                                                                                                          
    private class Store(c: Context) : SQLiteOpenHelper(c, "devices.sqlite3", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE devices(id TEXT PRIMARY KEY,label TEXT NOT NULL,token_sha256 TEXT NOT NULL,created_ms INTEGER NOT NULL," +
                "last_seen_ms INTEGER NOT NULL,revoked INTEGER NOT NULL DEFAULT 0,enabled INTEGER NOT NULL DEFAULT 1," +
                "sends INTEGER NOT NULL DEFAULT 0,denied INTEGER NOT NULL DEFAULT 0,limited INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE inbox(id INTEGER PRIMARY KEY AUTOINCREMENT,device TEXT NOT NULL,kind TEXT NOT NULL,data TEXT NOT NULL," +
                "created_ms INTEGER NOT NULL,seen INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE INDEX inbox_device ON inbox(device,id)")
            db.execSQL("CREATE TABLE outbox(id INTEGER PRIMARY KEY AUTOINCREMENT,device TEXT NOT NULL,kind TEXT NOT NULL,data TEXT NOT NULL," +
                "created_ms INTEGER NOT NULL,acked INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE INDEX outbox_device ON outbox(device,acked,id)")
            db.execSQL("CREATE TABLE ledger(id INTEGER PRIMARY KEY AUTOINCREMENT,ts INTEGER NOT NULL,device TEXT NOT NULL,event TEXT NOT NULL)")
        }
                                                                                                
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { error("devices migration required") }
    }
}

                                                                                                                          
object DeviceWire {
    const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"                             
    const val MAX_DATA_BYTES = 16 * 1024
    const val MAX_LABEL = 40
    private val kindRe = Regex("[a-z0-9_-]{1,32}")
    private val tokenRe = Regex("[A-Za-z0-9_-]{43}")
    private val idRe = Regex("[0-9a-f]{64}")

    fun newCode(rng: SecureRandom): String = (1..6).map { CODE_ALPHABET[rng.nextInt(CODE_ALPHABET.length)] }.joinToString("")

                                                                
    fun newToken(rng: SecureRandom): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { rng.nextBytes(it) })

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it.toInt() and 255) }

    fun sha256Hex(s: String): String = hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)))

       
                                                                                                                    
                                                                                                                    
       
    fun checkCode(phoneId: String, deviceId: String, code: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest((phoneId.lowercase() + deviceId.lowercase() + code).toByteArray(Charsets.UTF_8))
        return BigInteger(1, d).toString().padStart(6, '0').take(6)
    }

    fun isEndpointId(s: String) = idRe.matches(s)
    fun validKind(s: String) = kindRe.matches(s)
    fun validData(s: String) = s.toByteArray(Charsets.UTF_8).size <= MAX_DATA_BYTES
    fun validToken(s: String) = tokenRe.matches(s)

                                                                                                              
    fun whole(v: Any?, absent: Long): Long? = when (v) {
        null -> absent
        is Int -> v.toLong()
        is Long -> v
        else -> null
    }?.takeIf { it >= 0 || it == absent }

                                                                                                                
    fun cleanLabel(raw: String?): String {
        val s = raw.orEmpty().filter { ch ->
            !ch.isISOControl() && ch !in '‪'..'‮' && ch !in '⁦'..'⁩' && ch != '‎' && ch != '‏' && ch != '؜'
        }.trim().take(MAX_LABEL)
        return if (s.isNotEmpty() && s.last().isHighSurrogate()) s.dropLast(1) else s
    }

                                                                                                            
    class RateLimiter(private val perSecond: Int = 20, private val sendsPerMinute: Int = 100) {
        private val reqs = ArrayDeque<Long>()
        private val sends = ArrayDeque<Long>()
        @Synchronized fun request(now: Long) = take(reqs, now, 1_000L, perSecond)
        @Synchronized fun send(now: Long) = take(sends, now, 60_000L, sendsPerMinute)
        private fun take(q: ArrayDeque<Long>, now: Long, window: Long, max: Int): Boolean {
            while (q.isNotEmpty() && now - q.first() >= window) q.removeFirst()
            if (q.size >= max) return false
            q.addLast(now)
            return true
        }
    }
}
