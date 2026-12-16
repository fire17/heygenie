package com.fire17.genie

   
                                                                                                                    
                                                                                        
  
                                                                                                           
                                                                                                                    
                                                                                                                         
                                                                                                
   
object CedarGuard {
                                                                                                                              
    private val POINTS = Regex("[\\u0591-\\u05BD\\u05BF\\u05C1\\u05C2\\u05C4\\u05C5\\u05C7]")
    private val APOS = Regex("[\\u05F3\\u05F4'\"\\u2018\\u2019`\\u00B4]")
    private val SPLIT = Regex("[^\\p{L}\\p{N}]+")
    private val NUM = Regex("\\p{N}+")
    private val WORDCH = Regex("[\\p{L}\\p{N}]")

    private fun norm(s: String) = s.lowercase().replace(POINTS, "").replace(APOS, "")
    private fun isNum(t: String) = NUM.matches(t)

                                         
    fun tokens(s: String): List<String> = norm(s).split(SPLIT).filter { it.isNotEmpty() }

                                                         
    fun words(s: String): List<String> = tokens(s).filter { !isNum(it) }

                                                                                                                        
    fun numberAllowance(tokens: List<String>): Int = tokens.filter { isNum(it) }.sumOf { maxOf(2, it.length) }

                                                                                                               
    fun saidWords(said: String, final: Boolean): List<String> {
        val raw = tokens(said)
        val n = norm(said)
        val partial = !final && n.isNotEmpty() && WORDCH.matches(n.last().toString())
        return (if (partial) raw.dropLast(1) else raw).filter { !isNum(it) }
    }

                                                                                                         
    fun coveredAt(lw: Set<String>, sw: List<String>): Int {
        val tol = lw.size / 10
        val seen = HashSet<String>()
        sw.forEachIndexed { i, w -> if (w in lw) { seen += w; if (lw.size - seen.size <= tol) return i + 1 } }
        return -1
    }

                                                                                                             
    fun covered(line: String, said: String): Boolean = coveredAt(words(line).toSet(), saidWords(said, true)) >= 0

       
                                                                                                                       
                                                                                              
                                                                                                                  
                                                          
                                                                                                            
                                                                                                                       
                                                           
       
    fun offScript(line: String, said: String, final: Boolean = false): Boolean? {
        val lineTokens = tokens(line)
        val lineWords = lineTokens.filter { !isNum(it) }
        val lw = lineWords.toSet()
        if (lw.isEmpty()) return false
        val sw = saidWords(said, final)
        val numAllow = numberAllowance(lineTokens)
                                                                                                                        
        val lead = run {
            var seen = 0; val pre = ArrayList<String>()
            for (t in lineTokens) { if (isNum(t)) pre += t else if (++seen >= 3) break }
            numberAllowance(pre)
        }
        val n = minOf(3, lw.size)
        val need = if (n == 3) 2 else n
        if (sw.size < n) return if (final && sw.isNotEmpty()) sw.none { it in lw } else null
        if (sw.take(n).count { it in lw } < need) {
            if (sw.size < n + lead && !final) return null
            if (sw.take(n + lead).count { it in lw } < need) return true
        }
        if (sw.size > lineWords.size + maxOf(3, lineWords.size / 10) + numAllow) return true
        var run = 0
        for (w in sw) { run = if (w in lw) 0 else run + 1; if (run >= 3 + numAllow) return true }
                                                                                                                     
                                                                                
        val p = coveredAt(lw, sw)
        if (p >= 0) {
            val extra = (sw.size - p) - (lineWords.size - coveredAt(lw, lineWords))
            if (extra >= 3 + numAllow + lw.size / 10) return true
        }
        return false
    }
}

   
                                                                                                                       
                                                                                                                  
   
class SpeakDedupe(private val windowMs: Long, private val clock: () -> Long = { System.currentTimeMillis() }) {
    private val seen = LinkedHashMap<String, Long>()

    @Synchronized
    fun first(key: String): Boolean {
        val now = clock()
        seen.entries.removeAll { now - it.value > windowMs }
        if (seen.containsKey(key)) return false
        seen[key] = now
        return true
    }

    companion object {
        fun key(ask: String, id: String, text: String) = ask + "\u0000" + id + "\u0000" + text
    }
}
