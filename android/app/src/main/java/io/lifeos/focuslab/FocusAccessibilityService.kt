package io.lifeos.focuslab

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.*

class FocusAccessibilityService : AccessibilityService() {
    companion object {
        private var reference = java.lang.ref.WeakReference<FocusAccessibilityService>(null)
        val live: FocusAccessibilityService? get() = reference.get()
        var lastExternalPackage: String = "尚无事件"
            private set
        var eventCount = 0
            private set
    }
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: LabStore
    private var foreground: String? = null
    private var foregroundAt = 0L
    private var lastOrdinaryPackage: String? = null
    private var partialSystemUi = false
    private var protectedAtWall = 0L
    private var latestWindowTime = 0L
    private var staleEvents = 0L
    private var maxEventDelay = 0L
    private var lastStaleReport = 0L
    private var lostWindowPackage: String? = null
    private var lostWindowAt = 0L
    private data class LauncherRecovery(val target: String, val at: Long, val homeAt: Long, val targetWindowAt: Long,
                                        val allowLateEvidence: Boolean, val focusKey: String)
    private var launcherRecovery: LauncherRecovery? = null
    private var fullTargetWindowAt = 0L
    private var lastFullLauncherAt = 0L
    private var pulse: ExecutionPulse? = null
    fun continuitySnapshot() = org.json.JSONObject().put("stale_events", staleEvents).put("max_event_delay_ms", maxEventDelay)
        .put("confirmation_after_system_ui", lastOrdinaryPackage?.let { ForegroundProbe.confirmedAt(it) > protectedAtWall } ?: false)
        .put("system_ui_partial", partialSystemUi).put("candidate_matches_previous", ForegroundProbe.observeCurrent(this) == lastOrdinaryPackage)
        .put("launcher_recovery_pending", launcherRecovery != null)
        .put("settings_root_blocked", settingsBlocked(foreground)).put("settings_controls_resolved", SettingsEntryCatalog.entries(this).controls.isNotEmpty())
        .put("execution_foreground", IntegrationHooks.executionStatus()).put("overlay_attached", overlay?.isAttachedToWindow == true)
        .put("pulse", pulse?.snapshot() ?: org.json.JSONObject.NULL)
    private fun settingsBlocked(pkg: String?) = SettingsEntryCatalog.isSettings(this, pkg) && SettingsEntryCatalog.blocks(this, store, pkg, unlocked())
    private var overlay: View? = null
    private var overlayRing: FocusRingView? = null
    private var overlayAt = 0L
    private var overlayWasAttached = false
    private var overlayWindowId = -1
    private var lastAction = 0L
    private var lastPhase = Phase.IDLE
    private var lastPaused = false
    private val recentActions = ArrayDeque<Long>()
    private val tick = object : Runnable {
        override fun run() {
            pulse?.begin()
            try { reconcile() } catch (_: Exception) { store.stop("SERVICE_FAULT") }
            finally { runCatching { val active = store.phase() == Phase.ACTIVE; pulse?.finish(active, EnforcementHealth.state(active, usageGranted(this@FocusAccessibilityService))) } }
            handler.postDelayed(this, 250)
        }
    }
    override fun onServiceConnected() {
        reference = java.lang.ref.WeakReference(this); store = LabStore(this)
        IntegrationHooks.primaryConnected(this)
        pulse?.stop(); pulse = ExecutionPulse(this)
        store.log("SERVICE_CONNECTED")
        try { store.reschedule() } catch (_: Exception) { store.stop("CONNECT_FAULT") }
        handler.post(tick)
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!::store.isInitialized || event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // No text, source, className, nodes, screenshots or window hierarchy is accessed.
        val pkg = event.packageName?.toString()
        refreshOverlayWindowId()
        val ownWindowId = overlayWindowId
        // Compare window metadata with our own View; this does not retrieve screen content.
        // A vendor can attribute our overlay's event to a different package.
        if (OwnOverlayWindowPolicy.matches(overlay?.isAttachedToWindow == true, ownWindowId, event.windowId, pkg == packageName)) {
            store.log("OVERLAY_SELF_WINDOW_IGNORED")
            return
        }
        val eventNow = SystemClock.uptimeMillis()
        if (!ExecutionContinuityPolicy.freshWindow(eventNow, event.eventTime, latestWindowTime)) {
            staleEvents++; maxEventDelay = maxOf(maxEventDelay, (eventNow - event.eventTime).coerceAtLeast(0))
            if (eventNow - lastStaleReport > 5000) { lastStaleReport = eventNow; RuntimeJournal.record(this, "LATE_WINDOW_DROPPED", (eventNow - event.eventTime).coerceAtLeast(0)) }
            // Discard an out-of-order event without erasing newer fresh window evidence.
            if (WindowRecoveryPolicy.keepsNewerWindow(eventNow, event.eventTime, latestWindowTime)) return
            launcherRecovery = null; fullTargetWindowAt = 0; lastFullLauncherAt = 0
            // An old target window is only a hint, never authority to attach an overlay.
            lostWindowPackage = pkg?.takeIf { it in store.blockedApps && !AppCatalog(this, store.isWhitelistSession).protected(it) }
            lostWindowAt = if (event.eventTime > 0 && event.eventTime <= eventNow)
                System.currentTimeMillis() - (eventNow - event.eventTime) else 0
            foreground = null; foregroundAt = 0; partialSystemUi = false
            EnforcementHealth.decision("STALE_WINDOW_EVENT")
            clearOverlay("窗口事件已过时，等待新鲜前台信息")
            return
        }
        latestWindowTime = event.eventTime
        lostWindowPackage = null; lostWindowAt = 0
        val windowWall = System.currentTimeMillis() - (eventNow - event.eventTime)
        val catalog = AppCatalog(this, store.isWhitelistSession)
        val launcher = pkg != null && catalog.isHome(pkg)
        // Only the public Activity component of the verified Settings package is read by UsageStats.
        if (SettingsEntryCatalog.isSettings(this, pkg)) ForegroundProbe.observeCurrent(this, force = true)
        // Only fixed roles/flags during a test; never persist package names, class names or UI text.
        if (store.phase() == Phase.ACTIVE) {
            val role = try {
                when {
                    pkg == null -> "UNKNOWN"
                    pkg == packageName -> "LAB"
                    pkg in store.blockedApps -> "TARGET"
                    AppCatalog(this, store.isWhitelistSession).isHome(pkg) -> "HOME"
                    AppCatalog(this, store.isWhitelistSession).protected(pkg) -> "PROTECTED"
                    else -> "OTHER"
                }
            } catch (_: Exception) { "UNRESOLVED" }
            store.log("WINDOW_${role}_${if (event.isFullScreen) "FULL" else "PARTIAL"}_${if (overlay != null) "COVERED" else "OPEN"}", SystemClock.uptimeMillis() - event.eventTime)
        }
        if (launcher && store.isWhitelistSession && store.phase() == Phase.ACTIVE && !store.paused && unlocked() && usageGranted(this)) {
            val previous = lastOrdinaryPackage?.takeIf { it in store.blockedApps && !catalog.protected(it) }
            val previousWindowAt = fullTargetWindowAt
            val before = ForegroundProbe.observeCurrent(this)
            val partialAfterTarget = previous != null && foreground == previous &&
                !event.isFullScreen && previousWindowAt > 0 && windowWall - previousWindowAt in 0..1000
            val after = if (partialAfterTarget) ForegroundProbe.observeCurrent(this, force = true) else before
            // Confirm the return from the last full launcher window using a fresh usage query.
            // This covers both a previously cached resume and a newly delivered resume.
            // Never ignore a full launcher event or a non-launcher protected window.
            if (partialAfterTarget && previous == after &&
                LauncherRecoveryPolicy.recentTargetResume(lastFullLauncherAt, previousWindowAt, windowWall, ForegroundProbe.resumedAt(previous!!))) {
                store.log("LAUNCHER_RETURN_CONFIRMED_FRESH")
                launcherRecovery = null
                return
            }
            launcherRecovery = previous?.let {
                LauncherRecovery(it, windowWall, lastFullLauncherAt, previousWindowAt,
                    partialAfterTarget && before != it, store.focusKey)
            }
            if (event.isFullScreen) lastFullLauncherAt = windowWall
            fullTargetWindowAt = 0
        } else {
            launcherRecovery = null
            fullTargetWindowAt = if (event.isFullScreen && pkg != null && pkg in store.blockedApps &&
                !catalog.protected(pkg)) windowWall else 0
        }
        if (!store.isWhitelistSession && launcher && !event.isFullScreen && overlay != null && store.phase() == Phase.ACTIVE) {
            val assist = ForegroundProbe.decision(this, store.blockedApps)
            store.log(assist)
            if (assist == "ASSIST_TARGET_CONFIRMED") {
                store.log("LAUNCHER_AUXILIARY_EVENT_TARGET_STILL_RESUMED")
                return
            }
        }
        partialSystemUi = pkg == "com.android.systemui" && !event.isFullScreen
        protectedAtWall = if (partialSystemUi) windowWall else 0
        if (pkg != null && pkg != packageName && (!AppCatalog(this, store.isWhitelistSession).protected(pkg) || settingsBlocked(pkg))) lastOrdinaryPackage = pkg
        foreground = pkg
        foregroundAt = SystemClock.elapsedRealtime()
        if (pkg != null && pkg != packageName) { lastExternalPackage = pkg; eventCount++ }
        if (pkg == "com.android.settings") store.log("SETTINGS_WINDOW_OBSERVED")
        try { enforce(event.eventTime) } catch (error: Exception) {
            store.log(when (error) {
                is android.content.pm.PackageManager.NameNotFoundException -> "EVENT_PACKAGE_MISSING"
                is SecurityException -> "EVENT_SECURITY_FAILURE"
                is WindowManager.BadTokenException -> "EVENT_WINDOW_TOKEN_FAILURE"
                else -> "EVENT_OTHER_FAILURE"
            })
            clearOverlay("窗口识别异常，暂时放行"); store.stop("EVENT_FAULT")
        }
    }
    private fun unlocked(): Boolean = !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
        getSystemService(PowerManager::class.java).isInteractive
    fun reconcile() {
        IntegrationHooks.tick(this)
        pulse?.stage = "USAGE"
        val watch = IntegrationHooks.watchesForeground(this) || store.isWhitelistSession
        val observed = if (watch && unlocked()) ForegroundProbe.observeCurrent(this) else { ForegroundProbe.resetCurrent(); null }
        val phase = store.phase()
        IntegrationHooks.observeSleep(this,observed,foreground,unlocked(),overlay?.isAttachedToWindow==true)
        launcherRecovery?.let { recovery ->
            val wall = System.currentTimeMillis()
            if (phase != Phase.ACTIVE || !store.isWhitelistSession || store.paused || !unlocked() ||
                !usageGranted(this) || recovery.focusKey != store.focusKey || wall - recovery.at !in 0..5000 ||
                (observed != null && observed != recovery.target && ForegroundProbe.resumedAt(observed) > recovery.at &&
                    !AppCatalog(this, true).isHome(observed))) {
                launcherRecovery = null
            } else if (LauncherRecoveryPolicy.mayRestore(recovery.at, recovery.homeAt, recovery.targetWindowAt, recovery.allowLateEvidence,
                    observed == recovery.target && observed in store.blockedApps && !AppCatalog(this, true).protected(recovery.target),
                    ForegroundProbe.resumedAt(recovery.target), wall)) {
                foreground = recovery.target
                foregroundAt = SystemClock.elapsedRealtime()
                lastOrdinaryPackage = recovery.target
                partialSystemUi = false
                launcherRecovery = null
                RuntimeJournal.record(this, "FOREGROUND_RECONFIRMED_AFTER_LAUNCHER")
            }
        }
        if (observed != null && WindowRecoveryPolicy.mayReconfirm(phase == Phase.ACTIVE, store.paused,
                unlocked(), foreground == null, observed == lostWindowPackage && observed in store.blockedApps &&
                    !AppCatalog(this, store.isWhitelistSession).protected(observed), lostWindowAt,
                ForegroundProbe.resumedAt(observed), System.currentTimeMillis())) {
            foreground = observed; foregroundAt = SystemClock.elapsedRealtime()
            lastOrdinaryPackage = observed; lostWindowPackage = null; lostWindowAt = 0
            RuntimeJournal.record(this, "FOREGROUND_RECONFIRMED_AFTER_STALE")
        }
        if (observed != null && SystemUiRecoveryPolicy.mayReconfirm(partialSystemUi, phase == Phase.ACTIVE,
                store.paused, unlocked(), observed == lastOrdinaryPackage && (observed in store.blockedApps || settingsBlocked(observed) || IntegrationHooks.sleepCountsAllowed(this)) && (!AppCatalog(this, store.isWhitelistSession).protected(observed) || settingsBlocked(observed)),
                protectedAtWall, ForegroundProbe.confirmedAt(observed), System.currentTimeMillis())) {
            foreground = observed; foregroundAt = SystemClock.elapsedRealtime(); partialSystemUi = false
            RuntimeJournal.record(this, "FOREGROUND_RECONFIRMED_AFTER_SYSTEM_UI")
        }
        pulse?.stage = "POLICY"
        val paused = store.paused
        IntegrationHooks.maintainExecution(this, phase == Phase.ACTIVE)
        if (paused != lastPaused) {
            lastPaused = paused
            if (phase == Phase.ACTIVE && store.isWhitelistSession) store.notice()
        }
        if (store.isWhitelistSession && phase == Phase.ACTIVE && !usageGranted(this)) { store.stop("WHITELIST_PERMISSION_LOST"); return }
        if (phase != lastPhase) {
            store.log(if (phase == Phase.ACTIVE) "STATE_ACTIVE" else "STATE_INACTIVE")
            // A continuous usage candidate must agree with the last observed window package.
            if (phase == Phase.ACTIVE && unlocked()) {
                if (observed != null && observed == foreground) enforce(null)
                else if (SystemClock.elapsedRealtime() - foregroundAt < 5_000) enforce(null)
            }
            lastPhase = phase
        }
        // Unlock can happen within one active phase: use continuous usage evidence, not a stale window event.
        if (phase == Phase.ACTIVE && overlay == null && observed != null && observed == foreground && (observed in store.blockedApps || settingsBlocked(observed))) enforce(null)
        if (foreground!=null && foreground !in store.blockedApps && !settingsBlocked(foreground))clearOverlay("当前应用已获得允许，已让出画面")
        if (SettingsEntryCatalog.isSettings(this, foreground) && !settingsBlocked(foreground)) clearOverlay("系统控制或未知设置页面保持放行")
        if (phase != Phase.ACTIVE) clearOverlay("计时已结束或测试已停止")
        else if (!unlocked()) clearOverlay("手机已锁屏或屏幕已关闭，已让出画面")
        else overlay?.let { view ->
            if (OverlayAttachmentPolicy.shouldDiscard(view.isAttachedToWindow, overlayWasAttached, overlayAt, SystemClock.elapsedRealtime())) {
                RuntimeJournal.record(this, if (overlayWasAttached) "OVERLAY_DETACHED_AFTER_ATTACH" else "OVERLAY_ATTACH_TIMEOUT")
                clearOverlay("系统未保留覆盖层窗口，等待重新确认前台")
            }
        }
        EnforcementHealth.sample(unlocked(), observed != null && observed == foreground && ((observed !in store.blockedApps && !settingsBlocked(observed)) || overlay?.isAttachedToWindow == true))
        overlayRing?.refresh()
        pulse?.stage = "WIDGET"
        FocusWidgetProvider.tick(this)
        if (!store.isWhitelistSession && overlay != null && SystemClock.elapsedRealtime() - overlayAt > 10_000) store.stop("OVERLAY_SAFETY_TIMEOUT")
    }
    private fun enforce(eventAt: Long?) {
        if (!store.isWhitelistSession && store.mode == "DETECT") { clearOverlay("当前模式只检测，不显示拦截画面"); return }
        val pkg = foreground
        if (pkg == null) { EnforcementHealth.decision("UNKNOWN_WINDOW"); clearOverlay("收到无法识别所属应用的窗口事件，已让出画面"); return }
        if (!unlocked()) { EnforcementHealth.decision("LOCKED_OR_SCREEN_OFF"); clearOverlay("手机已锁屏或屏幕已关闭，已让出画面"); return }
        if (store.phase() != Phase.ACTIVE) { EnforcementHealth.decision("NO_ACTIVE_SESSION"); clearOverlay("计时已结束或测试已停止"); return }
        val restrictedSettings = settingsBlocked(pkg)
        if (!restrictedSettings && pkg !in store.blockedApps) {
            EnforcementHealth.decision(when {
                store.paused -> "ALLOW_PAUSE"
                pkg == packageName -> "ALLOW_SELF"
                AppCatalog(this, store.isWhitelistSession).protected(pkg) -> "ALLOW_PROTECTED"
                pkg in store.whitelist -> "ALLOW_WHITELIST"
                IntegrationHooks.allows(this, pkg) -> "ALLOW_TEMPORARY"
                else -> "ALLOW_UNMANAGED"
            })
            val reason = when {
                pkg == packageName -> "已返回 LifeOS 页面，覆盖层已撤下"
                AppCatalog(this, store.isWhitelistSession).protected(pkg) -> "收到系统或受保护应用窗口事件，已让出画面；计时仍继续"
                else -> "收到未选中应用的窗口事件，已让出画面；计时仍继续"
            }
            clearOverlay(reason); return
        }
        if (!restrictedSettings && !FocusPolicy.shouldBlock(true, true, AppCatalog(this, store.isWhitelistSession).protected(pkg), unlocked())) { EnforcementHealth.decision("TARGET_PROTECTED"); clearOverlay("当前窗口属于受保护应用，已让出画面"); return }
        if (!restrictedSettings && store.isWhitelistSession && !WhitelistPolicy.blocks(true, pkg in store.managedApps, pkg in store.whitelist, false, unlocked())) { clearOverlay("此应用可正常使用"); return }
        val now = SystemClock.elapsedRealtime()
        if (overlay != null) return
        if (now - lastAction < 800) {
            val expected = pkg
            handler.postDelayed({ if (foreground == expected && store.phase() == Phase.ACTIVE) try { enforce(null) } catch (_: Exception) { store.stop("RETRY_FAULT") } }, 800 - (now - lastAction))
            return
        }
        while (recentActions.isNotEmpty() && now - recentActions.first() > 10_000) recentActions.removeFirst()
        if (recentActions.size >= 8) { store.stop("LOOP_GUARD_STOP"); return }
        recentActions.addLast(now); lastAction = now
        EnforcementHealth.decision("BLOCK_ATTEMPT")
        store.log("BLOCK_ATTEMPT")
        if (restrictedSettings) store.log("SETTINGS_ENTRY_BLOCKED")
        // A known ordinary Settings homepage is exited instead of remaining underneath
        // an overlay that a transient SystemUI window can legitimately remove.
        when (if (restrictedSettings) "HOME" else if (store.isWhitelistSession) "OVERLAY" else store.mode) {
            "HOME" -> {
                val success = performGlobalAction(GLOBAL_ACTION_HOME)
                store.log(if (success) "HOME_REQUEST_ACCEPTED" else "HOME_REQUEST_FAILED", eventAt?.let { SystemClock.uptimeMillis() - it })
                if (!success) store.stop("HOME_FAIL_OPEN")
            }
            "OVERLAY" -> {
                EnforcementHealth.decision("OVERLAY_REQUESTED")
                store.log("OVERLAY_REQUESTED", eventAt?.let { SystemClock.uptimeMillis() - it })
                showOverlay()
            }
            "DETECT" -> Unit
            else -> store.stop("MODE_INVALID")
        }
    }
    fun canPresentPlannedFocus(): Boolean = try {
        val pkg = foreground
        val safe = pkg != null && (pkg == packageName || AppCatalog(this, store.isWhitelistSession).isHome(pkg) || !AppCatalog(this, store.isWhitelistSession).protected(pkg))
        FocusArrivalPolicy.shouldRequest(store.phase() == Phase.ACTIVE && store.session()?.planned == true,
            store.paused, unlocked(), safe && pkg == ForegroundProbe.observeCurrent(this), store.focusKey, "")
    } catch (_: Exception) { false }
    fun presentPlannedFocus(): Boolean {
        if (!canPresentPlannedFocus()) return false
        return try {
            startActivity(android.content.Intent(this, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            store.log("FOCUS_ARRIVAL_REQUESTED")
            true
        } catch (_: Exception) { store.log("FOCUS_ARRIVAL_UNAVAILABLE"); false }
    }
    fun recoveryReady(): Boolean = try {
        val pkg = foreground
        unlocked() && pkg != null && AppCatalog(this, store.isWhitelistSession).known(pkg) && ForegroundProbe.observeCurrent(this) == pkg
    } catch (_: Exception) { false }
    fun recheckForeground() { try { enforce(null) } catch (_: Exception) { store.stop("FOREGROUND_RECHECK_FAULT") } }
    private fun showOverlay() {
        if (overlay != null) return
        val whitelistMode = store.isWhitelistSession
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            val dp = resources.displayMetrics.density
            setPadding((22 * dp).toInt(), (20 * dp).toInt(), (22 * dp).toInt(), (20 * dp).toInt()); setBackgroundColor(if (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES) Color.rgb(23, 34, 29) else Color.rgb(245, 247, 243))
            if (whitelistMode) {
                addView(TextView(context).apply { text = "正在专注"; textSize = 22f; setTextColor(if (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES) Color.rgb(233, 236, 232) else Color.rgb(32, 39, 34)) })
                overlayRing = FocusRingView(context)
                addView(overlayRing, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (minOf(240, (resources.configuration.screenHeightDp - 300).coerceAtLeast(100)) * resources.displayMetrics.density).toInt()))
                addView(TextView(context).apply { text = "需要用到的应用，都在白名单里"; textSize = 14f; setTextColor(if (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES) Color.rgb(186, 195, 188) else Color.rgb(86, 99, 91)); gravity = Gravity.CENTER })
                addView(Button(context).apply { text = "打开白名单应用"; setOnClickListener {
                    try {
                        startActivity(android.content.Intent(this@FocusAccessibilityService, MainActivity::class.java).putExtra("open_allowed_apps", true).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        clearOverlay("已打开白名单入口")
                    } catch (_: Exception) { Toast.makeText(context, "请从通知或桌面打开 LifeOS", Toast.LENGTH_SHORT).show() }
                } })
                addView(Space(context), LinearLayout.LayoutParams(1, 0, 1f))
                addView(Button(context).apply { text = "返回计时主页"; setOnClickListener {
                    try { startActivity(android.content.Intent(this@FocusAccessibilityService, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); clearOverlay("已返回计时主页") }
                    catch (_: Exception) { Toast.makeText(context, "请从通知或桌面打开 LifeOS", Toast.LENGTH_SHORT).show() }
                } })
                addView(Button(context).apply { text = "暂停 / 申请结束"; setOnClickListener {
                    try { startActivity(android.content.Intent(this@FocusAccessibilityService, MainActivity::class.java).putExtra("request_exit", true).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); clearOverlay("已打开暂停与结束申请") }
                    catch (_: Exception) { Toast.makeText(context, "请从通知或桌面打开 LifeOS", Toast.LENGTH_SHORT).show() }
                } })
            } else {
                addView(TextView(context).apply { text = "专注拦截测试\n\n覆盖层最多显示 10 秒，随后自动停止本次测试。"; textSize = 22f; setTextColor(Color.BLACK) })
                addView(Button(context).apply { text = "返回桌面"; setOnClickListener { performGlobalAction(GLOBAL_ACTION_HOME); clearOverlay("已点击返回桌面，计时仍继续") } })
                addView(Button(context).apply { text = "停止所有测试并解除"; setOnClickListener { store.stop() } })
            }
        }
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        val dark = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val background = if (dark) Color.rgb(23, 34, 29) else Color.rgb(245, 247, 243)
        val ink = if (dark) Color.rgb(178, 208, 190) else Color.rgb(49, 92, 75)
        if (whitelistMode) for (i in 0 until layout.childCount) {
            (layout.getChildAt(i) as? Button)?.apply {
                isAllCaps = false; minHeight = (48 * resources.displayMetrics.density).toInt()
                backgroundTintList = android.content.res.ColorStateList.valueOf(if (dark) Color.rgb(48, 70, 58) else Color.rgb(225, 236, 227))
                setTextColor(if (text.toString().contains("应急")) if (dark) Color.rgb(255, 180, 171) else Color.rgb(160, 48, 40) else ink)
            }
        }
        val content: View = if (whitelistMode) {
            val controls = layout.getChildAt(layout.childCount - 1)
            layout.removeView(controls)
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setBackgroundColor(background)
                addView(ScrollView(context).apply { isFillViewport = true; addView(layout) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
                addView(controls, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        } else ScrollView(this).apply { isFillViewport = true; addView(layout) }
        overlay = content
        overlayAt = SystemClock.elapsedRealtime()
        overlayWasAttached = false
        content.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                if (overlay !== view) return
                overlayWasAttached = true
                runCatching { refreshOverlayWindowId() }
                EnforcementHealth.decision("OVERLAY_ATTACHED")
                store.log("OVERLAY_ATTACHED")
                store.overlayStatus = "覆盖层已附着"
            }
            override fun onViewDetachedFromWindow(view: View) {
                // The next reconciliation verifies the currently owned View and releases it.
            }
        })
        try {
            getSystemService(WindowManager::class.java).addView(content, params)
        } catch (error: Exception) {
            clearOverlay("覆盖层添加失败")
            throw error
        }
    }
    private fun refreshOverlayWindowId() {
        val content = overlay?.takeIf { it.isAttachedToWindow } ?: return
        // The system may assign this ID after addView returns. Read only OUR View's metadata.
        @Suppress("DEPRECATION")
        val ownEvent = AccessibilityEvent.obtain()
        try {
            ownEvent.setSource(content)
            val id = ownEvent.windowId
            if (id >= 0 && id != overlayWindowId) {
                overlayWindowId = id
                store.log("OWN_OVERLAY_ID_REFRESHED")
            }
        }
        finally { @Suppress("DEPRECATION") ownEvent.recycle() }
    }
    fun clearOverlay(reason: String = "测试已停止或配置已重置") {
        if (overlay == null) return
        val previous = overlay
        overlay = null
        previous?.let { try { getSystemService(WindowManager::class.java).removeViewImmediate(it) } catch (_: Exception) { } }
        overlayRing = null
        overlayWindowId = -1
        overlayWasAttached = false
        if (::store.isInitialized) {
            store.overlayStatus = reason
            store.log("OVERLAY_REMOVED")
        }
    }
    override fun onInterrupt() {
        // This callback interrupts feedback; it does not revoke the system permission.
        clearOverlay("系统打断了当前画面，等待下一次应用识别")
        foreground = null; lostWindowPackage = null; lostWindowAt = 0; launcherRecovery = null; fullTargetWindowAt = 0; lastFullLauncherAt = 0; ForegroundProbe.resetCurrent()
        if (::store.isInitialized) store.log("SERVICE_FEEDBACK_INTERRUPTED")
    }
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (::store.isInitialized) store.stop("SERVICE_UNBOUND")
        shutdown(); return super.onUnbind(intent)
    }
    private fun shutdown() { pulse?.stop(); pulse = null; IntegrationHooks.maintainExecution(this, false); EnforcementHealth.reset(); handler.removeCallbacksAndMessages(null); clearOverlay(); if (live === this) reference.clear(); foreground = null; lastOrdinaryPackage = null; lostWindowPackage = null; lostWindowAt = 0; launcherRecovery = null; fullTargetWindowAt = 0; lastFullLauncherAt = 0; partialSystemUi = false; ForegroundProbe.resetCurrent(); lastExternalPackage = "服务已断开" }
    override fun onDestroy() { shutdown(); super.onDestroy() }
}
