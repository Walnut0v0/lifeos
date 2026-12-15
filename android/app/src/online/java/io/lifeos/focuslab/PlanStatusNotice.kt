package io.lifeos.focuslab

import android.app.*
import android.content.Context
import android.content.Intent

/** Status of the user's opted-in automatic execution, independent of the timer notification. */
object PlanStatusNotice {
    private const val STATUS_ID = 2
    private const val REMINDER_ID = 942
    private const val STATUS = "plan_status"
    private const val REMINDER = "permission_recovery"
    private data class Posted(val text: String, val until: Long)
    private var previous: Posted? = null
    fun update(context: Context, armed: Boolean, active: Boolean, status: String,
               recognition: RecognitionStatus?, end: Long) {
        // Notification failures must never interrupt the schedule or cancel a valid session.
        try {
            publish(context, armed, active, status, recognition, end)
        } catch (_: RuntimeException) {
            RuntimeJournal.record(context, "STATUS_NOTIFICATION_UNAVAILABLE")
        }
    }
    private fun publish(context: Context, armed: Boolean, active: Boolean, status: String,
                        recognition: RecognitionStatus?, end: Long) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val remaining = end - System.currentTimeMillis()
        val unavailable = recognition != null && recognition != RecognitionStatus.READY
        val missing = recognition?.needsReminder(remaining, active) == true
        val next = Posted(if (armed && !active && (!unavailable || remaining > 0)) status else "",
            if (unavailable && !active) end else 0L)
        if (previous == next) return
        if (next.text.isEmpty() || !manager.areNotificationsEnabled()) {
            if (previous != null || next.text.isEmpty()) {
                manager.cancel(STATUS_ID)
                manager.cancel(REMINDER_ID)
            }
            previous = next.takeIf { it.text.isEmpty() }
            return
        }
        manager.createNotificationChannel(NotificationChannel(STATUS, "自动计划运行状态", NotificationManager.IMPORTANCE_LOW))
        val alert = missing && manager.getNotificationChannel(STATUS)?.importance != NotificationManager.IMPORTANCE_NONE
        if (alert) manager.createNotificationChannel(NotificationChannel(REMINDER, "专注权限恢复提醒", NotificationManager.IMPORTANCE_HIGH))
        val intent = Intent(context, MainActivity::class.java)
        if (alert) intent.putExtra("review_permissions", true)
        val id = if (alert) REMINDER_ID else STATUS_ID
        val open = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE)
        val title = when {
            alert -> "专注未生效，点此恢复权限"
            unavailable -> "LifeOS 暂未拦截"
            else -> "LifeOS 自动计划已开启"
        }
        val notice = Notification.Builder(context, if (alert) REMINDER else STATUS)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title).setContentText(status)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(!alert).setOnlyAlertOnce(true).setAutoCancel(alert).setContentIntent(open)
        if (unavailable) notice.setTimeoutAfter(remaining)
        manager.cancel(if (alert) STATUS_ID else REMINDER_ID)
        manager.notify(id, notice.build())
        previous = next
    }
}
