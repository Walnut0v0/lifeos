package io.lifeos.focuslab

/** A launcher event can be a real task-switcher or a late notification of a completed return. */
object LauncherRecoveryPolicy {
    private const val RETURN_WINDOW = 1000L
    private const val FRESH_RESUME = 2000L
    private const val MAX_RECOVERY = 5000L

    fun recentTargetResume(homeAt: Long, windowAt: Long, launcherAt: Long, resumeAt: Long): Boolean =
        homeAt > 0 && homeAt < windowAt && resumeAt > homeAt && resumeAt <= launcherAt &&
        windowAt > 0 && launcherAt - windowAt in 0..RETURN_WINDOW &&
            resumeAt > 0 && resumeAt - windowAt in -RETURN_WINDOW..RETURN_WINDOW

    fun mayRestore(launcherAt: Long, homeAt: Long, targetWindowAt: Long, allowLateEvidence: Boolean,
                   targetMatches: Boolean, resumeAt: Long, now: Long): Boolean {
        if (!targetMatches || launcherAt <= 0 || now - launcherAt !in 0..MAX_RECOVERY) return false
        if (resumeAt <= 0 || now - resumeAt !in 0..FRESH_RESUME) return false
        // A resume observed after a real launcher transition is independent evidence.
        if (resumeAt > launcherAt) return now - resumeAt >= 200
        // The separate UsageStats sample was still on another app when we released the overlay.
        // Only allow the delayed sample from the nearby, previously confirmed full target window.
        return allowLateEvidence && now - launcherAt >= 250 &&
            recentTargetResume(homeAt, targetWindowAt, launcherAt, resumeAt)
    }
}
