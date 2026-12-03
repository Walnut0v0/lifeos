package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class LocalFocusPolicyTest {
    private val zone = ZoneId.of("Asia/Singapore")
    private val now = Instant.parse("2026-12-03T06:00:00Z").toEpochMilli()
    private val hour = 3600000L
    private fun row(a: Int = 1, b: Int = 2, id: String = "sample") = LocalFocusBlock(id, "虚构复习", now + a * hour, now + b * hour)
    private fun task(a: Int, b: Int, mode: String = "focus") = PlannedTask("cloud-$a", "虚构安排", now + a * hour, now + b * hour, mode)
    private fun plan(vararg tasks: PlannedTask) = ScheduleSnapshot(7, now - hour, zone.id, now + 30 * hour, tasks.toList())
    private fun rejected(code: String, action: () -> Unit) {
        try { action(); fail("Expected $code") } catch (error: IllegalArgumentException) { assertEquals(code, error.message) }
    }
    @Test fun noConnectionLocalPlanRunsAtAbsoluteBoundaries() {
        val row = row()
        val merged = LocalFocusPolicy.merge(null, listOf(row), now)!!
        assertEquals(0, merged.revision.toInt())
        assertNull(ScheduleEngine.resolve(merged, row.start - 1).task)
        assertTrue(LocalFocusPolicy.isLocal(ScheduleEngine.resolve(merged, row.start).task!!))
        assertNull(ScheduleEngine.resolve(merged, row.end).task)
        val paused = EffectiveSchedule.apply(merged) { 180000 }!!
        assertEquals(row.end + 180000, paused.tasks.single().end)
    }
    @Test fun freeWindowSplitsForDisplayWithoutChangingCloudOrItsRevision() {
        val cloud = plan(task(0, 4, "free"))
        val merged = LocalFocusPolicy.merge(cloud, listOf(row()), now)!!
        assertEquals(listOf("free", "focus", "free"), merged.tasks.map { it.mode })
        assertEquals(7, merged.revision.toInt())
        assertEquals(1, cloud.tasks.size)
        assertEquals(now + 4 * hour, cloud.tasks.single().end)
        merged.tasks.zipWithNext().forEach { (a, b) -> assertTrue(a.end <= b.start) }
    }
    @Test fun newCloudFocusWinsAndOnlyNonConflictingLocalPiecesRemain() {
        val local = row(1, 5)
        val cloud = plan(task(2, 4))
        val merged = LocalFocusPolicy.merge(cloud, listOf(local), now)!!
        assertEquals(listOf(now + hour, now + 2 * hour, now + 4 * hour), merged.tasks.map { it.start })
        assertEquals(cloud.tasks.single(), ScheduleEngine.resolve(merged, now + 3 * hour).task)
        assertEquals(now + 5 * hour, local.end)
        assertTrue(ScheduleEngine.resolve(merged, now + 4 * hour).task!!.let(LocalFocusPolicy::isLocal))
    }
    @Test fun expiredCloudCannotBeExtendedByLaterLocalPlan() {
        val cloud = plan(task(1, 2)).copy(validUntil = now + 2 * hour)
        val merged = LocalFocusPolicy.merge(cloud, listOf(row(4, 5)), now + 3 * hour)!!
        assertTrue(merged.tasks.all(LocalFocusPolicy::isLocal))
        assertEquals(SleepCalendar(), merged.sleepCalendar)
    }
    @Test fun insertionCannotOverlapCachedCloudFocusEvenOfflineOrUnknownMode() {
        rejected("LIFEOS_CONFLICT") { LocalFocusPolicy.validateChange(emptyList(), row(), "sample", plan(task(1, 3)), now, zone, false) }
        rejected("LIFEOS_CONFLICT") { LocalFocusPolicy.validateChange(emptyList(), row(), "sample", plan(task(1, 3, "unknown")), now, zone, false) }
        assertEquals(listOf(row()), LocalFocusPolicy.validateChange(emptyList(), row(), "sample", plan(task(1, 3, "free")), now, zone, false))
    }
    @Test fun localShorteningAndDeletionAllowedOutsideFocusButNotAtStartOrWhilePaused() {
        val old = row(1, 4)
        val shorter = old.copy(end = old.end - hour)
        assertEquals(listOf(shorter), LocalFocusPolicy.validateChange(listOf(old), shorter, old.id, null, now, zone, false))
        assertTrue(LocalFocusPolicy.validateChange(listOf(old), null, old.id, null, now, zone, false).isEmpty())
        rejected("FOCUS_ACTIVE") { LocalFocusPolicy.validateChange(listOf(old), null, old.id, null, old.start, zone, false) }
        rejected("FOCUS_ACTIVE") { LocalFocusPolicy.validateChange(listOf(old), shorter, old.id, null, now, zone, true) }
        rejected("FOCUS_ACTIVE") { LocalFocusPolicy.validateChange(listOf(old), null, old.id, plan(task(0, 1)), now, zone, false) }
    }
    @Test fun localIdsCannotTargetCloudTasksAndOverlapAndPastAreRejected() {
        rejected("LOCAL_NOT_FOUND") { LocalFocusPolicy.validateChange(emptyList(), null, "cloud-1", plan(task(1, 2)), now, zone, false) }
        rejected("LOCAL_OVERLAP") { LocalFocusPolicy.validateChange(listOf(row()), row(1, 3, "other"), "other", null, now, zone, false) }
        rejected("PAST_READ_ONLY") { LocalFocusPolicy.validateChange(listOf(row(-2, -1)), null, "sample", null, now, zone, false) }
        rejected("TODAY_OR_TOMORROW") { LocalFocusPolicy.validateChange(emptyList(), row(60, 61), "sample", null, now, zone, false) }
    }
    @Test fun holidayPreservedAndLocalPauseCannotCrossCloudBoundary() {
        val calendar = SleepCalendar(holidays = listOf(SleepOverride(now, now + 12 * hour)))
        val cloud = plan(task(2, 4)).copy(sleepCalendar = calendar)
        val merged = LocalFocusPolicy.merge(cloud, listOf(row()), now)!!
        assertEquals(calendar, merged.sleepCalendar)
        val adjusted = EffectiveSchedule.apply(merged) { 180000 }!!
        assertEquals(now + 2 * hour, adjusted.tasks.first().end)
        assertEquals(SleepMode.HOLIDAY, SleepPolicy.resolve(now + hour, zone, adjusted.tasks.map { SleepOverride(it.start, it.end) }, calendar.holidays, emptyList()).mode)
    }
}
