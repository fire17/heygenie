package com.fire17.genie

import org.junit.Assert.*
import org.junit.Test

class HaloPolicyTest {
    @Test fun absentActionIsStatusAndOnlyFixedActionsAreAccepted() {
        assertEquals(HaloPolicy.Action.STATUS, HaloPolicy.parse(mapOf("cmd" to "halo")).action)
        for ((wire, action) in listOf("show" to HaloPolicy.Action.SHOW, "hide" to HaloPolicy.Action.HIDE, "status" to HaloPolicy.Action.STATUS)) {
            assertEquals(action, HaloPolicy.parse(mapOf("cmd" to "halo", "action" to wire)).action)
        }
    }

    @Test fun malformedAndExtraFieldsAreRejectedWithoutCoercion() {
        for (fields in listOf(
            emptyMap(), mapOf("cmd" to "other"), mapOf("cmd" to true),
            mapOf("cmd" to "halo", "action" to null), mapOf("cmd" to "halo", "action" to true),
            mapOf("cmd" to "halo", "action" to 1), mapOf("cmd" to "halo", "action" to "SHOW"),
            mapOf("cmd" to "halo", "action" to " show"), mapOf("cmd" to "halo", "action" to ""),
            mapOf("cmd" to "halo", "action" to "show", "html" to "untrusted"),
            mapOf("cmd" to "halo", "url" to HaloPolicy.PAGE_URL),
        )) {
            val parsed = HaloPolicy.parse(fields)
            assertNull(fields.toString(), parsed.action)
            assertNotNull(parsed.reason)
        }
    }

    @Test fun readinessRequiresAttachedVisibleAndVisualCallback() {
        for (attached in listOf(false, true)) for (visible in listOf(false, true)) for (ready in listOf(false, true)) {
            val state = HaloPolicy.State(attached, visible, ready)
            assertEquals(attached && visible && ready, state.shown)
            assertEquals(attached && !ready, state.pending)
        }
        assertFalse(HaloPolicy.State(true, true, false).shown)
        val awaitingAttachment = HaloPolicy.State(false, false, false, requested = true)
        assertTrue(awaitingAttachment.pending)
        assertFalse(awaitingAttachment.shown)
    }

    @Test fun opacityIsBelowPublicPlatformLimitOrFailsClosed() {
        assertEquals(0.7f, HaloPolicy.opacity(29, null)!!, 0.0001f)
        assertEquals(0.7f, HaloPolicy.opacity(30, null)!!, 0.0001f)
        for (max in listOf(0.1f, 0.4f, 0.8f, 1f)) {
            val opacity = HaloPolicy.opacity(35, max)!!
            assertTrue(opacity > 0f && opacity < max && opacity <= 0.7f)
        }
        for (max in listOf(null, 0f, -1f, 1.1f, Float.NaN, Float.POSITIVE_INFINITY, 0.01f)) {
            assertNull(HaloPolicy.opacity(31, max))
        }
    }

    @Test fun onlyTwoExactLocalAssetUrlsAreAllowed() {
        assertTrue(HaloPolicy.assetAllowed(HaloPolicy.PAGE_URL))
        assertTrue(HaloPolicy.assetAllowed(HaloPolicy.SCRIPT_URL))
        for (url in listOf("https://example.invalid", "file:///etc/passwd", HaloPolicy.PAGE_URL + "?x=1", HaloPolicy.PAGE_URL + "#x", "data:text/html,hello", "javascript:alert(1)", "file:///android_asset/halo/../ring.html")) {
            assertFalse(url, HaloPolicy.assetAllowed(url))
        }
    }
}
