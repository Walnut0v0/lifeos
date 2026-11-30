package io.lifeos.focuslab

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Observes only our own thread. Saves a fixed classification, never a stack trace or user data. */
class ExecutionPulse(context: Context) {
    private val app = context.applicationContext
    private val watcher = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var pulse = SystemClock.uptimeMillis()
    @Volatile private var active = false
    @Volatile var stage = "IDLE"
    private var reportedStall = false
    private var lastHealth = ""
    private var lastRecord = 0L
    init {
        RuntimeJournal.initialize(app)
        watcher.scheduleWithFixedDelay({
            val gap = SystemClock.uptimeMillis() - pulse
            if (active && gap > ExecutionContinuityPolicy.PULSE_MAX_GAP && !reportedStall) {
                reportedStall = true
                val methods = runCatching { Looper.getMainLooper().thread.stackTrace.map { it.className + "." + it.methodName } }.getOrDefault(emptyList())
                val kind = when {
                    methods.any { it.contains("SharedPreferencesImpl") } -> "PREFS"
                    methods.any { it.contains("Keystore", true) || it.contains("KeyStore") } -> "KEYSTORE"
                    methods.any { it.contains("UsageStatsManager") } -> "USAGE"
                    methods.any { it.contains("PackageManager") } -> "PACKAGES"
                    methods.any { it.contains("BinderProxy") } -> "BINDER"
                    methods.any { it.contains("PlanStore") } -> "PLAN"
                    methods.any { it.contains("MessageQueue.nativePollOnce") } -> "IDLE_OR_SUSPENDED"
                    else -> "OTHER"
                }
                RuntimeJournal.record(app, "MAIN_DELAY_" + stage + "_" + kind, gap)
            }
        }, 1, 1, TimeUnit.SECONDS)
    }
    fun begin() {
        val now = SystemClock.uptimeMillis()
        if (active && ExecutionContinuityPolicy.awakeGap(pulse, now)) RuntimeJournal.record(app, "EXECUTION_AWAKE_GAP", now - pulse)
        pulse = now; reportedStall = false; stage = "PLAN"
    }
    fun finish(executing: Boolean, health: String) {
        active = executing
        val now = SystemClock.uptimeMillis()
        if (health != lastHealth || now - lastRecord >= 300_000) {
            RuntimeJournal.record(app, "HEALTH_" + health.uppercase())
            lastRecord = now; lastHealth = health
        }
        pulse = now; stage = "IDLE"
    }
    fun stop() { active = false; watcher.shutdownNow() }
}
