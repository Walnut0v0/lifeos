package io.lifeos.focuslab

import io.lifeos.focuslab.ui.components.TodaySchedule

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.util.Base64
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import org.json.JSONObject

object IntegrationHooks {
    fun sleepStorageSelfTest(context:Context)=SleepStorageSelfTest.run(context)
    fun effectiveWhitelist(context:Context,base:Set<String>)=SleepRuntime.whitelist(context,base)
    fun observeSleep(context:Context,candidate:String?,window:String?,ready:Boolean,covered:Boolean)=SleepRuntime.sample(context,candidate,window,ready,covered)
    fun sleepCountsAllowed(context:Context)=SleepRuntime.isSession(context) && SleepRuntime.decision(context).mode==SleepMode.NIGHT && SleepRuntime.state?.let(SleepBudget::ordinaryAvailable)==true
    @Composable fun SleepScreen(activity:Activity,pulse:Int):Boolean {
        if(!SleepRuntime.isSession(activity))return false
        SleepPanel(activity,pulse);return true
    }
    private val catalogExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun requestSync(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        catalogExecutor.execute {
            try { SyncWork.request(app, force) }
            catch (_: Exception) { LabStore(app).log("SYNC_SCHEDULING_FAILED") }
        }
    }
    private fun refreshCatalog(context: Context) {
        val app = context.applicationContext
        catalogExecutor.execute {
            try { PlanRuntime.prepare(app); PlanRuntime.reconcile(app) }
            catch (_: Exception) { LabStore(app).log("CATALOG_REFRESH_FAILED") }
        }
    }
    private var initialized = false
    @Synchronized private fun initialize(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { system(context, intent.action) }
        }
        val filter = IntentFilter().apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_ON) }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") app.registerReceiver(receiver, filter)
        app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { requestSync(app) }
        })
        val packages = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { refreshCatalog(context) }
        }
        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED); addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(packages, packageFilter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") app.registerReceiver(packages, packageFilter)
        catalogExecutor.execute {
            // Android 15+: check only this launch after Android has already started us.
            // No intent, caller, PID, history or start reason is stored.
            if (Build.VERSION.SDK_INT >= 35) runCatching {
                val launch = app.getSystemService(android.app.ActivityManager::class.java)
                    .getHistoricalProcessStartReasons(1).firstOrNull()
                if (launch != null && launch.pid == android.os.Process.myPid() && launch.wasForceStopped()) {
                    RuntimeJournal.record(app, "FIRST_LAUNCH_AFTER_FORCE_STOP")
                }
            }
            try { SyncWork.schedule(app) }
            catch (_: Exception) { LabStore(app).log("SYNC_SCHEDULING_FAILED") }
        }
        initialized = true
    }
    fun resume(context: Context) {
        initialize(context)
        if (context is Activity) BackupFocusService.onActivityResumed()
        refreshCatalog(context)
        PlanRuntime.reconcile(context, true)
        requestSync(context, ChangeAccess.returned())
    }
    fun tick(context: Context) {
        initialize(context); PlanRuntime.tick(context)
        if (ChangeAccess.expired()) FocusAccessibilityService.live?.recheckForeground()
    }
    fun system(context: Context, action: String?) {
        initialize(context)
        if (FocusAccessibilityService.live == null && SleepRuntime.installedApps.isEmpty() &&
            SleepRuntime.decision(context).mode == SleepMode.NIGHT) refreshCatalog(context)
        PlanRuntime.reconcile(context, true)
        if (action != "PLAN_BOUNDARY" && action != "START" && action != "END") requestSync(context)
    }
    fun stopping(context: Context, code: String, planned: Boolean) {
        if (code != "PLAN_REVISED") BackupFocusService.stop()
        ExecutionGuard.cancel(context)
        FocusExecution.end(FocusAccessibilityService.live)
        PlanRuntime.stopping(context, code, planned)
        if (planned && code == "SERVICE_UNBOUND") {
            val app = context.applicationContext
            // Re-evaluate once after the service clears its live reference.
            android.os.Handler(android.os.Looper.getMainLooper()).post { PlanRuntime.reconcile(app) }
        }
    }
    fun maintainExecution(service: FocusAccessibilityService, active: Boolean) {
        FocusExecution.update(service, active)
        if (active) ExecutionGuard.update(service) else ExecutionGuard.cancel(service)
    }
    fun executionStatus() = FocusExecution.status
    fun primaryConnected(context: Context) {
        BackupFocusService.stop()
        PlanRuntime.reconcile(context)
    }
    fun backupEnabled(context: Context) = PlanStore(context).prefs.getBoolean("backup_overlay", true)
    fun attentionNeeded() = PlanRuntime.needsAttention
    fun allows(context: Context, packageName: String) = ChangeAccess.allows(packageName)
    fun focusVisible(context: Context) = FocusArrival.visible(context)
    fun widgetHint(context: Context): String {
        if (attentionNeeded()) return "点此检查应用识别权限"
        val now = System.currentTimeMillis()
        val plan = PlanRuntime.effectivePlan(context) ?: return "尚未同步安排"
        if (ScheduleEngine.resolve(plan, now).expired) return "计划已过期，请打开应用更新"
        val activeStart = LabStore(context).session()?.takeIf { LabStore(context).phase() == Phase.ACTIVE }?.start
        val task = plan.tasks.sortedBy { it.start }.firstOrNull { it.mode == "focus" && it.end > now && it.start != activeStart } ?: return "暂无后续专注"
        return (if (task.start <= now) "当前计划 " else "下一段 ") + FocusPresentation.range(task.start, task.end)
    }
    fun pauseChanged(context: Context) { PlanRuntime.reconcile(context, true) }
    fun openPlanChange(activity: Activity) = ChangeAccess.open(activity)
    fun copyPlanChange(activity: Activity) = ChangeAccess.copy(activity)
    fun focusTitle(context: Context): String? {
        val session = LabStore(context).session()?.takeIf { it.planned } ?: return null
        return ScheduleEngine.resolve(PlanRuntime.effectivePlan(context), System.currentTimeMillis()).task
            ?.takeIf { it.start == session.start && it.end == session.end }?.title?.ifBlank { "计划专注" }
    }
    fun watchesForeground(context: Context): Boolean {
        if(SleepRuntime.enabled(context))return true
        val plans = PlanStore(context)
        val plan = PlanRuntime.effectivePlan(context) ?: return false
        if (!plans.armed && plan.tasks.none(LocalFocusPolicy::isLocal)) return false
        val now = System.currentTimeMillis()
        if (ScheduleEngine.resolve(plan, now).expired) return false
        val suppressed = plans.prefs.getString("suppressed_task", "")
        return plan.tasks.any { it.mode == "focus" && it.end > now && PlanRuntime.suppressedKey(it) != suppressed }
    }
    @Composable fun Status(activity: Activity, pulse: Int) {
        val plans = androidx.compose.runtime.remember(activity) { PlanStore(activity) }
        val now = System.currentTimeMillis()
        val plan = androidx.compose.runtime.remember(pulse / 4) { PlanRuntime.effectivePlan(activity) }
        TodaySchedule(plan?.tasks.orEmpty(), now, plan == null || !ScheduleEngine.resolve(plan, now).expired)
        TextButton(onClick = { activity.startActivity(Intent(activity, LocalPlanActivity::class.java)) }) { Text("离线补充今天／明天的专注") }
        Text(plans.prefs.getString("execution_status", "尚未连接在线计划").orEmpty(), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
        TextButton(onClick = { activity.startActivity(Intent(activity, OnlineActivity::class.java)) }) { Text("管理计划 · 同步与复盘") }
        TextButton(onClick = { activity.startActivity(Intent(activity,SleepActivity::class.java)) }) { Text("睡眠监督 · 额度与消息通行") }
    }
    fun debug(context: Context, intent: Intent): String? = when (intent.getStringExtra("operation")) {
        "execution_guard_status" -> ExecutionGuard.snapshot().toString()
        "arrival_retest" -> {
            val store = LabStore(context)
            require(store.phase() == Phase.ACTIVE && store.session()?.planned == true && !store.paused)
            require(store.targets.size == 1)
            val target = store.targets.first()
            require(!AppCatalog(context).protected(target))
            val launch = context.packageManager.getLaunchIntentForPackage(target) ?: error("TEST_TARGET_UNAVAILABLE")
            PlanStore(context).prefs.edit().remove("arrival_attempted").remove("arrival_visible").putString("arrival_status", "TEST_WAITING").commit()
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "BOUNDED_ARRIVAL_RETEST_REQUESTED"
        }
        "arrival_status" -> JSONObject().put("status", PlanStore(context).prefs.getString("arrival_status", "NONE"))
            .put("widget_count", FocusWidgetProvider.count(context)).toString()
        "google_connect" -> {
            context.startActivity(Intent(context, GoogleConnectActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "GOOGLE_CONNECT_OPENED"
        }
        "online_configure" -> {
            val raw = intent.getStringExtra("configuration") ?: error("Missing configuration")
            require(raw.length <= 4096)
            val json = JSONObject(String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8))
            SyncConfig(context).save(json.getString("endpoint"), json.getString("token"))
            SyncWork.request(context, true)
            "ONLINE_CONFIGURED"
        }
        "online_arm" -> {
            PlanRuntime.prepare(context)
            PlanStore(context).armed = intent.getBooleanExtra("armed", false)
            PlanRuntime.reconcile(context, true)
            "AUTO_EXECUTION_UPDATED"
        }
        "online_sync" -> { requestSync(context, true); "SYNC_QUEUED" }
        "online_resume_current" -> {
            // Same explicit action as the visible "恢复本段计划执行" button, guarded by DUMP in debug.
            val plans = PlanStore(context)
            if (!plans.armed || FocusAccessibilityService.live == null || !usageGranted(context) ||
                ScheduleEngine.resolve(PlanRuntime.effectivePlan(context), System.currentTimeMillis()).task == null) "CURRENT_TASK_NOT_READY"
            else {
                plans.prefs.edit().remove("suppressed_task").remove("recovery_key").remove("recovery_attempts").remove("recovery_due").commit()
                PlanRuntime.reconcile(context, true)
                "CURRENT_TASK_RESUMED"
            }
        }
        "online_status" -> {
            val plans = PlanStore(context)
            val decision = ScheduleEngine.resolve(PlanRuntime.effectivePlan(context), System.currentTimeMillis())
            JSONObject().put("revision", plans.load()?.revision ?: 0).put("logical_active", decision.task != null)
                .put("armed", plans.armed).put("planned_session", LabStore(context).session()?.planned == true)
                .put("phase", LabStore(context).phase().name).put("last_sync", plans.prefs.getLong("last_sync", 0))
                .put("sync_status", plans.prefs.getString("sync_status", ""))
                .put("execution_status", plans.prefs.getString("execution_status", ""))
                .put("accessibility_enabled", FocusPermissions.accessibilityEnabled(context)).put("service_connected", FocusAccessibilityService.live != null).put("usage_enabled", plans.prefs.getBoolean("usage_enabled", false))
                .put("google_check", plans.prefs.getString("google_check", ""))
                .put("usage_report_count", UsageCollector.reports(context).size).toString()
        }
        else -> null
    }
}
