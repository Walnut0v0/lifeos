package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class LauncherRecoveryPolicyTest {
    @Test fun delayedUsageResumeForNearbyFullTargetSurvivesLauncherEcho() {
        // Returned target has a resume recorded before the trailing partial launcher event.
        val resume = 10_000L
        val targetWindow = 10_120L
        val launcher = 10_400L
        assertTrue(LauncherRecoveryPolicy.recentTargetResume(9_900, targetWindow, launcher, resume))
        assertTrue(LauncherRecoveryPolicy.mayRestore(launcher, 9_900, targetWindow, true, true, resume, 11_000))
        assertFalse(LauncherRecoveryPolicy.mayRestore(launcher, 9_900, targetWindow, true, true, resume, 10_500))
    }

    @Test fun actualFullLauncherOrAlreadyKnownCandidateNeedsNewResume() {
        assertFalse(LauncherRecoveryPolicy.mayRestore(10_400, 9_900, 10_120, false, true, 10_000, 11_000))
        assertTrue(LauncherRecoveryPolicy.mayRestore(10_400, 9_900, 0, false, true, 10_700, 11_000))
        assertFalse(LauncherRecoveryPolicy.mayRestore(10_400, 9_900, 0, false, true, 10_700, 10_750))
    }

    @Test fun returnAlreadyPresentInCacheStillHasNewEvidenceComparedWithTheFullLauncher() {
        // Relative times reproduce the second observed failure. The usage resume was
        // 80 ms after the full launcher and 95 ms before the full target window.
        assertTrue(LauncherRecoveryPolicy.recentTargetResume(10000, 10175, 10450, 10080))
        assertFalse(LauncherRecoveryPolicy.recentTargetResume(10000, 10175, 10450, 9999))
        assertFalse(LauncherRecoveryPolicy.recentTargetResume(0, 10175, 10450, 10080))
        assertFalse(LauncherRecoveryPolicy.recentTargetResume(10000, 10175, 10450, 10451))
    }

    @Test fun oldMismatchedOrMissingUsageEvidenceCannotRecreateOverlay() {
        assertFalse(LauncherRecoveryPolicy.mayRestore(10_400, 9_900, 10_120, true, false, 10_600, 11_000))
        assertFalse(LauncherRecoveryPolicy.mayRestore(10_400, 9_900, 10_120, true, true, 0, 11_000))
        assertFalse(LauncherRecoveryPolicy.mayRestore(10_400, 9_900, 10_120, true, true, 8_000, 11_000))
        assertFalse(LauncherRecoveryPolicy.mayRestore(10_400, 9_900, 8_000, true, true, 10_000, 11_000))
        assertFalse(LauncherRecoveryPolicy.mayRestore(10_400, 9_900, 10_120, true, true, 10_000, 13_000))
        assertFalse(LauncherRecoveryPolicy.mayRestore(10_400, 9_900, 10_120, true, true, 15_500, 15_800))
    }
}
