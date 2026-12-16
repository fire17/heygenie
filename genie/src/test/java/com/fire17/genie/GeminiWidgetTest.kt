package com.fire17.genie

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

                                                                                                              
class GeminiWidgetTest {
    @Test fun openGeminiCommandMatches() {
        for (s in listOf("פתח ג'מיני", "פתח ג׳מיני", "היי ג׳יני, פתח ג'מיני", "תפתח לי את ג'מיני", "פתח ג'מיני לייב",
                "open gemini", "Hey Genie, open Gemini.", "open Gemini Live please", "launch gemini", "פתח את גימיני בבקשה"))
            assertTrue(s, GeminiCommand.isOpenGemini(s))
    }

    @Test fun otherAsksAreNotIntercepted() {
        for (s in listOf("", "היי ג׳יני", "ג'מיני", "פתח וואטסאפ", "open chatgpt", "open gemini and ask it about the weather",
                "תשאל את ג'מיני מה מזג האוויר", "what is gemini", "פתח ג'מיני ותגיד לו שלום", "don't open gemini"))
            assertFalse(s, GeminiCommand.isOpenGemini(s))
    }

    @Test fun hookIsOffWithoutConsent() {
        assertFalse(GeminiCommand.hookEnabled(0, true))                                                           
        assertFalse(GeminiCommand.hookEnabled(17, false))                                                                      
        assertTrue(GeminiCommand.hookEnabled(17, true))
    }

    @Test fun liveLabels() {
        for (s in listOf("Live", "Gemini Live", "Start Live", "לייב", "Gemini לייב")) assertTrue(s, GeminiCommand.isLiveLabel(s))
        for (s in listOf(null, "", "Ask Gemini", "Camera", "Screenshare", "Video", "Delivery", "Olive")) assertFalse("$s", GeminiCommand.isLiveLabel(s))
    }

    private fun p(pkg: String, cls: String, label: String, w: Int = 100, h: Int = 100) = GeminiCommand.Provider(pkg, cls, label, w, h)

    @Test fun providerPickByPackageAndLabel() {
        val g = GeminiCommand.GOOGLE
        val all = listOf(
            p(g, "x.SearchWidget", "Search", 400, 100),
            p(g, "x.GeminiSmall", "Gemini shortcut", 100, 100),
            p(g, "x.GeminiFull", "Gemini", 300, 200),
            p(GeminiCommand.BARD, "y.Other", "Gemini", 900, 900),
        )
        assertEquals("x.GeminiFull", GeminiCommand.pick(g, all, "gemini")?.cls)
        assertEquals("y.Other", GeminiCommand.pick(GeminiCommand.BARD, all, "gemini")?.cls)
        assertNull(GeminiCommand.pick(g, listOf(p(g, "x.SearchWidget", "Search"), p(g, "x.Discover", "At a Glance")), "gemini"))
        assertEquals("c.Voice", GeminiCommand.pick(GeminiCommand.CHATGPT, listOf(p(GeminiCommand.CHATGPT, "c.Voice", "ChatGPT")), "chatgpt")?.cls)
        assertNull(GeminiCommand.pick(GeminiCommand.CHATGPT, listOf(p(GeminiCommand.CHATGPT, "c.Voice", "Gemini")), "chatgpt"))
    }

    private class N(val label: String? = null, val click: Boolean = false, vararg val kids: N)

    private fun find(root: N) = GeminiCommand.findClickTarget(root, { it.kids.toList() }, { it.label }, { it.click }, GeminiCommand::isLiveLabel)

    @Test fun clickTargetOwnLabelFirst() {
        val live = N("Live", true)
        val root = N(null, false, N("Ask Gemini", true), N(null, false, N("Video", true), live))
        assertTrue(find(root) === live)
    }

    @Test fun clickTargetClickableAncestor() {
        val row = N(null, true, N(null, false, N("Gemini Live", false)))
        val root = N(null, false, N("Ask Gemini", true), row)
        assertTrue(find(root) === row)
    }

    @Test fun clickTargetNoneWhenNoLive() {
        assertNull(find(N(null, false, N("Ask Gemini", true), N("Camera", true))))
        assertNull(find(N(null, false, N("Live", false))))                                                      
    }

    @Test fun aiButtonsOpenAppElseWeb() {
                                                                                                                      
        assertEquals(listOf("gemini", "chatgpt", "claude"), GeminiCommand.AIS.map { it.id })
        val g = GeminiCommand.AIS[0]
        assertEquals(listOf(GeminiCommand.BARD, "https://gemini.google.com/app"), GeminiCommand.openTargets(g, hasApp = true))
        assertEquals(listOf("https://gemini.google.com/app"), GeminiCommand.openTargets(g, hasApp = false))
        for (ai in GeminiCommand.AIS) {
            assertTrue(ai.web, ai.web.startsWith("https://"))
            assertFalse(GeminiCommand.openTargets(ai, true).contains(GeminiCommand.GOOGLE))
        }
        assertEquals(GeminiCommand.CLAUDE, GeminiCommand.AIS[2].pkg)
    }

    @Test fun neverChangesTheAssistant() {
                                                                                                                         
        val dir = generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .map { java.io.File(it, "src/main/java/com/fire17/genie") }.firstOrNull { it.isDirectory }
            ?: generateSequence(java.io.File("").absoluteFile) { it.parentFile }
                .map { java.io.File(it, "genie/src/main/java/com/fire17/genie") }.first { it.isDirectory }
        for (n in listOf("GeminiCommand.kt", "GeminiWidget.kt", "GeminiWidgetActivity.kt")) {
            val t = java.io.File(dir, n).readText().replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("(?<!:)//[^\\n]*"), "")
            for (b in listOf("RoleManager", "ROLE_ASSISTANT", "Settings.Secure", "keyevent", "AccessibilityService"))
                assertFalse("$n references $b", t.contains(b))
        }
    }
}
