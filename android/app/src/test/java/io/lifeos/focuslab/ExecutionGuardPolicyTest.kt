package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class ExecutionGuardPolicyTest {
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
