package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class OwnOverlayWindowPolicyTest {
    @Test fun ownWindowMayBeAttributedToAnotherPackage() {
        assertTrue(OwnOverlayWindowPolicy.matches(true, 17, 17, false))
        assertFalse(OwnOverlayWindowPolicy.matches(true, -1, 17, false))
    }
    @Test fun otherWindowsAndDetachedOrOldOverlayIdsNeverMatch() {
        assertFalse(OwnOverlayWindowPolicy.matches(true, 18, 17, false))
        assertFalse(OwnOverlayWindowPolicy.matches(false, 17, 17, true))
        assertFalse(OwnOverlayWindowPolicy.matches(true, 18, 17, true))
    }
    @Test fun missingIdsOnlyPermitTheSelfPackageFallback() {
        assertTrue(OwnOverlayWindowPolicy.matches(true, -1, 17, true))
        assertTrue(OwnOverlayWindowPolicy.matches(true, 17, -1, true))
        assertFalse(OwnOverlayWindowPolicy.matches(true, -1, -1, false))
    }
}
