package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class SystemUiRecoveryPolicyTest {
    @Test fun transientSystemUiCanYieldToFreshTargetInteractionOrResume() {
        assertTrue(SystemUiRecoveryPolicy.mayReconfirm(true, true, false, true, true, 10000, 11000, 11500))
        assertFalse(SystemUiRecoveryPolicy.mayReconfirm(true, true, false, true, true, 10000, 9000, 11500))
        assertFalse(SystemUiRecoveryPolicy.mayReconfirm(true, true, false, true, true, 10000, 10000, 11500))
        assertFalse(SystemUiRecoveryPolicy.mayReconfirm(true, true, false, true, true, 10000, 11000, 14000))
    }
    @Test fun settingsFullSystemUiUnknownPauseLockAndExpiryStayReleased() {
        assertFalse(SystemUiRecoveryPolicy.mayReconfirm(false, true, false, true, true, 10000, 11000, 11500))
        assertFalse(SystemUiRecoveryPolicy.mayReconfirm(true, false, false, true, true, 10000, 11000, 11500))
        assertFalse(SystemUiRecoveryPolicy.mayReconfirm(true, true, true, true, true, 10000, 11000, 11500))
        assertFalse(SystemUiRecoveryPolicy.mayReconfirm(true, true, false, false, true, 10000, 11000, 11500))
        assertFalse(SystemUiRecoveryPolicy.mayReconfirm(true, true, false, true, false, 10000, 11000, 11500))
    }
    @Test fun backgroundInteractionCannotInventAResumedForegroundAndGapsDiscardEvidence() {
        val evidence = ForegroundContinuity()
        evidence.begin(10000, 1000); evidence.resumed("target", 9500); evidence.finish(10000, 1000)
        evidence.interacted("other", 10100); assertEquals(9500, evidence.confirmedAt("target"))
        evidence.interacted("target", 10200); assertEquals(10200, evidence.confirmedAt("target"))
        assertEquals(9500, evidence.resumedAt("target"))
        evidence.resumed("other", 10300); evidence.resumed("target", 10200)
        assertEquals(10200, evidence.confirmedAt("target"))
        evidence.paused("target"); assertEquals(0, evidence.confirmedAt("target"))
        evidence.resumed("target", 10300); evidence.begin(20000, 11000)
        assertNull(evidence.candidate); assertEquals(0, evidence.confirmedAt("target"))
    }
}
