package io.lifeos.focuslab

/** Local status only. Never infer a revoked grant from a missing service instance. */
enum class RecognitionStatus(val hint: String) {
    READY("应用识别已连接"),
    RECONNECTING("识别开关已开，等待系统连接。暂未拦截"),
    DISABLED("应用识别开关未开启。点此检查权限"),
    UNKNOWN("暂时无法核对识别开关。点此检查"),
    USAGE_MISSING("未获使用情况访问权限。点此检查"),
    PREPARING("正在准备应用清单，暂未拦截");

    /** Interrupt only for a confirmed missing permission during a selected task. */
    fun needsReminder(remaining: Long, active: Boolean) =
        remaining > 0 && !active && (this == DISABLED || this == USAGE_MISSING)

    companion object {
        fun resolve(connected: Boolean, enabled: Boolean?, usage: Boolean, prepared: Boolean) = when {
            !connected -> when (enabled) {
                true -> RECONNECTING
                false -> DISABLED
                null -> UNKNOWN
            }
            !usage -> USAGE_MISSING
            !prepared -> PREPARING
            else -> READY
        }
    }
}
