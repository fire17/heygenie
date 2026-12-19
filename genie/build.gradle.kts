import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

                                                                                             
                                                                                       
                                                                             
layout.buildDirectory.set(rootProject.layout.projectDirectory.dir("out/genie"))

android {
    namespace = "com.fire17.genie"
    compileSdk = 35

                                                                                                                 
    buildFeatures { buildConfig = true; aidl = true }

    defaultConfig {
        applicationId = "com.fire17.genie"
        minSdk = 29
        targetSdk = 35
        versionName = "0.5.56"
        versionCode = 62
        ndk { abiFilters += "arm64-v8a" }
                                                                                                              
                                                                                                           
                                                                                                                  
        val shizukuUi = false
        buildConfigField("boolean", "SHIZUKU_UI", "$shizukuUi")
        manifestPlaceholders["shizukuUi"] = "$shizukuUi"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
                                                                                           
            excludes += setOf(
                "/win32-x86-64/**", "/win32-x86/**",
                "/darwin-aarch64/**", "/darwin-x86-64/**", "/darwin/**",
                "/linux-x86-64/**", "/linux-aarch64/**", "/linux-arm/**",
            )
        }
    }

    signingConfigs {
                                                                                             
        create("release") {
                                                                                                         
                                                                                                                  
                                                                                       
            val local = Properties().apply {
                rootProject.file("keystore/signing.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
            }
            fun secret(env: String, key: String) = System.getenv(env)?.takeIf { it.isNotBlank() } ?: local.getProperty(key)
            storeFile = rootProject.file(System.getenv("GENIE_KEYSTORE")?.takeIf { it.isNotBlank() } ?: "keystore/genie.jks")
            storePassword = secret("GENIE_STORE_PASSWORD", "storePassword")
            keyAlias = "genie"
            keyPassword = secret("GENIE_KEY_PASSWORD", "keyPassword")
        }
    }

    buildTypes {
                                                                                                                            
        getByName("debug") { if (System.getenv("GENIE_SKIP_SIGNING") != "1") signingConfig = signingConfigs.getByName("release") }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

                                                                                       
    androidResources { noCompress += listOf("onnx") }

    sourceSets.getByName("main").assets.srcDir(rootProject.file("licenses"))

    lint { checkReleaseBuilds = false }
}

dependencies {
    implementation("computer.iroh:iroh-android:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
                                                                                                
    implementation(files("libs/sherpa-onnx-2.0.1-arm64.aar"))
                                                                                                                   
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
                                                                                                                       
                                                                                                                      
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
                                                                                                    
    testImplementation("junit:junit:4.13.2")
}

                                                                                                           
                                                                                                        
                                                                                                              
                                                                
val configNeverSpoken by tasks.registering {
    val src = layout.projectDirectory.dir("src/main/java/com/fire17/genie")
    inputs.dir(src)
    doLast {
        val d = src.asFile
        val link = d.resolve("Link.kt").readText()
        val branch = Regex("\"config\"\\s*->\\s*([^\\n]+)").find(link)?.groupValues?.get(1)?.trim()
            ?: throw GradleException("configNeverSpoken: no \"config\" branch in Link.kt")
        if (branch != "ConnectionKey.applyConfig(ctx, cmd)")
            throw GradleException("configNeverSpoken: Link.kt config branch must be exactly ConnectionKey.applyConfig(ctx, cmd), got: $branch")
        val ck = d.resolve("ConnectionKey.kt").readText()
        fun body(name: String): String {
            val i = ck.indexOf("fun $name(")
            if (i < 0) throw GradleException("configNeverSpoken: ConnectionKey.$name missing")
            var depth = 0; var started = false; var j = ck.indexOf('{', i)
            val start = j
            while (j < ck.length) {
                if (ck[j] == '{') { depth++; started = true }
                if (ck[j] == '}') { depth--; if (started && depth == 0) break }
                j++
            }
            return ck.substring(start, j + 1)
        }
        val code = body("applyConfig") + body("openTarget")
        val banned = listOf("Speaker", "TextToSpeech", "speak", "say(", "Ask.", "VoiceService", "Overlay", "AssistActivity",
            "startActivity", "Toast", "publish(", "Outbox", "showGenie", "Intent")
        val hit = banned.filter { code.contains(it) }
        if (hit.isNotEmpty()) throw GradleException("configNeverSpoken: config path references $hit — config must never be spoken/shown")
        println("configNeverSpoken: PASS (config branch -> ConnectionKey.applyConfig, prefs only)")
    }
}
tasks.named("preBuild") { dependsOn(configNeverSpoken) }

                                                                                                           
                                                                                                 
                                                                                                                  
val askModeGuaranteed by tasks.registering {
    val src = layout.projectDirectory.dir("src/main")
    inputs.dir(src)
    doLast {
        val d = src.asFile.resolve("java/com/fire17/genie")
        val ask = d.resolve("Ask.kt").readText()
        if (!ask.contains("const val KEY_DIRECT = \"direct_debug_v5\"")) throw GradleException("askModeGuaranteed: KEY_DIRECT must be direct_debug_v5")
        if (!Regex("fun migrate\\(ctx: Context\\)[\\s\\S]{0,200}remove\\(KEY_DIRECT_OLD\\)").containsMatchIn(ask)) throw GradleException("askModeGuaranteed: Ask.migrate must remove the legacy key")
        if (!d.resolve("GenieApp.kt").readText().contains("Ask.migrate(this)")) throw GradleException("askModeGuaranteed: GenieApp must call Ask.migrate")
        val setters = d.listFiles()!!.filter { it.name.endsWith(".kt") && it.readText().contains("putExtra(EXTRA_DIRECT") || it.readText().contains("putExtra(VoiceService.EXTRA_DIRECT") }
        if (setters.map { it.name } != listOf("VoiceService.kt")) throw GradleException("askModeGuaranteed: EXTRA_DIRECT set outside VoiceService.start: ${setters.map { it.name }}")
        if (!d.resolve("VoiceService.kt").readText().contains("putExtra(EXTRA_DIRECT, Ask.direct(ctx))")) throw GradleException("askModeGuaranteed: VoiceService.start must derive EXTRA_DIRECT from Ask.direct")
        val kw = src.asFile.resolve("assets/kws/keywords.txt").readLines().filter { it.isNotBlank() }
        if (kw.size != 11 || kw.any { it.contains("@A_GENIE") || it.startsWith("▁A ") } || kw.none { it.contains("@HAY_GENIE") } || kw.none { it.contains("@HEY_JINI") })
            throw GradleException("askModeGuaranteed: keywords.txt must be the tuned 11-keyword F_noA set (HAY_GENIE, HEY_JINI, no A GENIE)")
        println("askModeGuaranteed: PASS (legacy direct key migrated, single EXTRA_DIRECT path, tuned keywords)")
    }
}
tasks.named("preBuild") { dependsOn(askModeGuaranteed) }

                                                                                                                     
                                                                                                                      
                                                                                                                     
                                                                    
val groupHandoffNoReopen by tasks.registering {
    val src = layout.projectDirectory.dir("src/main/java/com/fire17/genie")
    inputs.dir(src)
    doLast {
        val d = src.asFile
        val ask = d.resolve("Ask.kt").readText()
        val h0 = ask.indexOf("private val handoff: Runnable = Runnable {")
        if (h0 < 0) throw GradleException("groupHandoffNoReopen: Ask.handoff missing")
        val h1 = ask.indexOf("\n    }", h0)
        val handoff = ask.substring(h0, h1)
        val calls = Regex("openWhatsApp\\(").findAll(handoff).count()
        if (calls != 1 || !handoff.contains("if (!groupMode(app)) openWhatsApp(app)"))
            throw GradleException("groupHandoffNoReopen: handoff must call openWhatsApp exactly once, as `if (!groupMode(app)) openWhatsApp(app)`")
        if (handoff.contains("openGroupFirst")) throw GradleException("groupHandoffNoReopen: handoff must not open the group")
        if (!Regex("fun groupMode\\(ctx: Context\\): Boolean = try \\{ ConnectionKey\\.openTo\\(ctx\\)\\?\\.optString\\(\"open\"\\) == \"group\" \\}").containsMatchIn(ask))
            throw GradleException("groupHandoffNoReopen: Ask.groupMode must be exactly the ConnectionKey.openTo \"group\" check")
        val others = d.listFiles()!!.filter { it.name.endsWith(".kt") }.flatMap { f ->
            val t = f.readText().replace("fun openWhatsApp(", "")
            Regex("openWhatsApp\\(").findAll(t).map { f.name }.toList()
        }
        if (others != listOf("Ask.kt")) throw GradleException("groupHandoffNoReopen: openWhatsApp called outside Ask.handoff: $others")
        val ov = d.resolve("Overlay.kt").readText()
        val show = ov.substring(ov.indexOf("private fun show(ctx: Context, from: String, groupFirstDone: Boolean)"), ov.indexOf("fun remote("))
        val talk = ov.substring(ov.indexOf("private fun talk(app: Context"), ov.indexOf("fun dismiss(app: Context)"))
        for ((n, b) in listOf("show" to show, "talk" to talk)) {
            val g = b.indexOf("Ask.openGroupFirst(app)"); val m = b.indexOf(if (n == "show") "talk(app" else "VoiceService.start(app)")
            if (g < 0 || m < 0 || g > m) throw GradleException("groupHandoffNoReopen: Overlay.$n must call Ask.openGroupFirst before starting the mic")
        }
        println("groupHandoffNoReopen: PASS (group mode: opened before the mic, never re-opened after send)")
    }
}
tasks.named("preBuild") { dependsOn(groupHandoffNoReopen) }

                                                                                                                         
                                                                                                                          
                                                                                                                       
                                                                                                                      
                                                                                                                     
val eventNeverSpeaks by tasks.registering {
    val src = layout.projectDirectory.dir("src/main")
    inputs.dir(src)
    doLast {
        val d = src.asFile.resolve("java/com/fire17/genie")
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")                  
        val link = d.resolve("Link.kt").readText()
        val branch = Regex("\"event\"\\s*->\\s*([^\\n]+)").find(link)?.groupValues?.get(1)?.trim()
            ?: throw GradleException("eventNeverSpeaks: no \"event\" branch in Link.kt")
        if (branch != "Ding.event(ctx, cmd)") throw GradleException("eventNeverSpeaks: Link.kt event branch must be exactly Ding.event(ctx, cmd), got: $branch")
        val callers = d.listFiles()!!.filter { it.name.endsWith(".kt") && code(it.readText()).contains("Ding.event(") }.map { it.name }
        if (callers != listOf("Link.kt")) throw GradleException("eventNeverSpeaks: Ding.event called outside Link.kt: $callers")
        val ding = code(d.resolve("Ding.kt").readText())
        val banned = listOf("Speaker", "TextToSpeech", "speak(", "say(", "VoiceService", "Ask.", "openWhatsApp", "openGroupFirst",
            "AudioRecord", "RECORD_AUDIO", "MediaRecorder", "SpeechRecognizer", "Wake", "Overlay.", "AssistActivity", "Outbox",
            "CredentialPort", "Vault", "Persona", "ConnectionKey.applyConfig", "approve", "Approve", "sendBroadcast", "startService",
            "startForegroundService", "grant()", "ACTION_SEND", "ACTION_CALL")
        val hit = banned.filter { ding.contains(it) }
        if (hit.isNotEmpty()) throw GradleException("eventNeverSpeaks: Ding.kt references $hit — event must stay display only")
        if (!ding.contains("override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {") ||
            !ding.substringAfter("override fun onRenderProcessGone(").substringBefore("\n                    }").contains("return true"))
            throw GradleException("eventNeverSpeaks: Ding.kt must handle onRenderProcessGone and return true (a toast crash never kills voice)")
                                                                                                                           
                                                                                                                             
        val apRefs = Regex("Approvals\\.[A-Za-z]+").findAll(ding).map { it.value }.toList()
        if (apRefs != listOf("Approvals.openDetails") || ding.contains("answer("))
            throw GradleException("eventNeverSpeaks: Ding.kt may reference Approvals only as one Approvals.openDetails call, got $apRefs")
        val starts = Regex("startActivity\\(").findAll(ding).count()
        val oc = ding.indexOf("private fun openChat(")
        if (starts != 1 || oc < 0 || ding.indexOf("startActivity(") < oc || !ding.substring(oc).substringBefore("\n    }").contains("Intent.ACTION_VIEW"))
            throw GradleException("eventNeverSpeaks: Ding.kt may start exactly one activity, ACTION_VIEW inside openChat")
        val ocCalls = Regex("openChat\\(").findAll(ding).count() - 1
        val tap = ding.substring(ding.indexOf("private fun onTap("), ding.indexOf("private fun openChat("))
        if (ocCalls != 1 || !tap.contains("if (chatAllowed(a, u)) openChat(a, u)"))
            throw GradleException("eventNeverSpeaks: openChat must be called once, only as `if (chatAllowed(a, u)) openChat(a, u)` in onTap")
        val allow = ding.substring(ding.indexOf("private fun chatAllowed("), ding.indexOf("private fun onTap("))
        if (!allow.contains("WA_ME_RE.matches(u)") || !allow.contains("INVITE_RE.matches(u)") || !allow.contains("own == u"))
            throw GradleException("eventNeverSpeaks: chatAllowed must accept only wa.me/<digits> or the paired group's own invite")
        if (!ding.contains("Regex(\"^https://wa\\\\.me/[0-9]{7,15}$\")"))
            throw GradleException("eventNeverSpeaks: WA_ME_RE must be ^https://wa\\.me/[0-9]{7,15}$")
        val ev = ding.substring(ding.indexOf("fun event(ctx: Context, cmd: JSONObject)"), ding.indexOf("private fun clean("))
        if (!ev.contains(".put(\"spoken\", false)") || ev.contains("startActivity") || ev.contains("openChat("))
            throw GradleException("eventNeverSpeaks: Ding.event must answer spoken=false and never start anything itself")
        val a = src.asFile.resolve("assets/ding")
        val html = a.resolve("ding.html").readText()
        val htmlBanned = listOf("action:", "secondary:", "fetch(", "XMLHttpRequest", "WebSocket", "getUserMedia", "speechSynthesis",
            "SpeechRecognition", "http://", "https://", "sendBeacon", "localStorage", "location.href", "window.open")
        val hh = htmlBanned.filter { html.contains(it) }.toMutableList()
                                                                                                                            
        val htmlCode = html.replace(Regex("<!--[\\s\\S]*?-->"), "")
        if (Regex("\\.(action|secondary)\\b|\\[\\s*['\"](action|secondary)['\"]").containsMatchIn(htmlCode)) hh += "ding button option"
        if (hh.isNotEmpty()) throw GradleException("eventNeverSpeaks: ding.html uses $hh")
        val sha = MessageDigest.getInstance("SHA-256").digest(a.resolve("ding-33a854c.cjs.js").readBytes())
            .joinToString("") { "%02x".format(it) }
        if (sha != "929226bdcbc34133f2e8e58e62fec11ef84f008805962d34fff9166fd5e4feaf")
            throw GradleException("eventNeverSpeaks: assets/ding/ding-33a854c.cjs.js is not the pinned ding commit 33a854c core bundle ($sha)")
        if (!a.resolve("LICENSE").readText().contains("MIT License")) throw GradleException("eventNeverSpeaks: ding LICENSE missing")
        val extra = a.list()!!.toSet() - setOf("ding.html", "ding-33a854c.cjs.js", "LICENSE")
        if (extra.isNotEmpty()) throw GradleException("eventNeverSpeaks: unexpected files in assets/ding: $extra")
        if (!html.contains("<script src=\"ding-33a854c.cjs.js\"></script>")) throw GradleException("eventNeverSpeaks: ding.html must load the pinned ding-33a854c.cjs.js")
        println("eventNeverSpeaks: PASS (event -> Ding.event only; no TTS/mic/ask/WhatsApp hand-off/approval; tap = dismiss or a validated chat link; ding 33a854c pinned)")
    }
}
tasks.named("preBuild") { dependsOn(eventNeverSpeaks) }

                                                                                                         
                                                                                                                       
                                                                                                                        
                                                                                                           
                                                                                                                      
                                                                                                                     
                                     
                                                                                                              
                                                                          
                                                                                                               
val approvalsSafe by tasks.registering {
    val src = layout.projectDirectory.dir("src/main")
    val mac = rootProject.layout.projectDirectory.file("../route/genie_approvals.py")
                                                                                                                                  
    inputs.dir(src); if (mac.asFile.isFile) inputs.file(mac)
    doLast {
        val d = src.asFile.resolve("java/com/fire17/genie")
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        fun fail(m: String): Nothing = throw GradleException("approvalsSafe: $m")
        fun body(t: String, sig: String): String {
            val i = t.indexOf(sig); if (i < 0) fail("missing `$sig`")
            var j = t.indexOf('{', i); var depth = 0
            while (j < t.length) { if (t[j] == '{') depth++; if (t[j] == '}') { depth--; if (depth == 0) break }; j++ }
            return t.substring(i, j + 1)
        }
        val kts = d.listFiles()!!.filter { it.name.endsWith(".kt") }.associate { it.name to code(it.readText()) }
        val ap = kts["Approvals.kt"] ?: fail("Approvals.kt missing")
        val act = kts["ApproveActivity.kt"] ?: fail("ApproveActivity.kt missing")
        val ding = kts["Ding.kt"]!!; val link = kts["Link.kt"]!!
                        
        for ((verb, call) in listOf("approval" to "Approvals.offer(ctx, cmd)", "approval_poll" to "Approvals.poll(cmd)", "approval_result" to "Approvals.result(cmd)")) {
            val b = Regex("\"$verb\"\\s*->\\s*([^\\n]+)").find(link)?.groupValues?.get(1)?.trim()
            if (b != call) fail("Link.kt \"$verb\" branch must be exactly $call, got: $b")
        }
                                
        fun callers(s: String) = kts.filter { (_, t) -> t.contains(s) }.keys.sorted()                                               
        if (callers("Approvals.answer(") != listOf("ApproveActivity.kt") || Regex("Approvals\\.answer\\(").findAll(act).count() != 1)
            fail("Approvals.answer may be called exactly once, from ApproveActivity only")
        if (!body(act, "private fun choose(").let { c -> c.contains("if (locked()) {") && c.indexOf("if (locked())") < c.indexOf("Approvals.answer(") })
            fail("ApproveActivity.choose must check locked() before Approvals.answer")
        if (!body(act, "private fun locked()").contains("km.isKeyguardLocked || km.isDeviceLocked")) fail("ApproveActivity.locked must check keyguard + device lock")
        val ans = body(ap, "fun answer(ctx: Context, id: String, choice: String)")
        val order = listOf("km.isKeyguardLocked || km.isDeviceLocked", "if (!enabled(ctx))", "if (q.answered)", "if (q.expired())",
            "if (!q.approvable || q.kind in NEVER)", "q.answered = true")
        if (order.any { !ans.contains(it) } || order.map { ans.indexOf(it) } != order.map { ans.indexOf(it) }.sorted())
            fail("Approvals.answer must refuse, in order: locked, switch off, already answered, expired, not approvable/never-kind — before marking answered")
        if (callers("Ding.approvalToast(") != listOf("Approvals.kt")) fail("Ding.approvalToast may be called from Approvals.kt only")
        if (callers("Approvals.openDetails(") != listOf("Ding.kt")) fail("Approvals.openDetails may be called from Ding.kt only")
        val dingAp = Regex("Approvals\\.[A-Za-z]+\\([^)]*\\)").findAll(ding).map { it.value }.toList()
        if (dingAp != listOf("Approvals.openDetails(a, req)") || !body(ding, "private fun onTap(").contains("Approvals.openDetails(a, req)"))
            fail("Ding.kt may reach Approvals only through ONE Approvals.openDetails(a, req) in onTap (the toast never approves), got $dingAp")
        val toast = body(ding, "fun approvalToast(")
        if (toast.contains("startActivity") || toast.contains("Approvals.") || toast.contains("action") || toast.contains("secondary"))
            fail("Ding.approvalToast must only show a toast (no activity, no button, no Approvals call)")
        val od = body(ap, "fun openDetails(")
        if (Regex("startActivity\\(").findAll(ap).count() != 1 || !od.contains("startActivity(") || !od.contains("ApproveActivity::class.java"))
            fail("Approvals.kt may start exactly one activity: ApproveActivity, inside openDetails")
        val man = src.asFile.resolve("AndroidManifest.xml").readText()
        val m = Regex("<activity[^>]*android:name=\"\\.ApproveActivity\"[^>]*>").find(man)?.value ?: fail("ApproveActivity not in the manifest")
        if (!m.contains("android:exported=\"false\"") || m.contains("showWhenLocked") || m.contains("turnScreenOn") || m.contains("<intent-filter"))
            fail("ApproveActivity must be exported=false and never showWhenLocked/turnScreenOn")
        if (listOf("setShowWhenLocked", "FLAG_SHOW_WHEN_LOCKED", "requestDismissKeyguard", "FLAG_DISMISS_KEYGUARD", "setTurnScreenOn").any { act.contains(it) })
            fail("ApproveActivity must never show over / dismiss the lock screen")
        if (!act.contains("filterTouchesWhenObscured = true") || !act.contains("FLAG_SECURE")) fail("ApproveActivity buttons must filter obscured touches; window FLAG_SECURE")
                                                
        if (!ap.contains("val APPROVABLE = setOf(\"permission\", \"publish\", \"install\", \"plan\")")) fail("APPROVABLE must be exactly permission/publish/install/plan")
        if (!ap.contains("val NEVER = setOf(\"spend\", \"third_party\", \"account\", \"delete\")")) fail("NEVER must be exactly spend/third_party/account/delete")
        if (!ap.contains("kind in APPROVABLE && kind !in NEVER && !NEVER_RE.containsMatchIn(")) fail("approvable() must require an approvable kind, not a never-kind, and no never-text")
        val off = body(ap, "fun offer(ctx: Context, cmd: JSONObject)")
        if (!off.contains("cmd.optBoolean(\"approvable\", false) && approvable(kind, title, details, opts.map { it.second })"))
            fail("offer must AND the Mac's approvable flag with the phone's own approvable() (it can only lower it)")
        val ktNever = Regex("const val NEVER_TEXT = \"\"\"(.*)\"\"\"").find(ap)?.groupValues?.get(1) ?: fail("NEVER_TEXT missing")
        val py = if (mac.asFile.isFile) mac.asFile.readText() else null
        if (py == null) println("approvalsSafe: route/genie_approvals.py absent (public CI tree) — Mac cross-check skipped")
        if (py != null) {
            val pyNever = Regex("(?m)^NEVER_TEXT = r\"(.*)\"$").find(py)?.groupValues?.get(1) ?: fail("route/genie_approvals.py NEVER_TEXT missing")
            if (ktNever != pyNever) fail("NEVER_TEXT differs between Approvals.kt and route/genie_approvals.py")
            if (!py.contains("APPROVABLE = (\"permission\", \"publish\", \"install\", \"plan\")") || !py.contains("NEVER = (\"spend\", \"third_party\", \"account\", \"delete\")"))
                fail("route/genie_approvals.py kinds differ from the phone's")
        }
                               
        if (!ap.contains("const val TTL_MAX_MS = 600_000L") || !off.contains("if (ttl <= 0L || ttl > TTL_MAX_MS)")) fail("TTL must be capped at 600 000 ms on the phone")
        if (py != null && !Regex("(?m)^TTL_MAX_S = 600\\b").containsMatchIn(py)) fail("route TTL_MAX_S must be 600")
        if (!body(ap, "fun poll(cmd: JSONObject)").contains("q.answer?.let { out.put(it); q.answer = null }")) fail("poll must hand an answer out once (single use)")
        if (!off.contains("if (reqs.containsKey(id))")) fail("offer must refuse a duplicate id")
                         
        if (!ap.contains("fun enabled(ctx: Context): Boolean = GenieTheme.json(ctx).optJSONObject(\"approvals\")?.optBoolean(\"enabled\", true) ?: true"))
            fail("approvals.enabled switch (default true) missing")
        if (!off.trimStart().substringAfter('{').trimStart().let { it.startsWith("val r = JSONObject().put(\"spoken\", false)") } || !off.contains("if (!enabled(ctx)) return r.put(\"ok\", false)"))
            fail("offer must check approvals.enabled first")
                                                
        val banned = listOf("Speaker", "TextToSpeech", "speak(", "VoiceService", "Ask.", "openWhatsApp", "AudioRecord", "MediaRecorder",
            "SpeechRecognizer", "Outbox", "CredentialPort", "Vault", "Persona", "sendBroadcast", "startService", "startForegroundService",
            "ACTION_SEND", "ACTION_CALL", "Overlay.", "Wake")
        val hit = banned.filter { ap.contains(it) || act.contains(it) }
        if (hit.isNotEmpty()) fail("Approvals.kt / ApproveActivity.kt reference $hit")
        val acts = Regex("startActivity\\(").findAll(act).count()
        if (acts != 1 || !body(act, "private fun openChat()").contains("startActivity(")) fail("ApproveActivity may start one activity, in openChat (a VIEW/launcher intent)")
        if (body(act, "private fun openChat()").let { it.contains("putExtra") || it.contains("ACTION_SEND") }) fail("openChat must send nothing")
        println("approvalsSafe: PASS (approve only in ApproveActivity, unlocked; never-kinds/never-text rejected; nonce single use; TTL<=600 s; approvals.enabled)")
    }
}
tasks.named("preBuild") { dependsOn(approvalsSafe) }

                                                                                                                             
                                                                                                                             
                                               
val canvasSafe by tasks.registering {
    val src = layout.projectDirectory.dir("src/main")
    doLast {
        fun fail(m: String): Nothing = throw GradleException("canvasSafe: $m")
        val d = src.asFile.resolve("java/com/fire17/genie")
        val c = d.resolve("CanvasActivity.kt").readText()
        val code = c.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        val csp = "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; form-action 'none'; base-uri 'none'"
        if (!code.contains("const val CSP = \"$csp\"")) fail("the CSP must be exactly: $csp")
        if (!code.contains("Content-Security-Policy\\\" content=\\\"\$CSP")) fail("the page must carry the CSP meta")
        for (s in listOf("allowFileAccess = false", "allowContentAccess = false", "setGeolocationEnabled(false)", "domStorageEnabled = false",
                "databaseEnabled = false", "WebSettings.MIXED_CONTENT_NEVER_ALLOW", "setSupportMultipleWindows(false)",
                "javaScriptCanOpenWindowsAutomatically = false", "blockNetworkLoads = true", "setAcceptCookie(false)",
                "shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean = true",
                "if (s == \"data\" || s == \"blob\") null else WebResourceResponse", "loadDataWithBaseURL(null,",
                "clearCache(true)", "clearHistory()", "MAX_HTML = 1_000_000", "MAX_REPLY = 2048", "REPLY_GAP_MS = 1000L",
                "MAX_WIDGETS = 4", "overflow:hidden!important",
                "WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL", "TYPE_APPLICATION_OVERLAY", "Settings.canDrawOverlays(a)"))
            if (!code.contains(s)) fail("CanvasActivity must keep `$s`")
                                                                                                                                  
        if (Regex("@JavascriptInterface").findAll(code).count() != 2 || Regex("addJavascriptInterface\\(").findAll(code).count() != 1)
            fail("exactly one JavaScript interface object with reply + size")
        if (!code.contains("@JavascriptInterface fun size(hDp: Int, wPct: Int) { main.post { applySize(id, hDp, wPct) } }"))
            fail("size() takes two Ints and only calls applySize")
        val ap = code.substringAfter("private fun applySize(", "").substringBefore("\n    }")
        if (!ap.contains("coerceIn(90, 620)") || !ap.contains("coerceIn(40, 100)") || !ap.contains("if (!wd.autoSize) return") || !ap.contains("< 125"))
            fail("applySize must clamp, require autosize and rate-limit")
        if (!code.contains("@JavascriptInterface fun reply(text: String?)")) fail("the only bridge is reply(text)")
        if (!Regex("if \\(old\\.agent == agent\\)").containsMatchIn(code)) fail("a live update may only replace a widget pushed by the SAME agent")
        if (!code.contains("text = \"CANVAS\"") || !code.contains("מאת \$agent\"")) fail("the native bar must show CANVAS + the pushing agent")
        val banned = listOf("Approvals", "ApproveActivity", "Grants", "grant(", "wa-mind", "Ask.", "openChat", "Speaker",
            "TextToSpeech", "AudioRecord", "loadUrl(", "ACTION_VIEW", "ACTION_SEND", "sendBroadcast", "startService")
        val hit = banned.filter { code.contains(it) }
        if (hit.isNotEmpty()) fail("CanvasActivity references $hit")
                                                                                             
        if (!code.contains("override fun onRenderProcessGone(v: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {") ||
            !code.substringAfter("override fun onRenderProcessGone(").substringBefore("\n            }").contains("return true"))
            fail("CanvasActivity must handle onRenderProcessGone and return true")
                                                                                                                                
        val ob = Regex("Outbox\\.").findAll(code).count()
        val obLine = "Outbox.enqueue(JSONObject().put(\"kind\", \"canvas_reply\").put(\"wid\", id).put(\"agent\", agent).put(\"text\", t).put(\"ts\", now))"
        if (ob != 1 || !code.contains(obLine)) fail("the canvas may call Outbox exactly once: $obLine")
        if (!code.contains("private class Bridge(private val id: String, private val agent: String)")) fail("wid/agent must be the native Bridge fields")
        if (!code.contains("OUT_GAP_MS = 2000L") || !code.contains("if (now - wd.lastOut < OUT_GAP_MS || wd.outBurst >= OUT_BURST) return"))
            fail("canvas_reply must be rate-limited (1 per 2 s, burst cap)")
                                                                                                                     
        val evals = Regex("evaluateJavascript\\(").findAll(code).count()
        if (evals != 1 || !code.contains("wd.web.evaluateJavascript(\"window.genieData&&window.genieData(\" + JSONObject.quote(wd.data) + \")\", null)"))
            fail("the only evaluateJavascript must hand JSONObject.quote(data) to window.genieData")
        if (code.contains("postWebMessage") || code.contains("createWebMessageChannel") || code.contains("WebMessagePort")) fail("no message ports")
        if (code.contains("#F36F9A") || code.contains("ApproveActivity")) fail("the canvas must not look like the approval screen")
        val link = d.resolve("Link.kt").readText()
        if (!link.contains("\"canvas\" -> CanvasActivity.push(ctx, cmd)") || !link.contains("\"canvas_poll\" -> CanvasActivity.poll(cmd)"))
            fail("Link.kt must route canvas/canvas_poll to CanvasActivity only")
        val callers = d.listFiles()!!.filter { it.name.endsWith(".kt") && it.name != "CanvasActivity.kt" && it.readText().contains("CanvasActivity") }.map { it.name }
        if (callers != listOf("Link.kt")) fail("CanvasActivity is reached only from Link.kt, got $callers")
        if (src.asFile.resolve("AndroidManifest.xml").readText().contains("CanvasActivity")) fail("the canvas is an overlay widget, never a manifest component")
        if (code.contains("startActivity") || code.contains("FLAG_SHOW_WHEN_LOCKED") || code.contains("showWhenLocked")) fail("the canvas widget never starts an activity or shows over the lock screen")
        println("canvasSafe: PASS (canvas_reply → Outbox: one pinned call, native wid/agent, 1/2 s + burst; autosize: numbers-only clamped size(); data-in feed via one quoted evaluateJavascript; multi-widget <=4, same-agent updates, no scroll by default; CSP default-src 'none' + no forms/base; network/nav/windows/storage/files off; one reply bridge <=2 KB 1/s; native CANVAS + agent bar; no approvals/grants/WhatsApp reach)")
    }
}
tasks.named("preBuild") { dependsOn(canvasSafe) }

                                                                                                                          
                                                                                                                       
                                                                                                                        
                                                                    
val cedarReaderOnly by tasks.registering {
    val src = layout.projectDirectory.dir("src/main/java/com/fire17/genie")
    inputs.dir(src)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("cedarReaderOnly: $m")
        val d = src.asFile
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        val c = code(d.resolve("Cedar.kt").readText())
        val banned = listOf("AudioRecord", "MediaRecorder", "input_audio_buffer", "\"tools\"", "tool_choice", "Outbox", "startActivity")
        val hit = banned.filter { c.contains(it) }
        if (hit.isNotEmpty()) fail("Cedar.kt references $hit (a reader never listens, calls tools, or sends anything)")
        if (!c.contains(".put(\"turn_detection\", JSONObject.NULL)")) fail("the reader session must have turn_detection null")
        if (!c.contains("JSONObject().put(\"instructions\", sayInstructions(l.text))")) fail("every line must be read with sayInstructions (the verbatim rule)")
        if (!c.contains("if (offScript(l.text, l.said.toString()) == true) offScript(l)")) fail("the off-script guard must check every transcript delta")
        val ask = code(d.resolve("Ask.kt").readText())
        val on = ask.substring(ask.indexOf("fun onSpeak("), ask.indexOf("private fun show(app: Context)"))
        val ci = on.indexOf("Cedar.say(app, text)"); val si = on.indexOf("Speaker.say(ctx, text)")
        if (ci < 0 || si < 0 || si < ci) fail("Ask.onSpeak must try Cedar.say first and keep Speaker.say as the fallback")
        if (on.indexOf("if (!speakReplies(app))") !in 0 until ci) fail("the speakReplies setting must gate the cedar voice")
                                                                                                                  
        val gi = on.indexOf("if (!speakReplies(app))"); val mi = on.indexOf("VoiceService.mouthSay(")
        if (mi < 0 || gi !in 0 until mi) fail("speakReplies must be checked before VoiceService.mouthSay in Ask.onSpeak")
        if (!Regex("fun speakReplies\\(ctx: Context\\) = keyPrefs\\(ctx\\)\\.getBoolean\\(\"speakReplies\", false\\)").containsMatchIn(ask))
            fail("speakReplies must default to false")
                                                                                           
        if (!on.contains("Cedar.Said.STOPPED -> return ")) fail("Ask.onSpeak must return (no TTS fallback) when Cedar.say is STOPPED")
                                                                                                              
        val di = on.indexOf("speakOnce.first(SpeakDedupe.key(cmd.optString(\"ask\"), cmd.optString(\"id\"), text))")
        if (di < 0 || di > gi) fail("Ask.onSpeak must de-dupe (ask, id, text) before speaking")
                                                                                                                          
        if (!c.contains("if (offScript(l.text, all, final = true) == true)")) fail("the final transcript must be guarded too")
        if (!c.contains("const val BUDGET_MS = 4_000L")) fail("BUDGET_MS must be 4 s (cedar 4 s + TTS init 4 s < the route's 10 s push timeout)")
        if (!ask.contains("|| Cedar.busy")) fail("Speaker.busy must include Cedar.busy (the wake word stays muted while cedar speaks)")
        println("cedarReaderOnly: PASS (cedar = output-only verbatim reader, guarded; TextToSpeech fallback; speakReplies + wake mute kept)")
    }
}
tasks.named("preBuild") { dependsOn(cedarReaderOnly) }

                                                                                                                 
                                                                                                                        
                                                                                                                      
                                                                                                                  
val streamingDefaultOff by tasks.registering {
    val src = layout.projectDirectory.dir("src/main/java/com/fire17/genie")
    inputs.dir(src)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("streamingDefaultOff: $m")
        val d = src.asFile
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        val ask = code(d.resolve("Ask.kt").readText())
        if (!ask.contains("private const val KEY_STREAM = \"stream_mode_0543\"")) fail("streaming mode must have its own key stream_mode_0543")
        if (!ask.contains("fun direct(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_STREAM, false)"))
            fail("Ask.direct must read KEY_STREAM with default false")
        if (!ask.contains("edit().putBoolean(KEY_STREAM, on).apply()")) fail("Ask.setDirect must write KEY_STREAM")
        if (Regex("KEY_STREAM").findAll(ask).count() != 3) fail("KEY_STREAM may appear only in its definition, direct() and setDirect()")
        val mig = ask.substring(ask.indexOf("fun migrate(ctx: Context)"), ask.indexOf("fun direct(ctx: Context)"))
        if (!mig.contains("if (p.contains(KEY_DIRECT)) p.edit().remove(KEY_DIRECT).apply()")) fail("migrate must DROP the old debug key (never carry it over)")
        if (Regex("getBoolean\\(KEY_DIRECT").containsMatchIn(ask) || Regex("putBoolean\\(KEY_DIRECT").containsMatchIn(ask)) fail("the old debug key is never read or written")
        val others = d.listFiles()!!.filter { it.name.endsWith(".kt") && it.name != "Ask.kt" }
            .filter { code(it.readText()).let { t -> t.contains("direct_debug_v5") || t.contains("stream_mode_0543") } }.map { it.name }
        if (others.isNotEmpty()) fail("only Ask.kt may name the mode keys, got $others")
        println("streamingDefaultOff: PASS (streaming mode = own key stream_mode_0543, default false; old debug key dropped, never migrated)")
    }
}
tasks.named("preBuild") { dependsOn(streamingDefaultOff) }

                                                                                                                      
                                                                                                                          
                                                                                                                         
                                                                                                                         
                                                                                                                         
                                                                                                                       
val mouthDiscipline by tasks.registering {
    val src = layout.projectDirectory.dir("src/main/java/com/fire17/genie")
    inputs.dir(src)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("mouthDiscipline: $m")
        val d = src.asFile
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        val m = code(d.resolve("Mouth.kt").readText())
        val v = code(d.resolve("VoiceService.kt").readText())
        val link = code(d.resolve("Link.kt").readText())
        for ((verb, call) in listOf("mouth_say" to "Mouth.say(cmd)", "mouth_context" to "Mouth.context(cmd)", "mouth_state" to "Mouth.stateOf(ctx)")) {
            val b = Regex("\"$verb\"\\s*->\\s*([^\\n]+)").find(link)?.groupValues?.get(1)?.trim()
            if (b != call) fail("Link.kt \"$verb\" branch must be exactly $call, got: $b")
        }
        val banned = listOf("VoiceService.start", "startForegroundService", "startActivity", "openWhatsApp", "openGroupFirst",
            "Approvals", "AudioRecord", "Link.", "CredentialPort", "\"ask\"")
        val hit = banned.filter { m.contains(it) }
        if (hit.isNotEmpty()) fail("Mouth.kt references $hit (the mouth never opens the mic/apps/approvals, never calls the Mac, never makes an ask row)")
        if (Regex("put\\(\"name\", \"([a-z_]+)\"\\)").findAll(m).map { it.groupValues[1] }.toList() != listOf("relay")) fail("the mouth's only tool is relay")
        if (!v.contains("if (!askMode) session.put(\"tools\", Mouth.tools())")) fail("tools are given to the stream session only")
        if (!m.contains("Outbox.enqueue(row(\"dad\")")) fail("his words go to the feed as role dad")
        val heard = v.substring(v.indexOf("\"conversation.item.input_audio_transcription.completed\""), v.indexOf("\"conversation.item.input_audio_transcription.delta\""))
        if (!heard.contains("val said = e.optString(\"transcript\").trim()") || !heard.contains("Mouth.heard(said)")) fail("the feed carries his transcript verbatim")
        val ps = v.substring(v.indexOf("private fun pumpSay()"), v.indexOf("private fun offScriptSay("))
        if (!ps.contains(".put(\"instructions\", Cedar.sayInstructions(line))")) fail("mouth_say must be read with the verbatim rule")
        if (!v.contains("Cedar.offScript(line, reply.toString()) == true) offScriptSay(line)")) fail("mouth_say needs the off-script guard")
        if (!v.contains("fun mouthSay(text: String): JSONObject? = live?.takeIf { !it.askMode && it.greeted && !it.stopping }?.enqueueSay(text)"))
            fail("mouth_say may only reach an OPEN stream session (never starts one)")
        if (!v.contains("STREAM_CAP_MS = 55 * 60_000L") || !v.contains("reconnect(\"cap\")")) fail("the 60-min cap rebuild is missing")
        if (!v.contains("quietFor > (if (askMode) ASK_IDLE_MS else STREAM_IDLE_MS)")) fail("streaming mode needs its safety idle stop (mic + green dot released)")
        if (!d.resolve("Wake.kt").readText().contains("Mouth.busy -> \"talking\"")) fail("the wake word must stay muted while the mouth is busy")
        println("mouthDiscipline: PASS (phone-only mouth, relay only, verbatim feed rows, mouth_say verbatim + guarded, no session start from the Mac, 55-min rebuild, wake muted)")
    }
}
tasks.named("preBuild") { dependsOn(mouthDiscipline) }

                                                                                                                        
                                                                                                                          
                                                                                                                    
                                                                                                                         
                                                                                                  
val mouthHonestHandoff by tasks.registering {
    val src = layout.projectDirectory.dir("src/main/java/com/fire17/genie")
    inputs.dir(src)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("mouthHonestHandoff: $m")
        val d = src.asFile
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        fun strings(t: String) = Regex("\"((?:[^\"\\\\\\n]|\\\\.)*)\"").findAll(code(t)).joinToString(" ") { it.groupValues[1] }
        val mk = d.resolve("Mouth.kt").readText()
        val m = code(mk)
        val v = code(d.resolve("VoiceService.kt").readText())
                                                                                                              
        val said = (strings(mk) + " " + (Regex("\"note\", if \\(ok\\) \"([^\"]*)\"").find(v)?.groupValues?.get(1)
            ?: fail("VoiceService relay output note missing"))).lowercase()
        val banned = listOf("got it", "got your", "genie got", "genie has it", "genie received", "has received", "received your",
            "received it", "sent to genie", "reached genie", "reaches genie", "already reach", "already sent", "delivered to genie",
            "is handling", "קיבל", "התקבל", "הגיע לג", "הועבר", "העברתי", "שלחתי", "מטפל")
        val hit = banned.filter { said.contains(it) }
        if (hit.isNotEmpty()) fail("the mouth's text claims a hand-off it can't know: $hit")
        if (!m.contains("\"on, in his language, like \\\"רשמתי, אעביר את זה לג׳יני\\\""))
            fail("the persona must say \"רשמתי, אעביר את זה לג׳יני\" (noted, will pass it on)")
        if (!m.contains("const val OFFLINE_HE = \"אין חיבור למחשב כרגע, רשמתי ואעביר כשיחזור\""))
            fail("the offline line must be \"אין חיבור למחשב כרגע, רשמתי ואעביר כשיחזור\"")
        if (!m.contains("const val MAC_LIVE_MS = 30_000L") ||
            !m.contains("fun macLive(): Boolean = System.currentTimeMillis() - Outbox.lastDrainAt <= MAC_LIVE_MS"))
            fail("Mac liveness must be: polled (Outbox drained) within 30 s")
        val ob = code(d.resolve("Link.kt").readText())
        val dr = ob.substring(ob.indexOf("fun drain(): JSONArray"), ob.indexOf("private fun save()"))
        if (!dr.contains("lastDrainAt = now")) fail("Outbox.drain must stamp lastDrainAt")
        if (Regex("tellLink\\(ws, force = true\\)").findAll(v).count() != 2) fail("the link state must be told at open and after every rebuild")
        if (!v.contains("socket?.let { tellLink(it) }")) fail("a link change must reach the open mouth (idleWatch)")
        println("mouthHonestHandoff: PASS (mouth says noted/will pass it on, never that Genie got it; offline line after 30 s without a Mac poll)")
    }
}
tasks.named("preBuild") { dependsOn(mouthHonestHandoff) }

                                                                                                                             
                                                                                                                     
                                                                                                                          
                                                                                                                         
                                                                                                           
val geminiWidgetSafe by tasks.registering {
    val src = layout.projectDirectory.dir("src/main")
    inputs.dir(src)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("geminiWidgetSafe: $m")
        val d = src.asFile.resolve("java/com/fire17/genie")
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        val files = listOf("GeminiCommand.kt", "GeminiWidget.kt", "GeminiWidgetActivity.kt").associateWith {
            code(d.resolve(it).takeIf { f -> f.exists() }?.readText() ?: fail("$it missing"))
        }
        val banned = listOf("RoleManager", "ROLE_ASSISTANT", "addRoleHolder", "createRequestRoleIntent", "Settings.Secure",
            "assistant\"", "voice_interaction_service", "cmd role", "keyevent", "injectInputEvent", "Instrumentation",
            "AccessibilityService", "dispatchGesture", "Runtime.getRuntime", "ProcessBuilder", "su\"", "Shizuku",
            "ACTION_VOICE_ASSIST", "VOICE_COMMAND", "Outbox", "openWhatsApp", "Approvals", "Link.")
        for ((n, t) in files) banned.filter { t.contains(it) }.takeIf { it.isNotEmpty() }?.let { fail("$n references $it") }
        val all = d.listFiles()!!.filter { it.name.endsWith(".kt") }.associate { it.name to code(it.readText()) }
        for (s in listOf("bindAppWidgetIdIfAllowed(", "ACTION_APPWIDGET_BIND", "allocateAppWidgetId(")) {
            val who = all.filter { (_, t) -> t.contains(s) }.keys.toList()
            if (who != listOf("GeminiWidgetActivity.kt")) fail("$s may appear only in GeminiWidgetActivity, got $who")
        }
        val act = files.getValue("GeminiWidgetActivity.kt")
        val bindBody = act.substringAfter("private fun bind(want: String, p: AppWidgetProviderInfo)").substringBefore("\n    private fun ")
        if (!bindBody.contains("bindAppWidgetIdIfAllowed(") || !bindBody.contains("ACTION_APPWIDGET_BIND")) fail("bind() must hold the consent flow")
        if (Regex("[^n] bind\\(").findAll(act).count() != 1 || !act.contains("{ bind(want, p) }")) fail("bind() may be called only from the panel button tap")
        val w = files.getValue("GeminiWidget.kt")
        val v = w.substringAfter("fun voice(ctx: Context, said: String): Boolean {").substringBefore("\n    }")
        if (!v.trimStart().startsWith("if (!GeminiCommand.isOpenGemini(said) || !enabled(ctx)) return false"))
            fail("GeminiWidget.voice must first return false unless the line is open-gemini AND the hook is enabled")
        if (!w.contains("GeminiCommand.hookEnabled(id, ")) fail("enabled() must go through GeminiCommand.hookEnabled")
        if (!files.getValue("GeminiCommand.kt").contains("fun hookEnabled(boundId: Int, providerStillThere: Boolean): Boolean = boundId != 0 && providerStillThere"))
            fail("hookEnabled must require a bound widget id (his consent) and a live provider")
        val callers = all.filter { (_, t) -> t.contains("GeminiWidget.voice(") }.keys.toList()
        if (callers != listOf("Ask.kt") || !all.getValue("Ask.kt").contains("if (GeminiWidget.voice(ctx, all)) {")) fail("GeminiWidget.voice is called only from Ask.segment, got $callers")
        val man = src.asFile.resolve("AndroidManifest.xml").readText()
        val m = Regex("<activity[^>]*android:name=\"\\.GeminiWidgetActivity\"[^>]*>").find(man)?.value ?: fail("GeminiWidgetActivity not in the manifest")
        if (!m.contains("android:exported=\"false\"") || m.contains("showWhenLocked") || m.contains("turnScreenOn") || m.contains("<intent-filter"))
            fail("GeminiWidgetActivity must be exported=false and never showWhenLocked/turnScreenOn")
        if (listOf("setShowWhenLocked", "FLAG_SHOW_WHEN_LOCKED", "requestDismissKeyguard").any { act.contains(it) }) fail("the panel never shows over / dismisses the lock screen")
        if (man.contains("BIND_APPWIDGET") || man.contains("BIND_ACCESSIBILITY")) fail("no new permissions: the bind goes through the user consent screen")
        println("geminiWidgetSafe: PASS (no role/secure-settings/key-injection/accessibility; consent only from a tap; voice hook gated by command + bound id; panel not exported, never on the lock screen)")
    }
}
tasks.named("preBuild") { dependsOn(geminiWidgetSafe) }

                                                                                                                    
                                                                                                                          
                                                                                                            
                                                                                                                         
                                                                                                                      
                                                                                                                           
val deviceScoped by tasks.registering {
    val src = layout.projectDirectory.dir("src/main")
    inputs.dir(src)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("deviceScoped: $m")
        val d = src.asFile.resolve("java/com/fire17/genie")
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        val dev = code(d.resolve("Devices.kt").takeIf { it.exists() }?.readText() ?: fail("Devices.kt missing"))
        val scr = code(d.resolve("DevicesScreen.kt").takeIf { it.exists() }?.readText() ?: fail("DevicesScreen.kt missing"))
        val link = code(d.resolve("Link.kt").readText())
        if (!link.contains("if (first != null && !first.has(\"auth\") && (first.has(\"device_pair\") || first.has(\"device_auth\"))) {"))
            fail("Link.kt: only a first frame WITHOUT \"auth\" may become a device session")
        if (!link.contains("val given = first?.optString(\"auth\") ?: \"\"") || !link.contains("if (given != pairing) {"))
            fail("Link.kt: the Mac's auth check must stay exactly given != pairing")
        if (Regex("Devices\\.session\\(").findAll(link).count() != 1) fail("Link.kt calls Devices.session exactly once")
        val callers = d.listFiles()!!.filter { it.name.endsWith(".kt") && code(it.readText()).contains("Devices.session(") }.map { it.name }
        if (callers != listOf("Link.kt")) fail("Devices.session is reached only from Link.kt, got $callers")
        if (!dev.contains("DeviceWire.hex(conn.remoteId().toBytes())")) fail("a device's id must be the connection's remoteId")
        val disp = dev.substringAfter("private fun dispatch(", "").substringBefore("\n    private fun ")
        val verbs = Regex("\"([a-z_]+)\"\\s*->").findAll(disp).map { it.groupValues[1] }.toList()
        if (verbs != listOf("status", "pwa_send", "pwa_inbox", "pwa_ack")) fail("device allowlist must be exactly status/pwa_send/pwa_inbox/pwa_ack, got $verbs")
        if (!disp.contains("else -> { bump(id, \"denied\"); fail(\"not_allowed\") }")) fail("every other device command must be not_allowed")
        if (!dev.contains("token_sha256 TEXT NOT NULL") || Regex(",token TEXT").containsMatchIn(dev)) fail("tokens are stored only as sha256")
        val banned = listOf("Outbox", "Ask.", "VoiceService", "Mouth", "Speaker", "TextToSpeech", "speak(", "Approvals", "ApproveActivity",
            "CredentialPort", "Vault", "ClipboardSync", "Overlay.", "Ding.", "CanvasActivity", "openWhatsApp", "startActivity", "sendBroadcast",
            "startService", "Intent(", "Html.", "WebView", "Linkify", "Persona", "ConnectionKey", "Log.i(", "Log.w(")
        for ((n, t) in listOf("Devices.kt" to dev, "DevicesScreen.kt" to scr)) banned.filter { t.contains(it) }.takeIf { it.isNotEmpty() }?.let { fail("$n references $it") }
        if (!scr.contains("autoLinkMask = 0") || !scr.contains("linksClickable = false")) fail("device data must render as plain, unlinked text")
        if (src.asFile.resolve("AndroidManifest.xml").readText().contains("Devices")) fail("devices add no manifest component")
        println("deviceScoped: PASS (Mac auth unchanged; id = remoteId; allowlist status/pwa_send/pwa_inbox/pwa_ack; hashed tokens; plain text; no reach into voice/Mac/approvals/credentials)")
    }
}
tasks.named("preBuild") { dependsOn(deviceScoped) }

                                                                                                                         
                                                                                                                       
                                                                                                                          
                                                                                                                    
                                                                                                                     
val voiceProxyScoped by tasks.registering {
    val src = layout.projectDirectory.dir("src/main/java/com/fire17/genie")
    val mac = rootProject.layout.projectDirectory.file("../controller/genie-key.py")
    inputs.dir(src); if (mac.asFile.isFile) inputs.file(mac)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("voiceProxyScoped: $m")
        val d = src.asFile
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        val kts = d.listFiles()!!.filter { it.name.endsWith(".kt") }.associate { it.name to code(it.readText()) }
        val link = kts["Link.kt"] ?: fail("Link.kt missing")
        val cp = kts["CredentialPort.kt"] ?: fail("CredentialPort.kt missing")
        val b = Regex("\"voice\"\\s*->\\s*([^\\n]+)").findAll(link).map { it.groupValues[1].trim() }.toList()
        if (b != listOf("CredentialPort.voice(ctx, cmd)")) fail("Link.kt needs exactly one \"voice\" branch = CredentialPort.voice(ctx, cmd), got $b")
        val run = link.substringAfter("private fun run(ctx: Context, cmd: JSONObject): JSONObject = when (cmd.optString(\"cmd\")) {", "")
            .substringBefore("\n    }")
        if (!run.contains("\"voice\" -> CredentialPort.voice(ctx, cmd)")) fail("the voice branch must live in Link.run (the Mac session dispatch)")
        val callers = kts.filter { (_, t) -> t.contains("CredentialPort.voice(") }.keys.toList()
        if (callers != listOf("Link.kt")) fail("CredentialPort.voice is reached only from Link.kt, got $callers")
        if (kts["Devices.kt"]?.let { it.contains("\"voice\"") || it.contains("CredentialPort") } != false) fail("Devices.kt must never reach the voice key")
        if (!cp.contains("const val PROXY_URL = \"wss://31-97-114-221.sslip.io/v1/realtime\"")) fail("PROXY_URL must be pinned to wss://31-97-114-221.sslip.io/v1/realtime")
        if (!cp.contains("url != PROXY_URL -> \"bad_url\"")) fail("proxyCheck must compare the URL to PROXY_URL exactly")
        if (!cp.substringAfter("fun proxy(ctx: Context): Proxy?").substringBefore("\n    }").contains("proxyCheck(url, k) == null"))
            fail("a stored proxy must be re-checked against the pin on every read")
        val ktApk = Regex("private val APK_RE = Regex\\(\"(.*)\"\\)").find(cp)?.groupValues?.get(1)?.replace("\\\\", "\\") ?: fail("APK_RE missing")
        if (mac.asFile.isFile) {
            val pyApk = Regex("(?m)^APK_RE = re\\.compile\\(r\"(.*)\"\\)$").find(mac.asFile.readText())?.groupValues?.get(1) ?: fail("genie-key.py APK_RE missing")
            if (ktApk != pyApk) fail("APK_RE differs from controller/genie-key.py ($ktApk vs $pyApk)")
        } else println("voiceProxyScoped: controller/genie-key.py absent (public CI tree) — APK_RE cross-check skipped")
                                                                                                                       
                                                                                  
        val logRe = Regex("(Log\\.[a-z]\\(|println\\()[^\\n]*")
        val leaky = Regex("\\$\\{?(k|key|bearer|target|proxy|it\\.key|cmd)\\b|\\.key\\b|\\.bearer\\b|optString\\(\"key\"\\)|PROXY_ACCOUNT")
        val holders = listOf("CredentialPort.kt", "Link.kt", "VoiceService.kt", "Cedar.kt")
        val leaks = kts.filterKeys { it in holders }.flatMap { (n, t) -> logRe.findAll(t).filter { leaky.containsMatchIn(it.value) }.map { "$n: ${it.value.take(80)}" } }
        if (leaks.isNotEmpty()) fail("a log line may carry the voice key: $leaks")
        if (!cp.contains("401 -> { clearProxy(ctx); ")) fail("a proxy 401 must clear the stored key")
        println("voiceProxyScoped: PASS (voice only in the Mac dispatch; URL pinned; apk_ shape = genie-key.py; no key in any log line; 401 clears)")
    }
}
tasks.named("preBuild") { dependsOn(voiceProxyScoped) }

                                                                                                                         
                                                                                                                            
                                                                                                                           
                                                                                                                             
                                                                                                                           
                                                                                                                          
                                                                                                                      
                                                                                                                
val watchVoiceScoped by tasks.registering {
    val src = layout.projectDirectory.dir("src/main/java/com/fire17/genie")
    val watch = rootProject.layout.projectDirectory.dir("watch/src/main")
    inputs.dir(src); inputs.dir(watch)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("watchVoiceScoped: $m")
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        val kts = src.asFile.listFiles()!!.filter { it.name.endsWith(".kt") }.associate { it.name to code(it.readText()) }
        val link = kts["Link.kt"] ?: fail("Link.kt missing")
        val wb = kts["WatchBridge.kt"] ?: fail("WatchBridge.kt missing")
        val cp = kts["CredentialPort.kt"] ?: fail("CredentialPort.kt missing")
                               
        val b = Regex("\"watch_voice\"\\s*->\\s*([^\\n]+)").findAll(link).map { it.groupValues[1].trim() }.toList()
        if (b != listOf("WatchBridge.voice(ctx, cmd)")) fail("Link.kt needs exactly one \"watch_voice\" branch = WatchBridge.voice(ctx, cmd), got $b")
        val run = link.substringAfter("private fun run(ctx: Context, cmd: JSONObject): JSONObject = when (cmd.optString(\"cmd\")) {", "")
            .substringBefore("\n    }")
        if (!run.contains("\"watch_voice\" -> WatchBridge.voice(ctx, cmd)")) fail("the watch_voice branch must live in Link.run (the Mac session dispatch)")
        val callers = kts.filter { (_, t) -> t.contains("WatchBridge.voice(") }.keys.toList()
        if (callers != listOf("Link.kt")) fail("WatchBridge.voice is reached only from Link.kt, got $callers")
        for (n in listOf("Devices.kt", "DevicesScreen.kt"))
            if (kts[n]?.let { it.contains("watch_voice") || it.contains("WatchBridge") } != false) fail("$n must never reach the watch key")
                                                                                      
        val v = wb.substringAfter("fun voice(ctx: Context, cmd: JSONObject): JSONObject", "").substringBefore("\n    fun ")
        val ci = v.indexOf("val bad = CredentialPort.proxyCheck(url, k)"); val vi = v.indexOf("Vault.put(")
        if (ci < 0 || vi < 0 || ci > vi || !v.contains("bad != null -> r.put(\"ok\", false).put(\"reason\", bad)"))
            fail("WatchBridge.voice must refuse with CredentialPort.proxyCheck before the Vault")
        if (!wb.substringAfter("fun stored(ctx: Context): Stored?", "").substringBefore("\n    fun ").contains("CredentialPort.proxyCheck(it.url, it.key) == null"))
            fail("a stored watch key must be re-checked against the pin on every read")
                                                               
        val wd = watch.asFile.resolve("java/com/fire17/genie/watch")
        val wk = wd.listFiles()!!.filter { it.name.endsWith(".kt") }.associate { it.name to code(it.readText()) }
        val key = wk["WatchKey.kt"] ?: fail("watch WatchKey.kt missing")
        val talk = wk["Talk.kt"] ?: fail("watch Talk.kt missing")
        val url = Regex("const val PROXY_URL = \"([^\"]+)\"").find(cp)?.groupValues?.get(1) ?: fail("CredentialPort.PROXY_URL missing")
        if (!key.contains("const val PROXY_URL = \"$url\"")) fail("the watch's PROXY_URL must equal the phone's ($url)")
        if (!key.contains("url != PROXY_URL -> \"bad_url\"")) fail("WatchKey.check must compare the URL to PROXY_URL exactly")
        fun apk(t: String) = Regex("private val APK_RE = Regex\\(\"(.*)\"\\)").find(t)?.groupValues?.get(1)
        if (apk(key) == null || apk(key) != apk(cp)) fail("the watch's APK_RE must equal CredentialPort's (${apk(key)} vs ${apk(cp)})")
        val path = "const val PATH = \"/genie/watch-voice\""
        if (!key.contains(path) || !wb.contains(path)) fail("WatchBridge.PATH and WatchKey.PATH must both be /genie/watch-voice")
        if (!watch.asFile.resolve("AndroidManifest.xml").readText().contains("android:path=\"/genie/watch-voice\""))
            fail("the watch's KeyListener must filter on /genie/watch-voice")
        if (!key.substringAfter("fun get(ctx: Context): Key?", "").substringBefore("\n    fun ").contains("check(it.url, it.key) == null"))
            fail("WatchKey.get must re-check the pin on every read")
                                              
        val sockets = wk.filter { (_, t) -> t.contains("newWebSocket(") }.keys.toList()
        if (sockets != listOf("Talk.kt") || Regex("newWebSocket\\(").findAll(talk).count() != 1) fail("the watch opens one socket, in Talk.connect")
        if (!talk.contains("val k = WatchKey.get(app) ?: return stop(NO_KEY)") || !talk.contains(".url(k.url + \"?model=\" + MODEL)"))
            fail("Talk.connect must take the URL from the checked WatchKey")
                     
        if (!talk.contains("401 -> { WatchKey.revoke(app); stop(REVOKED) }")) fail("a proxy 401 on the watch must clear its key")
        if (!key.substringAfter("fun revoke(ctx: Context)", "").substringBefore("\n    }").contains("Vault.clear(ctx, ACCOUNT)")) fail("WatchKey.revoke must clear the vault")
                                 
        val logRe = Regex("(Log\\.[a-z]\\(|println\\()[^\\n]*")
        val leaky = Regex("\\$\\{?(k|key|bearer|s|stored|m|item|dataMap|req|cmd|it\\.key)\\b|\\.key\\b|optString\\(\"key\"\\)|getString\\(\"key\"\\)|ACCOUNT")
        val files = mapOf("WatchBridge.kt" to wb) + wk.mapKeys { "watch/" + it.key }
        val leaks = files.flatMap { (n, t) -> logRe.findAll(t).filter { leaky.containsMatchIn(it.value) }.map { "$n: ${it.value.take(80)}" } }
        if (leaks.isNotEmpty()) fail("a log line may carry the watch key: $leaks")
                                                   
        val banned = listOf("api.openai.com", "client_secrets", "genie/1", "iroh", "Outbox", "putDataItem", "PutDataMapRequest",
            "MessageClient", "ChannelClient", "sendMessage(")
        for ((n, t) in wk) banned.filter { t.contains(it) }.takeIf { it.isNotEmpty() }?.let { fail("watch/$n references $it") }
        println("watchVoiceScoped: PASS (watch_voice only in the Mac dispatch; phone + watch pin the same URL/apk_ shape/path; one checked socket; no key in logs; 401 clears; watch is read-only on the Data Layer)")
    }
}
tasks.named("preBuild") { dependsOn(watchVoiceScoped) }

val haloScoped by tasks.registering {
    val src = layout.projectDirectory.dir("src/main")
    inputs.dir(src)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("haloScoped: $m")
        val d = src.asFile.resolve("java/com/fire17/genie")
        val host = d.resolve("HaloOverlay.kt").readText()
        val policy = d.resolve("HaloPolicy.kt").readText()
        val link = d.resolve("Link.kt").readText()
        val branch = Regex("\"halo\"\\s*->\\s*([^\\n]+)").findAll(link).map { it.groupValues[1].trim() }.toList()
        if (branch != listOf("HaloOverlay.command(ctx, cmd)")) fail("one fixed halo command is required")
        val run = link.substringAfter("private fun run(ctx: Context, cmd: JSONObject): JSONObject = when (cmd.optString(\"cmd\")) {", "")
            .substringBefore("\n    }")
        if (!run.contains("\"halo\" -> HaloOverlay.command(ctx, cmd)") || !link.contains("if (given != pairing) {"))
            fail("halo must stay in the authenticated Mac dispatch")
        val callers = d.listFiles()!!.filter { it.name.endsWith(".kt") && it.readText().contains("HaloOverlay.command(") }.map { it.name }
        if (callers != listOf("Link.kt")) fail("wire entry is only Link.kt: $callers")
        for (n in listOf("Devices.kt", "DevicesScreen.kt")) {
            val t = d.resolve(n).readText()
            if (t.contains("HaloOverlay") || t.contains("\"halo\"")) fail("$n must not reach halo")
        }
        val banned = listOf("VoiceService", "Mouth", "Wake", "CredentialPort", "Vault", "Outbox", "AudioRecord", "MediaRecorder",
            "SpeechRecognizer", "RECORD_AUDIO", "AccessibilityService", "ControlService", "startActivity", "startService",
            "startForegroundService", "Intent(", "addJavascriptInterface", "@JavascriptInterface", "evaluateJavascript",
            "loadData", "postUrl", "setOnTouchListener", "dispatchGesture", "java.net", "okhttp")
        val hits = banned.filter { host.contains(it) || policy.contains(it) }
        if (hits.isNotEmpty()) fail("forbidden reach in halo: $hits")
        for (s in listOf("TYPE_APPLICATION_OVERLAY", "FLAG_NOT_FOCUSABLE", "FLAG_NOT_TOUCHABLE", "Settings.canDrawOverlays",
                "maximumObscuringOpacityForTouch", "HaloPolicy.opacity", "this.alpha = windowAlpha", "power.isInteractive",
                "lock.isKeyguardLocked || lock.isDeviceLocked", "allowFileAccess = false", "allowContentAccess = false",
                "allowFileAccessFromFileURLs = false", "allowUniversalAccessFromFileURLs = false",
                "blockNetworkLoads = true", "domStorageEnabled = false", "databaseEnabled = false",
                "MIXED_CONTENT_NEVER_ALLOW", "setSupportMultipleWindows(false)", "setGeolocationEnabled(false)",
                "javaScriptCanOpenWindowsAutomatically = false", "HaloPolicy.assetAllowed", "postVisualStateCallback",
                "web === v && generation == gen", "v.isAttachedToWindow && v.isShown", "removeViewImmediate", "v.destroy()",
                "task.get(MAIN_WAIT_MS, TimeUnit.MILLISECONDS)", "resumeTimers()", "onResume()")) {
            if (!host.contains(s)) fail("missing safety invariant: $s")
        }
        if (Regex("\\.loadUrl\\(").findAll(host).count() != 1 || !host.contains("v.loadUrl(HaloPolicy.PAGE_URL)"))
            fail("only the pinned local page may load")
        if (!host.contains("HaloPolicy.State(attached, visible, visualReady, v != null)") || Regex("visualReady = true").findAll(host).count() != 1)
            fail("shown must require attached, visible and one visual-ready callback")
        if (!policy.contains("attached && visible && ready") || !policy.contains("setOf(\"cmd\", \"action\")") ||
            !policy.contains("fields[\"action\"] as? String") || !policy.contains("fields.containsKey(\"action\")"))
            fail("strict parser or rendered-state policy missing")
        for ((n, sha) in mapOf(
            "ring.html" to "8a8b440760c5af103edeb1ec1384443f25d9e24338d717569da3376a25c58afe",
            "ringux.js" to "474a9db6831d3ace047723bcdc593b424a38be425997995a771cf6f7b3bc8f8f",
        )) {
            val b = src.asFile.resolve("assets/halo/$n").readBytes()
            val actual = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
            if (actual != sha) fail("original halo asset changed: $n")
        }
        if (!policy.contains("file:///android_asset/halo/ring.html") || !policy.contains("file:///android_asset/halo/ringux.js"))
            fail("local URLs must remain pinned")
        val man = src.asFile.resolve("AndroidManifest.xml").readText().replace(Regex("<!--[\\s\\S]*?-->"), "")
        val perms = Regex("<uses-permission\\b[^>]*>").findAll(man).map { it.value }
            .filter { !it.contains("tools:node=\"remove\"") }
            .map { Regex("android:name=\"([^\"]+)\"").find(it)?.groupValues?.get(1) ?: fail("bad permission") }.toSet()
        val approved = setOf("INTERNET", "ACCESS_NETWORK_STATE", "RECORD_AUDIO", "MODIFY_AUDIO_SETTINGS", "FOREGROUND_SERVICE",
            "FOREGROUND_SERVICE_MICROPHONE", "POST_NOTIFICATIONS", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "RECEIVE_BOOT_COMPLETED",
            "VIBRATE", "SYSTEM_ALERT_WINDOW").map { "android.permission.$it" }.toSet()
        if (perms != approved) fail("the 11 approved permissions must remain unchanged")
        println("haloScoped: PASS (fixed authenticated command; original assets; visual-ready, touch-through, no voice/network/credentials/grants)")
    }
}
tasks.named("preBuild") { dependsOn(haloScoped) }
