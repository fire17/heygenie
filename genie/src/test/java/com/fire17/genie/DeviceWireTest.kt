package com.fire17.genie

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

                                                                                                                                    
class DeviceWireTest {
                                                                                         
    private val phone = "56c7d2f4757bf1dde32f91ab2c51a145c6dd7e67b3d66a5e4ff63ac91c2efdab"
    private val browser = "552fb58a6c64e7b6845fee4a7238bc9c2ae79613b2e941c62396924e3ee3728e"

    @Test fun checkCodeMatchesSpecExample() {
        assertEquals("450696", DeviceWire.checkCode(phone, browser, "K7M2QX"))
        assertEquals("991173", DeviceWire.checkCode(phone, browser, "ABCDEF"))
                                                                             
        assertEquals("450696", DeviceWire.checkCode(phone.uppercase(), browser.uppercase(), "K7M2QX"))
        assertFalse(DeviceWire.checkCode(browser, phone, "K7M2QX") == "450696")
    }

    @Test fun tokenShapeAndHash() {
        val t = DeviceWire.newToken(SecureRandom())
        assertEquals(43, t.length)
        assertTrue(DeviceWire.validToken(t))
        assertFalse(DeviceWire.validToken(t + "A"))
        assertFalse(DeviceWire.validToken(t.dropLast(1) + "="))
        assertEquals("0f007385b6f9d4b7eeb2748605afe1a984a0a3bfa3f014d09e2a784ce9e5cd1a", DeviceWire.sha256Hex("A".repeat(43)))
    }

    @Test fun codeUsesIdentityAlphabet() {
        val c = DeviceWire.newCode(SecureRandom())
        assertEquals(6, c.length)
        assertTrue(c.all { it in DeviceWire.CODE_ALPHABET })
    }

    @Test fun kindAndData() {
        assertTrue(DeviceWire.validKind("note"))
        assertTrue(DeviceWire.validKind("a-b_9"))
        assertTrue(DeviceWire.validKind("x".repeat(32)))
        assertFalse(DeviceWire.validKind("x".repeat(33)))
        assertFalse(DeviceWire.validKind(""))
        assertFalse(DeviceWire.validKind("Note"))
        assertFalse(DeviceWire.validKind("a b"))
        assertTrue(DeviceWire.validData("x".repeat(16 * 1024)))
        assertFalse(DeviceWire.validData("x".repeat(16 * 1024 + 1)))
        assertFalse(DeviceWire.validData("א".repeat(8 * 1024 + 1)))                                  
    }

    @Test fun wholeNumbers() {
        assertEquals(0L, DeviceWire.whole(null, absent = 0L))
        assertEquals(7L, DeviceWire.whole(7, absent = 0L))
        assertEquals(7L, DeviceWire.whole(7L, absent = 0L))
        assertNull(DeviceWire.whole(7.5, absent = 0L))
        assertNull(DeviceWire.whole("7", absent = 0L))
        assertNull(DeviceWire.whole(true, absent = 0L))
        assertNull(DeviceWire.whole(-3, absent = 0L))
    }

    @Test fun labelsAreDisplaySafe() {
        assertEquals("Laptop", DeviceWire.cleanLabel("  Laptop \n"))
        assertEquals("abcevil", DeviceWire.cleanLabel("abc‮evil"))
        assertEquals(40, DeviceWire.cleanLabel("x".repeat(99)).length)
        assertEquals("", DeviceWire.cleanLabel(null))
    }

    @Test fun endpointIds() {
        assertTrue(DeviceWire.isEndpointId(phone))
        assertFalse(DeviceWire.isEndpointId(phone.uppercase()))
        assertFalse(DeviceWire.isEndpointId(phone.drop(1)))
        assertEquals("00ff10", DeviceWire.hex(byteArrayOf(0, -1, 16)))
    }

    @Test fun rateLimits() {
        val r = DeviceWire.RateLimiter()
        repeat(20) { assertTrue(r.request(1_000L)) }
        assertFalse(r.request(1_500L))
        assertTrue(r.request(2_000L))                                        
        repeat(100) { assertTrue(r.send(10_000L + it)) }
        assertFalse(r.send(30_000L))
        assertTrue(r.send(70_000L))
    }
}
