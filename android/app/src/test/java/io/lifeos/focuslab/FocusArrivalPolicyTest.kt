package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class FocusArrivalPolicyTest {
    @Test fun taskBoundaryRequestsOnceAndNextTaskCanRequestAgain() {
        assertTrue(FocusArrivalPolicy.shouldRequest(true, false, true, true, "one", ""))
        assertFalse(FocusArrivalPolicy.shouldRequest(true, false, true, true, "one", "one"))
        assertTrue(FocusArrivalPolicy.shouldRequest(true, false, true, true, "two", "one"))
    }
    @Test fun lockedStartWaitsUntilUnlockAndKeepsOriginalTaskIdentity() {
        assertFalse(FocusArrivalPolicy.shouldRequest(true, false, false, true, "one", ""))
        assertTrue(FocusArrivalPolicy.shouldRequest(true, false, true, true, "one", ""))
    }
    @Test fun protectedOrUnknownWindowDoesNotRequestAndCanRetryWhenSafe() {
        assertFalse(FocusArrivalPolicy.shouldRequest(true, false, true, false, "one", ""))
        assertTrue(FocusArrivalPolicy.shouldRequest(true, false, true, true, "one", ""))
    }
    @Test fun pauseExpiredTaskAndUnknownKeyNeverLaunch() {
        assertFalse(FocusArrivalPolicy.shouldRequest(true, true, true, true, "one", ""))
        assertFalse(FocusArrivalPolicy.shouldRequest(false, false, true, true, "one", ""))
        assertFalse(FocusArrivalPolicy.shouldRequest(true, false, true, true, "", "old"))
    }
}
