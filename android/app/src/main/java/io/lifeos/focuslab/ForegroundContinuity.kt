package io.lifeos.focuslab

/** A single current-app candidate, never a history. Gaps or wall-clock changes discard evidence. */
class ForegroundContinuity {
    private var state = ResumedAppState()
    private var wall = 0L
    private var elapsed = 0L
    var settingsActivity: String? = null
        private set
    private var resumedAt = 0L
    private var interactedAt = 0L
    fun confirmedAt(packageName: String) = if (candidate == packageName) maxOf(resumedAt, interactedAt) else 0
    fun resumedAt(packageName: String) = if (candidate == packageName) resumedAt else 0
    val candidate: String? get() = state.candidate
    fun cached(nowElapsed: Long) = elapsed != 0L && nowElapsed >= elapsed && nowElapsed - elapsed < 1000
    fun begin(nowWall: Long, nowElapsed: Long): Long {
        if (wall == 0L || nowWall < wall || nowElapsed < elapsed || nowElapsed - elapsed > 5000 || nowWall - wall > 5000) {
            state = ResumedAppState(); settingsActivity = null; resumedAt = 0; interactedAt = 0; wall = nowWall - 5000
        }
        return (wall - 500).coerceAtLeast(nowWall - 5500)
    }
    fun resumed(packageName: String, at: Long = 0, activity: String? = null) {
        if (candidate != packageName) { resumedAt = 0; interactedAt = 0 }
        settingsActivity = activity
        state.resumed(packageName); resumedAt = maxOf(resumedAt, at)
    }
    fun interacted(packageName: String, at: Long) { if (candidate == packageName && at >= resumedAt) interactedAt = maxOf(interactedAt, at) }
    fun paused(packageName: String) {
        if (candidate == packageName) { settingsActivity = null; resumedAt = 0; interactedAt = 0 }
        state.paused(packageName)
    }
    fun reset() { state = ResumedAppState(); settingsActivity = null; resumedAt = 0; interactedAt = 0; wall = 0; elapsed = 0 }
    fun finish(nowWall: Long, nowElapsed: Long) { wall = nowWall; elapsed = nowElapsed }
}
