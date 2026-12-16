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

                                                                                                                   
                                                                                                                         
                                                                 
layout.buildDirectory.set(rootProject.layout.projectDirectory.dir("out/watch"))

android {
                                                                                                                  
                                                                                                             
    namespace = "com.fire17.genie.watch"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fire17.genie"
        minSdk = 30             
        targetSdk = 35
                                                                                                   
        versionName = "0.1.0"
        versionCode = 100001
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}") }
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

    sourceSets.getByName("main").assets.srcDir(rootProject.file("licenses"))

    lint { checkReleaseBuilds = false }
}

dependencies {
                                                          
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
                                                                                                                 
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    testImplementation("junit:junit:4.13.2")
}

                                                                                                                        
                                                                                                                          
                                                                                                                          
                                                                                                                           
                                                                                                                            
                                          
val watchMicDiscipline by tasks.registering {
    val src = layout.projectDirectory.dir("src/main")
    inputs.dir(src)
    doLast {
        fun fail(m: String): Nothing = throw GradleException("watchMicDiscipline: $m")
        fun code(t: String) = t.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
        val d = src.asFile.resolve("java/com/fire17/genie/watch")
        val kts = d.listFiles()!!.filter { it.name.endsWith(".kt") }.associate { it.name to code(it.readText()) }
        val talk = kts["Talk.kt"] ?: fail("Talk.kt missing")
        val act = kts["MainActivity.kt"] ?: fail("MainActivity.kt missing")
        val recs = kts.filter { (_, t) -> t.contains("AudioRecord(") }.keys.toList()
        if (recs != listOf("Talk.kt") || Regex("AudioRecord\\(").findAll(talk).count() != 1) fail("the mic is opened in exactly one place, Talk.startMic")
        if (Regex("startMic\\(\\)").findAll(talk).count() != 2) fail("startMic is defined once and called once")
        val su = talk.substringAfter("\"session.updated\" ->", "").substringBefore("\"input_audio_buffer.speech_started\"")
        if (!su.contains("startMic()")) fail("the mic starts only once the session is configured (session.updated)")
        val sm = talk.substringAfter("private fun startMic() {", "").substringBefore("\n    private fun ")
        if (!sm.contains("if (mic != null || !open) return")) fail("startMic must refuse when no conversation is open")
        if (!talk.contains("const val IDLE_MS = 60_000L")) fail("the idle stop must be 60 s")
        val stop = talk.substringAfter("fun stop(", "").substringBefore("\n    }")
        if (!stop.contains("releaseAudio()")) fail("stop must release the mic")
        for (s in listOf("override fun onStop()", "override fun onBackPressed()", "registerOnBackInvokedCallback(", "FLAG_KEEP_SCREEN_ON"))
            if (!act.contains(s)) fail("MainActivity must keep `$s`")
        if (!act.substringAfter("override fun onStop()").substringBefore("\n    }").contains("talk.stop()")) fail("onStop must end the conversation")
        if (!act.substringAfter("override fun onBackPressed()").substringBefore("\n    }").contains("back()")) fail("onBackPressed must call back()")
        if (!act.substringAfter("registerOnBackInvokedCallback(").substringBefore("\n").contains("{ back() }")) fail("the API-33 back callback must call back()")
        if (!act.substringAfter("private fun back()").substringBefore("\n    }").let { it.contains("talk.stop()") && it.contains("finish()") }) fail("back() must stop the conversation, then finish")
        val man = src.asFile.resolve("AndroidManifest.xml").readText()
        val perms = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(man).map { it.groupValues[1] }.toSet()
        if (perms != setOf("android.permission.INTERNET", "android.permission.RECORD_AUDIO", "android.permission.MODIFY_AUDIO_SETTINGS"))
            fail("watch permissions changed: $perms (update watch/permissions-baseline.txt and this guard together)")
        if (man.contains("foregroundServiceType") || man.contains("FOREGROUND_SERVICE")) fail("no foreground service: the mic lives only while the screen is on")
        if (Regex("<service\\b").findAll(man).count() != 1 || !man.contains("android:name=\".KeyListener\"")) fail("the only service is the Data Layer KeyListener")
        if (!man.contains("android:name=\"android.hardware.type.watch\"") || !man.contains("android:name=\"com.google.android.wearable.standalone\"")) fail("watch feature + standalone meta-data required")
        println("watchMicDiscipline: PASS (one mic, only in an open configured session; 60 s idle stop; onStop/Back end it; screen on while live; 3 permissions, no foreground service)")
    }
}
                                                                                                                         
                                                            
tasks.named("preBuild") { dependsOn(watchMicDiscipline); dependsOn(":genie:watchVoiceScoped") }
