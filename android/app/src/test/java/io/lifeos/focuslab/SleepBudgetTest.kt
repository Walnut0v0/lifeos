package io.lifeos.focuslab
import org.junit.Assert.*
import org.junit.Test
class SleepBudgetTest {
    @Test fun sameNightAndRollbackDoNotReplenishUsedTime() {
        val used=SleepBudgetState(100,ordinaryUsed=800000)
        assertEquals(used,SleepBudget.open(used,100));assertEquals(used,SleepBudget.open(used,50))
        assertEquals(0,SleepBudget.open(used,200).ordinaryUsed)
    }
    @Test fun exemptPhoneUseStillCountsAndReminderIsOnce() {
        var s=SleepBudgetState(100)
        repeat(300) { s=SleepBudget.observe(s,2000,true,true) }
        assertTrue(SleepBudget.reminderDue(s));s=SleepBudget.acknowledgeReminder(s)
        assertFalse(SleepBudget.reminderDue(s));assertFalse(SleepBudget.ordinaryAvailable(SleepBudget.sleepNow(s)))
    }
    @Test fun screenOffBackgroundAndUnknownGapAreNotFabricatedUsage() {
        var s=SleepBudgetState(100)
        s=SleepBudget.observe(s,2000,false,true);s=SleepBudget.observe(s,2000,true,false)
        s=SleepBudget.observe(s,30000,true,true)
        assertEquals(0,s.ordinaryUsed);assertEquals(30000,s.unknownMillis)
    }
    @Test fun insomniaIsOneMinutePerLeaseAndThreePerNight() {
        var s=SleepBudgetState(100)
        repeat(3) { i -> s=SleepBudget.request(s,SleepGrantKind.INSOMNIA,"lease-$i",999999,i*60000L,1);assertEquals(60000,s.grant!!.reserved);s=SleepBudget.close(s,(i+1)*60000L,1) }
        assertEquals(180000,s.insomniaUsed)
        assertNull(SleepBudget.request(s,SleepGrantKind.INSOMNIA,"fourth",60000,200000,1).grant)
    }
    @Test fun messagesNeedEvidenceDoNotRenewAndHaveIndependentThirtyMinuteLimit() {
        var s=SleepBudgetState(100,ordinaryUsed=900000)
        assertEquals(s,SleepBudget.request(s,SleepGrantKind.MESSAGE,"no-message",180000,0,1))
        repeat(10) { i ->
            s=SleepBudget.request(s,SleepGrantKind.MESSAGE,"msg-$i",999999,i*180000L,1,true)
            assertEquals(180000,s.grant!!.reserved)
            assertEquals(s,SleepBudget.request(s,SleepGrantKind.MESSAGE,"another-$i",180000,i*180000L,1,true))
            s=SleepBudget.close(s,(i+1)*180000L,1)
        }
        assertEquals(1800000,s.messageUsed);assertEquals(900000,s.ordinaryUsed)
        assertNull(SleepBudget.request(s,SleepGrantKind.MESSAGE,"eleventh",180000,2000000,1,true).grant)
    }
    @Test fun earlyReturnIsIdempotentAndRebootDoesNotRefundReservations() {
        val start=SleepBudget.request(SleepBudgetState(100),SleepGrantKind.INSOMNIA,"one",60000,0,1)
        val closed=SleepBudget.close(start,10000,1)
        assertEquals(10000,closed.insomniaUsed)
        assertEquals(closed,SleepBudget.request(closed,SleepGrantKind.INSOMNIA,"one",60000,11000,1))
        assertEquals(60000,SleepBudget.close(start,1,2).insomniaUsed)
        assertFalse(SleepBudget.grantActive(start,1,2))
    }
}
