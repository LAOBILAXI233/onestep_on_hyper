package com.hyper.onestep.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyper.onestep.BuildConfig
import com.hyper.onestep.WorkspaceCommandActivity
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun VanStepShellCommandsPage(onBack: () -> Unit) {
    PageScaffold(title = "Shell 命令", onBack = onBack, compact = true) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "在设备的 root shell 中运行以下命令。",
                modifier = Modifier.padding(horizontal = 4.dp),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
            )
            ShellCommandCard("启动工作台", WorkspaceCommandActivity.ACTION_ON_ONE_STEP)
            ShellCommandCard("关闭工作台", WorkspaceCommandActivity.ACTION_OFF_ONE_STEP)
            ShellCommandCard("切换工作台", WorkspaceCommandActivity.ACTION_TOGGLE_ONE_STEP)
        }
    }
}

@Composable
private fun ShellCommandCard(title: String, action: String) {
    val context = LocalContext.current
    val component = "${BuildConfig.APPLICATION_ID}/${WorkspaceCommandActivity::class.java.name}"
    val command = "am start -n $component -a $action"
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = title, modifier = Modifier.weight(1f))
                TextButton(text = "复制", onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText(title, command))
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        Toast.makeText(context, "已复制命令", Toast.LENGTH_SHORT).show()
                    }
                })
            }
            Text(
                text = command,
                modifier = Modifier.fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
            )
        }
    }
}
