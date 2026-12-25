package io.lifeos.focuslab

import android.app.*
import android.content.*
import android.os.*
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

class LabStore(val context: Context) {
    companion object { @Volatile private var cachedBoot = -1 }
    private val prefs = context.getSharedPreferences("lab", Context.MODE_PRIVATE)
    val isWhitelistSession: Boolean get() = prefs.getString("policy", "LAB") == "WHITELIST" && session() != null
    var whitelist: Set<String>
        get() {
            val base = prefs.getStringSet("whitelist", emptySet())!!.toSet()
            val rules = session()?.focusPolicy
            val taskWhitelist = rules?.whitelist(base, managedApps,
                if (rules.allowCategories.isEmpty() && rules.denyCategories.isEmpty()) emptyMap() else AppRules(context).knownCategories)
            return IntegrationHooks.effectiveWhitelist(context, taskWhitelist ?: base)
        }
        set(value) {
            AppRules(context).replaceEffectiveSet(value)
        }
    val lastStopCode: String get() = prefs.getString("last_stop_code", "UNKNOWN") ?: "UNKNOWN"
    val focusKey: String get() = prefs.getString("focus_key", "").orEmpty().ifBlank { session()?.let { "legacy:" + it.start + ":" + it.boot } ?: "none" }
    val exitToken: String get() {
        val existing = prefs.getString("session_token", "").orEmpty()
        if (existing.isNotBlank() || session() == null) return existing
        val token = java.util.UUID.randomUUID().toString()
        check(prefs.edit().putString("session_token", token).commit())
        return token
    }
    val paused: Boolean get() = isWhitelistSession && FocusBudget(context).pauseRemaining(focusKey) > 0
    val managedApps: Set<String> get() = prefs.getStringSet("managed_apps", emptySet())!!.toSet()
    val blockedApps: Set<String> get() = if (paused) emptySet() else (if (isWhitelistSession) managedApps - whitelist else targets).filterNot { IntegrationHooks.allows(context, it) }.toSet()
    fun updateManagedApps(value: Set<String>) {
        if (value == managedApps) return
        check(prefs.edit().putStringSet("managed_apps", value).commit())
        log("MANAGED_SNAPSHOT_UPDATED")
    }
    fun remainingMillis(): Long = session()?.let { if (it.manual) it.elapsedEnd - SystemClock.elapsedRealtime() else it.end - System.currentTimeMillis() }?.coerceAtLeast(0) ?: 0
    fun focusRemainingMillis() = (remainingMillis() - FocusBudget(context).pauseRemaining(focusKey)).coerceAtLeast(0)
    fun startWhitelist(duration: Long, managedSnapshot: Set<String>? = null, appSnapshot: List<LabApp>? = null) {
        require(duration in 1000..FocusPolicy.MAX_DURATION)
        require(FocusAccessibilityService.live != null) { "请先开启应用识别服务" }
        require(usageGranted(context)) { "请先允许前台应用识别" }
        val catalog = AppCatalog(context, manageSelectedSystem = true)
        val apps = appSnapshot ?: catalog.apps()
        val managed = managedSnapshot ?: apps.filterNot { catalog.protected(it.packageName) }.map { it.packageName }.toSet()
        if (session() != null) stop("WHITELIST_REPLACED")
        AppRules(context).refresh(apps)
        start(System.currentTimeMillis(), duration, true, "WHITELIST")
        check(prefs.edit().putStringSet("managed_apps", managed).commit())
        ForegroundProbe.enableForFocus(remainingMillis())
        log("WHITELIST_STARTED")
    }
    fun applyPlannedTask(task: PlannedTask, managed: Set<String>) {
        require(task.mode == "focus" && task.end > System.currentTimeMillis())
        require(task.end - task.start in 1..ScheduleEngine.MAX_TASK)
        val key = "plan:" + task.id + ":" + task.start
        val token = if (focusKey == key && session() != null && exitToken.isNotBlank()) exitToken else java.util.UUID.randomUUID().toString()
        stop("PLAN_REVISED")
        val json = JSONObject().put("start", task.start).put("end", task.end).put("manual", false)
            .put("elapsedEnd", 0).put("boot", boot()).put("duration", task.end - task.start).put("planned", true)
        task.focusPolicy?.let { json.put("focus_policy", it.encode()) }
        check(prefs.edit().putString("session", json.toString()).putString("policy", "WHITELIST").putString("focus_key", key).putString("session_token", token).putStringSet("managed_apps", managed).commit())
        reschedule(); notice(); log("PLAN_TASK_ACTIVE")
    }
    var usageAssistOptIn: Boolean
        get() = prefs.getBoolean("usage_assist_opt_in", false)
        set(value) { prefs.edit().putBoolean("usage_assist_opt_in", value).apply() }
    var overlayStatus: String
        get() = prefs.getString("overlay_status", "尚未进行覆盖层测试") ?: "尚未进行覆盖层测试"
        set(value) { prefs.edit().putString("overlay_status", value).apply() }
    var targets: Set<String>
        get() = prefs.getStringSet("targets", emptySet())!!.toSet()
        set(value) { stop("TARGETS_CHANGED"); prefs.edit().putStringSet("targets", value.toSet()).commit() }
    var mode: String
        get() = prefs.getString("mode", "HOME") ?: "HOME"
        set(value) { stop("MODE_CHANGED"); prefs.edit().putString("mode", value).commit() }
    fun boot(): Int {
        if (cachedBoot >= 0) return cachedBoot
        return Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1).also { if (it >= 0) cachedBoot = it }
    }
    fun session(): Session? = try {
        prefs.getString("session", null)?.let { raw ->
            require(prefs.getString("policy", "LAB") in setOf("LAB", "WHITELIST"))
            val j = JSONObject(raw)
            Session(j.getLong("start"), j.getLong("end"), j.getBoolean("manual"), j.getLong("elapsedEnd"), j.getInt("boot"), j.getLong("duration"), j.optBoolean("planned", false), j.optLong("pauseExtension", 0),
                j.optJSONObject("focus_policy")?.let(TaskFocusPolicy::decode))
        }
    } catch (_: Exception) { stop("CONFIG_INVALID"); null }
    fun phase(): Phase {
        val current = session()
        val result = FocusPolicy.phase(current, System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot())
        if (result == Phase.FAULT) stop("STATE_INVALID")
        if (current != null && result == Phase.IDLE) stop("SESSION_EXPIRED")
        return result
    }
    fun start(start: Long, duration: Long, manual: Boolean, policy: String = "LAB") {
        require(duration in 1..FocusPolicy.MAX_DURATION && start > 0)
        require(policy == "LAB" || policy == "WHITELIST")
        stop("REPLACED")
        overlayStatus = "本次测试尚未显示覆盖层"
        val s = Session(start, start + duration, manual, if (manual) SystemClock.elapsedRealtime() + duration else 0, boot(), duration)
        val j = JSONObject().put("start", s.start).put("end", s.end).put("manual", s.manual)
            .put("elapsedEnd", s.elapsedEnd).put("boot", s.boot).put("duration", s.duration)
        check(prefs.edit().putString("session", j.toString()).putString("policy", policy).putString("focus_key", "manual:" + java.util.UUID.randomUUID()).putString("session_token", java.util.UUID.randomUUID().toString()).commit())
        log("SESSION_SAVED")
        reschedule()
        notice()
    }
    fun syncManualPause() {
        val s = session()?.takeIf { it.manual && isWhitelistSession } ?: return
        val extension = FocusBudget(context).extension(focusKey).coerceAtMost(FocusBudgetPolicy.PAUSE_LIMIT)
        val delta = extension - s.pauseExtension
        if (delta == 0L) return
        val json = JSONObject(prefs.getString("session", null)!!)
        json.put("end", s.end + delta).put("duration", s.duration + delta).put("elapsedEnd", s.elapsedEnd + delta).put("pauseExtension", extension)
        check(prefs.edit().putString("session", json.toString()).commit())
        reschedule(); notice()
    }
    fun pauseLimitMillis() = session()?.focusPolicy?.pauseSeconds?.times(1000L) ?: FocusBudgetPolicy.PAUSE_LIMIT
    fun pause(duration: Long): Boolean {
        if (!isWhitelistSession || phase() != Phase.ACTIVE) return false
        if (!FocusBudget(context).pause(focusKey, duration, pauseLimitMillis())) return false
        syncManualPause(); IntegrationHooks.pauseChanged(context)
        FocusAccessibilityService.live?.clearOverlay("本次暂停，计时结束时间相应顺延")
        notice(); return true
    }
    fun resumePause() {
        FocusBudget(context).resume(focusKey); syncManualPause(); IntegrationHooks.pauseChanged(context)
        notice(); FocusAccessibilityService.live?.recheckForeground()
    }
    fun reasonExit(reason: String, expectedToken: String): Boolean {
        if (!isWhitelistSession || phase() != Phase.ACTIVE || expectedToken != exitToken) return false
        if (!FocusBudget(context).approveExit(exitToken, reason)) return false
        stop("REASON_APPROVED_EXIT"); return true
    }
    fun stop(code: String = "USER_STOP") {
        val wasPlanned = try { JSONObject(prefs.getString("session", "{}") ?: "{}").optBoolean("planned", false) } catch (_: Exception) { false }
        if (prefs.contains("session")) prefs.edit().putString("last_stop_code", code).putLong("last_stop_at", System.currentTimeMillis()).commit()
        IntegrationHooks.stopping(context, code, wasPlanned)
        ForegroundProbe.enabledUntilElapsed = 0L
        // Armed automatic execution observes one current package across task boundaries.
        // Resetting here during PLAN_REVISED would lose evidence for an app opened long ago.
        if (!IntegrationHooks.watchesForeground(context)) ForegroundProbe.resetCurrent()
        prefs.edit().remove("session").remove("policy").commit()
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.cancel(pending(1)); alarms.cancel(pending(2))
        context.getSystemService(NotificationManager::class.java).cancel(1)
        val clearUi = Runnable { FocusAccessibilityService.live?.clearOverlay(); MainActivity.experimentsRef.get()?.stop() }
        if (Looper.myLooper() == Looper.getMainLooper()) clearUi.run() else Handler(Looper.getMainLooper()).post(clearUi)
        context.stopService(Intent(context, ShortTestService::class.java))
        log(code)
        FocusWidgetProvider.update(context)
    }
    private fun pending(id: Int): PendingIntent = PendingIntent.getBroadcast(context, id,
        Intent(context, ScheduleReceiver::class.java).setAction(if (id == 1) "START" else "END"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun exact(): Boolean = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    fun reschedule() {
        val s = session() ?: return
        val a = context.getSystemService(AlarmManager::class.java)
        a.cancel(pending(1)); a.cancel(pending(2))
        val p = phase()
        if (p == Phase.IDLE || p == Phase.FAULT) { stop("EXPIRED_OR_INVALID"); return }
        if (isWhitelistSession && usageGranted(context)) ForegroundProbe.enableForFocus(remainingMillis())
        fun schedule(id: Int, at: Long) {
            val type = if (s.manual) AlarmManager.ELAPSED_REALTIME_WAKEUP else AlarmManager.RTC_WAKEUP
            try {
                if (exact()) a.setExactAndAllowWhileIdle(type, at, pending(id))
                else { a.setAndAllowWhileIdle(type, at, pending(id)); log("ALARM_INEXACT") }
            } catch (_: SecurityException) { a.setAndAllowWhileIdle(type, at, pending(id)); log("ALARM_PERMISSION_LOST") }
        }
        if (p == Phase.SCHEDULED) schedule(1, s.start)
        schedule(2, if (s.manual) s.elapsedEnd else s.end)
    }
    @Synchronized fun log(code: String, deltaMs: Long? = null) {
        RuntimeJournal.record(context, code, deltaMs)
        // Codes are fixed by source; never pass exceptions, package names or UI content.
        val events = try { JSONArray(prefs.getString("events", "[]")) } catch (_: Exception) { JSONArray() }
        val next = JSONArray()
        for (i in maxOf(0, events.length() - 99) until events.length()) next.put(events.getJSONObject(i))
        next.put(JSONObject().put("at", System.currentTimeMillis()).put("code", code).apply { if (deltaMs != null) put("delta_ms", deltaMs) })
        prefs.edit().putString("events", next.toString()).apply()
    }
    fun clearLogs() { prefs.edit().remove("events").commit(); RuntimeJournal.clear(context) }
    fun report(): String = JSONObject().put("version", BuildConfig.VERSION_NAME)
        .put("manual_category_count", AppRules(context).userCategories.size)
        .put("app_exception_count", AppRules(context).appOverrides.size)
        .put("allowed_category_count", AppRules(context).allowedCategories.size)
        .put("paused", paused).put("whitelist_session", isWhitelistSession).put("whitelist_count", whitelist.size)
        .put("managed_count", managedApps.size).put("remaining_ms", remainingMillis())
        .put("last_stop_code", prefs.getString("last_stop_code", "UNKNOWN"))
        .put("decision", EnforcementHealth.reason).put("health", EnforcementHealth.state(phase() == Phase.ACTIVE, FocusAccessibilityService.live != null && usageGranted(context)))
        .put("api", Build.VERSION.SDK_INT).put("manufacturer", Build.MANUFACTURER)
        .put("android_release", Build.VERSION.RELEASE).put("mode", if (isWhitelistSession) "WHITELIST" else mode)
        .put("target_aliases", JSONArray(targets.indices.map { "TEST_APP_${it + 1}" }))
        .put("exact_alarm", exact()).put("service_connected", FocusAccessibilityService.live != null)
        .put("notification_enabled", context.getSystemService(NotificationManager::class.java).areNotificationsEnabled())
        .put("ordinary_overlay_allowed", Settings.canDrawOverlays(context))
        .put("battery_optimization_exempt", context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName))
        .put("foreground_service_running", ShortTestService.running)
        .put("focus_execution_service", IntegrationHooks.executionStatus())
        .put("overlay_status", overlayStatus)
        .put("usage_assist_test_active", SystemClock.elapsedRealtime() < ForegroundProbe.enabledUntilElapsed)
        .put("usage_assist_opt_in", usageAssistOptIn)
        .put("capability_snapshot_at", System.currentTimeMillis())
        .put("phase", phase().name).put("events", JSONArray(prefs.getString("events", "[]") ?: "[]"))
        .put("manual_results", JSONObject(prefs.getString("results", "{}") ?: "{}"))
        .put("magicos_verdict", "NOT_RUN_UNTIL_MANUALLY_TESTED").toString(2)
    fun result(id: String, result: String) {
        val j = JSONObject(prefs.getString("results", "{}") ?: "{}"); j.put(id, result)
        prefs.edit().putString("results", j.toString()).apply()
    }
    fun focusNotification(): Notification {
        val n = context.getSystemService(NotificationManager::class.java)
        n.createNotificationChannel(NotificationChannel("lab", "专注状态与测试", NotificationManager.IMPORTANCE_LOW))
        val review = isWhitelistSession && !paused && FocusAccessibilityService.live == null
        val intent = Intent(context, MainActivity::class.java).putExtra("review_permissions", review)
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getBroadcast(context, 3, Intent(context, ScheduleReceiver::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, "lab").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (paused) "本段暂停中" else if (isWhitelistSession) "正在专注 · ${session()?.let { FocusPresentation.range(it.start, it.end) }.orEmpty()}" else "LifeOS 测试已配置")
            .setContentText(when {
                paused -> "暂停结束自动继续；点此可提前继续或申请结束"
                review -> "应用识别未连接 · 点此检查权限"
                isWhitelistSession -> "专注管控运行中 · 点此返回白名单与暂停入口"
                else -> "可随时打开应用或点击停止解除测试"
            })
            .setOngoing(isWhitelistSession).setOnlyAlertOnce(true).setAutoCancel(false)
            .setContentIntent(open).apply { if (!isWhitelistSession) addAction(Notification.Action.Builder(null, "停止所有测试", stop).build()) }.build()
    }
    fun notice() {
        FocusWidgetProvider.update(context)
        try { context.getSystemService(NotificationManager::class.java).notify(1, focusNotification()) }
        catch (_: SecurityException) { log("NOTIFICATION_UNAVAILABLE") }
    }
}
