package com.fire17.genie

   
                                                                                                               
  
                                                                                                                        
                                                                                                                    
                                                                                                                   
                                                                                                              
                                                                              
   
object GeminiCommand {
    const val GOOGLE = "com.google.android.googlequicksearchbox"
    const val BARD = "com.google.android.apps.bard"
    const val CHATGPT = "com.openai.chatgpt"

                                                                                                                              
    val GEMINI_PKGS = listOf(GOOGLE, BARD)

    const val CLAUDE = "com.anthropic.claude"

                                                                                                                    
    const val WEB = "https://gemini.google.com/app"

       
                                                                                                                
                                                                                                                        
       
    data class Ai(val id: String, val pkg: String, val web: String)
    val AIS = listOf(
        Ai("gemini", BARD, WEB),
        Ai("chatgpt", CHATGPT, "https://chatgpt.com/"),
        Ai("claude", CLAUDE, "https://claude.ai/new"),
    )

                                                                                                                           
    fun openTargets(ai: Ai, hasApp: Boolean): List<String> = if (hasApp) listOf(ai.pkg, ai.web) else listOf(ai.web)

                                                                                                                
    private val WAKE = setOf("היי", "הי", "hey", "hi", "hay", "ok", "okay", "גיני", "גני", "genie", "jeannie", "jeanie",
        "jinny", "jenny", "ginny", "djinni", "gini")
    private val VERB = setOf("פתח", "תפתח", "פתחי", "תפתחי", "הפעל", "תפעיל", "open", "launch", "start")
    private val FILLER = setOf("את", "לי", "up", "the", "me")
    private val GEMINI = setOf("גמיני", "גימיני", "גמני", "גימני", "gemini", "jemini", "jiminy")
    private val LIVE = setOf("לייב", "live")
    private val POLITE = setOf("בבקשה", "please")

       
                                                                                                                           
                                                                    
       
    fun isOpenGemini(said: String): Boolean {
        val t = CedarGuard.tokens(said).dropWhile { it in WAKE }.dropLastWhile { it in POLITE }
        if (t.isEmpty() || t[0] !in VERB) return false
        val rest = t.drop(1).dropWhile { it in FILLER }
        return when (rest.size) {
            1 -> rest[0] in GEMINI
            2 -> rest[0] in GEMINI && rest[1] in LIVE
            else -> false
        }
    }

                                                                                                                       
    fun isLiveLabel(s: CharSequence?): Boolean {
        if (s.isNullOrBlank()) return false
        val t = CedarGuard.tokens(s.toString())
        return t.any { it in LIVE } || (t.contains("שיחה") && t.contains("חיה"))
    }

                                                                                                                      
    data class Provider(val pkg: String, val cls: String, val label: String, val minW: Int, val minH: Int)

    private val WANT_ALIASES = mapOf(
        "gemini" to setOf("gemini", "גמיני", "גימיני"),
        "chatgpt" to setOf("chatgpt"),
    )

                                                                                           
    fun labelMatches(label: String, want: String): Boolean {
        val aliases = WANT_ALIASES[want] ?: setOf(want)
        return CedarGuard.tokens(label).any { it in aliases }
    }

       
                                                                                                                            
                                                                                                                      
       
    fun pick(pkg: String, all: List<Provider>, want: String): Provider? {
        val aliases = WANT_ALIASES[want] ?: setOf(want)
        return all.filter { it.pkg == pkg && labelMatches(it.label, want) }
            .maxWithOrNull(compareBy<Provider>({ p -> CedarGuard.tokens(p.label).let { it.size == 1 && it[0] in aliases } }, { it.minW.toLong() * it.minH }))
    }

       
                                                                                                                       
                                                                                                        
       
    fun hookEnabled(boundId: Int, providerStillThere: Boolean): Boolean = boundId != 0 && providerStillThere

       
                                                                                                                        
                                                                                                                          
       
    fun <T> findClickTarget(
        root: T,
        kids: (T) -> List<T>,
        label: (T) -> CharSequence?,
        clickable: (T) -> Boolean,
        match: (CharSequence?) -> Boolean,
    ): T? {
        fun own(n: T): T? {
            if (clickable(n) && match(label(n))) return n
            for (k in kids(n)) own(k)?.let { return it }
            return null
        }
        fun anc(n: T, a: T?): T? {
            val near = if (clickable(n)) n else a
            if (near != null && match(label(n))) return near
            for (k in kids(n)) anc(k, near)?.let { return it }
            return null
        }
        return own(root) ?: anc(root, null)
    }
}
