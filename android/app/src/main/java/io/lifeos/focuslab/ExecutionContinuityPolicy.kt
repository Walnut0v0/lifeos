package io.lifeos.focuslab

object ExecutionContinuityPolicy {
    const val WINDOW_MAX_AGE = 2000L
    const val PULSE_MAX_GAP = 3000L
    const val JOURNAL_LIMIT = 2048
    const val JOURNAL_RETENTION = 48 * 60 * 60_000L
    fun freshWindow(now: Long, event: Long, latest: Long) = event > 0 && event <= now && now - event <= WINDOW_MAX_AGE && event >= latest
    fun needsForeground(active: Boolean, whitelist: Boolean, connected: Boolean, usage: Boolean) = active && whitelist && connected && usage
    fun mayStartForeground(failures: Int, now: Long, due: Long) = failures in 0..1 && now >= due
    fun awakeGap(previous: Long, current: Long) = previous > 0 && current - previous > PULSE_MAX_GAP
    fun journalCode(code: String) = code.matches(Regex("[A-Z][A-Z0-9_]{1,63}")) &&
        !code.startsWith("WINDOW_") && !code.startsWith("ASSIST_") && code !in setOf("OVERLAY_SELF_WINDOW_IGNORED", "BLOCK_ATTEMPT", "OVERLAY_ATTACHED", "OVERLAY_REMOVED", "LAUNCHER_AUXILIARY_EVENT_TARGET_STILL_RESUMED")
}
