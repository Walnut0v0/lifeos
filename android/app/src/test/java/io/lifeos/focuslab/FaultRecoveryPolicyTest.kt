package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class FaultRecoveryPolicyTest {
    @Test fun retriesAreBoundedAndRequireFreshHealth() {
        assertTrue(FaultRecoveryPolicy.mayRetry(1)); assertTrue(FaultRecoveryPolicy.mayRetry(2))
        assertFalse(FaultRecoveryPolicy.mayRetry(3)); assertFalse(FaultRecoveryPolicy.mayRetry(0))
        assertFalse(FaultRecoveryPolicy.ready(99, 100, true))
        assertFalse(FaultRecoveryPolicy.ready(100, 100, false))
        assertTrue(FaultRecoveryPolicy.ready(100, 100, true))
    }
    @Test fun userExitAndSeriousFaultNeverAutoRecover() {
        assertTrue(FaultRecoveryPolicy.recoverable("EVENT_FAULT"))
        for (code in listOf("REASON_APPROVED_EXIT", "WHITELIST_EMERGENCY_STOP", "WHITELIST_CONFIRMED_EXIT", "USER_STOP", "LOOP_GUARD_STOP", "SERVICE_FAULT", "PLAN_RUNTIME_FAULT")) {
            assertFalse(FaultRecoveryPolicy.recoverable(code))
            assertTrue(PlanStopPolicy.suppresses(code, true))
        }
    }
}
