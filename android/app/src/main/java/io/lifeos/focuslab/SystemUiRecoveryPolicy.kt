package io.lifeos.focuslab

object SystemUiRecoveryPolicy {
    fun mayReconfirm(systemUiPartial: Boolean, active: Boolean, paused: Boolean, unlocked: Boolean,
        sameKnownBlockedApp: Boolean, protectedAt: Long, confirmedAt: Long, now: Long): Boolean =
        systemUiPartial && active && !paused && unlocked && sameKnownBlockedApp && protectedAt > 0 &&
            confirmedAt > protectedAt && now >= confirmedAt && now - confirmedAt in 200..2000
}
