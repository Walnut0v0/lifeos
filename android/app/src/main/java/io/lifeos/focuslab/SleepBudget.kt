package io.lifeos.focuslab

enum class SleepGrantKind { INSOMNIA, MESSAGE }
data class SleepGrant(val kind:SleepGrantKind,val receipt:String,val reserved:Long,val elapsedStart:Long,val boot:Int,val chatApp:SleepChatApp?=null)
data class SleepBudgetState(val nightStart:Long,val ordinaryUsed:Long=0,val insomniaUsed:Long=0,val messageUsed:Long=0,
    val reminded:Boolean=false,val retiredReceipts:Set<String> = emptySet(),val grant:SleepGrant?=null,val unknownMillis:Long=0) {
    init {
        require(ordinaryUsed in 0..SleepBudget.ORDINARY && insomniaUsed in 0..SleepBudget.INSOMNIA && messageUsed in 0..SleepBudget.MESSAGE && unknownMillis>=0)
        require(grant==null || (grant.reserved>0 && grant.elapsedStart>=0 && grant.receipt.isNotBlank()))
    }
}

/** Pure ledger. Persist each returned state atomically before granting access. No notification content. */
object SleepBudget {
    const val ORDINARY=15*60_000L
    const val REMINDER=10*60_000L
    const val INSOMNIA=3*60_000L
    const val MESSAGE=30*60_000L
    fun open(previous:SleepBudgetState?,nightStart:Long):SleepBudgetState = when {
        previous==null -> SleepBudgetState(nightStart)
        nightStart>previous.nightStart -> SleepBudgetState(nightStart)
        else -> previous // Same evening, restart or wall-clock rollback never replenishes budgets.
    }
    fun observe(state:SleepBudgetState,duration:Long,screenReady:Boolean,usableForeground:Boolean,
        ownOrSystemControl:Boolean=false,evidenceKnown:Boolean=true):SleepBudgetState {
        require(duration>=0)
        if(!evidenceKnown || duration>2500)return state.copy(unknownMillis=state.unknownMillis+duration)
        if(!screenReady || !usableForeground || ownOrSystemControl || state.grant!=null)return state
        // Includes an exempt app: exemption affects blocking, not ordinary usage accounting.
        return state.copy(ordinaryUsed=minOf(ORDINARY,state.ordinaryUsed+duration))
    }
    fun reminderDue(state:SleepBudgetState)=!state.reminded && state.ordinaryUsed>=REMINDER
    fun acknowledgeReminder(state:SleepBudgetState)=state.copy(reminded=true)
    fun sleepNow(state:SleepBudgetState)=state.copy(ordinaryUsed=ORDINARY,reminded=true)
    fun ordinaryAvailable(state:SleepBudgetState)=state.ordinaryUsed<ORDINARY
    fun grantActive(state:SleepBudgetState,elapsed:Long,boot:Int):Boolean=state.grant?.let {
        it.boot==boot && elapsed>=it.elapsedStart && elapsed-it.elapsedStart<it.reserved
    } ?: false
    fun expire(state:SleepBudgetState,elapsed:Long,boot:Int)=if(state.grant!=null && !grantActive(state,elapsed,boot))close(state,elapsed,boot) else state
    fun request(state:SleepBudgetState,kind:SleepGrantKind,receipt:String,requested:Long,elapsed:Long,boot:Int,
        freshMessageAuthorized:Boolean=false,chatApp:SleepChatApp?=null):SleepBudgetState {
        require(receipt.isNotBlank() && receipt.length<=128 && requested>0 && elapsed>=0)
        if(state.grant?.receipt==receipt || receipt in state.retiredReceipts)return state
        if(state.grant!=null || (kind==SleepGrantKind.MESSAGE && !freshMessageAuthorized))return state
        val cap=if(kind==SleepGrantKind.INSOMNIA)60_000L else 3*60_000L
        val remaining=if(kind==SleepGrantKind.INSOMNIA)INSOMNIA-state.insomniaUsed else MESSAGE-state.messageUsed
        val amount=minOf(requested,cap,remaining)
        if(amount<=0)return state
        val grant=SleepGrant(kind,receipt,amount,elapsed,boot,chatApp)
        return if(kind==SleepGrantKind.INSOMNIA)state.copy(insomniaUsed=state.insomniaUsed+amount,grant=grant)
            else state.copy(messageUsed=state.messageUsed+amount,grant=grant)
    }
    fun close(state:SleepBudgetState,elapsed:Long,boot:Int):SleepBudgetState {
        val grant=state.grant ?: return state
        // Reserve first. Unknown boot/clock must not refund a previously authorized lease.
        val unused=if(grant.boot==boot && elapsed>=grant.elapsedStart)(grant.reserved-(elapsed-grant.elapsedStart)).coerceAtLeast(0) else 0L
        return state.copy(grant=null,retiredReceipts=state.retiredReceipts+grant.receipt,
            insomniaUsed=state.insomniaUsed-if(grant.kind==SleepGrantKind.INSOMNIA)unused else 0L,
            messageUsed=state.messageUsed-if(grant.kind==SleepGrantKind.MESSAGE)unused else 0L)
    }
}
