package io.lifeos.focuslab

object ExecutionGuardPolicy {
    const val INTERVAL = 30_000L
    fun delay(active: Boolean, whitelist: Boolean, connected: Boolean, usage: Boolean, remaining: Long): Long? =
        if (active && whitelist && connected && usage && remaining > 0) minOf(INTERVAL, remaining) else null
    fun shouldSchedule(changed: Boolean, due: Long, now: Long) = changed || due == 0L || now - due > INTERVAL * 2
}
