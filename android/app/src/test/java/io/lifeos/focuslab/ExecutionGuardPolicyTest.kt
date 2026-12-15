package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class ExecutionGuardPolicyTest {
    @Test fun onlyConfirmedMissingGrantsRequestABanner() {
        assertEquals(setOf(RecognitionStatus.DISABLED, RecognitionStatus.USAGE_MISSING),
            RecognitionStatus.values().filter { it.needsReminder(1000, false) }.toSet())
    }
    @Test fun neverRequestABannerForAnExpiredOrRunningSession() {
        for (status in RecognitionStatus.values()) {
            assertFalse(status.needsReminder(0, false))
            assertFalse(status.needsReminder(-1000, false))
            assertFalse(status.needsReminder(1000, true))
        }
    }
    @Test fun pauseEndCanMoveTheNextCheckEarlierOnly() {
        assertTrue(ExecutionGuardPolicy.pauseNeedsEarlierCheck(5000, 31000, 1000))
        assertFalse(ExecutionGuardPolicy.pauseNeedsEarlierCheck(4000, 6000, 2000))
        assertFalse(ExecutionGuardPolicy.pauseNeedsEarlierCheck(9000, 6000, 2000))
        assertFalse(ExecutionGuardPolicy.pauseNeedsEarlierCheck(0, 6000, 2000))
        assertFalse(ExecutionGuardPolicy.pauseNeedsEarlierCheck(500, 1000, 2000))
    }
    @Test fun pauseNeverExtendsSessionOrEnablesChecksWithoutPermission() {
        assertEquals(5000L, ExecutionGuardPolicy.delay(true, true, true, true, 90000, 5000))
        assertEquals(2000L, ExecutionGuardPolicy.delay(true, true, true, true, 2000, 5000))
        assertEquals(30000L, ExecutionGuardPolicy.delay(true, true, true, true, 60000, 55000))
        assertNull(ExecutionGuardPolicy.delay(true, true, false, true, 90000, 5000))
        assertNull(ExecutionGuardPolicy.delay(true, true, true, false, 90000, 5000))
    }
    @Test fun disconnectDoesNotImplyRevocation() {
        assertEquals(RecognitionStatus.RECONNECTING, RecognitionStatus.resolve(false, true, false, false))
        assertEquals(RecognitionStatus.DISABLED, RecognitionStatus.resolve(false, false, true, true))
        assertEquals(RecognitionStatus.UNKNOWN, RecognitionStatus.resolve(false, null, true, true))
    }
    @Test fun rebindStillNeedsUsageAndPreparedApps() {
        assertEquals(RecognitionStatus.USAGE_MISSING, RecognitionStatus.resolve(true, null, false, true))
        assertEquals(RecognitionStatus.PREPARING, RecognitionStatus.resolve(true, null, true, false))
        assertEquals(RecognitionStatus.READY, RecognitionStatus.resolve(true, null, true, true))
    }
    @Test fun boundedByTheRealSessionEnd() {
        assertEquals(30000L, ExecutionGuardPolicy.delay(true, true, true, true, 100000))
        assertEquals(1200L, ExecutionGuardPolicy.delay(true, true, true, true, 1200))
        assertNull(ExecutionGuardPolicy.delay(true, true, true, true, 0))
    }
    @Test fun noAlarmForExpiryLabOrMissingAuthorization() {
        assertNull(ExecutionGuardPolicy.delay(false, true, true, true, 1000))
        assertNull(ExecutionGuardPolicy.delay(true, false, true, true, 1000))
        assertNull(ExecutionGuardPolicy.delay(true, true, false, true, 1000))
        assertNull(ExecutionGuardPolicy.delay(true, true, true, false, 1000))
    }
    @Test fun healthyTicksDoNotPushBackTheSystemDeadline() {
        assertTrue(ExecutionGuardPolicy.shouldSchedule(true, 31000, 1000))
        assertTrue(ExecutionGuardPolicy.shouldSchedule(false, 0, 1000))
        assertFalse(ExecutionGuardPolicy.shouldSchedule(false, 31000, 30000))
        assertFalse(ExecutionGuardPolicy.shouldSchedule(false, 31000, 32000))
        assertTrue(ExecutionGuardPolicy.shouldSchedule(false, 31000, 92000))
    }
}
