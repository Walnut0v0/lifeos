package io.lifeos.focuslab

object EffectiveSchedule {
    fun key(task: PlannedTask) = "plan:${task.id}:${task.start}"
    fun apply(plan: ScheduleSnapshot?, extension: (String) -> Long): ScheduleSnapshot? {
        if (plan == null) return null
        val sorted = plan.tasks.sortedBy { it.start }
        return plan.copy(tasks = sorted.mapIndexed { index, task ->
            if (task.mode != "focus") task else task.copy(end = FocusBudgetPolicy.extendedEnd(
                task.start, task.end, extension(key(task)), sorted.getOrNull(index + 1)?.start, plan.validUntil
            ))
        })
    }
}
