package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class SettingsEntryPolicyTest {
    private val roots = setOf("settings.Root")
    private val controls = setOf("settings.AppDetails", "settings.Grant")
    private fun blocks(activity: String?, enabled: Boolean = true, paused: Boolean = false, unlocked: Boolean = true, pkg: String? = "settings", rootNames: Set<String> = roots) =
        SettingsEntryPolicy.blocks(enabled, true, paused, unlocked, pkg, "settings", activity, rootNames, controls)
    @Test fun knownSettingsRootIsRestrictedWithoutManagingOtherSystemApps() {
        assertTrue(blocks("settings.Root"))
        assertFalse(blocks("settings.Root", pkg = "phone"))
        assertFalse(blocks("settings.Root", pkg = null))
    }
    @Test fun grantsAppControlsAndUnknownPagesStayReleased() {
        assertFalse(blocks("settings.AppDetails"))
        assertFalse(blocks("settings.Grant"))
        assertFalse(blocks("settings.Unknown"))
        assertFalse(blocks(null))
        assertFalse(blocks("settings.AppDetails", rootNames = roots + "settings.AppDetails"))
    }
    @Test fun expiryPauseLockAndIndependentLabTestNeverRestrictSettings() {
        assertFalse(blocks("settings.Root", enabled = false))
        assertFalse(blocks("settings.Root", paused = true))
        assertFalse(blocks("settings.Root", unlocked = false))
        assertFalse(SettingsEntryPolicy.blocks(true, false, false, true, "settings", "settings", "settings.Root", roots, controls))
    }
    @Test fun settingsPageIdentityIsDiscardedOnTransitionPauseGapAndRevocation() {
        val evidence = ForegroundContinuity()
        evidence.begin(10000, 1000); evidence.resumed("settings", 9950, "settings.Root"); evidence.finish(10000, 1000)
        assertEquals("settings.Root", evidence.settingsActivity)
        evidence.resumed("settings", 10100, "settings.AppDetails"); assertEquals("settings.AppDetails", evidence.settingsActivity)
        evidence.paused("settings"); assertNull(evidence.settingsActivity)
        evidence.resumed("settings", 10200, "settings.Root"); evidence.resumed("ordinary", 10300); assertNull(evidence.settingsActivity)
        evidence.resumed("settings", 10400, "settings.Root"); evidence.begin(20000, 11000); assertNull(evidence.settingsActivity)
        evidence.resumed("settings", 20100, "settings.Root"); evidence.reset(); assertNull(evidence.settingsActivity)
    }
}
