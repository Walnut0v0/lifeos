package io.lifeos.focuslab

object OwnOverlayWindowPolicy {
    fun matches(attached: Boolean, ownId: Int, eventId: Int, selfPackage: Boolean): Boolean =
        attached && ((ownId >= 0 && eventId == ownId) || ((ownId < 0 || eventId < 0) && selfPackage))
}
