package io.lifeos.focuslab

enum class SleepChatApp { WECHAT, QQ }
data class SleepMessageToken(val app:SleepChatApp,val receipt:String,val elapsed:Long,val boot:Int)
data class SleepNotificationMetadata(val app:SleepChatApp,val identityHash:String,val messageTime:Long,val postedAt:Long,
    val categoryMessage:Boolean,val summary:Boolean,val ongoing:Boolean)

/** Necessary metadata only. No message, sender, title or raw notification key enters this class. */
class SleepMessageGate {
    private var connectedAt=Long.MAX_VALUE
    private val seen=linkedSetOf<String>()
    private val pending=mutableMapOf<SleepChatApp,SleepMessageToken>()
    fun connected(wall:Long) { connectedAt=wall;pending.clear() }
    fun disconnected() { connectedAt=Long.MAX_VALUE;pending.clear() }
    fun posted(meta:SleepNotificationMetadata,nowWall:Long,nowElapsed:Long,boot:Int,enabled:Boolean,grantInProgress:Boolean):Boolean {
        if(!enabled || !meta.categoryMessage || meta.summary || meta.ongoing || meta.identityHash.length!=64)return false
        if(meta.messageTime<connectedAt || meta.postedAt<connectedAt || nowWall-meta.messageTime !in 0..300000 || nowWall-meta.postedAt !in 0..300000)return false
        val receipt=meta.identityHash+":"+meta.messageTime
        if(receipt in seen)return false
        seen.add(receipt);while(seen.size>2048)seen.remove(seen.first())
        if(grantInProgress)return false // New arrivals during a lease cannot renew or queue another lease.
        pending[meta.app]=SleepMessageToken(meta.app,receipt,nowElapsed,boot)
        return true
    }
    fun token(app:SleepChatApp,elapsed:Long,boot:Int):SleepMessageToken?=pending[app]?.takeIf { it.boot==boot && elapsed-it.elapsed in 0..300000 }
    fun consume(app:SleepChatApp) { pending.remove(app) }
    fun clear() { pending.clear();seen.clear() }
}
