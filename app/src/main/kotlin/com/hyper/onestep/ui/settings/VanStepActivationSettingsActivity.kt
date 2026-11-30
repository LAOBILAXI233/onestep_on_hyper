package com.hyper.onestep.ui.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.hyper.onestep.WorkspaceLaunch
import com.hyper.onestep.data.settings.WorkspaceActivation
import com.hyper.onestep.feature.logging.HookDiagnostics
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class VanStepActivationSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.System) }) {
                var enabled by remember { mutableStateOf(WorkspaceActivation.isEnabled(this)) }
                PageScaffold(title = "VanStep 设置", onBack = ::finish) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        Card {
                            WorkspaceMasterSwitch { enabled = it }
                            if (enabled) ArrowPreference(title = "打开工作台", onClick = {
                                startActivity(WorkspaceLaunch.createIntent(WorkspaceLaunch.RIGHT))
                                finish()
                            })
                            ArrowPreference(title = "诊断", onClick = {
                                startActivity(Intent(this@VanStepActivationSettingsActivity,
                                    VanStepDiagnosticsActivity::class.java))
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkspaceMasterSwitch(onChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    var enabled by remember(context) { mutableStateOf(WorkspaceActivation.isEnabled(context)) }
    var pending by remember { mutableStateOf(false) }
    SwitchPreference(
        title = "启用 VanStep",
        summary = "关闭后退出工作台，停用角滑和大爆炸",
        checked = enabled,
        enabled = !pending,
        onCheckedChange = { checked ->
            if (pending) return@SwitchPreference
            pending = true
            requestActivation(context, checked) { error ->
                val current = WorkspaceActivation.isEnabled(context)
                enabled = current
                pending = false
                if (current == checked) onChanged(current)
                else Toast.makeText(context, error ?: "未能保存总开关状态", Toast.LENGTH_SHORT).show()
            }
        },
    )
}

private fun requestActivation(context: Context, enabled: Boolean, onResult: (String?) -> Unit) {
    val main = Handler(Looper.getMainLooper())
    var finished = false
    val timeout = Runnable {
        if (!finished) {
            finished = true
            onResult("窗口服务未响应，请在诊断页检查模块状态")
        }
    }
    val result = object : ResultReceiver(main) {
        override fun onReceiveResult(resultCode: Int, data: Bundle?) {
            if (finished) return
            finished = true
            main.removeCallbacks(timeout)
            onResult(if (resultCode == 1) data?.getString("error") else "窗口服务未返回开关状态")
        }
    }
    try {
        HookDiagnostics.requestActivation(context, enabled, result)
        main.postDelayed(timeout, 2_500L)
    } catch (error: RuntimeException) {
        finished = true
        onResult("无法联系窗口服务")
    }
}
