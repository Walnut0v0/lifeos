package io.lifeos.focuslab

object BackupFocusPolicy {
    fun eligible(status: RecognitionStatus, prepared: Boolean, usage: Boolean, overlay: Boolean,
                 notifications: Boolean, enabled: Boolean): Boolean =
        enabled && prepared && usage && overlay && notifications &&
            status in setOf(RecognitionStatus.DISABLED, RecognitionStatus.RECONNECTING)

    fun mayCover(active: Boolean, paused: Boolean, safeScreen: Boolean, ordinary: Boolean,
                 restricted: Boolean, resumeAt: Long, now: Long, continuous: Boolean): Boolean =
        active && !paused && safeScreen && ordinary && restricted && resumeAt > 0 &&
            now >= resumeAt && (continuous || now - resumeAt <= 5000)
}
