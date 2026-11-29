package io.lifeos.focuslab

object EnforcementHealthPolicy {
    fun state(active: Boolean, ready: Boolean, age: Long, unlocked: Boolean, confirmed: Boolean): String = when {
        !active -> "free"
        !ready -> "degraded"
        age !in 0..2000 || !unlocked -> "unknown"
        confirmed -> "active"
        else -> "degraded"
    }
}
