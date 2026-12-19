package com.fire17.genie

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.fire17.genie.Ui.add
import com.fire17.genie.Ui.dp

   
                                                                       
                                                                                  
                                                                                             
                                                                                             
                                                                                                                                                                            
   
class SetupActivity : Activity() {

    private class Step(val sentence: String, val todo: String, val ok: String, val done: () -> Boolean, val act: () -> Unit) {
        lateinit var btn: TextView
        lateinit var line: TextView
        var was: Boolean? = null
    }

    private lateinit var steps: List<Step>
    private lateinit var keyCard: TextView
    private lateinit var copyBtn: TextView
    private lateinit var pasteBtn: TextView
    private lateinit var moreBtn: TextView
    private lateinit var moreBox: LinearLayout
    private lateinit var pairCard: TextView
    private var moreOpen = false
    private lateinit var waBtn: TextView
    private lateinit var speakBtn: TextView
    private lateinit var wakeBtn: TextView
    private lateinit var directBtn: TextView
    private lateinit var modelBtn: TextView
    private lateinit var modeNote: TextView
    private lateinit var linkInfo: TextView
    private lateinit var haloBtn: TextView
    private val tick = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Link.start(this)
        val col = Ui.column(this)
        col.add(Ui.text(this, "🧞 ג'יני", 44f, Ui.GOLD, bold = true))
        col.add(Ui.text(this, "הכנה חד-פעמית: שישה צעדים קצרים, לפי הסדר.", 22f, Ui.DIM), top = dp(6))

        steps = listOf(
            Step("ג'יני צריך לשמוע אותך.", "1. אפשר מיקרופון", "מיקרופון מאושר", ::hasMic, ::askMic),
            Step("כדי שג'יני יוכל להקשיב גם כשהמסך כבוי.", "2. אפשר התראות", "התראות מאושרות", ::hasNotifications, ::askNotifications),
            Step("כדי שג'יני יקפוץ מעל כל מסך, בלי לפתוח אפליקציה.", "3. הצג מעל אפליקציות", "מוצג מעל אפליקציות", { Settings.canDrawOverlays(this) }, ::askOverlay),
            Step("במסך שנפתח: \"אפליקציית עוזר דיגיטלי\" ← בחר ג'יני.", "4. בחר את ג'יני כעוזר", "ג'יני הוא העוזר", ::isAssistant, ::openAssistantPicker),
            Step("כדי שהטלפון לא ירדים את ג'יני.", "5. סוללה ללא הגבלה", "סוללה ללא הגבלה", ::batteryFree, ::askBattery),
            Step("פתח את ג'יני במחשב כדי להתחבר, או הדבק מפתח שקיבלת.", "6. התחבר לג'יני", "צימוד לג׳יני שמור", ::connected, { if (!connected()) pasteKey() }),
        )
        for (s in steps) {
            s.line = Ui.text(this, s.sentence, 19f, Ui.DIM)
            col.add(s.line, top = dp(18))
            s.btn = Ui.button(this, s.todo, Ui.GOLD) { s.act() }
            col.add(s.btn, top = dp(6))
        }

                               
        col.add(Ui.text(this, "מפתח חיבור", 26f, Ui.GOLD, bold = true), top = dp(34))
        keyCard = Ui.text(this, "", 21f, Ui.INK)
        keyCard.setPadding(dp(16), dp(16), dp(16), dp(16))
        col.add(keyCard, top = dp(8))
                                                                                                       
        waBtn = Ui.text(this, "", 18f, Ui.DIM)
        col.add(waBtn, top = dp(10))
                                                                                                 
        moreBtn = Ui.button(this, "", Ui.DIM) { moreOpen = !moreOpen; refresh() }
        moreBtn.textSize = 17f
        col.add(moreBtn, top = dp(10))
        moreBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        copyBtn = Ui.button(this, "📋  העתק מפתח (לטלפון אחר)", Ui.DIM) { copyKey() }
        copyBtn.textSize = 17f
        moreBox.add(copyBtn, top = dp(6))
        pasteBtn = Ui.button(this, "📥  הדבק מפתח חיבור", Ui.DIM) { pasteKey() }
        pasteBtn.textSize = 17f
        moreBox.add(pasteBtn, top = dp(6))
        col.add(moreBox, top = dp(2))

                                                                                                    
        col.add(Ui.button(this, "🔌  נתק וחבר לסוכן אחר", Ui.DIM) { confirmDisconnect() }, top = dp(14))
        pairCard = Ui.text(this, "", 20f, Ui.INK)
        pairCard.setPadding(dp(16), dp(14), dp(16), dp(14))
        pairCard.setTextIsSelectable(true)
        pairCard.background = GradientDrawable().apply { setColor(0x22FFFFFF); cornerRadius = dp(18).toFloat() }
        col.add(pairCard, top = dp(10))
        val copyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        copyRow.add(Ui.button(this, "📋 העתק קוד", Ui.DIM) { copyText("genie code", Identity.loadOrCreate(this).pairingSecret) }.apply { textSize = 16f }, weight = 1f)
        copyRow.add(Ui.button(this, "📋 העתק הכל", Ui.DIM) { copyText("genie pairing", pairingText()) }.apply { textSize = 16f }, weight = 1f)
        col.add(copyRow, top = dp(8))
                                                                                                                     
        col.add(Ui.button(this, "🔗  מכשירים מחוברים", Ui.DIM) { DevicesScreen(this).show() }.apply { textSize = 18f }, top = dp(14))

                         
        col.add(Ui.text(this, "הגדרות", 26f, Ui.GOLD, bold = true), top = dp(34))
        speakBtn = Ui.button(this, "", Ui.DIM) { ConnectionKey.setSpeakReplies(this, !ConnectionKey.speakReplies(this)); refresh() }
        col.add(speakBtn, top = dp(10))
        col.add(Ui.text(this, "כבוי: התשובה מגיעה בוואטסאפ בלבד. דולק: היא גם מוקראת בטלפון.", 19f, Ui.DIM), top = dp(4))
        wakeBtn = Ui.button(this, "", Ui.DIM) { toggleWake() }
        col.add(wakeBtn, top = dp(14))
        col.add(Ui.text(this, "כשזה דולק, פשוט אמור \"היי ג׳יני\". הקול נשאר בטלפון.", 19f, Ui.DIM), top = dp(4))
        col.add(Ui.button(this, "✨  תצוגה מקדימה מעל המסך", Ui.DIM) {
            if (!Settings.canDrawOverlays(this)) askOverlay()
            else { val app = applicationContext; moveTaskToBack(true); Handler(Looper.getMainLooper()).postDelayed({ Overlay.show(app, "preview") }, 450) }
        }, top = dp(14))
        haloBtn = Ui.button(this, "", Ui.DIM) {
            val state = HaloOverlay.status(this)
            val answer = if (state.optBoolean("attached")) HaloOverlay.hide(this) else HaloOverlay.show(this)
            if (!answer.optBoolean("ok")) Toast.makeText(this, "ההיילו לא הוצג: ${answer.optString("reason")}", Toast.LENGTH_SHORT).show()
            refresh()
        }
        col.add(haloBtn, top = dp(14))
        col.add(Ui.text(this, "היילו דקורטיבי בלבד: אינו מפעיל מיקרופון, אינו נגרר והמגע עובר דרכו.", 18f, Ui.DIM), top = dp(4))
                                                                                                           
                                                                                                                                                                                     
        directBtn = Ui.button(this, "", Ui.DIM) { Ask.setDirect(this, !Ask.direct(this)); refresh() }
        col.add(directBtn, top = dp(14))
        modeNote = Ui.text(this, "", 19f, Ui.DIM)
        col.add(modeNote, top = dp(4))
        modelBtn = Ui.button(this, "", Ui.DIM) { pickModel() }
        modelBtn.textSize = 17f
        col.add(modelBtn, top = dp(8))
        col.add(Ui.button(this, "🎤  נסה לדבר עם ג'יני", Ui.OK) {
            startActivity(Intent(this, AssistActivity::class.java))
        }, top = dp(14))

        col.add(Ui.button(this, "📋  קליפבורד והיסטוריה", Ui.DIM) {
            startActivity(Intent(this, ClipboardActivity::class.java))
        }.apply { textSize = 18f }, top = dp(14))

                                                                                                                       
        col.add(Ui.button(this, "✨  Gemini Live דרך ג׳יני", Ui.DIM) {
            startActivity(Intent(this, GeminiWidgetActivity::class.java))
        }.apply { textSize = 18f }, top = dp(14))

                      
        col.add(Ui.text(this, "דיבאג", 20f, Ui.DIM, bold = true), top = dp(34))
        linkInfo = Ui.text(this, "", 16f, Ui.DIM)
        linkInfo.setTextIsSelectable(true)
        col.add(linkInfo, top = dp(14))

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(col) })
    }

    override fun onResume() {
        super.onResume()
                                                                                     
        if (Wake.enabled(this) && hasMic() && !WakeService.running) Wake.start(this, "setup")
        refresh()
        tick.postDelayed(object : Runnable {
            override fun run() { refresh(); tick.postDelayed(this, 2000) }
        }, 2000)
    }

    override fun onPause() {
        super.onPause()
        tick.removeCallbacksAndMessages(null)
    }

    private fun fill(v: TextView, c: Int) {
        (v.background as? GradientDrawable)?.setColor(c)
    }

    private fun refresh() {
        var current = true                                           
        for (s in steps) {
            val done = s.done()
            s.btn.text = if (done) "✓  ${s.ok}" else s.todo
            when {
                done -> { fill(s.btn, Ui.OK); s.btn.alpha = 1f; s.line.visibility = View.GONE }
                current -> { fill(s.btn, Ui.GOLD); s.btn.alpha = 1f; s.line.visibility = View.VISIBLE; current = false }
                else -> { fill(s.btn, Ui.DIM); s.btn.alpha = 0.45f; s.line.visibility = View.VISIBLE }
            }
            if (done && s.was == false) popCheck(s.btn)
            s.was = done
        }

        val key = ConnectionKey.installed(this)
        val connection = connectionState()
        val paired = connection.paired
        keyCard.text = if (key || paired) buildString {
            append("${ConnectionKey.genieEmoji(this@SetupActivity)}  ${ConnectionKey.genieName(this@SetupActivity)}\n")
            ConnectionKey.hostLabel(this@SetupActivity)?.let { append("סוכן מוגדר: $it\n") }
            ConnectionKey.target(this@SetupActivity)?.let { append("בקשות מיועדות אל: $it\n") }
            if (!key) append(if (connection.link) "✓ הקישור למק פעיל\n" else "הצימוד שמור; אין חיבור למק כרגע\n")
            checkCode()?.let { append("קוד בדיקה: $it") }
        }.trimEnd() else if (connection.proxyVoice) "מפתח קול APIPlan שמור — הקול משתמש בשרת.\nקישור לסוכן במק אינו פעיל כרגע."
            else "עדיין לא מחובר. פתח את ג'יני במחשב, או הדבק מפתח בצעד 6."
        keyCard.background = GradientDrawable().apply {
            setColor(if (key || paired) (ConnectionKey.genieColor(this@SetupActivity) and 0x00FFFFFF) or 0x55000000 else 0x22FFFFFF)
            cornerRadius = dp(18).toFloat()
        }
        moreBtn.text = (if (moreOpen) "▾  " else "▸  ") + "חיבור למכשיר נוסף"
        moreBox.visibility = if (moreOpen) View.VISIBLE else View.GONE
        copyBtn.visibility = if (key) View.VISIBLE else View.GONE
        val to = ConnectionKey.openTo(this)
        waBtn.text = when (to?.optString("open")) {
            "group" -> "אחרי שתדבר: נפתחת הקבוצה של הג'יני בוואטסאפ"
            "dm" -> "אחרי שתדבר: נפתח הצ'אט עם הג'יני בוואטסאפ (+${to.optString("phone")})"
            else -> "הצ'אט בוואטסאפ יוגדר אוטומטית כשהג'יני יתחבר"
        }

        speakBtn.text = if (ConnectionKey.speakReplies(this)) "הקרא תשובות בטלפון: דולק" else "הקרא תשובות בטלפון: כבוי"
        wakeBtn.text = if (Wake.enabled(this)) "האזנה ל'היי ג׳יני': דולק" else "האזנה ל'היי ג׳יני': כבוי"
        val stream = Ask.direct(this)
        directBtn.text = if (stream) "מצב: שיחה רציפה 🎙️" else "מצב: הודעה מהירה ✉️"
        fill(directBtn, if (stream) Ui.OK else Ui.DIM)
        modeNote.text = if (stream) "שיחה פתוחה: כל מה שתגיד עובר מילה במילה לג׳יני האמיתי, והתשובות שלו מוקראות בשיחה. הקול רק מאשר ולא עונה בעצמו. נסגרת אחרי 10 דקות שקט."
            else "אמור \"היי ג׳יני\" ובקשה אחת: היא נשלחת לג׳יני, והתשובה מגיעה בוואטסאפ."
        modelBtn.visibility = if (stream) View.VISIBLE else View.GONE
        modelBtn.text = "מודל קול: ${Mouth.model(this)}  ▾"
        val halo = HaloOverlay.status(this)
        haloBtn.text = when {
            halo.optBoolean("shown") -> "◯  היילו מרחף — הסתר"
            halo.optBoolean("pending") -> "◯  היילו מרחף — נטען (הסתר)"
            halo.optBoolean("attached") -> "◯  היילו מרחף — הסתר"
            else -> "◯  היילו מרחף — הצג"
        }

        pairCard.text = buildString {
            append(if (paired()) "הצימוד שמור. כדי לעבור לסוכן אחר: נתק, ושלח לו את הקוד:\n" else "שלח לסוכן שלך את הקוד:\n")
            val idn = Identity.loadOrCreate(this@SetupActivity)
            append("קוד: ${idn.pairingSecret}\n")
            append("מזהה: ${idn.nodeId}")
        }
                                                                                                             
        val id = Identity.loadOrCreate(this)
        linkInfo.text = buildString {
            append("גרסה: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
            append(connection.linkLabel).append('\n')
            append(connection.voiceLabel).append('\n')
            append("קוד חיבור ישן: ${id.pairingSecret}\n${id.nodeId}")
        }
    }

                                                                                                            
    private fun pickModel() {
        val list = Mouth.models(this)
        val cur = list.indexOf(Mouth.model(this))
        AlertDialog.Builder(this)
            .setTitle("מודל לשיחה רציפה")
            .setSingleChoiceItems(list.toTypedArray(), cur) { d, i -> Mouth.setModel(this, list[i]); d.dismiss(); refresh() }
            .setNegativeButton("ביטול", null)
            .show()
    }

                                                                                    
    private fun pairingText(): String {
        val idn = Identity.loadOrCreate(this)
        return "genie/1 pairing — node: ${idn.nodeId} — code: ${idn.pairingSecret}"
    }

    private fun copyText(label: String, text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text).apply {
            if (Build.VERSION.SDK_INT >= 33) description.extras = android.os.PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        })
        Toast.makeText(this, "✓ הועתק", Toast.LENGTH_SHORT).show()
    }

                                                                                                                     
    private fun confirmDisconnect() {
        AlertDialog.Builder(this)
            .setTitle("לנתק מהסוכן הנוכחי?")
            .setMessage("הטלפון יתנתק, ויווצר קוד חיבור חדש. את הקוד שולחים לסוכן שאליו רוצים להתחבר.")
            .setPositiveButton("נתק") { _, _ ->
                ConnectionKey.disconnect(this)
                CredentialPort.forget(this)
                Identity.rotatePairing(this)
                Link.restart(this)
                Toast.makeText(this, "✓ נותק. קוד חדש מוכן", Toast.LENGTH_LONG).show()
                refresh()
            }
            .setNegativeButton("ביטול", null)
            .show()
    }

                                                          
    private fun popCheck(v: View) {
        v.scaleX = 0.85f; v.scaleY = 0.85f
        v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(160).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }.start()
    }

    private fun connectionState() = SetupConnectionState(
        Link.connected, CredentialPort.hasDurable(this), ConnectionKey.configured(this), CredentialPort.proxy(this) != null,
    )

    private fun paired() = connectionState().paired

    private fun connected() = ConnectionKey.installed(this) || paired()

    private fun checkCode(): String? = try {
        ConnectionKey.current(this)?.let { ConnectionKey.checkCode(it.secret, Identity.loadOrCreate(this).nodeId) }
    } catch (_: Throwable) { null }

                             

    private fun pasteKey() {
        val clip = try {
            getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
        } catch (_: Throwable) { null }
        if (clip != null && clip.contains("genie")) previewKey(clip) else typeKey()
    }

    private fun typeKey() {
        val edit = EditText(this).apply {
            hint = "genie1:…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            textDirection = View.TEXT_DIRECTION_LTR
        }
        AlertDialog.Builder(this)
            .setTitle("הדבק מפתח חיבור")
            .setView(edit)
            .setPositiveButton("המשך") { _, _ -> previewKey(edit.text.toString()) }
            .setNegativeButton("ביטול", null)
            .show()
    }

                                                                                  
    private fun previewKey(text: String) {
        val k = when (val p = ConnectionKey.parse(text)) {
            is ConnectionKey.Parsed.Bad -> { Toast.makeText(this, p.why, Toast.LENGTH_LONG).show(); return }
            is ConnectionKey.Parsed.Ok -> p.key
        }
        val msg = buildString {
            append("${k.emoji}  ${k.name}\n\n")
            k.label?.let { append("מחובר אל: $it\n") }
            append("מה שתגיד יגיע אל ${k.target}")
            if (k.expired()) append("\n\nשים לב: ייתכן שתוקף המפתח פג. אם החיבור נכשל, בקש מפתח חדש.")
        }
        AlertDialog.Builder(this)
            .setTitle("להתחבר לג'יני הזה?")
            .setMessage(msg)
            .setPositiveButton("התחבר") { _, _ ->
                if (ConnectionKey.install(this, k)) {
                    Toast.makeText(this, "✓ ${ConnectionKey.chip(this)}", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "לא הצלחתי לשמור את המפתח", Toast.LENGTH_LONG).show()
                refresh()
            }
            .setNegativeButton("ביטול", null)
            .show()
    }

    private fun copyKey() {
        val raw = ConnectionKey.rawKey(this) ?: return
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
            ClipData.newPlainText("genie key", raw).apply {
                if (Build.VERSION.SDK_INT >= 33) description.extras = android.os.PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            },
        )
        Toast.makeText(this, "✓ המפתח הועתק", Toast.LENGTH_SHORT).show()
    }

                        

    private fun toggleWake() {
        if (!hasMic()) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 5); return }
        Wake.setEnabled(this, !Wake.enabled(this))
        refresh()
    }

                                                                                         
    private fun askOverlay() {
        if (Settings.canDrawOverlays(this)) return
        if (open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))) return
        open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
    }

    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun hasNotifications() = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun isAssistant(): Boolean = try {
        getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
    } catch (_: Throwable) { false }

    private fun batteryFree() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun askMic() {
        if (!hasMic()) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        else open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !hasNotifications()) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }
    }

                                                                                       
    private fun openAssistantPicker() {
        val tries = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (i in tries) if (open(i)) return
    }

    @SuppressLint("BatteryLife")
    private fun askBattery() {
        if (!batteryFree()) {
            if (open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))) return
        }
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun open(i: Intent): Boolean = try {
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if ((code == 1 || code == 5) && hasMic()) {
            if (code == 5) Wake.setEnabled(this, true)
            if (Wake.enabled(this) && !WakeService.running) Wake.start(this, "setup")
        }
        refresh()
    }
}
