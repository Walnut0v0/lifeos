package io.lifeos.focuslab

import android.app.*
import android.content.Context
import android.content.Intent

/** Status of the user's opted-in automatic execution, independent of the timer notification. */
object PlanStatusNotice {
    private var previous: String? = null
    fun update(context: Context, armed: Boolean, active: Boolean, status: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val next = if (armed && !active) status else ""
        if (previous == next) return
        previous = next
        if (next.isEmpty()) { manager.cancel(2); return }
        manager.createNotificationChannel(NotificationChannel("plan_status", "自动计划运行状态", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        try {
            manager.notify(2, Notification.Builder(context, "plan_status")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("LifeOS 自动计划已开启").setContentText(status)
                .setOngoing(true).setOnlyAlertOnce(true).setAutoCancel(false).setContentIntent(open).build())
        } catch (_: SecurityException) { LabStore(context).log("STATUS_NOTIFICATION_UNAVAILABLE") }
    }
}
