package io.lifeos.focuslab

data class PauseState(val used: Long = 0, val reserved: Long = 0, val began: Long = 0, val boot: Int = -1) {
    fun remaining(now: Long, currentBoot: Int) = if (boot >= 0 && currentBoot == boot) (began + reserved - now).coerceIn(0, reserved) else 0
    fun consumed(now: Long, currentBoot: Int) =
        (used + reserved - remaining(now, currentBoot)).coerceIn(0, FocusBudgetPolicy.MAX_TASK_PAUSE_LIMIT)
    fun reserve(duration: Long, now: Long, currentBoot: Int, limit: Long = FocusBudgetPolicy.PAUSE_LIMIT): PauseState? {
        if (currentBoot < 0 || remaining(now, currentBoot) > 0) return null
        val spent = consumed(now, currentBoot)
        val grant = minOf(duration, limit.coerceIn(0, FocusBudgetPolicy.MAX_TASK_PAUSE_LIMIT) - spent)
        return if (grant > 0) PauseState(spent, grant, now, currentBoot) else null
    }
    fun resume(now: Long, currentBoot: Int) = copy(used = consumed(now, currentBoot), reserved = 0)
}

object FocusBudgetPolicy {
    const val DEFAULT_PAUSE_SECONDS = 180
    const val MAX_TASK_PAUSE_SECONDS = 600
    const val PAUSE_LIMIT = DEFAULT_PAUSE_SECONDS * 1000L
    const val MAX_TASK_PAUSE_LIMIT = MAX_TASK_PAUSE_SECONDS * 1000L
    const val EXIT_LIMIT = 3
    fun reasonLength(text: String): Int = text.codePoints().filter { !Character.isWhitespace(it) && !Character.isSpaceChar(it) }.count().toInt()
    fun acceptsManualHandoff(manual: Boolean, token: String, requestedToken: String, revision: Long, requestedRevision: Long, valid: Boolean, currentFocus: Boolean) =
        manual && token.isNotBlank() && token == requestedToken && requestedRevision >= 0 && revision > requestedRevision && valid && !currentFocus
    fun monthAllowed(current: String, latest: String) = current >= latest
    fun canExit(text: String, used: Int) = reasonLength(text) > 100 && used in 0 until EXIT_LIMIT
    fun extendedEnd(start: Long, end: Long, extension: Long, nextStart: Long?, validUntil: Long,
                    limit: Long = PAUSE_LIMIT): Long =
        minOf(end + extension.coerceIn(0, limit), nextStart ?: Long.MAX_VALUE, validUntil, start + ScheduleEngine.MAX_TASK)
}
