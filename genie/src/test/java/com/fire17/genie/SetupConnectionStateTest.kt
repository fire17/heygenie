package com.fire17.genie

import org.junit.Assert.*
import org.junit.Test

class SetupConnectionStateTest {
    @Test fun noEvidenceIsNotPaired() {
        val state = SetupConnectionState(false, false, false, false)
        assertFalse(state.paired)
        assertEquals("לא שמור מפתח קול", state.voiceLabel)
    }

    @Test fun proxyVoiceIsNotALiveMacLinkOrPairing() {
        val state = SetupConnectionState(false, false, false, true)
        assertFalse(state.paired)
        assertEquals("מפתח קול APIPlan שמור", state.voiceLabel)
        assertEquals("קישור למק: אין חיבור כרגע", state.linkLabel)
    }

    @Test fun legacyPairingEvidenceStillWorks() {
        assertTrue(SetupConnectionState(true, false, false, false).paired)
        assertTrue(SetupConnectionState(false, true, false, false).paired)
        assertTrue(SetupConnectionState(false, false, true, false).paired)
        assertEquals("קישור למק: מחובר", SetupConnectionState(true, false, false, false).linkLabel)
    }

    @Test fun proxyVoiceTakesPrecedenceOverLegacyVoice() {
        assertEquals("מפתח קול APIPlan שמור", SetupConnectionState(false, true, false, true).voiceLabel)
        assertEquals("מפתח קול מהמק שמור", SetupConnectionState(false, true, false, false).voiceLabel)
    }
}
