package io.lifeos.focuslab

/** addView can return before the framework attaches the View on its first traversal. */
object OverlayAttachmentPolicy {
    const val ATTACH_TIMEOUT = 1000L
    fun shouldDiscard(attached: Boolean, wasAttached: Boolean, requestedAt: Long, now: Long): Boolean =
        !attached && (wasAttached || now < requestedAt || now - requestedAt >= ATTACH_TIMEOUT)
}
