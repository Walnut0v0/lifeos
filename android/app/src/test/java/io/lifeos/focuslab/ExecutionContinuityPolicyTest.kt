package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class ExecutionContinuityPolicyTest {
    @Test fun delayedAndFuturePacketsCannotAuthorizePresentEnforcement() {
        assertTrue(ExecutionContinuityPolicy.freshWindow(10000, 9950, 9900))
        assertTrue(ExecutionContinuityPolicy.freshWindow(10000, 8000, 7000))
        assertFalse(ExecutionContinuityPolicy.freshWindow(10000, 7999, 7000))
        assertFalse(ExecutionContinuityPolicy.freshWindow(10000, 0, 0))
        assertFalse(ExecutionContinuityPolicy.freshWindow(10000, 10001, 0))
    }
    @Test fun oldWindowCannotReplaceNewerAcceptedEvidence() {
        assertFalse(ExecutionContinuityPolicy.freshWindow(10000, 9500, 9900))
        assertTrue(ExecutionContinuityPolicy.freshWindow(10000, 9950, 9900))
        // The observed multi-minute backlog is rejected even if the same target still has a session.
        assertFalse(ExecutionContinuityPolicy.freshWindow(300000, 60000, 0))
    }
    @Test fun foregroundWorkEndsOnExpiryDisconnectOrRevocation() {
        assertTrue(ExecutionContinuityPolicy.needsForeground(true, true, true, true))
        assertFalse(ExecutionContinuityPolicy.needsForeground(false, true, true, true))
        assertFalse(ExecutionContinuityPolicy.needsForeground(true, false, true, true))
        assertFalse(ExecutionContinuityPolicy.needsForeground(true, true, false, true))
        assertFalse(ExecutionContinuityPolicy.needsForeground(true, true, true, false))
    }
    @Test fun foregroundStartFailuresAreBoundedAndBackedOff() {
        assertTrue(ExecutionContinuityPolicy.mayStartForeground(0, 100, 0))
        assertFalse(ExecutionContinuityPolicy.mayStartForeground(1, 100, 60100))
        assertTrue(ExecutionContinuityPolicy.mayStartForeground(1, 60100, 60100))
        assertFalse(ExecutionContinuityPolicy.mayStartForeground(2, 999999, 0))
    }
    @Test fun awakeGapUsesUptimeSoDeepSleepAloneDoesNotProveExecutionStall() {
        assertFalse(ExecutionContinuityPolicy.awakeGap(0, 100000))
        assertFalse(ExecutionContinuityPolicy.awakeGap(1000, 1100))
        assertFalse(ExecutionContinuityPolicy.awakeGap(1000, 1000))
        assertTrue(ExecutionContinuityPolicy.awakeGap(1000, 5001))
    }
    @Test fun ordinaryWindowFloodCannotEvictCriticalJournalByBeingRecorded() {
        repeat(1000) { assertFalse(ExecutionContinuityPolicy.journalCode("WINDOW_TARGET_FULL_OPEN")) }
        assertFalse(ExecutionContinuityPolicy.journalCode("OVERLAY_SELF_WINDOW_IGNORED"))
        assertFalse(ExecutionContinuityPolicy.journalCode("PRIVATE_TITLE_中文"))
        assertTrue(ExecutionContinuityPolicy.journalCode("SERVICE_UNBOUND"))
        assertTrue(ExecutionContinuityPolicy.journalCode("EVENT_FAULT"))
        assertTrue(ExecutionContinuityPolicy.journalCode("EXECUTION_AWAKE_GAP"))
        assertTrue(ExecutionContinuityPolicy.journalCode("LATE_WINDOW_DROPPED"))
    }
}
