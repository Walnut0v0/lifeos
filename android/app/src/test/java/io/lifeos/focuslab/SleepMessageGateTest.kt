package io.lifeos.focuslab
import org.junit.Assert.*
import org.junit.Test
class SleepMessageGateTest {
    private val message=SleepNotificationMetadata(SleepChatApp.WECHAT,"a".repeat(64),1100,1100,true,false,false)
    @Test fun onlyFreshMessageMetadataCreatesAToken() {
        val gate=SleepMessageGate();gate.connected(1000)
        assertFalse(gate.posted(message.copy(categoryMessage=false),1200,20,1,true,false))
        assertFalse(gate.posted(message.copy(summary=true),1200,20,1,true,false))
        assertFalse(gate.posted(message.copy(messageTime=900),1200,20,1,true,false))
        assertTrue(gate.posted(message,1200,20,1,true,false))
        assertNotNull(gate.token(SleepChatApp.WECHAT,21,1));assertNull(gate.token(SleepChatApp.QQ,21,1))
    }
    @Test fun duplicateReplayDisconnectExpiryAndRebootDoNotGrantTime() {
        val gate=SleepMessageGate();gate.connected(1000)
        assertTrue(gate.posted(message,1200,20,1,true,false));gate.consume(SleepChatApp.WECHAT)
        assertFalse(gate.posted(message,1201,21,1,true,false))
        gate.connected(1300);assertFalse(gate.posted(message,1400,30,1,true,false))
        gate.disconnected();assertNull(gate.token(SleepChatApp.WECHAT,31,1))
        gate.connected(1000);gate.posted(message.copy(messageTime=1500,postedAt=1500),1600,100,1,true,false)
        assertNull(gate.token(SleepChatApp.WECHAT,101,2));assertNull(gate.token(SleepChatApp.WECHAT,300101,1))
    }
    @Test fun messagesDuringLeaseCannotQueueOrExtendAccess() {
        val gate=SleepMessageGate();gate.connected(1000)
        assertFalse(gate.posted(message,1200,20,1,true,true))
        assertNull(gate.token(SleepChatApp.WECHAT,21,1))
        assertFalse(gate.posted(message,1300,30,1,true,false))
        assertFalse(gate.posted(message.copy(messageTime=1400,postedAt=1400),1500,40,1,false,false))
    }
}
