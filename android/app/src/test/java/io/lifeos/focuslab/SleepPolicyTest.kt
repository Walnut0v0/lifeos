package io.lifeos.focuslab

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class SleepPolicyTest {
    private val zone=ZoneId.of("Asia/Singapore")
    private fun at(s:String)=ZonedDateTime.parse(s+"+08:00[Asia/Singapore]").toInstant().toEpochMilli()
    private fun resolve(s:String)=SleepPolicy.resolve(at(s),zone)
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
