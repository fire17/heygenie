package com.fire17.genie

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

   
                                                                                             
                                                                                             
                                                                                             
                                                                                            
   
class GenieInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        me = this
                                                                                              
                                                                                              
        Wake.start(this, "vis-ready")
    }

    override fun onShutdown() {
        if (me === this) me = null
        super.onShutdown()
    }

    companion object {
        @Volatile private var me: GenieInteractionService? = null

                                                                                        
        fun showGenie(from: String = "wake"): Boolean {
            val s = me ?: return false
            return try {
                s.showSession(Bundle().apply { putString("from", from) }, 0)                                                     
                true
            } catch (t: Throwable) {
                false
            }
        }
    }
}

class GenieSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = GenieSession(this)
}

                                                                                              
class GenieSession(service: GenieSessionService) : VoiceInteractionSession(service) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val from = args?.getString("from") ?: "assist"
        if (Overlay.show(context, from)) { hide(); return }
        try {
            startAssistantActivity(
                Intent(context, AssistActivity::class.java).putExtra("from", args?.getString("from"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        } catch (_: Throwable) {
            context.startActivity(
                Intent(context, AssistActivity::class.java).putExtra("from", args?.getString("from")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        hide()
    }
}

   
                                                                                             
                                                            
   
class GenieRecognitionService : RecognitionService() {
    override fun onStartListening(intent: Intent?, listener: Callback?) {
        try { listener?.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY) } catch (_: Throwable) {}
    }
    override fun onCancel(listener: Callback?) {}
    override fun onStopListening(listener: Callback?) {}
}
