package io.lifeos.focuslab

import java.time.Instant
import java.time.ZoneId

data class LocalFocusBlock(val id: String, val title: String, val start: Long, val end: Long)

/** Local additions never mutate the authoritative snapshot. Internal IDs cannot occur on the wire. */
object LocalFocusPolicy {
    const val PREFIX = "__local__:"
    fun isLocal(task: PlannedTask) = task.id.startsWith(PREFIX)
    fun validCloud(cloud: ScheduleSnapshot?, now: Long) = cloud?.takeUnless { ScheduleEngine.resolve(it, now).expired }
    fun validateRows(rows: List<LocalFocusBlock>) {
        require(rows.size <= 64 && rows.map { it.id }.distinct().size == rows.size)
        var end = 0L
        rows.sortedBy { it.start }.forEach {
            require(it.id.matches(Regex("[A-Za-z0-9-]{1,64}")))
            require(it.title.isNotBlank() && it.title.length <= 120)
            require(it.start > 0 && it.end > it.start && it.end - it.start <= ScheduleEngine.MAX_TASK)
            require(it.start >= end) { "LOCAL_OVERLAP" }
            end = it.end
        }
    }
    fun validateChange(rows: List<LocalFocusBlock>, replacement: LocalFocusBlock?, id: String,
                       cloud: ScheduleSnapshot?, now: Long, zone: ZoneId, active: Boolean): List<LocalFocusBlock> {
        val currentCloud = validCloud(cloud, now)
        val effective = merge(cloud, rows, now)
        require(!active && ScheduleEngine.resolve(effective, now).task == null) { "FOCUS_ACTIVE" }
        val old = rows.firstOrNull { it.id == id }
        require(old != null || replacement != null) { "LOCAL_NOT_FOUND" }
        require(old == null || old.end > now) { "PAST_READ_ONLY" }
        if (replacement != null) {
            require(replacement.id == id)
            val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            require(replacement.start > now && replacement.end <= day.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()) { "TODAY_OR_TOMORROW" }
            require(currentCloud?.tasks.orEmpty().none { it.mode != "free" && overlaps(replacement.start, replacement.end, it.start, it.end) }) { "LIFEOS_CONFLICT" }
        }
        return (rows.filterNot { it.id == id } + listOfNotNull(replacement)).sortedBy { it.start }.also(::validateRows)
    }
    private fun overlaps(a: Long, b: Long, c: Long, d: Long) = a < d && b > c
    private fun subtract(start: Long, end: Long, blockers: List<Pair<Long, Long>>): List<Pair<Long, Long>> {
        var pieces = listOf(start to end)
        blockers.forEach { (left, right) ->
            pieces = pieces.flatMap { (a, b) ->
                if (!overlaps(a, b, left, right)) listOf(a to b)
                else listOfNotNull((a to minOf(b, left)).takeIf { it.first < it.second },
                    (maxOf(a, right) to b).takeIf { it.first < it.second })
            }
        }
        return pieces
    }
    fun merge(cloud: ScheduleSnapshot?, local: List<LocalFocusBlock>, now: Long): ScheduleSnapshot? {
        if (local.isEmpty()) return cloud
        val authoritative = validCloud(cloud, now)
        val blockers = authoritative?.tasks.orEmpty().filter { it.mode != "free" }.map { it.start to it.end }
        val additions = local.flatMap { row ->
            subtract(row.start, row.end, blockers).map { (start, end) ->
                PlannedTask("$PREFIX${row.id}:$start", row.title, start, end, "focus")
            }
        }
        val occupied = additions.map { it.start to it.end }
        val tasks = authoritative?.tasks.orEmpty().flatMap { task ->
            if (task.mode != "free") listOf(task)
            else subtract(task.start, task.end, occupied).map { (start, end) -> task.copy(start = start, end = end) }
        } + additions
        if (tasks.isEmpty()) return authoritative ?: cloud
        return ScheduleSnapshot(authoritative?.revision ?: 0, minOf(authoritative?.generatedAt ?: now, local.minOf { it.start }),
            authoritative?.timezone ?: cloud?.timezone ?: "Asia/Singapore",
            maxOf(authoritative?.validUntil ?: 0, local.maxOf { it.end } + FocusBudgetPolicy.PAUSE_LIMIT), tasks.sortedBy { it.start },
            authoritative?.sleepCalendar ?: SleepCalendar())
    }
}
