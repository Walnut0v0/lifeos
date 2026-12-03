package io.lifeos.focuslab

object FaultRecoveryPolicy {
    const val DELAY = 15_000L
    const val MAX_ATTEMPTS = 2
    fun recoverable(code: String) = code == "EVENT_FAULT" || code == "RETRY_FAULT"
    fun mayRetry(attempts: Int) = attempts in 1..MAX_ATTEMPTS
    fun ready(now: Long, due: Long, healthy: Boolean) = healthy && due > 0 && now >= due
}
