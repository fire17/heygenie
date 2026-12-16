package com.fire17.genie.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

                                                                                                                       
class WatchKeyTest {
    private val fake = "apk_deadbeef_" + "A".repeat(32)
    private val other = "apk_cafebabe_" + "B".repeat(32)

    @Test fun pinnedUrlAndShapeAccepted() {
        assertNull(WatchKey.check("wss://31-97-114-221.sslip.io/v1/realtime", fake))
        assertEquals("store", WatchKey.decide("proxy", WatchKey.PROXY_URL, fake, null))
    }

    @Test fun anyOtherUrlIsBadUrl() {
        for (u in listOf("wss://api.openai.com/v1/realtime", "wss://31-97-114-221.sslip.io/v1/realtime?model=x",
                "ws://31-97-114-221.sslip.io/v1/realtime", "wss://31-97-114-221.sslip.io.evil.com/v1/realtime", ""))
            assertEquals(u, "bad_url", WatchKey.decide("proxy", u, fake, null))
    }

    @Test fun keyMustBeApkShape() {
        for (k in listOf("", "apk_short", "sk-" + "A".repeat(40), "apk_" + "A".repeat(125), "apk_" + "A".repeat(20) + "\n"))
            assertEquals(k, "bad_key", WatchKey.decide("proxy", WatchKey.PROXY_URL, k, null))
    }

    @Test fun revokedKeyIsNotTakenBackButANewOneIs() {
        val dead = WatchKey.sha256(fake)
        assertEquals("revoked", WatchKey.decide("proxy", WatchKey.PROXY_URL, fake, dead))
        assertEquals("store", WatchKey.decide("proxy", WatchKey.PROXY_URL, other, dead))
    }

    @Test fun noneClearsAndUnknownModeIsRefused() {
        assertEquals("clear", WatchKey.decide("none", "", "", null))
        assertEquals("bad_mode", WatchKey.decide("", WatchKey.PROXY_URL, fake, null))
        assertEquals("bad_mode", WatchKey.decide("mac", WatchKey.PROXY_URL, fake, null))
    }

    @Test fun toStringNeverShowsTheKey() {
        assertFalse(WatchKey.Key(WatchKey.PROXY_URL, fake).toString().contains("apk_"))
    }
}
