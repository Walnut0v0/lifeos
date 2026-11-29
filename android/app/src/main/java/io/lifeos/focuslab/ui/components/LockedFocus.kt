package io.lifeos.focuslab.ui.components

import android.app.Activity
import android.app.KeyguardManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lifeos.focuslab.LabStore
import io.lifeos.focuslab.Session

/** Only own focus metadata above the system keyguard. Never launches allowed apps or settings. */
@Composable fun LockedFocus(activity: Activity, store: LabStore, session: Session, remaining: Long) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Text("正在专注", style = MaterialTheme.typography.headlineMedium)
        FocusClock(session, remaining)
        Text("解锁后继续使用白名单应用", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        Button(onClick = { activity.getSystemService(KeyguardManager::class.java).requestDismissKeyguard(activity, null) }, modifier = Modifier.fillMaxWidth()) { Text("解锁继续") }
        Text("解锁后可暂停或申请结束专注", style = MaterialTheme.typography.bodySmall)
    }
}
