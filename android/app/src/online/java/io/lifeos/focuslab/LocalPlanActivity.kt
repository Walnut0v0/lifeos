package io.lifeos.focuslab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lifeos.focuslab.ui.components.TodaySchedule
import io.lifeos.focuslab.ui.theme.LifeOsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.UUID

class LocalPlanActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LifeOsTheme { Surface { Panel() } } }
    }
    override fun onResume() { super.onResume(); IntegrationHooks.resume(this) }
    @Composable private fun Panel() {
        val store = remember { LocalFocusStore(this) }
        var pulse by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) { while (true) { delay(1000); pulse++ } }
        val cloud = remember(pulse) { EffectiveSchedule.apply(PlanStore(this).load(), FocusBudget(this)::extension) }
        val zone = ZoneId.of(cloud?.timezone ?: FocusExchangeV1.REPORT_ZONE)
        val today = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone).toLocalDate()
        var date by remember { mutableStateOf(today.plusDays(1)) }
        var editing by remember { mutableStateOf<String?>(null) }
        var title by remember { mutableStateOf("") }
        var start by remember { mutableStateOf("") }
        var end by remember { mutableStateOf("") }
        var message by remember { mutableStateOf("") }
        var deleteId by remember { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val rows = remember(pulse) { runCatching { store.load() } }
        val effective = remember(pulse) { PlanRuntime.effectivePlan(this) }
        val now = System.currentTimeMillis()
        val busy = saving || LabStore(this).phase() == Phase.ACTIVE || ScheduleEngine.resolve(effective, now).task != null ||
            SleepRuntime.decision(this, effective, now).mode in setOf(SleepMode.NIGHT, SleepMode.MORNING)
        fun feedback(error: Throwable): String = when (error.message) {
            "FOCUS_ACTIVE" -> "现在处于专注、睡眠或晨间限制中，请结束后再编辑。"
            "LIFEOS_CONFLICT" -> "与LifeOS专注或未支持的时段冲突，请选择空闲时间。"
            "LOCAL_OVERLAP" -> "与另一个本地补充段重叠，请调整时间。"
            "TODAY_OR_TOMORROW" -> "请选择今天或明天尚未开始的时段，结束不晚于后天00:00。"
            "PAST_READ_ONLY", "LOCAL_NOT_FOUND" -> "这个时段已结束或发生变化，请重新查看。"
            else -> "未能保存。请检查时间格式、结束晚于开始、标题不为空；本地记录未改动。"
        }
        fun commit(id: String, block: LocalFocusBlock?) {
            if (saving) return
            saving = true
            scope.launch {
            var saved = false
            try {
                store.change(id, block)
                saved = true
                withContext(Dispatchers.IO) { PlanRuntime.prepare(this@LocalPlanActivity) }
                PlanRuntime.reconcile(this@LocalPlanActivity, true)
                editing = null; title = ""; start = ""; end = ""
                message = if (block == null) "已删除本地补充段，LifeOS安排未改动。" else "已保存到本机，到点自动执行，不需要网络。"
            } catch (error: Exception) { message = if (saved) "计划已保存，执行所需应用规则暂未就绪；请重新打开应用检查权限。" else feedback(error) }
            finally { saving = false }
            pulse++
            }
        }
        deleteId?.let { id ->
            AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("删除本地补充段？") },
                text = { Text("只删除你在手机上添加的这段专注；LifeOS安排保持只读。") },
                confirmButton = { TextButton(onClick = { deleteId = null; commit(id, null) }) { Text("删除") } },
                dismissButton = { TextButton(onClick = { deleteId = null }) { Text("保留") } })
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { finish() }) { Text("返回") }
            Text("离线补充计划", style = MaterialTheme.typography.headlineSmall)
            Text("无网络、未连接LifeOS也能安排明天。仅在LifeOS空闲或未安排的时间添加专注；LifeOS下发的专注不可在手机修改。")
            Text("本地段可以在非专注时间修改、缩短或删除；暂停期间也不能编辑。新同步的LifeOS专注优先，本地段只执行不冲突的剩余部分。假期仍按LifeOS规则放行。")
            TodaySchedule(effective?.tasks.orEmpty(), now, effective == null || !ScheduleEngine.resolve(effective, now).expired)
            if (busy) Text("当前只能查看，专注、睡眠或晨间限制结束后可编辑。", color = MaterialTheme.colorScheme.error)
            if (rows.isFailure) Text("本地计划读取失败，补充计划已放行；原有LifeOS计划不受影响。", color = MaterialTheme.colorScheme.error)
            Text(if (editing == null) "添加专注段" else "修改本地补充段", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(today, today.plusDays(1)).forEach { day ->
                    FilterChip(selected = date == day, enabled = !busy, onClick = { date = day }, label = { Text(if (day == today) "今天" else "明天") })
                }
            }
            Text("$date · $zone", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(title, { title = it.take(120) }, enabled = !busy, label = { Text("要做什么，例如复习课程") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(start, { start = it.take(5) }, enabled = !busy, label = { Text("开始 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(end, { end = it.take(5) }, enabled = !busy, label = { Text("结束 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text("例如08:30–10:00；结束00:00表示当天末尾。跨午夜的安排请分两段添加。", style = MaterialTheme.typography.bodySmall)
            Button(enabled = !busy && rows.isSuccess, onClick = {
                try {
                    val format = DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)
                    val a = date.atTime(LocalTime.parse(start, format)).atZone(zone).toInstant().toEpochMilli()
                    val b = (if (end == "00:00") date.plusDays(1).atStartOfDay() else date.atTime(LocalTime.parse(end, format))).atZone(zone).toInstant().toEpochMilli()
                    val id = editing ?: UUID.randomUUID().toString()
                    commit(id, LocalFocusBlock(id, title.trim(), a, b))
                } catch (_: Exception) { message = "请填写标题及24小时制时间，例如08:30、10:00；结束须晚于开始。" }
            }) { Text(if (editing == null) "添加并启用自动专注" else "保存修改") }
            if (editing != null) TextButton(onClick = { editing = null; title = ""; start = ""; end = "" }) { Text("取消编辑") }
            if (message.isNotBlank()) Text(message)
            Text("这一天的本地补充段", style = MaterialTheme.typography.titleLarge)
            val visible = rows.getOrDefault(emptyList()).filter { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == date }
            if (visible.isEmpty()) Text("还没有本地补充段。")
            visible.forEach { row ->
                ElevatedCard { Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                    Text("${FocusPresentation.range(row.start, row.end, zone)} · 本机补充")
                    val pieces = effective?.tasks.orEmpty().filter { it.id.startsWith("${LocalFocusPolicy.PREFIX}${row.id}:") }
                    if (pieces.sumOf { it.end - it.start } < row.end - row.start) Text("部分或全部与LifeOS专注冲突，执行时以LifeOS为准。")
                    Row {
                        TextButton(enabled = !busy && row.end > now, onClick = {
                            editing = row.id; title = row.title
                            start = FocusPresentation.time(row.start, zone); end = FocusPresentation.time(row.end, zone)
                        }) { Text("修改") }
                        TextButton(enabled = !busy && row.end > now, onClick = { deleteId = row.id }) { Text("删除") }
                    }
                } }
            }
            Text("LifeOS安排 · 只读", style = MaterialTheme.typography.titleLarge)
            val cloudRows = FocusPresentation.today(cloud?.tasks.orEmpty(), date.atStartOfDay(zone).toInstant().toEpochMilli(), zone)
            if (cloudRows.isEmpty()) Text("这一天没有已缓存的LifeOS安排。")
            cloudRows.forEach { Text("${FocusPresentation.range(it.start, it.end, zone)}  ${it.title.ifBlank { "未命名安排" }} · ${if (it.mode == "free") "日常／可补充" else "LifeOS只读"}") }
            if (cloud != null && ScheduleEngine.resolve(cloud, now).expired) Text("以上LifeOS缓存已过期，仅供查看；不会继续执行过期限制。")
        }
    }
}
