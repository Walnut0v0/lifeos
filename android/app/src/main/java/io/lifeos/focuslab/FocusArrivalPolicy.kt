package io.lifeos.focuslab

object FocusArrivalPolicy {
    fun shouldRequest(active: Boolean, paused: Boolean, unlocked: Boolean, safeWindow: Boolean, key: String, attempted: String) =
        active && !paused && unlocked && safeWindow && key.isNotBlank() && key != attempted
}
