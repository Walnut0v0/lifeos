package io.lifeos.focuslab

object SettingsEntryPolicy {
    fun blocks(active: Boolean, whitelist: Boolean, paused: Boolean, unlocked: Boolean,
        currentPackage: String?, settingsPackage: String?, activity: String?, roots: Set<String>, controls: Set<String>): Boolean =
        active && whitelist && !paused && unlocked && settingsPackage != null && currentPackage == settingsPackage &&
            activity != null && activity in roots && activity !in controls
}
