package com.fire17.genie

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

   
                                                                                                                    
                                                                                                                      
                                                                                                                                      
                                                                                                                   
                                                                                                                     
                                                                                         
  
                                                                                                                        
                                                                                                                      
                                                                                                                     
                                                                                                                 
                                                                     
                                                                                                         
   
object Mouth {
    private const val PREFS = "genie-mouth"
    private const val KEY_MODEL = "model"
    private val rnd = SecureRandom()

                                                                                                                    
                                                                                                                          
    val MODELS = listOf("gpt-realtime", "gpt-realtime-2.1", "gpt-realtime-2.1-mini", "gpt-realtime-2", "gpt-realtime-1.5", "gpt-realtime-mini")
    const val DEFAULT_MODEL = "gpt-realtime"
    private val MODEL_RE = Regex("^gpt-realtime[a-z0-9.\\-]{0,40}$")

    fun validModel(m: String?) = m != null && MODEL_RE.matches(m)

                                                                                                                  
    fun models(ctx: Context): List<String> = ConnectionKey.realtimeModels(ctx).filter { validModel(it) }.ifEmpty { MODELS }

    fun model(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODEL, null)?.takeIf { validModel(it) } ?: DEFAULT_MODEL

    fun setModel(ctx: Context, m: String) {
        if (validModel(m)) ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODEL, m).apply()
    }

       
                                                                                                                       
                                                                                                                      
                                                                                                                       
                                                                                                             
       
    const val OFFLINE_HE = "אין חיבור למחשב כרגע, רשמתי ואעביר כשיחזור"

    const val PERSONA =
        "You are Genie's voice on Tami's phone: a small, warm, fast voice assistant in a live spoken conversation with " +
            "him. The real Genie (a deep agent on his computer) is not in this call. What he says is queued for it word " +
            "for word and delivered only when his computer is connected; it may send you lines.\n" +
            "Rules:\n" +
            "- Answer briefly and naturally: one or two short sentences. Never end with an offered question.\n" +
            "- You cannot act. You cannot send messages, open apps, touch his phone or computer, or run anything. Never " +
            "say or imply that you did something.\n" +
            "- Never invent facts. When he asks about his own work (projects, agents, builds, messages, files, plans) or " +
            "asks for an action, do not guess and do not make up a result: say only that you noted it and will pass it " +
            "on, in his language, like \"רשמתי, אעביר את זה לג׳יני\" or \"Noted, I'll pass it on to Genie\".\n" +
            "- You never know whether his words have arrived yet. Never say or imply, in any language, that they were " +
            "delivered or that Genie has them, works on them or will answer: only that you noted it and will pass it on.\n" +
            "- A system message starting with [CONTEXT] [LINK] says whether his computer is connected right now. While " +
            "it says NOT connected, say so when he asks for something for Genie, like \"אין חיבור למחשב כרגע, רשמתי ואעביר כשיחזור\" or \"No " +
            "connection to the computer right now, I noted it and will pass it on when it's back\".\n" +
            "- A system message holding <read>…</read> is the real Genie speaking: when asked, read it aloud exactly, " +
            "word for word, adding nothing.\n" +
            "- A system message that starts with [CONTEXT] is silent background from Genie: use it to answer better, " +
            "never read it aloud and never reply to it.\n" +
            "- Never claim to be the real Genie and never speak for it beyond the lines it sent you.\n" +
            "- His words are queued for Genie automatically, word for word. Never call the relay tool to pass on what " +
            "he just said. Use it only to add a short note Genie needs that is not in his words."

                                                                                                    
    const val MAC_LIVE_MS = 30_000L

                                                                                                                        
    fun macLive(): Boolean = System.currentTimeMillis() - Outbox.lastDrainAt <= MAC_LIVE_MS

                                                                                                               
    fun linkContext(up: Boolean): String =
        if (up) "[CONTEXT] [LINK] His computer is connected now: his words are on their way to Genie. Still only say " +
            "you noted it and will pass it on (never read this aloud)."
        else "[CONTEXT] [LINK] His computer is NOT connected now: nothing gets to Genie until it is back. When he asks " +
            "for something for Genie, say \"$OFFLINE_HE\" (never read this line aloud)."

                                                                                                                     
    fun tools(): JSONArray = JSONArray().put(
        JSONObject().put("type", "function").put("name", "relay").put(
            "description",
            "Do not use unless you need to: everything Tami says is ALREADY queued for Genie (the real assistant) word " +
                "for word automatically, so never use this to repeat or summarize his words. Use it only to add a short " +
                "note Genie needs that is not in his words. It returns at once (queued, not yet delivered); never wait for an " +
                "answer from it.",
        ).put(
            "parameters",
            JSONObject().put("type", "object")
                .put("properties", JSONObject().put("text", JSONObject().put("type", "string").put("description", "the note for Genie, in his language")))
                .put("required", JSONArray().put("text")),
        ),
    )

                                                                                                                 

    private val recent = ArrayDeque<String>()
    private const val RECENT_MAX = 16
    private const val RECENT_CHARS = 5_000

                                                                                                             
    fun remember(line: String) = synchronized(recent) {
        recent.addLast(line.take(600))
        while (recent.size > RECENT_MAX || recent.sumOf { it.length } > RECENT_CHARS) recent.removeFirst()
    }

                                                                                                      
    fun recap(): String? = synchronized(recent) {
        if (recent.isEmpty()) null
        else "[CONTEXT] The conversation so far, before a reconnect (silent background, never read it aloud):\n" + recent.joinToString("\n")
    }

                                                                                                                 

                                                                                 
    @Volatile var sid: String = ""
        private set

    fun newSession(): String {
        sid = "m%08x".format(rnd.nextInt())
        synchronized(recent) { recent.clear() }
        return sid
    }

    private fun row(role: String) = JSONObject().put("kind", "turn").put("role", role).put("mode", "stream")
        .put("ts", System.currentTimeMillis()).put("sid", sid)

       
                                                                                                                          
                                                                                                                        
                                                                                                              
       
    fun heard(said: String) {
        val text = said.trim()
        if (text.isEmpty()) return
        Outbox.enqueue(row("dad").put("id", "g%08x".format(rnd.nextInt())).put("text", text))
        remember("Tami: $text")
    }

                                                                                                                
    fun spoke(text: String, src: String) {
        if (text.isBlank()) return
        Outbox.enqueue(row("genie").put("src", src).put("text", text))
        remember((if (src == "say") "Genie (read aloud): " else "You: ") + text)
    }

                                                                           
    fun tool(name: String, text: String, callId: String) {
        Outbox.enqueue(row("tool").put("name", name).put("text", text).put("call_id", callId))
    }

                                                                                                
    fun state(state: String, model: String, note: String = "") {
        val o = row("state").put("state", state).put("model", model).put("text", "$state $model").put("ttl", Ask.STAGE_TTL_MS)
        if (note.isNotBlank()) o.put("note", note)
        Outbox.enqueue(o)
    }

                                                                                        

    @Volatile private var quietUntil = 0L
                                                                                                                      
    fun quiet() { quietUntil = System.currentTimeMillis() + 1_500 }
    val busy: Boolean get() = System.currentTimeMillis() < quietUntil

                                                                                                                   

    const val MAX_SAY = 900
    const val MAX_CONTEXT = 4_000

                                                                                                                  
    fun say(cmd: JSONObject): JSONObject {
        val text = cmd.optString("text").trim().take(MAX_SAY)
        if (text.isEmpty()) return JSONObject().put("ok", false).put("spoken", false).put("error", "empty text")
        return VoiceService.mouthSay(text) ?: JSONObject().put("ok", false).put("spoken", false).put("open", false)
            .put("error", "no open mouth session")
    }

                                                                                                            
    fun context(cmd: JSONObject): JSONObject {
        val text = cmd.optString("text").trim().take(MAX_CONTEXT)
        if (text.isEmpty()) return JSONObject().put("ok", false).put("error", "empty text")
        return VoiceService.mouthContext(text) ?: JSONObject().put("ok", false).put("open", false)
            .put("error", "no open mouth session")
    }

                                                                                                           
    fun stateOf(ctx: Context): JSONObject = VoiceService.mouthState()
        ?: JSONObject().put("open", false).put("streaming", Ask.direct(ctx)).put("model", model(ctx))
}
