package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class WindowRecoveryPolicyTest {
    @Test fun queuedOldWindowCannotEraseANewerFreshWindow() {
        assertTrue(WindowRecoveryPolicy.keepsNewerWindow(10000, 4000, 9500))
        assertFalse(WindowRecoveryPolicy.keepsNewerWindow(10000, 9500, 9500))
        assertFalse(WindowRecoveryPolicy.keepsNewerWindow(10000, 4000, 7000))
        assertFalse(WindowRecoveryPolicy.keepsNewerWindow(10000, 4000, 11000))
        assertFalse(WindowRecoveryPolicy.keepsNewerWindow(10000, 0, 9500))
    }
    private fun recover(active: Boolean = true, paused: Boolean = false, unlocked: Boolean = true,
        missing: Boolean = true, matches: Boolean = true, lost: Long = 10000, resumed: Long = 11000,
        now: Long = 11500) = WindowRecoveryPolicy.mayReconfirm(active, paused, unlocked, missing, matches, lost, resumed, now)
    @Test fun missingTargetWindowNeedsANewerFreshResumeOfThatSameTarget() {
        assertTrue(recover())
        assertFalse(recover(resumed = 9000))
        assertFalse(recover(resumed = 10000))
        assertFalse(recover(matches = false))
        assertFalse(recover(lost = 0))
    }
    @Test fun phoneControlWindowsLockPauseAndExpiryCannotBeOverridden() {
        assertFalse(recover(missing = false))
        assertFalse(recover(unlocked = false))
        assertFalse(recover(paused = true))
        assertFalse(recover(active = false))
    }
    @Test fun timePassingOrInteractionAloneDoesNotMakeAnOldResumeFresh() {
        assertFalse(recover(now = 14000))
        assertFalse(recover(now = 10500))
        assertFalse(recover(now = 11000))
    }
}
