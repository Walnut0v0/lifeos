package io.lifeos.focuslab

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Uses the existing plan, whitelist and pause ledger. No independent session or restart loop. */
class BackupFocusService : Service() {
    companion object {
        private const val NOTICE_ID = 943
        private var current: BackupFocusService? = null
        private var requestedKey = ""
        private var requestedAt = 0L
        private var attempts = 0
        private var retryOnResume = false

        fun onActivityResumed() {
            if (retryOnResume && current == null) {
                retryOnResume = false
                attempts = 0
            }
        }

        fun update(context: Context, task: PlannedTask?, status: RecognitionStatus, prepared: Boolean): Boolean {
            val wanted = task != null && status != RecognitionStatus.READY &&
                BackupFocusPolicy.eligible(status, prepared, usageGranted(context),
                Settings.canDrawOverlays(context), context.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
                IntegrationHooks.backupEnabled(context))
            if (!wanted) {
                stop()
                if (status == RecognitionStatus.READY || task == null) {
                    requestedKey = ""
                    attempts = 0
                    retryOnResume = false
                }
                return false
            }
            if (current != null) return true
            val key = EffectiveSchedule.key(requireNotNull(task))
            if (requestedKey != key) {
                requestedKey = key
                attempts = 0
                retryOnResume = false
            }
            val now = SystemClock.elapsedRealtime()
            if (attempts >= 2 || (attempts > 0 && now - requestedAt < 60_000L)) return false
            requestedAt = now
            attempts++
            try {
                context.startForegroundService(Intent(context, BackupFocusService::class.java))
            } catch (_: RuntimeException) {
                retryOnResume = true
                RuntimeJournal.record(context, "BACKUP_START_UNAVAILABLE")
            }
            return false
        }

        fun stop() {
            val service = current ?: return
            current = null
            service.finish()
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val store by lazy { LabStore(this) }
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val catalog by lazy { AppCatalog(this) }
    private var panel: View? = null
    private var ring: FocusRingView? = null
    private var target: String? = null
    private var resumeAt = 0L
    private var reminded = false
    private var blocked = false
    private var requested = 0L
    private var wasAttached = false
    private var sessionKey = ""
    private val poll = object : Runnable {
        override fun run() {
            if (current !== this@BackupFocusService) return
            try {
                PlanRuntime.tick(this@BackupFocusService)
                if (current !== this@BackupFocusService) return
                checkForeground()
                handler.postDelayed(this, 500)
            } catch (_: Exception) {
                RuntimeJournal.record(this@BackupFocusService, "BACKUP_FAILURE")
                stop()
                PlanRuntime.reconcile(this@BackupFocusService)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (current === this) return START_NOT_STICKY
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("backup_focus", "备用专注状态", NotificationManager.IMPORTANCE_LOW))
            val review = PendingIntent.getActivity(this, NOTICE_ID, reviewIntent(), PendingIntent.FLAG_IMMUTABLE)
            val notice = Notification.Builder(this, "backup_focus")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("LifeOS · 备用专注")
                .setContentText("点此恢复应用识别权限")
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOngoing(true).setContentIntent(review).build()
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTICE_ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTICE_ID, notice)
            current = this
            retryOnResume = false
            RuntimeJournal.record(this, "BACKUP_STARTED")
            PlanRuntime.reconcile(this)
            if (current === this) handler.post(poll)
        } catch (_: RuntimeException) {
            retryOnResume = true
            RuntimeJournal.record(this, "BACKUP_START_UNAVAILABLE")
            if (current === this) stop() else stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun reviewIntent() = Intent(this, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("review_permissions", true)

    private fun checkForeground() {
        if (FocusAccessibilityService.live != null || !usageGranted(this) || !Settings.canDrawOverlays(this)) {
            stop()
            PlanRuntime.reconcile(this)
            return
        }
        val active = store.phase() == Phase.ACTIVE && store.session()?.planned == true && store.isWhitelistSession
        val ready = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
            getSystemService(AudioManager::class.java).mode == AudioManager.MODE_NORMAL
        if (!active || !ready || store.paused) {
            hide()
            ForegroundProbe.resetCurrent()
            SleepRuntime.sample(this, null, null, false, false)
            return
        }
        if (sessionKey != store.focusKey) {
            hide()
            sessionKey = store.focusKey
        }
        val candidate = ForegroundProbe.observeCurrent(this)
        val ordinary = candidate != null && candidate in store.managedApps &&
            !catalog.protected(candidate) && !SettingsEntryCatalog.isSettings(this, candidate)
        val resumed = candidate?.let(ForegroundProbe::resumedAt) ?: 0L
        val now = System.currentTimeMillis()
        panel?.let { view ->
            ring?.refresh()
            if (view.isAttachedToWindow) wasAttached = true
            if (OverlayAttachmentPolicy.shouldDiscard(view.isAttachedToWindow, wasAttached, requested, SystemClock.elapsedRealtime())) {
                RuntimeJournal.record(this, "BACKUP_WINDOW_LOST")
                hide()
                ForegroundProbe.resetCurrent()
                return
            }
        }
        val same = target == candidate && resumeAt == resumed && panel != null
        val restricted = ordinary && candidate in store.blockedApps
        val cover = BackupFocusPolicy.mayCover(active, store.paused, ready, ordinary, restricted, resumed, now, same && blocked)
        if (!ordinary || !same || blocked != cover || (!blocked && SystemClock.elapsedRealtime() - requested > 8000)) hide()
        if (panel == null && candidate != null && (cover || (ordinary && !restricted && !reminded && resumed > 0 && now - resumed in 0..5000))) {
            show(candidate, resumed, cover)
        }
        val allowed = candidate?.takeIf { ordinary && !restricted }
        SleepRuntime.sample(this, allowed, allowed, ready, blocked && panel?.isAttachedToWindow == true)
    }

    private fun show(pkg: String, at: Long, cover: Boolean) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(245, 247, 243))
            val padding = (18 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
            addView(TextView(context).apply {
                text = if (cover) "正在专注 · 备用悬浮窗" else "LifeOS 应用识别需要恢复"
                textSize = 18f
                setTextColor(Color.rgb(35, 84, 62))
            })
            if (cover) {
                ring = FocusRingView(context).also { clock ->
                    addView(clock, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, (180 * resources.displayMetrics.density).toInt()))
                }
            }
            fun action(label: String, intent: Intent) {
                addView(Button(context).apply {
                    text = label
                    setOnClickListener {
                        hide()
                        runCatching { startActivity(intent) }
                    }
                })
            }
            action("恢复应用识别", reviewIntent())
            if (cover) {
                action("打开白名单", Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("open_allowed_apps", true))
                action("暂停 / 申请结束", Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("request_exit", true))
            } else addView(Button(context).apply { text = "稍后"; setOnClickListener { hide() } })
        }
        val size = if (cover) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
        val params = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        params.gravity = if (cover) Gravity.CENTER else Gravity.TOP or Gravity.CENTER_HORIZONTAL
        card.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                RuntimeJournal.record(this@BackupFocusService, if (cover) "BACKUP_COVER_ATTACHED" else "BACKUP_REMINDER_ATTACHED")
            }
            override fun onViewDetachedFromWindow(view: View) = Unit
        })
        windows.addView(card, params)
        panel = card
        wasAttached = card.isAttachedToWindow
        requested = SystemClock.elapsedRealtime()
        target = pkg
        resumeAt = at
        blocked = cover
        reminded = true
        RuntimeJournal.record(this, if (cover) "BACKUP_COVER_REQUESTED" else "BACKUP_REMINDER_REQUESTED")
    }

    private fun hide() {
        val old = panel ?: return
        panel = null
        ring = null
        target = null
        blocked = false
        wasAttached = false
        runCatching { windows.removeViewImmediate(old) }
    }

    private fun finish() {
        handler.removeCallbacks(poll)
        hide()
        ForegroundProbe.resetCurrent()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        val unexpected = current === this
        if (unexpected) current = null
        handler.removeCallbacks(poll)
        hide()
        if (unexpected) {
            ForegroundProbe.resetCurrent()
            PlanRuntime.reconcile(applicationContext)
        }
        super.onDestroy()
    }
}
