package io.lifeos.focuslab
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
class SleepPersistenceTest {
    @Test fun calendarOverridesSurviveEffectiveScheduleAndFullSnapshotRoundTrip() {
        val a=Instant.parse("2026-12-03T00:00:00Z").toEpochMilli()
        val plan=ScheduleSnapshot(1,a,"Asia/Singapore",a+86400000,emptyList(),SleepCalendar(listOf(SleepOverride(a,a+3600000)),listOf(SleepOverride(a+4000000,a+5000000))))
        assertEquals(plan,ScheduleCodec.decode(ScheduleCodec.encode(plan)))
        assertEquals(plan.sleepCalendar,EffectiveSchedule.apply(plan) { 0 }!!.sleepCalendar)
        assertNotEquals(plan,plan.copy(sleepCalendar=SleepCalendar()))
    }
    @Test fun reservedLeaseAndIdempotentReceiptPersistAcrossReload() {
        val value=SleepBudget.request(SleepBudgetState(123),SleepGrantKind.INSOMNIA,"test-receipt",60000,20,1)
        val copy=SleepBudgetCodec.decode(SleepBudgetCodec.encode(value))
        assertEquals(value,copy)
        val closed=SleepBudget.close(copy,30020,1)
        assertEquals(closed,SleepBudget.request(SleepBudgetCodec.decode(SleepBudgetCodec.encode(closed)),SleepGrantKind.INSOMNIA,"test-receipt",60000,40000,1))
    }
}
