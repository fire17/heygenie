package com.fire17.genie

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

   
                                                                                                                  
                                                                                                                     
                                                                                                                 
                                                                                                       
                                                                                                                
                                                                      
   
class ApproveActivity : Activity() {
    companion object { const val EXTRA_ID = "approval_id" }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private var id = ""
    private var armedAt = 0L

    private val BG = 0xFF0C0C0D.toInt()
    private val CARD = 0xFF1A1A1C.toInt()
    private val INK = 0xFFF4F4F5.toInt()
    private val DIM = 0xFF9A9AA2.toInt()
    private val GREEN = 0xFF3DDC84.toInt()
    private val WARN = 0xFFF5A524.toInt()

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.statusBarColor = BG; window.navigationBarColor = BG
        id = intent?.getStringExtra(EXTRA_ID) ?: ""
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(22), dp(36), dp(22), dp(28))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(root) })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        id = intent.getStringExtra(EXTRA_ID) ?: id
        render()
    }

    override fun onResume() {
        super.onResume()
        Approvals.listener = { main.post { render() } }
        armedAt = System.currentTimeMillis() + 700L                                                           
        render()
        main.post(tick)
    }

    override fun onPause() {
        super.onPause()
        Approvals.listener = null
        main.removeCallbacks(tick)
    }

    private val tick = object : Runnable {
        override fun run() { countdown?.let { updateCountdown(it) }; main.postDelayed(this, 1000L) }
    }
    private var countdown: TextView? = null

    private fun locked(): Boolean {
        val km = getSystemService(KeyguardManager::class.java) ?: return true
        return km.isKeyguardLocked || km.isDeviceLocked
    }

    private fun text(s: String, sp: Float, color: Int = INK, bold: Boolean = false) = TextView(this).apply {
        text = s
        textDirection = View.TEXT_DIRECTION_RTL
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.2f)
    }

    private fun button(s: String, fill: Int, ink: Int, onClick: () -> Unit) = TextView(this).apply {
        text = s
        gravity = Gravity.CENTER
        setTextColor(ink)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        setTypeface(typeface, Typeface.BOLD)
        background = GradientDrawable().apply { setColor(fill); cornerRadius = dp(18).toFloat() }
        minHeight = dp(64)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        filterTouchesWhenObscured = true
        setOnClickListener { onClick() }
    }

    private fun add(v: View, top: Int) =
        root.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) })

    private fun render() {
        root.removeAllViews()
        countdown = null
        val q = Approvals.get(id)
        add(text("🧞 בקשת אישור", 16f, DIM), 0)
        if (q == null) {
            add(text("הבקשה כבר לא כאן.", 24f, INK, true), 14)
            add(button("פתח בוואטסאפ", CARD, INK) { openChat() }, 28)
            return
        }
        val kindHe = mapOf("permission" to "הרשאה לסוכן", "publish" to "פרסום / שחרור", "install" to "התקנת גרסה",
            "plan" to "בחירת תוכנית", "spend" to "כסף / רכישה", "third_party" to "שליחה לאחרים",
            "account" to "חשבון / סיסמה", "delete" to "מחיקת מידע")[q.kind] ?: q.kind
        add(text(kindHe + if (q.from.isNotEmpty()) " · מ-${q.from}" else "", 15f, DIM), 6)
        add(text(q.title, 26f, INK, true), 10)
        if (q.details.isNotEmpty()) {
            add(text(q.details, 18f, INK).apply {
                background = GradientDrawable().apply { setColor(CARD); cornerRadius = dp(14).toFloat() }
                setPadding(dp(16), dp(14), dp(16), dp(14))
            }, 16)
        }
        val cd = text("", 15f, DIM); countdown = cd; updateCountdown(cd); add(cd, 12)
        val done = q.result
        when {
            done != null -> add(text(done, 22f, if (done.startsWith("אושר")) GREEN else WARN, true), 22)
            q.answered -> add(text("נשלח, מחכה לאישור מהמחשב…", 20f, DIM), 22)
            q.expired() -> add(text("פג תוקף. אפשר לענות בוואטסאפ.", 20f, WARN), 22)
            !q.approvable -> add(text("את זה מאשרים רק בוואטסאפ.", 20f, WARN, true), 22)
            locked() -> add(text("פתח את הטלפון כדי לאשר.", 20f, WARN, true), 22)
            else -> {
                add(text("אישור כאן = אישור לבקשה הזאת בלבד, ונרשם בקבוצה.", 15f, DIM), 18)
                for ((oid, label) in q.options) add(button(label, GREEN, BG) { choose(oid) }, 12)
                add(button("❌ לא", CARD, INK) { choose("no") }, 12)
            }
        }
        add(button("פתח בוואטסאפ", CARD, INK) { openChat() }, 22)
    }

    private fun updateCountdown(v: TextView) {
        val q = Approvals.get(id) ?: return
        val left = ((q.expiresAt - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
        v.text = if (left > 0) "בתוקף עוד %d:%02d".format(left / 60, left % 60) else "פג תוקף"
    }

                                                                                              
    private fun choose(choice: String) {
        if (System.currentTimeMillis() < armedAt) return
        if (locked()) { render(); return }
        val err = Approvals.answer(this, id, choice)
        if (err != null) android.widget.Toast.makeText(this, err, android.widget.Toast.LENGTH_SHORT).show()
        render()
    }

                                                                                                                           
    private fun openChat() {
        val uri = try { ConnectionKey.openUri(this) } catch (_: Throwable) { null }
        val tries = mutableListOf<Intent>()
        if (uri != null) tries += Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        tries += Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage("com.whatsapp")
        for (i in tries) {
            try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Throwable) {}
        }
    }
}
