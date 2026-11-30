package io.lifeos.focuslab

import android.content.*
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

data class LabApp(val name: String, val packageName: String, val category: Int, val system: Boolean, val icon: Drawable)
class AppCatalog(private val context: Context, private val manageSelectedSystem: Boolean = false) {
    private val pm = context.packageManager
    @Suppress("DEPRECATION")
    fun isHome(packageName: String): Boolean = pm.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
    ).any { it.activityInfo.packageName == packageName }
    @Suppress("DEPRECATION")
    fun apps(): List<LabApp> = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .distinctBy { it.activityInfo.packageName }.map {
            val info = it.activityInfo.applicationInfo
            LabApp(it.loadLabel(pm).toString(), info.packageName, info.category,
                info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0, it.loadIcon(pm))
        }.sortedBy { it.name.lowercase() }
    @Suppress("DEPRECATION")
    fun known(packageName: String): Boolean = try { pm.getApplicationInfo(packageName, 0); true }
        catch (_: android.content.pm.PackageManager.NameNotFoundException) { false }
        catch (_: SecurityException) { false }
    fun protected(packageName: String): Boolean = try { protectedKnown(packageName) }
        catch (_: android.content.pm.PackageManager.NameNotFoundException) { true }
        catch (_: SecurityException) { true }
    @Suppress("DEPRECATION")
    private fun protectedKnown(packageName: String): Boolean {
        if (packageName == context.packageName || packageName == "android") return true
        val info = pm.getApplicationInfo(packageName, 0)
        val system = info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val selected = context.getSharedPreferences("lab", Context.MODE_PRIVATE).getStringSet("managed_system_apps", emptySet()).orEmpty()
        if (system && (!manageSelectedSystem || packageName !in selected)) return true
        return SystemAppAdmissionPolicy.keepsProtected(system, packageName in selected, manageSelectedSystem, criticalPackage(packageName))
    }
    fun canManageSystemApp(app: LabApp): Boolean {
        val sensitiveName = listOf("管家", "安全", "权限", "更新", "查找", "协助", "SIM", "电话", "联系人", "系统", "security", "permission", "system", "update", "find device", "remote support", "phone", "contacts")
            .any { app.name.contains(it, ignoreCase = true) }
        return SystemAppAdmissionPolicy.mayManage(app.system, true, sensitiveName || criticalPackage(app.packageName))
    }
    @Suppress("DEPRECATION")
    private fun criticalPackage(packageName: String): Boolean {
        if (packageName == context.packageName || packageName == "android" || packageName == "com.android.systemui" ||
            listOf("permissioncontroller", "packageinstaller", "systemmanager", "system_manager").any { packageName.contains(it) }) return true
        val protected = mutableSetOf<String>()
        listOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), Intent(Intent.ACTION_DIAL), Intent(Settings.ACTION_SETTINGS)).forEach { intent ->
            pm.queryIntentActivities(intent, 0).forEach { protected.add(it.activityInfo.packageName) }
        }
        context.getSystemService(InputMethodManager::class.java).inputMethodList.forEach { protected.add(it.packageName) }
        context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { protected.add(it) }
        return packageName in protected
    }
}
