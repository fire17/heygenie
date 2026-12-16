package com.fire17.genie

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

   
                                                                                                                 
  
                                                                                           
                                                                                                                         
                                                     
                                                                                                                          
                                                                                   
  
                                              
                                                                                                                            
                                                                                                                               
                                                                                         
                                                                                                  
                                                                                                        
                                                                                                
                                                                                             
   
object Approvals {
    const val TTL_MAX_MS = 600_000L
    val APPROVABLE = setOf("permission", "publish", "install", "plan")
    val NEVER = setOf("spend", "third_party", "account", "delete")
    private val ID_RE = Regex("^a[0-9a-f]{8}$")
    private val NONCE_RE = Regex("^[0-9a-f]{32}$")
    private val OPT_RE = Regex("^[a-z0-9_]{1,16}$")
    private val FROM_RE = Regex("^[a-z0-9][a-z0-9_-]{0,31}$")
    const val NEVER_TEXT = """₪|\$|€|כסף|תשלום|לשלם|לקנות|קניי?ה|רכישה|לרכוש|מנוי|אשראי|לחייב|חיוב|העברה בנקאית|\bpay|purchase|\bbuy|subscription|billing|credit.?card|invoice|checkout|לשלוח ל|שליחה ל|הודעה ל|להודיע ל|להעביר ל|לפרסם ב|בשמך|צד שלישי|אנשי קשר|לקבוצה|בקבוצה|send to|message to|post to|forward to|e-?mail to|third.?party|in your name|contacts|\bgroup|סיסמ|password|login|log.?in|sign.?in|להתחבר|התחברות|חשבון|account|credential|token|api.?key|2fa|\botp|קוד אימות|oauth|keychain|למחוק|מחיקה|מחק|\bdelete|remove|wipe|erase|rm -|drop table|לנקות|איפוס|\breset|format"""
    private val NEVER_RE = Regex(NEVER_TEXT, RegexOption.IGNORE_CASE)
    private const val MAX = 5

    class Req(
        val id: String, val kind: String, val title: String, val details: String, val from: String,
        val options: List<Pair<String, String>>, val nonce: String, val expiresAt: Long, val approvable: Boolean,
    ) {
        @Volatile var answer: JSONObject? = null                                  
        @Volatile var answered = false                                                                             
        @Volatile var result: String? = null                                                              
        fun expired(now: Long = System.currentTimeMillis()) = now > expiresAt
    }

    private val reqs = LinkedHashMap<String, Req>()
    @Volatile var listener: (() -> Unit)? = null

    fun enabled(ctx: Context): Boolean = GenieTheme.json(ctx).optJSONObject("approvals")?.optBoolean("enabled", true) ?: true

    private fun clean(s: String, max: Int): String =
        s.replace(Regex("[\\u0000-\\u0009\\u000B-\\u001F\\u007F\\u2028\\u2029]+"), " ").trim().let { if (it.length > max) it.take(max - 1) + "…" else it }

                                                                                                                     
    fun approvable(kind: String, title: String, details: String, labels: List<String>): Boolean =
        kind in APPROVABLE && kind !in NEVER && !NEVER_RE.containsMatchIn(listOf(title, details, *labels.toTypedArray()).joinToString(" "))

    @Synchronized
    fun offer(ctx: Context, cmd: JSONObject): JSONObject {
        val r = JSONObject().put("spoken", false)
        if (!enabled(ctx)) return r.put("ok", false).put("error", "approvals off")
        val id = cmd.optString("id"); val nonce = cmd.optString("nonce"); val kind = cmd.optString("kind")
        if (!ID_RE.matches(id) || !NONCE_RE.matches(nonce)) return r.put("ok", false).put("error", "bad id/nonce")
        if (kind !in APPROVABLE && kind !in NEVER) return r.put("ok", false).put("error", "bad kind")
        if (reqs.containsKey(id)) return r.put("ok", false).put("error", "duplicate id")
        val title = clean(cmd.optString("title"), 80)
        if (title.isEmpty()) return r.put("ok", false).put("error", "empty title")
        val details = clean(cmd.optString("details"), 600)
        val from = cmd.optString("from").takeIf { FROM_RE.matches(it) } ?: ""
        val opts = mutableListOf<Pair<String, String>>()
        val arr = cmd.optJSONArray("options") ?: JSONArray()
        for (i in 0 until minOf(arr.length(), 4)) {
            val o = arr.optJSONObject(i) ?: continue
            val oid = o.optString("id"); val lab = clean(o.optString("label"), 24)
            if (OPT_RE.matches(oid) && oid != "no" && lab.isNotEmpty() && opts.none { it.first == oid }) opts += oid to lab
        }
        if (opts.isEmpty()) return r.put("ok", false).put("error", "no options")
        val ttl = cmd.optLong("ttl_ms", 0L)
        if (ttl <= 0L || ttl > TTL_MAX_MS) return r.put("ok", false).put("error", "bad ttl")
                                                                                                               
        val ok = cmd.optBoolean("approvable", false) && approvable(kind, title, details, opts.map { it.second })
        prune()
        if (reqs.values.count { !it.answered && !it.expired() } >= MAX) return r.put("ok", false).put("error", "too many open")
        val q = Req(id, kind, title, details, from, opts, nonce, System.currentTimeMillis() + ttl, ok)
        reqs[id] = q
        val shown = Ding.approvalToast(ctx, id, title, if (ok) "נגיעה לפרטים ולאישור" else "נגיעה לפרטים", ttl)
        listener?.invoke()
        return r.put("ok", true).put("shown", shown).put("approvable", ok)
    }

    @Synchronized
    fun get(id: String): Req? = reqs[id]

                                                                                                                      
    @Synchronized
    fun answer(ctx: Context, id: String, choice: String): String? {
        val q = reqs[id] ?: return "הבקשה לא נמצאה"
        val km = ctx.getSystemService(android.app.KeyguardManager::class.java)
        if (km == null || km.isKeyguardLocked || km.isDeviceLocked) return "צריך לפתוח את הטלפון"
        if (!enabled(ctx)) return "אישורים כבויים"
        if (q.answered) return "כבר נענה"
        if (q.expired()) return "פג תוקף"
        if (choice != "no") {
            if (!q.approvable || q.kind in NEVER) return "את זה מאשרים רק בוואטסאפ"
            if (q.options.none { it.first == choice }) return "בחירה לא מוכרת"
        }
        q.answered = true
        q.answer = JSONObject().put("id", q.id).put("nonce", q.nonce).put("choice", choice).put("at", System.currentTimeMillis())
        listener?.invoke()
        return null
    }

                                                                                                             
    @Synchronized
    fun poll(cmd: JSONObject): JSONObject {
        val out = JSONArray()
        val q = reqs[cmd.optString("id")]
        if (q != null && !q.expired()) q.answer?.let { out.put(it); q.answer = null }
        return JSONObject().put("answers", out)
    }

                                                                                        
    @Synchronized
    fun result(cmd: JSONObject): JSONObject {
        val q = reqs[cmd.optString("id")] ?: return JSONObject().put("ok", false)
        q.result = clean(cmd.optString("note"), 80).ifEmpty { cmd.optString("status").take(20) }
        q.answered = true
        listener?.invoke()
        return JSONObject().put("ok", true)
    }

                                                                                                                         
    fun openDetails(ctx: Context, id: String) {
        if (!ID_RE.matches(id) || get(id) == null) return
        try {
            ctx.startActivity(android.content.Intent(ctx, ApproveActivity::class.java).putExtra(ApproveActivity.EXTRA_ID, id)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (_: Throwable) {}
    }

    private fun prune() {
        val now = System.currentTimeMillis()
        reqs.entries.removeAll { now > it.value.expiresAt + 60_000L }
    }
}
