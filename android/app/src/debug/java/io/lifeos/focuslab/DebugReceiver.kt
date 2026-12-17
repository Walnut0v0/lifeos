package io.lifeos.focuslab

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Bounded, ADB-only reproduction of the user's already-configured test. No new targets/permissions. */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = LabStore(context)
        try {
            when (intent.getStringExtra("operation")) {
                "sleep_storage_self_test" -> {
                    val pending=goAsync()
                    Thread {
                        try { pending.setResultData(IntegrationHooks.sleepStorageSelfTest(context)) }
                        catch (_:Exception) { pending.setResultData("ISOLATED_SLEEP_LEDGER_FAILED") }
                        finally { pending.finish() }
                    }.start()
                    return
                }
                "set_managed_system_apps" -> {
                    try {
                    val raw = intent.getStringExtra("selection") ?: error("SELECTION_REQUIRED")
                    require(raw.length <= 16000)
                    val array = org.json.JSONArray(String(android.util.Base64.decode(raw, android.util.Base64.DEFAULT), Charsets.UTF_8))
                    val packages = (0 until array.length()).map { array.getString(it) }.toSet()
                    AppRules(context).setManagedSystemApps(packages)
                    IntegrationHooks.resume(context)
                    resultData = "SYSTEM_APP_SELECTION_SAVED_COUNT_" + packages.size
                    } catch (_: Exception) { resultData = "SYSTEM_APP_SELECTION_REJECTED_NO_SESSION_STOP" }
                }
                "system_app_review" -> {
                    val pending = goAsync()
                    Thread {
                        try {
                            val catalog = AppCatalog(context, manageSelectedSystem = true)
                            val rules = AppRules(context)
                            val settings = SettingsEntryCatalog.entries(context).packageName
                            val dialer = context.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage
                            val ime = context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).inputMethodList.map { it.packageName }.toSet()
                            val result = catalog.apps().filter { it.system }.map { app ->
                                val role = when {
                                    app.packageName == context.packageName -> "SELF"
                                    app.packageName == settings -> "SETTINGS"
                                    app.packageName == dialer -> "PHONE"
                                    app.packageName in ime -> "INPUT_METHOD"
                                    catalog.isHome(app.packageName) -> "HOME"
                                    app.packageName.contains("systemmanager") || app.packageName.contains("permissioncontroller") || app.packageName.contains("packageinstaller") || app.packageName == "com.android.systemui" -> "SYSTEM_CONTROL"
                                    else -> "REVIEW"
                                }
                                org.json.JSONObject().put("label", app.name).put("package", app.packageName)
                                    .put("category", rules.classification(app).category.title).put("safety_role", role)
                                    .put("whitelist_allowed", app.packageName in store.whitelist).put("system_protected", catalog.protected(app.packageName)).put("selected_for_management", app.packageName in rules.managedSystemApps)
                            }
                            pending.setResultData(org.json.JSONArray(result).toString())
                        } catch (_: Exception) { pending.setResultData("CATALOG_REVIEW_UNAVAILABLE") }
                        finally { pending.finish() }
                    }.start()
                    return
                }
                "open_settings_entry_test" -> {
                    context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    resultData = "SETTINGS_ENTRY_OPEN_REQUESTED"
                }
                "open_own_app_control_test" -> {
                    context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    resultData = "OWN_SYSTEM_CONTROL_OPEN_REQUESTED"
                }
                "runtime_diagnostics" -> {
                    resultData = org.json.JSONObject().put("continuity", FocusAccessibilityService.live?.continuitySnapshot() ?: org.json.JSONObject.NULL)
                        .put("journal", org.json.JSONArray(RuntimeJournal.snapshot(context))).toString()
                }
                "budget_storage_self_test" -> {
                    val isolated = object : android.content.ContextWrapper(context) {
                        override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences =
                            super.getSharedPreferences(if (name == "focus_budget") "budget_test_isolated" else name, mode)
                    }
                    val testPrefs = isolated.getSharedPreferences("focus_budget", Context.MODE_PRIVATE)
                    testPrefs.edit().clear().commit()
                    resultData = try {
                        val budget = FocusBudget(isolated)
                        check(budget.exitsRemaining() == 3)
                        check(!budget.approveExit("short", "理".repeat(100)))
                        val reason = "虚构理由".repeat(26)
                        for (index in 1..3) check(FocusBudget(isolated).approveExit("receipt_" + index, reason))
                        check(budget.exitsRemaining() == 0)
                        check(budget.approveExit("receipt_1", reason))
                        check(!budget.approveExit("receipt_4", reason))
                        check(testPrefs.all.values.none { it == reason })
                        check(budget.pause("invented_task", 1000))
                        check(FocusBudget(isolated).pauseRemaining("invented_task") in 0..1000)
                        budget.resume("invented_task")
                        check(budget.pauseRemaining("invented_task") == 0L)
                        "ISOLATED_PAUSE_AND_QUOTA_STORAGE_PASSED"
                    } catch (_: Exception) { "ISOLATED_PAUSE_AND_QUOTA_STORAGE_FAILED" }
                    finally { testPrefs.edit().clear().commit() }
                }
                "presentation_snapshot" -> { resultData = runCatching { MainActivity.presentationRef.get()?.presentationSnapshot() ?: "ACTIVITY_NOT_PRESENT" }.getOrDefault("PRESENTATION_UNAVAILABLE") }
                "unknown_package_self_test" -> {
                    resultData = try { if (AppCatalog(context).protected("io.lifeos.invalid.test.window")) "UNKNOWN_WINDOW_RELEASE_PASSED" else "UNKNOWN_WINDOW_RELEASE_FAILED" }
                    catch (_: Exception) { "UNKNOWN_WINDOW_RELEASE_FAILED" }
                }
                "enforcement_snapshot" -> {
                    resultData = try {
                        val json = org.json.JSONObject().put("phase", store.phase().name)
                            .put("paused", store.paused).put("pause_remaining_ms", FocusBudget(context).pauseRemaining(store.focusKey))
                            .put("pause_allowance_ms", FocusBudget(context).remaining(store.focusKey, store.pauseLimitMillis())).put("reason_exits_remaining", FocusBudget(context).exitsRemaining())
                            .put("planned", store.session()?.planned == true).put("last_stop", store.lastStopCode)
                            .put("connected", FocusAccessibilityService.live != null)
                            .put("accessibility_enabled", FocusPermissions.accessibilityEnabled(context))
                            .put("usage", usageGranted(context)).put("exact", store.exact())
                            .put("managed_count", store.managedApps.size).put("allow_count", store.whitelist.size)
                            .put("block_count", store.blockedApps.size)
                            .put("assist_enabled", android.os.SystemClock.elapsedRealtime() < ForegroundProbe.enabledUntilElapsed)
                            .put("health", EnforcementHealth.state(store.phase() == Phase.ACTIVE, FocusAccessibilityService.live != null && usageGranted(context)))
                            .put("reason", EnforcementHealth.reason)
                        val aliases = store.targets.mapIndexed { i, pkg -> org.json.JSONObject()
                            .put("alias", "TEST_APP_" + (i + 1)).put("managed", pkg in store.managedApps)
                            .put("allowed", pkg in store.whitelist).put("blocked", pkg in store.blockedApps)
                            .put("protected", AppCatalog(context).protected(pkg)) }
                        json.put("targets", org.json.JSONArray(aliases)).toString()
                    } catch (_: Exception) { "DIAGNOSTIC_UNAVAILABLE" }
                }
                "ui_order_self_test" -> {
                    // Fixed invented labels only: no app inventory, settings or schedule mutations.
                    val names = listOf("微信", "Zoom", "百度", "支付宝", "移动交通大学", "哈啰", "相机", "知乎", "爱读书", "Bing")
                    resultData = try {
                        if (AppDisplayOrder.ordered(names, { it }, { it }) == listOf("相机", "支付宝", "移动交通大学", "哈啰", "爱读书", "百度", "Bing", "微信", "知乎", "Zoom")) "UI_PINNING_AND_PINYIN_PASSED"
                        else "UI_PINNING_AND_PINYIN_FAILED"
                    } catch (_: Exception) { "UI_PINNING_AND_PINYIN_UNAVAILABLE" }
                }
                "classification_self_test" -> {
                    require(store.phase() != Phase.ACTIVE)
                    val prefs = context.getSharedPreferences("lab", Context.MODE_PRIVATE)
                    val keys = listOf("whitelist", "app_overrides", "user_categories", "allowed_categories", "known_categories")
                    val backup = prefs.all.filterKeys { it in keys }
                    try {
                        val apps = AppCatalog(context).apps()
                        val app = apps.first { it.packageName in store.targets }
                        val rules = AppRules(context)
                        rules.refresh(apps)
                        rules.setUserCategory(app, AppCategory.RESEARCH)
                        rules.refresh(apps)
                        check(AppRules(context).classification(app).source == ClassificationSource.USER)
                        check(AppRules(context).classification(app).category == AppCategory.RESEARCH)
                        rules.setAppOverride(app.packageName, null)
                        rules.setCategoryAllowed(AppCategory.RESEARCH, true)
                        check(app.packageName in store.whitelist)
                        rules.setAppOverride(app.packageName, false)
                        check(app.packageName !in store.whitelist)
                        rules.setCategoryAllowed(AppCategory.RESEARCH, false)
                        rules.setAppOverride(app.packageName, true)
                        check(app.packageName in store.whitelist)
                        rules.setAppOverride(app.packageName, null)
                        check(app.packageName !in store.whitelist)
                        rules.setUserCategory(app, null)
                        check(rules.classification(app).source != ClassificationSource.USER)
                        resultData = "CLASSIFICATION_PERSISTENCE_AND_PRECEDENCE_PASSED"
                    } finally {
                        val editor = prefs.edit()
                        keys.forEach { editor.remove(it) }
                        backup.forEach { (key, value) ->
                            when (value) {
                                is String -> editor.putString(key, value)
                                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                            }
                        }
                        check(editor.commit())
                    }
                }
                "start_whitelist" -> {
                    val seconds = intent.getIntExtra("seconds", 30)
                    require(seconds in 1..60)
                    store.startWhitelist(seconds * 1000L)
                    resultData = "STARTED_WHITELIST_TEST"
                }
                "allow_selected_test_app" -> {
                    require(!store.isWhitelistSession || store.phase() != Phase.ACTIVE)
                    require(store.targets.size == 1)
                    val selected = store.targets.first()
                    store.whitelist = if (intent.getBooleanExtra("allowed", false)) store.whitelist + selected else store.whitelist - selected
                    resultData = "TEST_APP_WHITELIST_UPDATED"
                }
                "launch_first_allowed" -> resultData = if (store.whitelist.firstOrNull()?.let { FocusActions.openAllowed(context, it) } == true) "ALLOWED_APP_LAUNCH_REQUESTED" else "ALLOWED_APP_LAUNCH_FAILED"
                "start" -> {
                    val seconds = intent.getIntExtra("seconds", 30)
                    require(seconds in 1..60)
                    require(FocusAccessibilityService.live != null)
                    require(store.targets.isNotEmpty() && store.targets.none { AppCatalog(context).protected(it) })
                    val mode = intent.getStringExtra("mode") ?: "OVERLAY"
                    require(mode == "HOME" || mode == "OVERLAY")
                    val assist = intent.getBooleanExtra("usage_assist", store.usageAssistOptIn)
                    require(!assist || usageGranted(context))
                    store.mode = mode
                    store.start(System.currentTimeMillis(), seconds * 1000L, true)
                    if (assist) {
                        ForegroundProbe.enableForTest(seconds.toLong())
                    }
                    store.log(if (assist) "USAGE_ASSIST_ENABLED" else "USAGE_ASSIST_DISABLED")
                    resultData = "STARTED_BOUNDED_TEST"
                }
                "stop" -> { store.stop(); resultData = "STOPPED" }
                "snapshot" -> resultData = store.report()
                else -> resultData = IntegrationHooks.debug(context, intent) ?: "UNSUPPORTED_OPERATION"
            }
        } catch (_: Exception) { store.stop("DEBUG_COMMAND_FAILED"); resultData = "TEST_NOT_STARTED_CHECK_CONNECTION_TARGETS_AND_PERMISSIONS" }
    }
}
