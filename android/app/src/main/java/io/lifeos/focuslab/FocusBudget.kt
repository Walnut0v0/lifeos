package io.lifeos.focuslab

import android.content.Context
import android.os.SystemClock
import java.time.LocalDate

/** Only pause metadata and quota receipts are persisted. Never stores the reason text. */
class FocusBudget(context: Context) {
    private val prefs = context.getSharedPreferences("focus_budget", Context.MODE_PRIVATE)
    private val boot = LabStore(context).boot()
    companion object { private val lock = Any() }
    private fun same(key: String) = prefs.getString("pause_key", "") == key
    fun extension(key: String): Long = if (same(key))
        (prefs.getLong("used", 0) + prefs.getLong("reserved", 0)).coerceIn(0, FocusBudgetPolicy.MAX_TASK_PAUSE_LIMIT) else 0
    private fun state(key: String) = if (!same(key)) PauseState() else PauseState(
        prefs.getLong("used", 0), prefs.getLong("reserved", 0), prefs.getLong("began", 0), prefs.getInt("boot", -1))
    fun pauseRemaining(key: String, now: Long = SystemClock.elapsedRealtime()) = state(key).remaining(now, boot)
    fun used(key: String) = state(key).consumed(SystemClock.elapsedRealtime(), boot)
    fun remaining(key: String, limit: Long = FocusBudgetPolicy.PAUSE_LIMIT) = (limit - used(key)).coerceAtLeast(0)
    private fun save(key: String, state: PauseState) = prefs.edit().putString("pause_key", key)
        .putLong("used", state.used).putLong("reserved", state.reserved).putLong("began", state.began).putInt("boot", state.boot).commit()
    fun pause(key: String, duration: Long, limit: Long = FocusBudgetPolicy.PAUSE_LIMIT): Boolean = synchronized(lock) {
        val next = state(key).reserve(duration, SystemClock.elapsedRealtime(), boot, limit) ?: return@synchronized false
        save(key, next)
    }
    fun resume(key: String) = synchronized(lock) {
        if (same(key)) save(key, state(key).resume(SystemClock.elapsedRealtime(), boot))
        Unit
    }
    private fun month() = LocalDate.now().toString().take(7)
    fun exitsRemaining(): Int = synchronized(lock) {
        val month = month()
        if (!FocusBudgetPolicy.monthAllowed(month, prefs.getString("latest_month", "").orEmpty())) 0
        else (FocusBudgetPolicy.EXIT_LIMIT - prefs.getInt("exits_$month", 0)).coerceAtLeast(0)
    }
    fun approveExit(token: String, reason: String): Boolean = synchronized(lock) {
        if (token.isBlank()) return@synchronized false
        val month = month()
        // Idempotent retry if quota was committed immediately before an interrupted stop.
        val receipts = prefs.getStringSet("receipts_$month", emptySet())!!.toSet()
        if (token in receipts) return@synchronized true
        if (!FocusBudgetPolicy.monthAllowed(month, prefs.getString("latest_month", "").orEmpty())) return@synchronized false
        val count = prefs.getInt("exits_$month", 0)
        if (!FocusBudgetPolicy.canExit(reason, count)) return@synchronized false
        val edit = prefs.edit().putInt("exits_$month", count + 1).putString("latest_month", month)
            .putStringSet("receipts_$month", receipts + token)
        val oldest = LocalDate.now().minusMonths(12).toString().take(7)
        prefs.all.keys.filter { (it.startsWith("exits_") || it.startsWith("receipts_")) && it.substringAfter('_') < oldest }.forEach { edit.remove(it) }
        edit.commit()
    }
}
