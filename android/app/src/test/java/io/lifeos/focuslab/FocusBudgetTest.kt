package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class FocusBudgetTest {
    @Test fun reasonRequiresMoreThanOneHundredNonWhitespaceCodePoints() {
        assertFalse(FocusBudgetPolicy.canExit("理".repeat(100) + " \n\t　", 0))
        assertTrue(FocusBudgetPolicy.canExit("理".repeat(101), 0))
        assertEquals(100, FocusBudgetPolicy.reasonLength("😀".repeat(100)))
        assertFalse(FocusBudgetPolicy.canExit("😀".repeat(100), 0))
        assertTrue(FocusBudgetPolicy.canExit("理".repeat(101), 2))
        assertFalse(FocusBudgetPolicy.canExit("理".repeat(101), 3))
        assertFalse(FocusBudgetPolicy.canExit("理".repeat(101), -1))
    }
    @Test fun monthRolloverAllowsNewQuotaButClockRollbackDoesNot() {
        assertTrue(FocusBudgetPolicy.monthAllowed("2027-01", "2026-12"))
        assertTrue(FocusBudgetPolicy.monthAllowed("2026-12", "2026-12"))
        assertFalse(FocusBudgetPolicy.monthAllowed("2026-11", "2026-12"))
    }
    @Test fun earlyResumeReturnsUnusedAllowanceAndTotalNeverExceedsThreeMinutes() {
        val first = PauseState().reserve(180_000, 1000, 4)!!
        assertNull(first.reserve(180_000, 2000, 4))
        val resumed = first.resume(61_000, 4)
        assertEquals(60_000, resumed.used)
        val second = resumed.reserve(180_000, 70_000, 4)!!
        assertEquals(120_000, second.reserved)
        assertEquals(180_000, second.consumed(190_000, 4))
        assertNull(second.reserve(180_000, 190_000, 4))
    }
    @Test fun processRecreationPreservesPauseButRebootEndsPauseWithoutRestoringBudget() {
        val saved = PauseState().reserve(180_000, 10_000, 4)!!
        val recreated = saved.copy()
        assertEquals(150_000, recreated.remaining(40_000, 4))
        assertEquals(0, recreated.remaining(100, 5))
        assertEquals(180_000, recreated.consumed(100, 5))
        assertNull(recreated.reserve(180_000, 100, 5))
        assertNull(PauseState().reserve(1000, 0, -1))
    }
    @Test fun tenMinuteTaskTracksMoreThanThreeMinutesAlreadySpent() {
        val cap = FocusBudgetPolicy.MAX_TASK_PAUSE_LIMIT
        val first = PauseState().reserve(cap, 1000, 4, cap)!!
        assertEquals(600_000, first.reserved)
        val resumed = first.resume(241_000, 4)
        assertEquals(240_000, resumed.used)
        assertNull(resumed.reserve(cap, 250_000, 4, FocusBudgetPolicy.PAUSE_LIMIT))
        val second = resumed.reserve(cap, 250_000, 4, cap)!!
        assertEquals(360_000, second.reserved)
        assertEquals(600_000, second.consumed(1, 5))
        assertNull(second.reserve(cap, 610_000, 4, cap))
    }
    @Test fun manualFocusOnlyHandsOffAfterItsOwnExplicitRequestAndNewValidFreePlan() {
        assertTrue(FocusBudgetPolicy.acceptsManualHandoff(true, "one", "one", 2, 1, true, false))
        assertFalse(FocusBudgetPolicy.acceptsManualHandoff(true, "one", "one", 1, 1, true, false))
        assertFalse(FocusBudgetPolicy.acceptsManualHandoff(true, "two", "one", 2, 1, true, false))
        assertFalse(FocusBudgetPolicy.acceptsManualHandoff(true, "one", "", 2, 1, true, false))
        assertFalse(FocusBudgetPolicy.acceptsManualHandoff(true, "one", "one", 2, 1, false, false))
        assertFalse(FocusBudgetPolicy.acceptsManualHandoff(true, "one", "one", 2, 1, true, true))
        assertFalse(FocusBudgetPolicy.acceptsManualHandoff(false, "one", "one", 2, 1, true, false))
    }
    private val start = 1_800_000_000_000L
    private val first = PlannedTask("one", "虚构任务", start, start + 600_000, "focus")
    private fun plan(tasks: List<PlannedTask>) = ScheduleSnapshot(1, start, "Asia/Manila", start + 2 * ScheduleEngine.MAX_TASK, tasks)
    @Test fun pauseExtendsIntoGapButNextFocusStartsAtOriginalAbsoluteTime() {
        val next = first.copy(id = "two", start = first.end + 60_000, end = first.end + 660_000)
        val raw = plan(listOf(first, next))
        val effective = EffectiveSchedule.apply(raw) { if (it == EffectiveSchedule.key(first)) 180_000 else 0 }!!
        ScheduleEngine.validate(effective)
        assertEquals(next.start, effective.tasks[0].end)
        assertEquals(first, raw.tasks[0])
        assertEquals("one", ScheduleEngine.resolve(effective, first.end + 1).task?.id)
        assertEquals("two", ScheduleEngine.resolve(effective, next.start).task?.id)
        assertEquals(next, effective.tasks[1])
    }
    @Test fun adjacentFreeTaskAlsoPreemptsAndPauseCannotExceedValidityOrTwentyFourHours() {
        val free = first.copy(id = "free", start = first.end, end = first.end + 60_000, mode = "free")
        val effective = EffectiveSchedule.apply(plan(listOf(first, free))) { 180_000 }!!
        assertEquals(first.end, effective.tasks[0].end)
        assertNull(ScheduleEngine.resolve(effective, free.start).task)
        val local = first.copy(id = "${LocalFocusPolicy.PREFIX}demo")
        assertEquals(local.end + 180_000, EffectiveSchedule.apply(plan(listOf(local))) { 999_999 }!!.tasks[0].end)
        assertEquals(first.end + 1000, FocusBudgetPolicy.extendedEnd(first.start, first.end, 180_000, null, first.end + 1000))
        assertEquals(start + ScheduleEngine.MAX_TASK, FocusBudgetPolicy.extendedEnd(start, start + ScheduleEngine.MAX_TASK, 180_000, null, Long.MAX_VALUE))
    }
    @Test fun publishedPauseExtendsUpToTenMinutesButStopsAtFreeOrExpiry() {
        val task = first.copy(focusPolicy = TaskFocusPolicy(pauseSeconds = 600))
        val laterFree = first.copy(id = "free", mode = "free", start = first.end + 420_000, end = first.end + 500_000)
        val cap = EffectiveSchedule.apply(plan(listOf(task))) { 900_000 }!!
        assertEquals(first.end + 600_000, cap.tasks.first().end)
        val withFree = EffectiveSchedule.apply(plan(listOf(task, laterFree))) { 600_000 }!!
        assertEquals(laterFree.start, withFree.tasks.first().end)
        assertNull(ScheduleEngine.resolve(withFree, laterFree.start).task)
        // The publisher lowered this task's quota after the original grant was recorded.
        val revised = task.copy(focusPolicy = TaskFocusPolicy(pauseSeconds = 180))
        val withExpiry = EffectiveSchedule.apply(plan(listOf(revised)).copy(validUntil = first.end + 500_000)) { 600_000 }!!
        assertEquals(first.end + 500_000, withExpiry.tasks.first().end)
    }
    @Test fun manualExtensionRequiresBoundedMetadataAndStillExpiresMonotonically() {
        val total = FocusPolicy.MAX_DURATION + 180_000
        val session = Session(start, start + total, true, total + 1000, 4, total, pauseExtension = 180_000)
        assertEquals(Phase.ACTIVE, FocusPolicy.phase(session, 0, 2000, 4))
        assertEquals(Phase.IDLE, FocusPolicy.phase(session, start, total + 1000, 4))
        assertEquals(Phase.FAULT, FocusPolicy.phase(session.copy(pauseExtension = 0), start, 2000, 4))
        assertEquals(Phase.FAULT, FocusPolicy.phase(session.copy(pauseExtension = 180_001), start, 2000, 4))
        assertEquals(Phase.FAULT, FocusPolicy.phase(session, start, 2000, 5))
    }
}
