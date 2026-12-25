package io.lifeos.focuslab

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock

object PlanRuntime {
    private var busy = false
    private var lastTick = 0L
    private var registeredAt = -1L
    private var lastRecognition: RecognitionStatus? = null
    var needsAttention = false
        private set
    fun tick(context: Context) {
        val elapsed = SystemClock.elapsedRealtime()
        if (elapsed - lastTick < 1000) return
        lastTick = elapsed
        reconcile(context)
    }
    fun effectivePlan(context: Context): ScheduleSnapshot? {
        val cloud = EffectiveSchedule.apply(PlanStore(context).load(), FocusBudget(context)::extension)
        val now = System.currentTimeMillis()
        val zone = java.time.ZoneId.of(cloud?.timezone ?: FocusExchangeV1.REPORT_ZONE)
        val dayStart = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val rows = try { LocalFocusStore(context).load().filter { it.end + FocusBudgetPolicy.PAUSE_LIMIT > dayStart } }
            catch (_: Exception) { return cloud }
        val merged = LocalFocusPolicy.merge(cloud, rows, now)
        return EffectiveSchedule.apply(merged) { key -> if (key.startsWith("plan:${LocalFocusPolicy.PREFIX}")) FocusBudget(context).extension(key) else 0 }
    }
    fun suppressedKey(task: PlannedTask) = "${task.id}:${task.start}"
    private fun currentDecision(context:Context,plan:ScheduleSnapshot?,now:Long):ScheduleDecision {
        val original=ScheduleEngine.resolve(plan,now)
        val sleep=SleepRuntime.decision(context,plan,now)
        if (sleep.mode == SleepMode.NIGHT && SleepRuntime.error.isEmpty() &&
            SleepRuntime.state?.nightStart != sleep.night?.start && FocusAccessibilityService.live == null) {
            SleepRuntime.sample(context, null, null, false, false)
        }
        val task=when {
            sleep.mode in setOf(SleepMode.HOLIDAY,SleepMode.OVERNIGHT_EXEMPT) -> null
            original.task!=null || original.unknownMode -> original.task
            LabStore(context).session()?.let { it.manual && FocusPolicy.phase(it,now,SystemClock.elapsedRealtime(),LabStore(context).boot())==Phase.ACTIVE }==true -> null
            else -> SleepRuntime.virtualTask(context,plan,now)
        }
        val next=listOfNotNull(original.nextBoundary,SleepRuntime.nextBoundary(context,plan,now)).minOrNull()
        return original.copy(task=task,nextBoundary=next)
    }
    fun stopping(context: Context, code: String, planned: Boolean) {
        if(code=="HOLIDAY_OVERRIDE")return
        if (planned && FaultRecoveryPolicy.recoverable(code)) {
            val plans = PlanStore(context)
            currentDecision(context,effectivePlan(context), System.currentTimeMillis()).task?.let { task ->
                val key = suppressedKey(task)
                val attempts = (if (plans.prefs.getString("recovery_key", "") == key) plans.prefs.getInt("recovery_attempts", 0) else 0) + 1
                val edit = plans.prefs.edit().putString("recovery_key", key).putInt("recovery_attempts", attempts)
                    .putLong("recovery_due", SystemClock.elapsedRealtime() + FaultRecoveryPolicy.DELAY).putInt("recovery_boot", LabStore(context).boot())
                if (!FaultRecoveryPolicy.mayRetry(attempts)) edit.putString("suppressed_task", key)
                edit.commit()
            }
            return
        }
        if (!PlanStopPolicy.suppresses(code, planned)) return
        val plans = PlanStore(context)
        currentDecision(context,effectivePlan(context), System.currentTimeMillis()).task?.let {
            plans.prefs.edit().putString("suppressed_task", suppressedKey(it)).putString("execution_status", "本段已解除，结束前不自动重启").commit()
        }
    }
    @Synchronized fun reconcile(context: Context, forceAlarm: Boolean = false) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { reconcile(context.applicationContext, forceAlarm) }
            return
        }
        if (busy) return
        busy = true
        try {
            val plans = PlanStore(context)
            val plan = effectivePlan(context)
            val now = System.currentTimeMillis()
            val decision = currentDecision(context,plan, now)
            val realDecision=ScheduleEngine.resolve(plan,now)
            val store = LabStore(context)
            val recoveryApplies = decision.task?.let { plans.prefs.getString("recovery_key", "") == suppressedKey(it) } == true
            val recoveryHold = recoveryApplies && (plans.prefs.getInt("recovery_boot", -1) != LabStore(context).boot() || !FaultRecoveryPolicy.mayRetry(plans.prefs.getInt("recovery_attempts", 0)) ||
                (LabStore(context).session() == null && !FaultRecoveryPolicy.ready(SystemClock.elapsedRealtime(), plans.prefs.getLong("recovery_due", 0), FocusAccessibilityService.live?.recoveryReady() == true)))
            val selected = decision.task?.takeIf { (plans.armed || LocalFocusPolicy.isLocal(it) || it.id.startsWith("__sleep__:")) && !recoveryHold && plans.prefs.getString("suppressed_task", "") != suppressedKey(it) }
            if(SleepRuntime.decision(context,plan,now).mode==SleepMode.HOLIDAY && store.session()!=null)store.stop("HOLIDAY_OVERRIDE")
            val initialSession = store.session()
            if (FocusBudgetPolicy.acceptsManualHandoff(initialSession?.manual == true && store.isWhitelistSession,
                store.exitToken, plans.prefs.getString("change_session_token", "").orEmpty(), plan?.revision ?: 0,
                plans.prefs.getLong("change_revision", -1), plan != null && !realDecision.expired && !realDecision.unknownMode, realDecision.task != null)) {
                store.stop("PLAN_CHANGE_SYNCED")
            }
            val session = store.session()
            val live = FocusAccessibilityService.live != null
            val recognition = RecognitionStatus.resolve(live,
                if (!live && selected != null) FocusPermissions.accessibilitySetting(context) else null,
                live && usageGranted(context), plans.prefs.contains("prepared_managed"))
            val primary = recognition == RecognitionStatus.READY
            val backup = BackupFocusService.update(context, selected, recognition, plans.prefs.contains("prepared_managed"))
            val connected = primary || backup
            if (selected == null) lastRecognition = null
            else if (recognition != lastRecognition) {
                RuntimeJournal.record(context, "RECOGNITION_" + recognition.name)
                lastRecognition = recognition
            }
            if (selected != null && connected) {
                val managed = plans.prefs.getStringSet("prepared_managed", emptySet())!!.toSet()
                if (store.focusKey != EffectiveSchedule.key(selected) || session?.planned != true || session.start != selected.start ||
                    session.end != selected.end || session.focusPolicy != selected.focusPolicy || store.phase() != Phase.ACTIVE) {
                    store.applyPlannedTask(selected, managed)
                } else store.updateManagedApps(managed)
            } else if (session?.planned == true) store.stop(if (selected != null && !connected) "PLAN_PERMISSION_LOST" else "PLAN_BOUNDARY")
            if (selected != null && primary && !selected.id.startsWith("__sleep__:")) FocusArrival.reconcile(context)
            if(selected?.id?.startsWith("__sleep__:")==true && connected)SleepRuntime.arrive(context)
            val status = when {
                backup && store.paused -> "本段暂停中 · 请恢复无障碍"
                backup -> "备用悬浮窗运行中 · 请恢复无障碍"
                selected != null && !connected -> recognition.hint
                selected?.id?.startsWith("__sleep__:")==true && connected -> selected.title+" · 已按本机规则进入"
                selected?.let(LocalFocusPolicy::isLocal) == true && connected -> if (store.paused) "本机补充专注暂停中，仍不可编辑" else "正在执行本机补充专注"
                decision.task==null && SleepRuntime.error.isNotBlank() -> SleepRuntime.error
                !plans.armed && plan?.tasks?.any(LocalFocusPolicy::isLocal) == true -> "本机补充计划已启用；LifeOS自动执行未启用"
                !plans.armed -> "自动执行未启用"
                plan == null -> "尚未取得有效计划"
                decision.expired -> "计划已过期或时间异常，已放行"
                decision.unknownMode -> "不支持此模式，当前放行"
                recoveryHold -> "窗口识别异常，已暂时放行；等待健康恢复或人工处理"
                decision.task != null && selected == null -> "本段已解除，结束前不自动重启"
                selected != null && store.paused -> "本段暂停中，结束顺延；下一段到点优先"
                selected != null -> "正在执行已缓存的计划"
                else -> "当前自由时段"
            }
            if (plans.prefs.getString("execution_status", "") != status) plans.prefs.edit().putString("execution_status", status).apply()
            val review = selected != null && !primary
            if (review != needsAttention) {
                needsAttention = review
                FocusWidgetProvider.update(context)
            }
            PlanStatusNotice.update(context, plans.armed || selected != null || plan?.tasks?.any(LocalFocusPolicy::isLocal) == true,
                store.phase() == Phase.ACTIVE && !backup, status, selected?.let { recognition }, selected?.end ?: 0L)
            val boundary = if (plans.armed || SleepRuntime.enabled(context) || plan?.tasks?.any(LocalFocusPolicy::isLocal) == true) decision.nextBoundary else null
            val trigger = boundary ?: 0L
            if (trigger != registeredAt || forceAlarm) {
                val alarm = context.getSystemService(AlarmManager::class.java)
                val pending = PendingIntent.getBroadcast(context, 70, Intent(context, ScheduleReceiver::class.java).setAction("PLAN_BOUNDARY"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                alarm.cancel(pending)
                if (boundary != null) {
                    try {
                        if (store.exact()) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, boundary, pending)
                        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, boundary, pending)
                    } catch (_: SecurityException) { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, boundary, pending) }
                }
                registeredAt = trigger
            }
        } catch (_: Exception) {
            val store = LabStore(context)
            if (store.session()?.planned == true) store.stop("PLAN_RUNTIME_FAULT")
            PlanStore(context).prefs.edit().putString("execution_status", "计划执行异常，已放行").apply()
        } finally { busy = false }
    }
    private val catalogLock = Any()
    fun prepare(context: Context) = synchronized(catalogLock) {
        val catalog = AppCatalog(context, manageSelectedSystem = true)
        val apps = catalog.apps()
        SleepRuntime.prepare(context,apps)
        AppRules(context).refresh(apps)
        val managed = apps.filterNot { catalog.protected(it.packageName) }.map { it.packageName }.toSet()
        PlanStore(context).prefs.edit().putStringSet("prepared_managed", managed).commit()
    }
}
