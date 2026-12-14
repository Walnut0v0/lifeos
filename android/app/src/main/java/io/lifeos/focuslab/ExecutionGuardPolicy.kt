package io.lifeos.focuslab

object ExecutionGuardPolicy {
    const val INTERVAL = 30_000L
    fun delay(active: Boolean, whitelist: Boolean, connected: Boolean, usage: Boolean, remaining: Long, pauseLeft: Long = 0): Long? =
        if (active && whitelist && connected && usage && remaining > 0)
            minOf(INTERVAL, remaining, pauseLeft.takeIf { it > 0 } ?: INTERVAL) else null
    fun shouldSchedule(changed: Boolean, due: Long, now: Long) = changed || due == 0L || now - due > INTERVAL * 2
    fun pauseNeedsEarlierCheck(pauseLeft: Long, due: Long, now: Long) =
        pauseLeft > 0 && due > now && due - now > pauseLeft
}
