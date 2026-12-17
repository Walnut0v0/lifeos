package io.lifeos.focuslab.ui.components

import android.app.Activity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lifeos.focuslab.*

@Composable fun FocusExitDialog(activity: Activity, store: LabStore, pulse: Int, onClose: () -> Unit) {
    val token = remember { store.exitToken }
    var reason by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val budget = remember(activity) { FocusBudget(activity) }
    val limit = remember(pulse) { store.pauseLimitMillis() }
    val available = remember(pulse) { budget.remaining(store.focusKey, limit) }
    val pauseLeft = remember(pulse) { budget.pauseRemaining(store.focusKey) }
    val exits = remember(pulse) { budget.exitsRemaining() }
    val length = FocusBudgetPolicy.reasonLength(reason)
    LaunchedEffect(pulse) {
        if (store.exitToken != token || store.phase() != Phase.ACTIVE) onClose()
    }
    AlertDialog(onDismissRequest = onClose, title = { Text("暂停与结束申请") },
        text = { Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("本段累计最多暂停 ${limit / 1000} 秒。下一段到点优先。")
            Text("本段剩余暂停额度：${(available + 999) / 1000} 秒")
            Button(enabled = pauseLeft > 0 || available > 0, onClick = {
                if (store.exitToken != token) { onClose(); return@Button }
                if (pauseLeft > 0) store.resumePause() else store.pause(available)
                onClose()
            }, modifier = Modifier.fillMaxWidth()) { Text(if (pauseLeft > 0) "提前继续专注" else "暂停（最多剩余额度）") }
            if (BuildConfig.FLAVOR == "online") {
                HorizontalDivider()
                Text("和 GPT 商量调整：发布并同步新安排后生效。仅打开聊天不会解除本段。")
                TextButton(onClick = { IntegrationHooks.copyPlanChange(activity); message = "已复制申请，可粘贴到规划对话" }) { Text("复制计划调整申请") }
                OutlinedButton(onClick = {
                    if (IntegrationHooks.openPlanChange(activity)) onClose() else message = "未找到 ChatGPT 应用，请检查是否已安装。"
                }) { Text("打开 ChatGPT") }
                Text("仅 ChatGPT 临时通行最多 5 分钟，计时继续；返回 LifeOS 后结束通行。", style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
            Text("用理由结束 · 本月剩余 $exits 次")
            OutlinedTextField(reason, { reason = it.take(8000) }, label = { Text("请写下超过 100 字的理由") },
                supportingText = { Text("已写 $length 字（不计空白）；正文不保存、不上传") },
                modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6)
            if (message.isNotBlank()) Text(message)
        } },
        confirmButton = { TextButton(enabled = length > 100 && exits > 0, onClick = {
            if (store.reasonExit(reason, token)) { reason = ""; onClose() }
            else message = "未能结束：请检查本段状态、理由字数及本月额度。"
        }) { Text("提交理由并结束") } },
        dismissButton = { TextButton(onClick = { reason = ""; onClose() }) { Text("返回专注") } })
}
