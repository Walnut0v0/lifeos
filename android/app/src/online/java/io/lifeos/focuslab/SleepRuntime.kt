package io.lifeos.focuslab

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.*
import java.time.*
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Online-only coordinator. Disk, package scan and notification evidence remain on one IO actor. */
object SleepRuntime {
    const val GPT="com.openai.chatgpt"
    const val BILI="tv.danmaku.bili"
    const val WECHAT="com.tencent.mm"
    const val QQ="com.tencent.mobileqq"
    // Public application identifiers, not an exported device application inventory.
    private val noExemption=setOf("com.larus.nova","com.deepseek.chat")
    private val worker=Executors.newSingleThreadExecutor()
    private val pending=AtomicBoolean()
    private val main=Handler(Looper.getMainLooper())
    private var ledger:SleepLedgerStore?=null
    private var loaded=false
    private var previousElapsed=0L
    private var previousNight=0L
    private var previousUsable=false
    private var previousReady=false
    private var previousKnown=false
    private var previousWall=0L
    private var previousBoot=-1
    private var reminderPosted=false
    @Volatile private var lastSampleRequest=0L
    @Volatile var state:SleepBudgetState?=null;private set
    @Volatile var error="";private set
    @Volatile private var billable=emptySet<String>()
    @Volatile var installedApps:List<LabApp> = emptyList();private set
    private val messages=SleepMessageGate()
    @Volatile var listenerConnected=false;private set
    @Volatile private var permits=emptySet<SleepChatApp>()
    fun enabled(context:Context)=PlanStore(context).prefs.getBoolean("sleep_enabled",true)
    fun isSession(context:Context)=LabStore(context).let { it.session()?.planned==true && it.focusKey.startsWith("plan:__sleep__:") }
    fun decision(context:Context,plan:ScheduleSnapshot?=PlanRuntime.effectivePlan(context),now:Long=System.currentTimeMillis()):SleepDecision {
        if(!enabled(context))return SleepDecision(SleepMode.FREE)
        val valid=plan?.takeIf { !ScheduleEngine.resolve(it,now).expired }
        val zone=runCatching { ZoneId.of(plan?.timezone ?: FocusExchangeV1.REPORT_ZONE) }.getOrDefault(ZoneId.of(FocusExchangeV1.REPORT_ZONE))
        return SleepPolicy.resolve(now,zone,valid?.tasks.orEmpty().filter { it.mode=="focus" }.map { SleepOverride(it.start,it.end) },valid?.sleepCalendar?.holidays.orEmpty(),valid?.sleepCalendar?.overnight.orEmpty())
    }
    fun virtualTask(context:Context,plan:ScheduleSnapshot?,now:Long):PlannedTask? {
        if(error.isNotEmpty())return null
        val d=decision(context,plan,now)
        if(d.mode !in setOf(SleepMode.NIGHT,SleepMode.MORNING))return null
        if(d.mode==SleepMode.NIGHT && state?.nightStart!=d.night?.start)return null // Load and commit before enforcement.
        val date=Instant.ofEpochMilli(now).atZone(ZoneId.of(plan?.timezone ?: FocusExchangeV1.REPORT_ZONE)).toLocalDate()
        val start=d.night?.start ?: date.atTime(6,0).atZone(ZoneId.of(plan?.timezone ?: FocusExchangeV1.REPORT_ZONE)).toInstant().toEpochMilli()
        return PlannedTask("__sleep__:${d.mode}:$start",if(d.mode==SleepMode.NIGHT)"睡眠模式" else "晨间专注",start,d.end!!,"focus")
    }
    fun nextBoundary(context:Context,plan:ScheduleSnapshot?,now:Long):Long? {
        if(!enabled(context))return null
        val zone=ZoneId.of(plan?.timezone ?: FocusExchangeV1.REPORT_ZONE);val date=Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val times=(0L..2L).flatMap { offset ->
            val day=date.plusDays(offset);val night=SleepPolicy.night(day,zone)
            listOf(night.start,night.end,day.atTime(6,0).atZone(zone).toInstant().toEpochMilli(),day.atTime(12,0).atZone(zone).toInstant().toEpochMilli())
        }+plan?.sleepCalendar?.let { (it.holidays+it.overnight).flatMap { span -> listOf(span.start,span.end) } }.orEmpty()
        return (times+listOfNotNull(decision(context,plan,now).end)).filter { it>now }.minOrNull()
    }
    fun whitelist(context:Context,base:Set<String>):Set<String> {
        if(!isSession(context))return base
        if(error.isNotEmpty())return LabStore(context).managedApps
        return when(decision(context).mode) {
            SleepMode.MORNING -> base+WECHAT+QQ
            SleepMode.NIGHT -> {
                val budget=state ?: return LabStore(context).managedApps // Unknown persistence fails open.
                var allowed=(base-noExemption)+GPT
                if(SleepBudget.ordinaryAvailable(budget))allowed+=LabStore(context).managedApps
                if(SleepBudget.grantActive(budget,SystemClock.elapsedRealtime(),LabStore(context).boot())) {
                    val grant=budget.grant!!
                    allowed+=if(grant.kind==SleepGrantKind.INSOMNIA)setOf(BILI) else if(listenerConnected)grant.chatApp?.let { setOf(if(it==SleepChatApp.WECHAT)WECHAT else QQ) }.orEmpty() else emptySet()
                }
                allowed
            }
            else -> LabStore(context).managedApps
        }
    }
    fun prepare(context:Context,apps:List<LabApp>) {
        installedApps=apps
        val app=context.applicationContext
        worker.execute {
            try {
            val excluded=mutableSetOf(app.packageName)
            val catalog=AppCatalog(app)
            apps.filter { catalog.isHome(it.packageName) || SettingsEntryCatalog.isSettings(app,it.packageName) }.forEach { excluded+=it.packageName }
            app.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage?.let { excluded+=it }
            app.getSystemService(android.view.inputmethod.InputMethodManager::class.java).inputMethodList.forEach { excluded+=it.packageName }
            billable=apps.map { it.packageName }.toSet()-excluded
            } catch (_:Exception) { error="应用使用计量暂不可用，睡眠限制已暂时放行" }
        }
        sample(context,null,null,false,false)
    }
    fun sample(context:Context,candidate:String?,window:String?,screenReady:Boolean,covered:Boolean) {
        val requestAt=SystemClock.elapsedRealtime()
        if(lastSampleRequest>0 && requestAt-lastSampleRequest in 0..999)return
        if(!pending.compareAndSet(false,true))return
        lastSampleRequest=requestAt
        val app=context.applicationContext;val at=SystemClock.elapsedRealtime();val wall=System.currentTimeMillis();val boot=LabStore(app).boot()
        val known=candidate!=null && candidate==window
        val usable=known && !covered && candidate in billable
        worker.execute {
            try {
                if(!loaded) { ledger=SleepLedgerStore(app);state=ledger!!.read();loaded=true;app.getSystemService(NotificationManager::class.java).cancel(940) }
                if(!enabled(app)) { previousElapsed=0;return@execute }
                val d=decision(app,now=wall)
                if(d.mode!=SleepMode.NIGHT) {
                    state?.takeIf { it.grant!=null }?.let { old -> val next=SleepBudget.close(old,at,boot);ledger!!.write(next);state=next }
                    if(reminderPosted) { app.getSystemService(NotificationManager::class.java).cancel(940);reminderPosted=false }
                    previousElapsed=0;publishPermits(at,boot);return@execute
                }
                var next=SleepBudget.open(state,d.night!!.start)
                next=SleepBudget.expire(next,at,boot)
                if(previousElapsed>0 && previousNight==next.nightStart && previousBoot==boot) {
                    val delta=at-previousElapsed
                    val aligned=wall>=previousWall && kotlin.math.abs((wall-previousWall)-delta)<=1000
                    next=SleepBudget.observe(next,delta.coerceAtLeast(0),screenReady && previousReady,usable && previousUsable,evidenceKnown=aligned && known && previousKnown)
                }
                previousElapsed=at;previousWall=wall;previousNight=next.nightStart;previousBoot=boot
                previousKnown=known;previousReady=screenReady;previousUsable=usable
                if(SleepBudget.reminderDue(next)) { next=SleepBudget.acknowledgeReminder(next);ledger!!.write(next);state=next;notifyReminder(app,next.nightStart) }
                if(next!=state) { ledger!!.write(next);state=next }
                publishPermits(at,boot)
            } catch (_:Exception) { error="睡眠额度暂时无法安全保存，已放行，请打开应用检查" }
            finally { pending.set(false) }
        }
    }
    private fun publishPermits(elapsed:Long,boot:Int) { permits=SleepChatApp.entries.filter { messages.token(it,elapsed,boot)!=null }.toSet() }
    fun canMessage(app:SleepChatApp)=listenerConnected && app in permits
    fun listener(context:Context,connected:Boolean) {
        worker.execute {
            listenerConnected=connected
            if(connected)messages.connected(System.currentTimeMillis()) else {
                messages.disconnected();permits=emptySet()
                try { state?.takeIf { it.grant?.kind==SleepGrantKind.MESSAGE }?.let { old ->
                    val next=SleepBudget.close(old,SystemClock.elapsedRealtime(),LabStore(context).boot());ledger?.write(next);state=next
                } } catch (_:Exception) { error="消息通行无法安全结算，睡眠限制已暂时放行" }
            }
        }
    }
    fun posted(context:Context,meta:SleepNotificationMetadata) {
        val app=context.applicationContext;val at=SystemClock.elapsedRealtime();val now=System.currentTimeMillis();val boot=LabStore(app).boot()
        worker.execute {
            if(!listenerConnected || !loaded || state==null || decision(app).mode!=SleepMode.NIGHT)return@execute
            messages.posted(meta,now,at,boot,enabled(app),state?.grant!=null);publishPermits(at,boot)
        }
    }
    fun request(context:Context,kind:SleepGrantKind,chat:SleepChatApp?=null,reply:(String)->Unit) {
        val app=context.applicationContext
        worker.execute {
            val result=try {
                val before=state ?: error("NOT_READY")
                require(decision(app).mode==SleepMode.NIGHT && before.nightStart==decision(app).night!!.start)
                if(kind==SleepGrantKind.INSOMNIA)require(!SleepBudget.ordinaryAvailable(before))
                val at=SystemClock.elapsedRealtime();val boot=LabStore(app).boot();val current=SleepBudget.expire(before,at,boot)
                val token=chat?.let { messages.token(it,at,boot) }?.takeIf { listenerConnected }
                val receipt=if(kind==SleepGrantKind.MESSAGE)token?.receipt ?: error("NO_NEW_MESSAGE") else UUID.randomUUID().toString()
                val next=SleepBudget.request(current,kind,receipt,if(kind==SleepGrantKind.INSOMNIA)60000 else 180000,at,boot,token!=null,chat)
                require(next.grant!=null && next.grant.receipt==receipt)
                ledger!!.write(next);state=next
                if(chat!=null)messages.consume(chat);publishPermits(at,boot)
                main.post { FocusAccessibilityService.live?.clearOverlay("本次睡眠临时通行已开始") }
                "本次通行已开始，到期自动恢复限制"
            } catch (_:Exception) { "没有可用额度或有效新消息，未开放通行" }
            main.post { reply(result) }
        }
    }
    fun sleepNow(context:Context,expectedNight:Long,finished:()->Unit={}) {
        val app=context.applicationContext
        worker.execute { try {
            val old=state ?: return@execute
            if(old.nightStart!=expectedNight || decision(app).mode!=SleepMode.NIGHT)return@execute
            val next=SleepBudget.sleepNow(SleepBudget.close(old,SystemClock.elapsedRealtime(),LabStore(app).boot()));ledger!!.write(next);state=next
            main.post { FocusAccessibilityService.live?.recheckForeground() }
        } catch (_:Exception) { error="额度保存失败，当前暂时放行" } finally { finished() } }
    }
    fun finishGrant(context:Context) { worker.execute { try {
        val old=state ?: return@execute;val next=SleepBudget.close(old,SystemClock.elapsedRealtime(),LabStore(context).boot());ledger!!.write(next);state=next
    } catch (_:Exception) { error="额度保存失败，当前暂时放行" } } }
    fun arrive(context:Context) {
        val store=LabStore(context);val prefs=PlanStore(context).prefs
        if(prefs.getString("sleep_arrival_key","")==store.focusKey)return
        val service=FocusAccessibilityService.live ?: return
        if(!service.canPresentPlannedFocus())return
        prefs.edit().putString("sleep_arrival_key",store.focusKey).apply()
        service.presentPlannedFocus()
    }
    private fun notifyReminder(context:Context,night:Long) {
        val manager=context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("sleep-reminder","睡眠提醒",NotificationManager.IMPORTANCE_DEFAULT))
        val open=PendingIntent.getActivity(context,940,Intent(context,SleepActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val sleep=PendingIntent.getBroadcast(context,941,Intent(context,SleepActionReceiver::class.java).putExtra("night",night),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try { manager.notify(940,Notification.Builder(context,"sleep-reminder").setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("今晚已用手机10分钟").setContentText("还剩5分钟普通使用额度，也可以现在睡觉。")
            .setContentIntent(open).addAction(Notification.Action.Builder(null,"直接睡了",sleep).build()).setAutoCancel(true).build()) } catch (_:SecurityException) { }
        reminderPosted=true
    }
}

class SleepActionReceiver:android.content.BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) { val result=goAsync();SleepRuntime.sleepNow(context,intent.getLongExtra("night",-1)) { result.finish() } }
}
