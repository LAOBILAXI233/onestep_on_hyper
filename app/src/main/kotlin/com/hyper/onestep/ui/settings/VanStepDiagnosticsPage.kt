package com.hyper.onestep.ui.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.util.DisplayMetrics
import android.view.Display
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyper.onestep.BuildConfig
import com.hyper.onestep.R
import com.hyper.onestep.feature.logging.HookDiagnostics
import com.hyper.onestep.feature.logging.SessionLogRecorder
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics
import com.hyper.onestep.feature.tasks.WorkspaceLauncherProfile
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol
import java.time.Instant
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class VanStepDiagnosticsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.System) }) {
                VanStepDiagnosticsPage(this, ::finish, ::export)
            }
        }
    }

    private fun export(summary: String) {
        val accepted = SessionLogRecorder.exportSnapshot(this, summary) { result ->
            runOnUiThread {
                val message = if (result.isSuccessful) "日志已导出到 Download/${result.fileName}"
                else "日志导出失败：${result.errorMessage}"
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
        Toast.makeText(this, if (accepted) "正在导出日志…" else "无法开始导出", Toast.LENGTH_SHORT).show()
    }
}

private val systemPoints = listOf(
    "service" to "工作台窗口服务",
    "surface" to "任务画面缩放与层级",
    "viewport" to "应用窗口尺寸适配",
    "visibility" to "侧窗可见性与实时渲染",
    "inputCrop" to "应用触摸区域",
    "inputSink" to "窗口输入拦截区域",
    "sideFocus" to "侧窗焦点切换",
    "sideTouch" to "侧窗应用触摸隔离",
    "windowIme" to "输入法跟随窗口",
    "statusBar" to "状态栏控制",
    "rotation" to "独立窗口旋转",
    "rotatedTouch" to "横屏触摸映射",
    "homeKey" to "系统 Home 键",
    "rootHome" to "框架 Home 请求",
    "homeTransition" to "Home 动画过渡",
    "desktopLaunch" to "桌面图标启动",
    "desktopActivity" to "桌面组件与任务接管",
    "desktopTransition" to "应用启动与旋转过渡",
    "workspaceTransitionFrames" to "任务过渡画面恢复",
    "moveToBack" to "任务退到后台",
    "hostRecentsTrim" to "工作台宿主保留",
    "inputMonitor" to "角滑和触摸监听",
    "cornerArbitration" to "角滑输入协调",
    "splitTouch" to "大爆炸分指接管",
    "hyperDrag" to "大爆炸服务连接",
    "hyperDragOverlay" to "大爆炸浮层",
)

private val miuiPoints = listOf(
    "cornerRedirect" to "桌面角滑重定向",
    "appToHome" to "应用内上滑 Home",
    "homeToHome" to "桌面内上滑 Home",
    "edgeBack" to "桌面边缘返回",
    "edgeBackFeedback" to "返回箭头与震动",
    "appToRecents" to "应用内打开多任务",
    "homeToRecents" to "桌面内打开多任务",
    "recentsKey" to "三大金刚键",
    "selectRecents" to "多任务选中应用入窗",
)

private val commonLauncherPoints = listOf(
    "launcherIcon" to "桌面应用启动与来向动画",
    "launcherNavigation" to "桌面专用手势与多任务",
)

private val colorOsPoints = listOf(
    commonLauncherPoints.first(),
    "colorOsHomeGesture" to "ColorOS 上滑 Home",
    "colorOsRecentsGesture" to "ColorOS 多任务手势",
    "recentsKey" to "三大金刚键",
    "selectRecents" to "多任务选中应用入窗",
    "edgeBackFeedback" to "返回箭头与震动",
)

private fun desktopPoints(pkg: String?, probe: Probe?) = when {
    pkg == WorkspaceWindowProtocol.HOME -> miuiPoints
    probe?.data?.getBoolean(HookDiagnostics.COLOR_OS_NAVIGATION) == true -> colorOsPoints
    else -> commonLauncherPoints
}

private val startupDetails = listOf(
    HookDiagnostics.PROCESS_IDENTITY to "模块进程",
    HookDiagnostics.SURFACE_CALLBACK to "首次任务画面回调",
    HookDiagnostics.CONNECTION_RESULT to "最近一次连接请求",
)

private data class Probe(val data: Bundle? = null, val error: String? = null) {
    fun startupRows(): List<Pair<String, String>> = startupDetails.mapNotNull { (key, title) ->
        data?.getString(key)?.let { title to it }
    }

    fun row(key: String): Pair<Boolean, String> {
        val row = data?.getBundle(key)
        return if (row == null) false to (if (error != null) "未验证" else "进程未报告此点位")
        else row.getBoolean("ok") to row.getString("detail", "")
    }

    fun countIssues(points: List<Pair<String, String>>): Int {
        // An unavailable process is one issue. Its individual points have yet to be verified.
        return if (data == null) 1 else points.count { (key, _) -> !row(key).first }
    }

    fun failures(process: String, points: List<Pair<String, String>>): List<String> = buildList {
        error?.let { add("$process · $it") }
        data?.getString(HookDiagnostics.REPAIR_DETAIL)?.let { add("$process · $it") }
        if (data != null) {
            points.forEach { (key, title) ->
                val (ok, detail) = row(key)
                if (!ok) add("$title · $detail")
            }
        }
    }
}

private suspend fun probe(context: Context, target: String, repair: Boolean = false): Probe =
    withTimeoutOrNull(if (repair) 5_000L else 2_300L) {
    suspendCancellableCoroutine { continuation ->
        val callback = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (!continuation.isActive) return
                continuation.resume(if (resultCode == 1 && resultData != null) Probe(data = resultData)
                else Probe(error = "进程未返回诊断数据"))
            }
        }
        try {
            HookDiagnostics.request(context, target, repair, callback)
        } catch (failure: RuntimeException) {
            continuation.resume(Probe(error = "请求失败：${failure.javaClass.simpleName}"))
        }
    }
} ?: Probe(error = "进程未响应，请检查模块是否启用及作用域是否生效")

private suspend fun probeDesktop(context: Context, pkg: String?, repair: Boolean = false): Probe {
    if (pkg == null) return Probe(error = "无法解析当前默认桌面")
    if (!WorkspaceLauncherProfile.supports(pkg)) return Probe(error = "$pkg 尚无桌面适配方案")
    return probe(context, pkg, repair)
}

@Suppress("DEPRECATION")
private fun deviceDetails(context: Context): List<Pair<String, String>> {
    val pm = context.packageManager
    val home = try {
        pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.let { pkg ->
            "$pkg · ${pm.getPackageInfo(pkg, 0).versionName ?: "未知版本"}"
        }
    } catch (_: Exception) { null }
    val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    val metrics = DisplayMetrics()
    display?.getRealMetrics(metrics)
    return listOf(
        "设备" to "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
        "系统" to "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}",
        "系统版本" to Build.VERSION.INCREMENTAL,
        "默认桌面" to (home ?: "无法读取"),
        "屏幕" to if (display == null) "无法读取" else
            "${metrics.widthPixels} × ${metrics.heightPixels} · ${metrics.densityDpi} dpi · ${display.refreshRate.toInt()} Hz",
        "${context.getString(R.string.app_name)} 版本" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
    )
}

private data class DiagnosticSnapshot(
    val device: List<Pair<String, String>>,
    val system: Probe,
    val launcher: Probe,
    val desktopPackage: String?,
)

private suspend fun readDiagnosticSnapshot(context: Context): DiagnosticSnapshot = coroutineScope {
    val system = async { probe(context, "android") }
    val device = async(Dispatchers.IO) { deviceDetails(context) }
    val pkg = withContext(Dispatchers.IO) { WorkspaceLauncherProfile.defaultPackage(context) }
    val launcher = async { probeDesktop(context, pkg) }
    DiagnosticSnapshot(device.await(), system.await(), launcher.await(), pkg)
}

@Composable
internal fun VanStepDiagnosticsPage(
    context: Context,
    onBack: () -> Unit,
    onExport: (String) -> Unit,
    recordingEnabled: Boolean = false,
    onRecordingChanged: ((Boolean) -> Unit)? = null,
) {
    var scan by remember { mutableIntStateOf(0) }
    var device by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var system by remember { mutableStateOf<Probe?>(null) }
    var launcher by remember { mutableStateOf<Probe?>(null) }
    var desktopPackage by remember { mutableStateOf<String?>(null) }
    var experimental by remember { mutableStateOf(false) }
    var hookTrials by remember { mutableStateOf(false) }
    var repairAttempt by remember { mutableIntStateOf(0) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var stage by remember { mutableStateOf("") }
    var failures by remember { mutableStateOf(emptyList<String>()) }
    var exporting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val repairing = progress?.let { it < 1f } == true
    val launcherPoints = desktopPoints(desktopPackage, launcher)
    val issueCount = system?.let { sys ->
        launcher?.let { home -> sys.countIssues(systemPoints) + home.countIssues(launcherPoints) }
    }
    val scanning = issueCount == null
    LaunchedEffect(scan) {
        system = null
        launcher = null
        val snapshot = readDiagnosticSnapshot(context)
        desktopPackage = snapshot.desktopPackage
        device = snapshot.device
        system = snapshot.system
        launcher = snapshot.launcher
    }

    LaunchedEffect(repairAttempt) {
        if (repairAttempt == 0) return@LaunchedEffect
        val time = Instant.now()
        val (pkg, info) = withContext(Dispatchers.IO) {
            WorkspaceLauncherProfile.defaultPackage(context) to deviceDetails(context)
        }
        WorkspaceDiagnostics.info("compat_repair", "stage=start sdk=${Build.VERSION.SDK_INT} home=$pkg")
        stage = "正在扫描系统框架并尝试补装点位"
        progress = 0.2f
        val framework = probe(context, "android", repair = true)
        stage = "正在匹配当前桌面版本的点位"
        progress = 0.55f
        val home = probeDesktop(context, pkg, repair = true)
        stage = "正在核对结果并写入日志"
        progress = 0.9f
        val issues = framework.failures("系统框架", systemPoints) +
            home.failures("默认桌面", desktopPoints(pkg, home))
        val newlyReady = (framework.data?.getInt(HookDiagnostics.REPAIR_READY) ?: 0) +
            (home.data?.getInt(HookDiagnostics.REPAIR_READY) ?: 0)
        val report = buildString {
            appendLine("started_at=$time")
            appendLine("desktop_profile=${WorkspaceLauncherProfile.family(pkg)}")
            appendLine("result=${if (issues.isEmpty()) "passed" else "needs_attention"}")
            appendLine("newly_ready=$newlyReady")
            issues.forEach { appendLine("X $it") }
            append(formatReport(info, framework, home, pkg))
        }
        val saved = withContext(Dispatchers.IO) { WorkspaceDiagnostics.saveCompatibilityReport(context, report) }
        issues.forEach { WorkspaceDiagnostics.info("compat_repair_issue", it) }
        WorkspaceDiagnostics.info("compat_repair", "stage=complete home=$pkg issues=${issues.size} saved=$saved")
        desktopPackage = pkg
        device = info
        system = framework
        launcher = home
        failures = if (saved) issues else issues + "无法保存适配报告，详情已写入运行日志"
        stage = when {
            failures.isNotEmpty() -> "新增就绪 $newlyReady 项，仍有问题"
            newlyReady > 0 -> "新增就绪 $newlyReady 项，可以复测相关功能"
            else -> "已检查的点位均已就绪"
        }
        progress = 1f
    }

    val export: () -> Unit = {
        if (!exporting) {
            exporting = true
            scope.launch {
                try {
                    val snapshot = readDiagnosticSnapshot(context)
                    onExport(formatReport(snapshot.device, snapshot.system, snapshot.launcher, snapshot.desktopPackage))
                } finally {
                    exporting = false
                }
            }
        }
    }
    if (hookTrials) {
        VanStepHookTrialPage(context, onBack = { hookTrials = false }, onExport = export)
        return
    }
    if (experimental) {
        PageScaffold(title = "兼容性工具", onBack = { experimental = false }) {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "hookTrials") {
                    Card {
                        ArrowPreference(title = "兼容向导", summary = "按问题扫描并试用兼容点位",
                            onClick = { hookTrials = true })
                    }
                }
                item(key = "repair") {
                    Card {
                        Column(Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("自动适配")
                            Text("按当前系统与桌面版本扫描，尝试补装已知签名的缺失点位。", fontSize = 13.sp)
                            TextButton(text = "尝试自动适配", modifier = Modifier.fillMaxWidth(),
                                enabled = !repairing && !scanning, onClick = {
                                    if (repairing) return@TextButton
                                    failures = emptyList()
                                    stage = "正在读取设备和桌面版本"
                                    progress = 0f
                                    repairAttempt++
                                })
                            progress?.let {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), progress = it)
                                Text(stage, fontSize = 13.sp)
                            }
                        }
                    }
                }
                if (failures.isNotEmpty()) {
                    item(key = "help") {
                        Card {
                            Text("请导出日志并联系开发者。",
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                            ArrowPreference(title = "导出日志", onClick = export)
                        }
                    }
                    items(failures.size) { index ->
                        Card {
                            Text(failures[index], modifier = Modifier.padding(16.dp), fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        return
    }

    PageScaffold(title = "诊断", onBack = onBack) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            item(key = "status") {
                VanStepStatusCard(
                    title = if (issueCount == null) "正在诊断" else "$issueCount 项异常",
                    summary = when (issueCount) {
                        null -> "正在检查设备与 Hook 点位"
                        0 -> "已检查的点位均正常"
                        else -> "此设备的部分功能可能受影响。"
                    },
                    ok = issueCount?.let { it == 0 },
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            item(key = "actions") {
                Card {
                    ArrowPreference(title = "重新扫描", enabled = !scanning && !repairing,
                        summary = if (scanning) "正在读取设备与 Hook 状态…" else "更新当前设备和 Hook 点位",
                        onClick = { scan++ })
                    ArrowPreference(title = "导出日志", enabled = !exporting,
                        summary = if (exporting) "正在读取最新诊断状态…" else "保存诊断报告及可读日志到 Download",
                        onClick = export)
                    if (onRecordingChanged != null) {
                        SwitchPreference(title = "记录日志", summary = "持续记录日志，复现问题后可导出",
                            checked = recordingEnabled, onCheckedChange = onRecordingChanged)
                    }
                    ArrowPreference(title = "兼容性工具", summary = "尝试自动适配当前系统与桌面",
                        onClick = { experimental = true })
                }
            }
            item(key = "device") {
                SmallTitle(text = "设备信息")
                Card { device.forEach { (name, value) -> DetailRow(name, value) } }
            }
            item(key = "system") { HookGroup("系统框架", system, systemPoints) }
            item(key = "launcher") {
                Column(Modifier.padding(bottom = 16.dp)) { HookGroup("默认桌面", launcher, launcherPoints) }
            }
        }
    }
}

@Composable
private fun HookGroup(name: String, probe: Probe?, points: List<Pair<String, String>>) {
    SmallTitle(text = name)
    Card {
        val summary = probe?.data?.getString(HookDiagnostics.FRAMEWORK) ?: probe?.error ?: "正在扫描…"
        DetailRow("进程响应", summary, probe?.let { it.data != null })
        if (probe != null) {
            probe.startupRows().forEach { (title, detail) -> DetailRow(title, detail) }
            points.forEach { (key, title) ->
                val (ok, detail) = probe.row(key)
                DetailRow(title, detail, ok)
            }
        }
    }
}

@Composable
private fun DetailRow(title: String, summary: String, ok: Boolean? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title)
            Text(summary, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        if (ok != null) {
            val dark = isSystemInDarkTheme()
            val green = if (dark) Color(0xFF72DE95) else Color(0xFF187B3E)
            val red = if (dark) Color(0xFFFF8C88) else Color(0xFFB3261E)
            Icon(if (ok) Icons.Filled.Check else Icons.Rounded.Close,
                contentDescription = if (ok) "已就绪" else "缺失或未验证",
                tint = if (ok) green else red, modifier = Modifier.size(22.dp))
        }
    }
}

private fun formatReport(device: List<Pair<String, String>>, system: Probe?, launcher: Probe?, pkg: String?) = buildString {
    device.forEach { (name, value) -> appendLine("$name = $value") }
    listOf(Triple("system_server", system, systemPoints), Triple(pkg ?: "default_home", launcher, desktopPoints(pkg, launcher)))
        .forEach { (process, report, points) ->
            appendLine("[$process]")
            appendLine(report?.data?.getString(HookDiagnostics.FRAMEWORK) ?: report?.error ?: "扫描尚未完成")
            report?.startupRows()?.forEach { (title, detail) -> appendLine("$title = $detail") }
            report?.let { points.forEach { (key, title) ->
                val (ok, detail) = it.row(key)
                appendLine("${if (ok) "OK" else "X"} $title · $detail")
            } }
        }
}
