package io.lifeos.focuslab

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.provider.Settings

/** Public Settings component names only, resolved locally. No page text, extras or node access. */
object SettingsEntryCatalog {
    data class Entries(val packageName: String?, val roots: Set<String>, val controls: Set<String>)
    @Volatile private var cached: Entries? = null
    @Suppress("DEPRECATION")
    fun entries(context: Context): Entries {
        cached?.let { return it }
        fun resolve(intent: Intent): ActivityInfo? = try { context.packageManager.resolveActivity(intent, 0)?.activityInfo } catch (_: Exception) { null }
        fun names(info: ActivityInfo?): Set<String> = if (info == null) emptySet() else listOfNotNull(info.name, info.targetActivity).map {
            if (it.startsWith(".")) info.packageName + it else it
        }.toSet()
        val root = resolve(Intent(Settings.ACTION_SETTINGS))
        val intents = listOf(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)),
            Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName)),
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
        val controls = intents.mapNotNull(::resolve).filter { it.packageName == root?.packageName }.flatMap { names(it) }.toSet()
        return Entries(root?.packageName, names(root), controls).also { if (it.packageName != null) cached = it }
    }
    fun isSettings(context: Context, packageName: String?) = packageName != null && packageName == entries(context).packageName
    fun blocks(context: Context, store: LabStore, packageName: String?, unlocked: Boolean): Boolean {
        val entries = entries(context)
        return SettingsEntryPolicy.blocks(store.phase() == Phase.ACTIVE, store.isWhitelistSession, store.paused, unlocked,
            packageName, entries.packageName, ForegroundProbe.settingsActivity(context), entries.roots, entries.controls)
    }
}
