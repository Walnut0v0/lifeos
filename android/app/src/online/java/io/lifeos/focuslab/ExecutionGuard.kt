package io.lifeos.focuslab

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/** A system-held, non-wakeup check, bounded by the current authorized focus session. */
object ExecutionGuard {
    private var key = ""
    private var due = 0L
    private var failures = 0
    private var initialized = false
    private var lastCheck = 0L
    private const val REQUEST = 9411
    private fun intent(context: Context) = Intent(context, ExecutionGuardReceiver::class.java)
        .setAction("io.lifeos.focuslab.EXECUTION_GUARD").addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
    fun cancel(context: Context) {
        if (initialized && key.isEmpty() && due == 0L) return
        val pending = PendingIntent.getBroadcast(context, REQUEST, intent(context), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if (pending != null) context.getSystemService(AlarmManager::class.java).cancel(pending)
        key = ""; due = 0; lastCheck = 0; initialized = true
    }
    fun update(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (initialized && lastCheck > 0 && now - lastCheck in 0..999) return
        lastCheck = now
        val store = LabStore(context)
        val pauseLeft = FocusBudget(context).pauseRemaining(store.focusKey, now)
        val delay = ExecutionGuardPolicy.delay(store.phase() == Phase.ACTIVE, store.isWhitelistSession,
            FocusAccessibilityService.live != null, usageGranted(context), store.remainingMillis(), pauseLeft)
        if (delay == null) { if (!initialized || key.isNotEmpty()) cancel(context); return }
        val signature = store.exitToken + ":" + store.session()?.end + ":" + store.exact()
        val changed = signature != key
        if (changed) failures = 0
        val earlier = ExecutionGuardPolicy.pauseNeedsEarlierCheck(pauseLeft, due, now)
        if (failures >= 2 || (!earlier && !ExecutionGuardPolicy.shouldSchedule(changed, due, now))) return
        key = signature; initialized = true
        val next = now + delay
        val pending = PendingIntent.getBroadcast(context, REQUEST, intent(context)
            .putExtra("session", store.exitToken).putExtra("due", next), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            val alarms = context.getSystemService(AlarmManager::class.java)
            // Delivers when the device is awake; never wakes the CPU/screen from sleep.
            if (store.exact()) alarms.setExact(AlarmManager.ELAPSED_REALTIME, next, pending)
            else alarms.set(AlarmManager.ELAPSED_REALTIME, next, pending)
            due = next
            if (changed) RuntimeJournal.record(context, if (store.exact()) "GUARD_ARMED" else "GUARD_ARMED_INEXACT")
        } catch (_: Exception) {
            failures++; due = now
            RuntimeJournal.record(context, "GUARD_SCHEDULE_UNAVAILABLE")
        }
    }
    fun received() { due = 0; lastCheck = 0 }
    fun snapshot() = org.json.JSONObject().put("scheduled", due > 0).put("due_in_ms", (due - SystemClock.elapsedRealtime()).coerceAtLeast(0))
        .put("schedule_failures", failures)
}

class ExecutionGuardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = LabStore(context)
        if (store.session() == null) return
        if (intent.getStringExtra("session") != store.exitToken) return
        if (!store.isWhitelistSession || store.phase() != Phase.ACTIVE) {
            ExecutionGuard.cancel(context); return
        }
        if (FocusAccessibilityService.live == null || !usageGranted(context)) {
            ExecutionGuard.cancel(context)
            // One status refresh only. Android owns binding and the user's permission switches.
            if (store.session()?.planned == true) PlanRuntime.reconcile(context)
            return
        }
        ExecutionGuard.received()
        RuntimeJournal.record(context, "GUARD_ALARM_RECEIVED", (SystemClock.elapsedRealtime() - intent.getLongExtra("due", SystemClock.elapsedRealtime())).coerceAtLeast(0))
        try {
            // Original absolute plan, suppression and permission checks remain authoritative.
            PlanRuntime.reconcile(context)
            FocusAccessibilityService.live?.reconcile()
            ExecutionGuard.update(context)
        } catch (_: Exception) { store.stop("GUARD_FAULT"); ExecutionGuard.cancel(context) }
    }
}
