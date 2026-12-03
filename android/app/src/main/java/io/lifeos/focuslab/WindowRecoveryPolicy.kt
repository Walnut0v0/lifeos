package io.lifeos.focuslab

/** Old windows are hints only. Recovery requires a separate, newer, fresh resume. */
object WindowRecoveryPolicy {
    fun keepsNewerWindow(now: Long, event: Long, latest: Long): Boolean =
        event > 0 && event < latest && latest <= now && now - latest <= 2000

    fun mayReconfirm(active: Boolean, paused: Boolean, unlocked: Boolean, missingWindow: Boolean,
        sameKnownBlockedApp: Boolean, lostAt: Long, resumedAt: Long, now: Long): Boolean =
        active && !paused && unlocked && missingWindow && sameKnownBlockedApp && lostAt > 0 &&
            resumedAt > lostAt && now >= resumedAt && now - resumedAt in 200..2000
}
