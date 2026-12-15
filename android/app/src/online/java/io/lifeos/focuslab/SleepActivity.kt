package io.lifeos.focuslab

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lifeos.focuslab.ui.components.AllowedApps
import io.lifeos.focuslab.ui.components.TodaySchedule
import io.lifeos.focuslab.ui.theme.LifeOsTheme
import kotlinx.coroutines.delay

class SleepActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LifeOsTheme { Surface { var pulse by remember { mutableIntStateOf(0) };LaunchedEffect(Unit) { while(true) { delay(500);pulse++ } };SleepPanel(this,pulse) } } }
    }
    override fun onResume() { super.onResume();IntegrationHooks.resume(this) }
}

@Composable fun SleepPanel(activity:Activity,pulse:Int) {
    PermissionPrompts(activity,pulse,0)
    val decision=remember(pulse) { SleepRuntime.decision(activity) }
    val state=remember(pulse) { SleepRuntime.state }
    var launcher by remember { mutableStateOf(false) }
    var permission by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val store=remember { LabStore(activity) }
    val active=SleepRuntime.isSession(activity)
    val allowed=remember(pulse) { store.whitelist }
    if(launcher)AllowedApps(activity,SleepRuntime.installedApps,allowed) { launcher=false }
    fun openPackage(pkg:String) {
        try { val intent=activity.packageManager.getLaunchIntentForPackage(pkg);if(intent!=null)activity.startActivity(intent) else message="没有找到这个应用，请检查是否已安装" }
        catch (_:Exception) { message="暂时无法打开应用" }
    }
    if(permission)AlertDialog(onDismissRequest={permission=false},title={Text("允许核对QQ和微信的新消息通知")},text={Text("Android的通知访问授权范围较广。LifeOS只使用QQ/微信的来源、消息类别和时间来发放通行，不读取标题、正文、发送者或聊天，也不上传通知。请在系统页面自行打开LifeOS开关；不授权也可使用其余睡眠功能。")},
        confirmButton={TextButton(onClick={permission=false;activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))}) { Text("前往系统授权") }},dismissButton={TextButton(onClick={permission=false}) { Text("暂不授权") }})
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Text(when(decision.mode) { SleepMode.NIGHT -> "今晚，早点休息";SleepMode.MORNING -> "先把早晨留给自己";SleepMode.HOLIDAY -> "假期模式";else -> "睡眠监督" },style=MaterialTheme.typography.headlineMedium)
        if(active)store.session()?.let { Text(FocusPresentation.range(it.start,it.end),style=MaterialTheme.typography.titleLarge) }
        if(decision.mode==SleepMode.MORNING) {
            Text("晨间可用白名单应用、微信和 QQ。第一条日程开始时结束晨间限制，自由安排也算。当天没有安排时，12:00 解除。")
        } else {
            Text("周一、周三23:15；其它日00:00。次晨06:00进入晨间模式。有效任务、通宵例外与假期按LifeOS安排执行。")
            if(state!=null) {
                CircularProgressIndicator(progress={ (state.ordinaryUsed.toFloat()/SleepBudget.ORDINARY).coerceIn(0f,1f) },modifier=Modifier.size(112.dp),strokeWidth=8.dp)
                Text("今晚普通使用：${state.ordinaryUsed/60000} / 15 分钟",style=MaterialTheme.typography.titleLarge)
                Text("白名单和ChatGPT也计入用量；额度用完后仍可用。豆包、DeepSeek不享受睡眠常驻豁免。")
                if(state.unknownMillis>0)Text("有 ${state.unknownMillis/1000} 秒使用状态未能确认；未把它当作精确使用或健康执行。")
                state.grant?.let { grant ->
                    val remaining=(grant.reserved-(SystemClock.elapsedRealtime()-grant.elapsedStart)).coerceAtLeast(0)/1000
                    Text("本次${if(grant.kind==SleepGrantKind.INSOMNIA)"助眠" else "消息"}通行剩余 $remaining 秒")
                    TextButton(onClick={SleepRuntime.finishGrant(activity)}) { Text("提前结束本次通行") }
                }
                Button(enabled=decision.mode==SleepMode.NIGHT && SleepBudget.ordinaryAvailable(state),onClick={SleepRuntime.sleepNow(activity,state.nightStart)}) { Text("直接睡了") }
                Text("助眠额外额度：${(SleepBudget.INSOMNIA-state.insomniaUsed)/1000} 秒；消息处理：${(SleepBudget.MESSAGE-state.messageUsed)/60000} 分钟")
                Button(enabled=decision.mode==SleepMode.NIGHT && !SleepBudget.ordinaryAvailable(state) && state.grant==null && state.insomniaUsed<SleepBudget.INSOMNIA,onClick={
                    SleepRuntime.request(activity,SleepGrantKind.INSOMNIA) { result -> message=result;if(result.startsWith("本次通行已开始"))openPackage(SleepRuntime.BILI) }
                }) { Text("失眠了 · 申请1分钟打开助眠视频") }
                Text("设置好视频定时关闭后可锁屏，额度到期不停止后台或锁屏播放。")
            } else Text("尚未到睡眠时段，或正在加载今晚额度。")
            for(chat in SleepChatApp.entries)Button(enabled=decision.mode==SleepMode.NIGHT && state?.grant==null && (state?.messageUsed ?: SleepBudget.MESSAGE)<SleepBudget.MESSAGE && SleepRuntime.canMessage(chat),onClick={
                SleepRuntime.request(activity,SleepGrantKind.MESSAGE,chat) { result -> message=result;if(result.startsWith("本次通行已开始"))openPackage(if(chat==SleepChatApp.WECHAT)SleepRuntime.WECHAT else SleepRuntime.QQ) }
            }) { Text("处理${if(chat==SleepChatApp.WECHAT)"微信" else "QQ"}新消息 · 最多3分钟") }
            Text(if(SleepRuntime.listenerConnected)"新消息核对已连接；只有可验证的新消息才开放按钮，重复通知不续时。" else "消息核对未连接，其余睡眠规则仍可使用。")
            TextButton(onClick={permission=true}) { Text("了解并开启消息通知核对") }
        }
        if(active)Button(onClick={launcher=true},modifier=Modifier.fillMaxWidth()) { Text("打开当前允许的应用") }
        val plan=remember(pulse / 4) { PlanRuntime.effectivePlan(activity) }
        val now=System.currentTimeMillis()
        TodaySchedule(plan?.tasks.orEmpty(),now,plan==null || !ScheduleEngine.resolve(plan,now).expired)
        if(SleepRuntime.error.isNotBlank())Text(SleepRuntime.error,color=MaterialTheme.colorScheme.error)
        if(message.isNotBlank())Text(message)
        TextButton(onClick={ChangeAccess.open(activity)}) { Text("打开ChatGPT调整LifeOS安排") }
        if(activity is SleepActivity)TextButton(onClick={activity.finish()}) { Text("返回") }
    }
}
