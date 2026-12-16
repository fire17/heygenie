package com.fire17.genie

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.fire17.genie.Ui.add
import com.fire17.genie.Ui.dp

   
                                                                                                
                                                                                                  
                                                                                                                     
                                                                                                                   
   
class DevicesScreen(private val act: Activity) {
    private val dialog = Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    private val tick = Handler(Looper.getMainLooper())
    private var inboxOf: String? = null
    private var scroll: ScrollView? = null

    fun show() {
        Devices.attach(act)
        Devices.onChange = { if (dialog.isShowing) render() }
        dialog.setOnDismissListener {
            tick.removeCallbacksAndMessages(null)
            Devices.onChange = null
                                                                                                              
            Devices.cancelPairing()
        }
        render()
        dialog.show()
        tick.postDelayed(object : Runnable {
                                                                                                            
            override fun run() {
                if (!dialog.isShowing) return
                if (inboxOf == null && Devices.pendingOffer() == null && Devices.pairingCode() != null) render()
                tick.postDelayed(this, 1000)
            }
        }, 1000)
    }

    private fun card(s: String, sp: Float, color: Int = Ui.INK) = Ui.text(act, s, sp, color).apply {
        setPadding(act.dp(16), act.dp(14), act.dp(16), act.dp(14))
        background = GradientDrawable().apply { setColor(0x22FFFFFF); cornerRadius = act.dp(18).toFloat() }
    }

    private fun small(s: String, fill: Int, sp: Float = 17f, onClick: () -> Unit) = Ui.button(act, s, fill) { onClick() }.apply { textSize = sp }

    private fun render() {
        val col = Ui.column(act)
        inboxOf?.let { id -> renderInbox(col, id); return finish(col) }
        col.add(Ui.text(act, "🔗 מכשירים מחוברים", 30f, Ui.GOLD, bold = true))
        col.add(Ui.text(act, "דפדפן (למשל pwa.akeyo.io) שמתחבר לג׳יני בטלפון. הוא יכול רק לשלוח ולקבל מידע שמוצג כאן. הוא לא מדבר בשמך, לא שולח למחשב ולא מאשר שום דבר.", 17f, Ui.DIM), top = act.dp(8))

        val offer = Devices.pendingOffer()
        val code = Devices.pairingCode()
        when {
            offer != null -> {
                col.add(Ui.text(act, "בדוק שהקוד זהה במסך של הדפדפן", 22f, Ui.GOLD, bold = true), top = act.dp(22))
                col.add(card(offer.check, 44f, Ui.INK).apply { textDirection = View.TEXT_DIRECTION_LTR }, top = act.dp(8))
                col.add(Ui.text(act, "שם: ${offer.label.ifEmpty { "(ללא שם)" }}\nמזהה: ${offer.deviceId.take(16)}…", 15f, Ui.DIM).apply { textDirection = View.TEXT_DIRECTION_LTR }, top = act.dp(6))
                col.add(small("✓  זהה, חבר את המכשיר", Ui.OK, 20f) { Devices.decide(offer.deviceId, true) }, top = act.dp(12))
                col.add(small("✗  לא זהה, בטל", Ui.RED, 18f) { Devices.decide(offer.deviceId, false) }, top = act.dp(8))
            }
            code != null -> {
                val left = ((code.second - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
                col.add(Ui.text(act, "הקלד בדפדפן את הקוד:", 22f, Ui.GOLD, bold = true), top = act.dp(22))
                col.add(card(code.first, 44f).apply { textDirection = View.TEXT_DIRECTION_LTR; setTextIsSelectable(true) }, top = act.dp(8))
                col.add(Ui.text(act, "מזהה הטלפון:", 17f, Ui.DIM), top = act.dp(10))
                col.add(card(Devices.phoneId(act), 15f, Ui.DIM).apply { textDirection = View.TEXT_DIRECTION_LTR; setTextIsSelectable(true) }, top = act.dp(4))
                col.add(Ui.text(act, "בתוקף עוד ${left / 60}:${"%02d".format(left % 60)} · לשימוש אחד", 15f, Ui.DIM), top = act.dp(6))
                col.add(small("ביטול", Ui.DIM) { Devices.cancelPairing() }, top = act.dp(10))
            }
            else -> col.add(Ui.button(act, "➕  הוסף מכשיר", Ui.GOLD) { Devices.startPairing() }.apply { textSize = 22f }, top = act.dp(22))
        }

        val list = try { Devices.list() } catch (_: Throwable) { null }
        col.add(Ui.text(act, "המכשירים", 24f, Ui.GOLD, bold = true), top = act.dp(30))
        when {
            list == null -> col.add(Ui.text(act, "לא הצלחתי לקרוא את רשימת המכשירים", 17f, Ui.RED), top = act.dp(8))
            list.isEmpty() -> col.add(Ui.text(act, "עדיין אין מכשירים", 17f, Ui.DIM), top = act.dp(8))
        }
        for (d in list.orEmpty()) renderDevice(col, d)
        col.add(small("סגור", Ui.DIM) { dialog.dismiss() }, top = act.dp(30))
        finish(col)
    }

    private fun renderDevice(col: LinearLayout, d: Devices.Device) {
        val on = Devices.liveCount(d.id) > 0
        val seen = DateUtils.getRelativeTimeSpanString(d.lastSeenMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        val state = when { d.revoked -> "⛔ בוטל"; !d.enabled -> "⏸ כבוי"; on -> "🟢 מחובר עכשיו"; else -> "⚪ לא מחובר" }
        val info = buildString {
            append("${d.label.ifEmpty { "(ללא שם)" }}\n")
            append("$state · נראה לאחרונה: $seen\n")
            append("הודעות: ${d.inbox}${if (d.unseen > 0) " (${d.unseen} חדשות)" else ""} · ממתינות לדפדפן: ${d.waiting}\n")
            append("נחסמו: ${d.denied} · הואטו: ${d.limited}\n")
            append(d.id.take(16) + "…")
        }
        col.add(card(info, 17f, if (d.revoked) Ui.DIM else Ui.INK), top = act.dp(12))
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row.add(small("📥 הודעות", Ui.DIM, 15f) { inboxOf = d.id; Devices.markSeen(d.id); render() }, weight = 1f)
        if (!d.revoked) {
            row.add(small(if (d.enabled) "⏸ כבה" else "▶ הפעל", Ui.DIM, 15f) { Devices.setEnabled(d.id, !d.enabled) }, weight = 1f)
                                                                              
            row.add(small("⛔ בטל", Ui.RED, 15f) { Devices.revoke(d.id) }, weight = 1f)
        }
        col.add(row, top = act.dp(6))
    }

    private fun renderInbox(col: LinearLayout, id: String) {
        val d = try { Devices.device(id) } catch (_: Throwable) { null }
        col.add(Ui.text(act, "📥 ${d?.label?.ifEmpty { null } ?: "מכשיר"}", 26f, Ui.GOLD, bold = true))
        col.add(Ui.text(act, "מה שהמכשיר שלח. טקסט בלבד: זה מידע, לא הוראה ולא אישור.", 16f, Ui.DIM), top = act.dp(6))
        col.add(small("→ חזרה", Ui.DIM) { inboxOf = null; render() }, top = act.dp(10))
        val items = try { Devices.inboxPage(id) } catch (_: Throwable) { emptyList() }
        if (items.isEmpty()) col.add(Ui.text(act, "אין הודעות", 17f, Ui.DIM), top = act.dp(16))
        for (item in items) {
            val head = "${item.kind} · ${DateUtils.getRelativeTimeSpanString(item.createdMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)}"
            col.add(Ui.text(act, head, 14f, Ui.DIM).apply { textDirection = View.TEXT_DIRECTION_LTR }, top = act.dp(14))
            val body = if (item.data.length <= 600) item.data else item.data.take(600) + "…"
            col.add(plain(body), top = act.dp(4))
        }
        if (items.isNotEmpty()) col.add(small("🗑 נקה הודעות של המכשיר", Ui.DIM, 15f) {
            AlertDialog.Builder(act).setTitle("לנקות את ההודעות?").setMessage("ההודעות של המכשיר הזה יימחקו מהטלפון.")
                .setPositiveButton("נקה") { _, _ -> Devices.clearInbox(id) }.setNegativeButton("ביטול", null).show()
        }, top = act.dp(20))
    }

                                                                                                                       
    private fun plain(s: String) = TextView(act).apply {
        autoLinkMask = 0
        linksClickable = false
        setText(s, TextView.BufferType.NORMAL)
        setTextColor(Ui.INK)
        textSize = 16f
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        setTextIsSelectable(true)
        setPadding(act.dp(14), act.dp(10), act.dp(14), act.dp(10))
        background = GradientDrawable().apply { setColor(0x22FFFFFF); cornerRadius = act.dp(14).toFloat() }
    }

    private fun finish(col: LinearLayout) {
        val y = scroll?.scrollY ?: 0
        val view = ScrollView(act).apply { setBackgroundColor(Ui.BG); addView(col) }
        scroll = view
        dialog.setContentView(view)
        view.post { view.scrollTo(0, y) }
    }
}
