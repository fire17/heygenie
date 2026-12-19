package com.fire17.genie

                                                                                    
internal object HaloPolicy {
    const val PAGE_URL = "file:///android_asset/halo/ring.html"
    const val SCRIPT_URL = "file:///android_asset/halo/ringux.js"
    enum class Action { SHOW, HIDE, STATUS }
    data class Parsed(val action: Action? = null, val reason: String? = null)
    data class State(val attached: Boolean, val visible: Boolean, val ready: Boolean, val requested: Boolean = attached) {
        val shown: Boolean get() = attached && visible && ready
        val pending: Boolean get() = requested && !ready
    }

    fun parse(fields: Map<String, Any?>): Parsed {
        if (fields.keys.any { it !in setOf("cmd", "action") }) return Parsed(reason = "unknown_field")
        if (fields["cmd"] != "halo") return Parsed(reason = "invalid_command")
        if (!fields.containsKey("action")) return Parsed(Action.STATUS)
        val action = fields["action"] as? String ?: return Parsed(reason = "invalid_action_type")
        return when (action) {
            "show" -> Parsed(Action.SHOW)
            "hide" -> Parsed(Action.HIDE)
            "status" -> Parsed(Action.STATUS)
            else -> Parsed(reason = "invalid_action")
        }
    }

    fun assetAllowed(url: String): Boolean = url == PAGE_URL || url == SCRIPT_URL

                                                                                         
    fun opacity(sdk: Int, systemMaximum: Float?): Float? {
        if (sdk < 31) return 0.7f
        val max = systemMaximum ?: return null
        if (!max.isFinite() || max <= 0f || max > 1f) return null
        return minOf(0.7f, max - 0.05f).takeIf { it > 0f && it < max }
    }
}
