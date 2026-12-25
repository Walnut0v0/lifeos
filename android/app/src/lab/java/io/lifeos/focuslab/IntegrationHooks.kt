package io.lifeos.focuslab

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable

object IntegrationHooks {
    fun sleepStorageSelfTest(context:Context)="ONLINE_ONLY"
    fun effectiveWhitelist(context:Context,base:Set<String>)=base
    fun observeSleep(context:Context,candidate:String?,window:String?,ready:Boolean,covered:Boolean)=Unit
    fun sleepCountsAllowed(context:Context)=false
    @Composable fun SleepScreen(activity:Activity,pulse:Int):Boolean=false
    fun focusVisible(context: Context) = Unit
    fun widgetHint(context: Context) = "点此安排一段专注"
    fun pauseChanged(context: Context) = Unit
    fun openPlanChange(activity: Activity) = false
    fun copyPlanChange(activity: Activity) = Unit
    fun focusTitle(context: Context): String? = null
    fun watchesForeground(context: Context): Boolean = false
    fun resume(context: Context) { if (LabStore(context).session()?.planned == true) LabStore(context).stop("OFFLINE_VARIANT") }
    fun tick(context: Context) { if (LabStore(context).session()?.planned == true) LabStore(context).stop("OFFLINE_VARIANT") }
    fun system(context: Context, action: String?) = Unit
    fun maintainExecution(service: FocusAccessibilityService, active: Boolean) = Unit
    fun executionStatus() = "OFFLINE_LAB"
    fun primaryConnected(context: Context) = Unit
    fun backupEnabled(context: Context) = false
    fun attentionNeeded() = false
    fun stopping(context: Context, code: String, planned: Boolean) = Unit
    fun allows(context: Context, packageName: String): Boolean = false
    fun debug(context: Context, intent: Intent): String? = null
    @Composable fun Status(activity: Activity, pulse: Int) = Unit
}
