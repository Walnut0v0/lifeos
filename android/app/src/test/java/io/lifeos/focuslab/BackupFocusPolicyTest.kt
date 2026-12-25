package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class BackupFocusPolicyTest {
    @Test fun onlyDisconnectedRecognitionWithAllPrerequisitesCanUseBackup() {
        fun allowed(status: RecognitionStatus, prepared: Boolean = true, usage: Boolean = true,
                    overlay: Boolean = true, notifications: Boolean = true, enabled: Boolean = true) =
            BackupFocusPolicy.eligible(status, prepared, usage, overlay, notifications, enabled)
        val missing = RecognitionStatus.DISABLED
        assertTrue(allowed(missing))
        assertTrue(allowed(RecognitionStatus.RECONNECTING))
        assertFalse(allowed(RecognitionStatus.READY))
        assertFalse(allowed(RecognitionStatus.UNKNOWN))
        assertFalse(allowed(missing, prepared = false))
        assertFalse(allowed(missing, usage = false))
        assertFalse(allowed(missing, overlay = false))
        assertFalse(allowed(missing, notifications = false))
        assertFalse(allowed(missing, enabled = false))
    }

    @Test fun freshResumeIsRequiredForFirstCoverAndProtectedWindowsAlwaysWin() {
        fun cover(active: Boolean = true, paused: Boolean = false, safe: Boolean = true,
                  ordinary: Boolean = true, restricted: Boolean = true, resumeAt: Long = 9000,
                  continuous: Boolean = false) =
            BackupFocusPolicy.mayCover(active, paused, safe, ordinary, restricted, resumeAt, 10000, continuous)
        assertTrue(cover())
        assertFalse(cover(resumeAt = 4000))
        assertTrue(cover(resumeAt = 4000, continuous = true))
        assertFalse(cover(resumeAt = 0, continuous = true))
        assertFalse(cover(resumeAt = 10001))
        assertFalse(cover(active = false))
        assertFalse(cover(paused = true))
        assertFalse(cover(safe = false))
        assertFalse(cover(ordinary = false))
        assertFalse(cover(restricted = false))
    }
}
