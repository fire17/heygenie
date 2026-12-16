package com.fire17.genie

                                                                               
internal data class SetupConnectionState(
    val link: Boolean,
    val durableVoice: Boolean,
    val configured: Boolean,
    val proxyVoice: Boolean,
) {
                                                                                               
    val paired: Boolean get() = link || durableVoice || configured

    val voiceLabel: String get() = when {
        proxyVoice -> "מפתח קול APIPlan שמור"
        durableVoice -> "מפתח קול מהמק שמור"
        else -> "לא שמור מפתח קול"
    }

    val linkLabel: String get() = if (link) "קישור למק: מחובר" else "קישור למק: אין חיבור כרגע"
}
