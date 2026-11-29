package io.lifeos.focuslab

import android.content.Context

/** One visible arrival request per absolute task. Never wakes or bypasses the keyguard. */
object FocusArrival {
    fun visible(context: Context) {
        val store = LabStore(context)
        if (store.phase() != Phase.ACTIVE || store.session()?.planned != true) return
        val prefs = PlanStore(context).prefs
        if (prefs.getString("arrival_visible", "") != store.focusKey) prefs.edit()
            .putString("arrival_visible", store.focusKey).putString("arrival_attempted", store.focusKey)
            .putString("arrival_status", "VISIBLE").commit()
    }
    fun reconcile(context: Context) {
        val store = LabStore(context)
        if (store.phase() != Phase.ACTIVE || store.session()?.planned != true || store.paused) return
        val prefs = PlanStore(context).prefs
        val key = store.focusKey
        if (prefs.getString("arrival_attempted", "") == key) return
        val service = FocusAccessibilityService.live ?: return
        if (!service.canPresentPlannedFocus()) return
        // Persist before requesting so service rebinds cannot repeatedly interrupt allowed apps.
        if (!prefs.edit().putString("arrival_attempted", key).putString("arrival_status", "REQUESTED").commit()) return
        if (!service.presentPlannedFocus()) prefs.edit().putString("arrival_status", "REQUEST_FAILED").commit()
    }
}
