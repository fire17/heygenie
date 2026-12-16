package com.fire17.genie

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

                                                                                                                   
class VoiceProxyTest {
    private val fake = "apk_deadbeef_" + "A".repeat(32)

    @Test fun pinnedUrlAndShapeAccepted() {
        assertNull(CredentialPort.proxyCheck("wss://31-97-114-221.sslip.io/v1/realtime", fake))
    }

    @Test fun anyOtherUrlIsBadUrl() {
        for (u in listOf("wss://api.openai.com/v1/realtime", "wss://31-97-114-221.sslip.io/v1/realtime?model=x",
                "ws://31-97-114-221.sslip.io/v1/realtime", "wss://31-97-114-221.sslip.io.evil.com/v1/realtime",
                "wss://31-97-114-221.sslip.io/v1/realtime/", "", "WSS://31-97-114-221.SSLIP.IO/v1/realtime"))
            assertEquals(u, "bad_url", CredentialPort.proxyCheck(u, fake))
    }

    @Test fun keyMustBeApkShape() {
        val u = CredentialPort.PROXY_URL
        for (k in listOf("", "apk_short", "sk-" + "A".repeat(40), "apk_" + "A".repeat(125), "apk_" + "A".repeat(20) + " ",
                "apk_" + "A".repeat(20) + "\n", "eyJ" + "A".repeat(40)))
            assertEquals(k, "bad_key", CredentialPort.proxyCheck(u, k))
        assertNull(CredentialPort.proxyCheck(u, "apk_" + "a-Z_9".repeat(4)))
        assertNull(CredentialPort.proxyCheck(u, "apk_" + "A".repeat(124)))
    }

    @Test fun retryableOnlyForServiceDown() {
        assertTrue(CredentialPort.proxyRetryable(502))
        for (c in listOf(400, 401, 403, 426, null)) assertFalse(CredentialPort.proxyRetryable(c))
    }

    @Test fun toStringsNeverShowTheKey() {
        assertFalse(CredentialPort.Proxy(CredentialPort.PROXY_URL, fake).toString().contains("apk_"))
        assertFalse(CredentialPort.RealtimeTarget("x", fake, true).toString().contains("apk_"))
    }
}
