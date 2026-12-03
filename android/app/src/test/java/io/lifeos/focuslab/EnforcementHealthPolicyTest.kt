package io.lifeos.focuslab

import org.junit.Assert.assertEquals
import org.junit.Test

class EnforcementHealthPolicyTest {
    @Test fun activeNeedsFreshIndependentEvidence() {
        assertEquals("active", EnforcementHealthPolicy.state(true, true, 100, true, true))
        assertEquals("degraded", EnforcementHealthPolicy.state(true, true, 100, true, false))
        assertEquals("degraded", EnforcementHealthPolicy.state(true, false, 100, true, true))
        assertEquals("unknown", EnforcementHealthPolicy.state(true, true, 2001, true, true))
        assertEquals("unknown", EnforcementHealthPolicy.state(true, true, -1, true, true))
    }
    @Test fun lockedIsUnknownRatherThanFailureAndInactiveIsFree() {
        assertEquals("unknown", EnforcementHealthPolicy.state(true, true, 0, false, false))
        assertEquals("free", EnforcementHealthPolicy.state(false, false, 999999, false, false))
    }
}
