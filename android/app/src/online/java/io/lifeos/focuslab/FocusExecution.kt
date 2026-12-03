package io.lifeos.focuslab

import android.app.Service
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock

/** The existing recognition service performs real, user-authorized focus work in foreground. */
object FocusExecution {
    private var key = ""
    private var retryAfter = 0L
    private var failureKey = ""
    private var failures = 0
    var status = "INACTIVE"
        private set
    fun update(service: FocusAccessibilityService, active: Boolean) {
        val store = LabStore(service)
        if (!ExecutionContinuityPolicy.needsForeground(active, store.isWhitelistSession, FocusAccessibilityService.live === service, usageGranted(service))) { end(service); return }
        val focusKey = store.focusKey
        if (failureKey != focusKey) { failureKey = focusKey; failures = 0; retryAfter = 0 }
        val next = focusKey + ":" + store.session()?.end + ":" + store.paused
        if (next == key || !ExecutionContinuityPolicy.mayStartForeground(failures, SystemClock.elapsedRealtime(), retryAfter)) return
        try {
            val notice = store.focusNotification()
            if (Build.VERSION.SDK_INT >= 34) service.startForeground(1, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else service.startForeground(1, notice)
            key = next; retryAfter = 0; status = "RUNNING"
            RuntimeJournal.record(service, "FOREGROUND_EXECUTION_STARTED")
        } catch (_: Exception) {
            failures++
            key = ""; retryAfter = SystemClock.elapsedRealtime() + 60_000; status = "UNAVAILABLE"
            RuntimeJournal.record(service, "FOREGROUND_EXECUTION_UNAVAILABLE")
        }
    }
    fun end(service: FocusAccessibilityService?) {
        if (service != null && status == "RUNNING") {
            try { service.stopForeground(Service.STOP_FOREGROUND_REMOVE) } catch (_: Exception) { }
            RuntimeJournal.record(service, "FOREGROUND_EXECUTION_ENDED")
        }
        key = ""; status = "INACTIVE"
    }
}
