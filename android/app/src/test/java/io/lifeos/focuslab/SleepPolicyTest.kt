package io.lifeos.focuslab

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class SleepPolicyTest {
    private val zone=ZoneId.of("Asia/Singapore")
    private fun at(s:String)=ZonedDateTime.parse(s+"+08:00[Asia/Singapore]").toInstant().toEpochMilli()
    private fun resolve(s:String)=SleepPolicy.resolve(at(s),zone)
    private fun time(hm:String) = at("2026-12-08T${hm}:00")
    private fun block(start:String, end:String, mode:String) =
        PlannedTask(start.replace(":", ""), "", time(start), time(end), mode)
    private fun schedule(vararg tasks:PlannedTask) =
        ScheduleSnapshot(1, time("00:00"), zone.id, time("23:59"), tasks.toList())

    @Test fun scheduledFreeEndsMorningAndGapsDoNotRestartIt() {
        val plan = schedule(block("09:00","10:00","focus"), block("07:30","08:00","free"))
        val before = SleepPolicy.resolvePlan(time("07:30")-1,zone,plan)
        assertEquals(SleepMode.MORNING,before.mode)
        assertEquals(time("07:30"),before.end)
        for (t in listOf("07:30","07:59","08:00","08:30","10:00"))
            assertEquals(SleepMode.FREE,SleepPolicy.resolvePlan(time(t),zone,plan).mode)
        assertEquals(SleepMode.PLANNED_FOCUS,SleepPolicy.resolvePlan(time("09:00"),zone,plan).mode)
    }
    @Test fun newlySyncedFreeAfterNoonHandsOffToAdjacentFocus() {
        val plan=schedule(block("12:15","13:15","free"),block("13:15","14:00","focus"))
            .copy(generatedAt=time("12:15"))
        val loaded=ScheduleCodec.decode(ScheduleCodec.encode(plan))
        assertEquals(SleepMode.FREE,SleepPolicy.resolvePlan(time("12:30"),zone,loaded).mode)
        assertEquals(SleepMode.PLANNED_FOCUS,SleepPolicy.resolvePlan(time("13:15"),zone,loaded).mode)
    }
    @Test fun earlyFreeDoesNotOverrideNightButSpanningSixEndsMorning() {
        val plan=schedule(block("05:30","06:30","free"))
        assertEquals(SleepMode.NIGHT,SleepPolicy.resolvePlan(time("05:59"),zone,plan).mode)
        assertEquals(SleepMode.FREE,SleepPolicy.resolvePlan(time("06:00"),zone,plan).mode)
        assertEquals(SleepMode.FREE,SleepPolicy.resolvePlan(time("07:00"),zone,plan).mode)
        assertEquals(SleepMode.MORNING,SleepPolicy.resolvePlan(time("06:00"),zone,
            schedule(block("05:30","06:00","free"))).mode)
    }
    @Test fun afternoonFreeCountsButExpiredPlansDoNot() {
        val plan=schedule(block("14:00","15:00","free"))
        assertEquals(time("14:00"),SleepPolicy.resolvePlan(time("12:30"),zone,plan).end)
        assertEquals(SleepMode.FREE,SleepPolicy.resolvePlan(time("14:00"),zone,plan).mode)
        val expired=schedule(block("06:00","07:00","free")).copy(validUntil=time("08:00"))
        assertEquals(time("12:00"),SleepPolicy.resolvePlan(time("08:00"),zone,expired).end)
    }
    @Test fun localFocusInsideFreeStillRuns() {
        val now=time("08:00")
        val plan=LocalFocusPolicy.merge(schedule(block("07:00","10:00","free")),
            listOf(LocalFocusBlock("demo","demo",now,time("08:30"))),now)
        assertEquals(SleepMode.PLANNED_FOCUS,SleepPolicy.resolvePlan(now,zone,plan).mode)
        assertEquals(SleepMode.FREE,SleepPolicy.resolvePlan(time("08:30"),zone,plan).mode)
    }
    @Test fun mondayAndWednesdayStartAt2315AndEndAtSix() {
        assertEquals(SleepMode.FREE,resolve("2026-12-07T23:14:59").mode)
        assertEquals(SleepMode.NIGHT,resolve("2026-12-07T23:15:00").mode)
        assertEquals(SleepMode.NIGHT,resolve("2026-12-09T23:15:00").mode)
        assertEquals(SleepMode.MORNING,resolve("2026-12-08T06:00:00").mode)
    }
    @Test fun midnightAndWeekendKeepTheCorrectEveningIdentifier() {
        assertEquals(SleepMode.FREE,resolve("2026-12-05T23:59:59").mode)
        assertEquals("2026-12-05",resolve("2026-12-06T00:00:00").night!!.date.toString())
        assertEquals(resolve("2026-12-07T23:15:00").night,resolve("2026-12-08T05:59:59").night)
    }
    @Test fun morningEndsAtFirstFocusAndDoesNotRestartAfterIt() {
        val focus=listOf(SleepOverride(at("2026-12-08T08:00:00"),at("2026-12-08T09:00:00")))
        assertEquals(SleepMode.MORNING,SleepPolicy.resolve(at("2026-12-08T07:00:00"),zone,focus).mode)
        assertEquals(SleepMode.PLANNED_FOCUS,SleepPolicy.resolve(at("2026-12-08T08:00:00"),zone,focus).mode)
        assertEquals(SleepMode.FREE,SleepPolicy.resolve(at("2026-12-08T09:00:00"),zone,focus).mode)
        assertEquals(SleepMode.FREE,resolve("2026-12-08T12:00:00").mode)
    }
    @Test fun holidayExpiresAndLateTaskReturnsToTheSameSleepNight() {
        val now=at("2026-12-08T01:00:00");val end=at("2026-12-08T02:00:00")
        val focus=listOf(SleepOverride(now,end));val holiday=listOf(SleepOverride(now,end))
        assertEquals(SleepMode.HOLIDAY,SleepPolicy.resolve(now,zone,focus,holiday).mode)
        assertEquals(SleepMode.PLANNED_FOCUS,SleepPolicy.resolve(now,zone,focus).mode)
        assertEquals(SleepMode.NIGHT,SleepPolicy.resolve(end,zone,focus,holiday).mode)
    }
    @Test fun afternoonFirstFocusDoesNotUseTheNoScheduleNoonFallback() {
        val focus=listOf(SleepOverride(at("2026-12-08T14:00:00"),at("2026-12-08T15:00:00")))
        val decision=SleepPolicy.resolve(at("2026-12-08T13:00:00"),zone,focus)
        assertEquals(SleepMode.MORNING,decision.mode);assertEquals(at("2026-12-08T14:00:00"),decision.end)
    }
    @Test fun sleepExceptionsDoNotChangeTheMorningWhitelist() {
        assertFalse(SleepPolicy.sleepExempt(true,false,true))
        assertTrue(SleepPolicy.sleepExempt(false,true,false))
        assertTrue(SleepPolicy.morningExempt(false,true))
        assertTrue(SleepPolicy.morningExempt(true,false))
    }
    @Test fun overnightExemptsDefaultRulesButNeverCancelsAnExplicitFocusTask() {
        val now=at("2026-12-08T01:00:00");val end=at("2026-12-08T02:00:00")
        val span=listOf(SleepOverride(now,end))
        assertEquals(SleepMode.PLANNED_FOCUS,SleepPolicy.resolve(now,zone,span,overnight=span).mode)
        assertEquals(SleepMode.OVERNIGHT_EXEMPT,SleepPolicy.resolve(now,zone,overnight=span).mode)
    }
}
