package com.fire17.genie

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.fire17.genie.Ui.add
import com.fire17.genie.Ui.dp

                                                                                            
class ClipboardActivity : Activity() {
    private companion object { const val REQ_SHOTS = 71; const val SHOTS_UI = false }
    private var beforeRow = Long.MAX_VALUE

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        render()
    }

    override fun onResume() {
        super.onResume()
        ClipboardSync.onSaved = { beforeRow = Long.MAX_VALUE; render() }
    }

    override fun onPause() {
        if (ClipboardSync.onSaved != null) ClipboardSync.onSaved = null
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == REQ_SHOTS && ScreenshotWatch.granted(this)) ScreenshotWatch.setEnabled(this, true)
        render()
    }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        ClipboardSync.onFocus(this, focus)                                                                      
    }

    private fun render() {
        val col = Ui.column(this)
        col.add(Ui.text(this, "📋 קליפבורד והיסטוריה", 28f, Ui.GOLD, bold = true))
        col.add(Ui.text(this, "כל העתקה נקלטת ברגע שהמסך הזה בחזית, והרשימה מתעדכנת לבד. אנדרואיד לא מרשה לאפליקציה רגילה לקרוא את הקליפבורד כשאפליקציה אחרת בחזית. סנכרון עם המק ותמונות עדיין בחיבור.", 17f, Ui.DIM), top = dp(12))
        col.add(Ui.text(this, "נשמרת היסטוריה פרטית במכשיר, בלי מחיקה אוטומטית. סינון תוכן רגיש כבוי כברירת־מחדל; תוכן ההעתקות לא נשלח לשיחה או למודל.", 16f, Ui.DIM), top = dp(8))
        col.add(Ui.button(this, if (ClipboardSync.enabled(this)) "שמירת העתקות: פעיל" else "שמירת העתקות: כבוי", if (ClipboardSync.enabled(this)) Ui.OK else Ui.DIM) {
            ClipboardSync.setEnabled(this, !ClipboardSync.enabled(this)); render()
        }.apply { textSize = 20f }, top = dp(14))
        col.add(Ui.button(this, if (ClipboardSync.filterSensitive(this)) "סינון רגיש: פעיל" else "סינון רגיש: כבוי", Ui.DIM) {
            ClipboardSync.setFilterSensitive(this, !ClipboardSync.filterSensitive(this)); render()
        }.apply { textSize = 18f }, top = dp(10))
                                                                                                                        
                                                                                                               
        if (SHOTS_UI) {
        val shots = ScreenshotWatch.enabled(this) && ScreenshotWatch.granted(this)
        col.add(Ui.button(this, if (shots) "📸 צילומי מסך אוטומטיים: פעיל" else "📸 קלוט צילומי מסך אוטומטית", if (shots) Ui.OK else Ui.DIM) {
            when {
                shots -> { ScreenshotWatch.setEnabled(this, false); render() }
                ScreenshotWatch.granted(this) -> { ScreenshotWatch.setEnabled(this, true); render() }
                else -> requestPermissions(arrayOf(ScreenshotWatch.permission()), REQ_SHOTS)
            }
        }.apply { textSize = 18f }, top = dp(10))
        col.add(Ui.text(this, "ההרשאה לתמונות פותחת את הגלריה; ג׳יני לוקח רק צילומי מסך חדשים מרגע ההפעלה.", 14f, Ui.DIM), top = dp(4))
        }
                                                                                                                 
        if (BuildConfig.SHIZUKU_UI) {
        val bg = ShizukuClipSource.enabled(this)
        col.add(Ui.button(this, if (bg) "⚡ קליטה ברקע (Shizuku): פעיל" else "⚡ קליטה ברקע (Shizuku): כבוי", if (bg) Ui.OK else Ui.DIM) {
            val said = when (ShizukuClipSource.toggle(this)) {
                "shizuku_not_running" -> "Shizuku לא פועל — הפעל אותו באפליקציית Shizuku ונסה שוב"
                "not_shell_backend" -> "Shizuku רץ כ־root; ג׳יני עובד רק עם הפעלה דרך ניפוי באגים (ADB)"
                "denied_in_shizuku" -> "ההרשאה נדחתה — אשר את ג׳יני באפליקציית Shizuku"
                "asking" -> "אשר את ג׳יני בחלון של Shizuku, ואז רענן"
                else -> null
            }
            said?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
            render()
        }.apply { textSize = 18f }, top = dp(10))
        col.add(Ui.text(this, "קולט כל העתקה מכל אפליקציה עם המקלדת הרגילה, דרך Shizuku. טקסט בלבד; העתקות רגישות (סיסמאות) מסוננות רק אם סינון תוכן רגיש מופעל.", 14f, Ui.DIM), top = dp(4))
        }
        col.add(Ui.button(this, "שמור העתקה נוכחית", Ui.GOLD) {
            val result = ClipboardSync.captureNow()
            Toast.makeText(this, if (result == "disabled") "הפעל קודם שמירת העתקות" else "בודק קליפבורד — לחץ רענן כדי לראות מה נשמר", Toast.LENGTH_SHORT).show()
        }.apply { textSize = 18f }, top = dp(10))
        col.add(Ui.button(this, "רענן היסטוריה", Ui.DIM) { beforeRow = Long.MAX_VALUE; render() }.apply { textSize = 18f }, top = dp(10))
        col.add(Ui.text(this, "מצב: ${ClipboardSync.status(this).optString("capture_state")} · ערוץ ג׳יני: ${if (Link.connected) "מחובר" else "מנותק"}", 14f, Ui.DIM), top = dp(12))
        val rows = ClipboardSync.historyPage(this, beforeRow)
        if (rows.length() == 0) col.add(Ui.text(this, "אין עדיין העתקות שמורות בעמוד הזה", 17f, Ui.DIM), top = dp(18))
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (row.optString("kind") == "screenshot") {
                col.add(Ui.text(this, "📸 צילום מסך · ממתין להעברה למק", 17f), top = dp(18))
                continue
            }
            val text = row.optString("data")
            val preview = if (text.length <= 350) text else text.take(350) + "…\n(תצוגה מקדימה בלבד — המקור נשמר במלואו)"
            col.add(Ui.text(this, preview, 17f).apply { setTextIsSelectable(true) }, top = dp(18))
            col.add(Ui.button(this, "הצג / העתק במלואו", Ui.DIM) {
                AlertDialog.Builder(this).setTitle("העתקה שמורה").setMessage(text)
                    .setPositiveButton("העתק") { _, _ ->
                        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Genie history", text))
                        Toast.makeText(this, "הועתק", Toast.LENGTH_SHORT).show()
                    }.setNegativeButton("סגור", null).show()
            }.apply { textSize = 16f }, top = dp(4))
        }
        if (rows.length() == 20) {
            val next = rows.getJSONObject(rows.length() - 1).getLong("history_row")
            col.add(Ui.button(this, "העתקות קודמות", Ui.DIM) { beforeRow = next; render() }.apply { textSize = 18f }, top = dp(18))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(col) })
    }
}
