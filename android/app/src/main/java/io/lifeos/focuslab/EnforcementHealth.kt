package io.lifeos.focuslab

import android.os.SystemClock

/** Current fixed-code evidence, not usage history. Never stores a package name. */
object EnforcementHealth {
    var reason = "NOT_OBSERVED"
        private set
    private var sampled = -1L
    private var unlocked = false
    private var confirmed = false
    fun sample(screenReady: Boolean, known: Boolean) {
        sampled = SystemClock.elapsedRealtime(); unlocked = screenReady; confirmed = known
    }
    fun decision(code: String) { reason = code }
    fun state(active: Boolean, ready: Boolean): String = EnforcementHealthPolicy.state(
        active, ready, if (sampled < 0) Long.MAX_VALUE else SystemClock.elapsedRealtime() - sampled, unlocked, confirmed
    )
    fun reset() { sampled = -1; confirmed = false; reason = "SERVICE_DISCONNECTED" }
}
