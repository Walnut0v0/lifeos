package io.lifeos.focuslab

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.widget.RemoteViews

/** Useful cached focus summary. No polling service or keep-alive tricks. */
class FocusWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { update(context) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) { update(context) }
    companion object {
        private var lastRefresh = 0L
        fun count(context: Context) = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, FocusWidgetProvider::class.java)).size
        fun requestPin(context: Context): Boolean = try {
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) false
            else manager.requestPinAppWidget(ComponentName(context, FocusWidgetProvider::class.java), null, null)
        } catch (_: Exception) { false }
        fun tick(context: Context) {
            val elapsed = SystemClock.elapsedRealtime()
            if (elapsed - lastRefresh < 60_000) return
            lastRefresh = elapsed
            update(context)
        }
        fun update(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, FocusWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val store = LabStore(context)
                val active = store.phase() == Phase.ACTIVE && store.isWhitelistSession
                val session = store.session()?.takeIf { active }
                val views = RemoteViews(context.packageName, R.layout.focus_widget)
                val needsReview = IntegrationHooks.attentionNeeded()
                views.setTextViewText(R.id.widget_status, when {
                    needsReview -> "识别权限待恢复"
                    store.paused -> "本段暂停中"
                    active -> "正在专注"
                    else -> "今日安排"
                })
                views.setTextViewText(R.id.widget_range, session?.let { FocusPresentation.range(it.start, it.end) } ?: "打开 LifeOS")
                views.setTextViewText(R.id.widget_hint, IntegrationHooks.widgetHint(context))
                views.setTextViewText(R.id.widget_open, if (needsReview) "检查权限  ›" else if (active) "打开白名单  ›" else "查看今日安排  ›")
                val open = PendingIntent.getActivity(context, 90, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val allowed = PendingIntent.getActivity(context, 91, Intent(context, MainActivity::class.java).putExtra("open_allowed_apps", true), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val review = PendingIntent.getActivity(context, 92, Intent(context, MainActivity::class.java)
                    .putExtra("review_permissions", true), PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_root, if (needsReview) review else open)
                views.setOnClickPendingIntent(R.id.widget_open, if (needsReview) review else if (active) allowed else open)
                val progress = session?.let { FocusPresentation.progress(it.duration, store.focusRemainingMillis()) } ?: 0f
                val ring = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 10f; strokeCap = Paint.Cap.ROUND }
                Canvas(ring).apply {
                    val bounds = RectF(10f, 10f, 118f, 118f)
                    paint.color = Color.rgb(225, 236, 227); drawArc(bounds, -90f, 360f, false, paint)
                    paint.color = Color.rgb(49, 92, 75); drawArc(bounds, -90f, progress * 360f, false, paint)
                }
                views.setImageViewBitmap(R.id.widget_ring, ring)
                manager.updateAppWidget(ids, views)
            } catch (_: Exception) { /* A launcher/widget failure must never stop or prolong focus. */ }
        }
    }
}
