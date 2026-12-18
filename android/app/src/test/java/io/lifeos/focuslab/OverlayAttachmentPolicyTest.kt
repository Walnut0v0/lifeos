package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class OverlayAttachmentPolicyTest {
    @Test fun requestIsNotTreatedAsDetachedBeforeFirstTraversal() {
        assertFalse(OverlayAttachmentPolicy.shouldDiscard(false, false, 1000, 1009))
        assertFalse(OverlayAttachmentPolicy.shouldDiscard(false, false, 1000, 1999))
        assertTrue(OverlayAttachmentPolicy.shouldDiscard(false, false, 1000, 2000))
    }

    @Test fun realDetachmentOrInvalidMonotonicClockStillReleases() {
        assertTrue(OverlayAttachmentPolicy.shouldDiscard(false, true, 1000, 1009))
        assertTrue(OverlayAttachmentPolicy.shouldDiscard(false, false, 1000, 999))
        assertFalse(OverlayAttachmentPolicy.shouldDiscard(true, true, 1000, 5000))
    }
}
