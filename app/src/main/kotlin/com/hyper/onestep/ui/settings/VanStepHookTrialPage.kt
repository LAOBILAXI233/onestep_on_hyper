package com.hyper.onestep.ui.settings

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyper.onestep.feature.logging.HookDiagnostics
import com.hyper.onestep.feature.logging.HookTrialProfiles
import com.hyper.onestep.feature.tasks.WorkspaceLauncherProfile
import kotlin.coroutines.resume
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference

private enum class TrialSymptom(val id: String, val title: String, val instructions: String) {
    Home("home", "Home 手势与按键", "回到工作台，在焦点应用上重试对应的 Home 手势或按键。"),
    StatusBar("statusBar", "工作台状态栏", "打开状态栏显示设置，回到工作台并切换焦点，查看状态栏。"),
}

private data class ActiveTrial(
    val target: String,
    val symptom: String,
    val token: String,
    val id: String,
    val deadline: Long,
    val duration: Long,
    val hits: Int,
)

private fun Bundle.activeTrial(target: String): ActiveTrial? = getBundle("trial")?.let {
    ActiveTrial(target, it.getString("symptom", ""), it.getString("token", ""),
        it.getString("id", ""), it.getLong("deadline"), it.getLong("duration", 60_000L), it.getInt("hits"))
}

private fun processName(target: String) = if (target == "android") "系统框架" else target

private fun roleName(role: String) = when (role) {
    "homeKey" -> "系统 Home 键"
    "rootHome" -> "框架 Home 请求"
    "appToHome" -> "桌面上滑 Home 提交"
    "statusBar" -> "状态栏控制目标"
    else -> role
}

private suspend fun trialRequest(
    context: Context,
    target: String,
    operation: String,
    symptom: String = "",
    id: String = "",
    token: String = "",
    manualConfirmation: Boolean = false,
): Bundle = withTimeoutOrNull(2_500L) {
    suspendCancellableCoroutine { continuation ->
        val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (!continuation.isActive) return
                continuation.resume(resultData?.takeIf { resultCode == 1 }
                    ?: trialError("进程未返回试用结果"))
            }
        }
        try {
            HookDiagnostics.requestTrial(context, target, Bundle().apply {
                putString("operation", operation)
                putString("symptom", symptom)
                putString("id", id)
                putString("token", token)
                putBoolean("manualConfirmation", manualConfirmation)
                putLong("notAfter", SystemClock.elapsedRealtime() + 2_500L)
            }, receiver)
        } catch (error: RuntimeException) {
            continuation.resume(trialError("请求失败 · ${error.javaClass.simpleName}"))
        }
    }
} ?: trialError("进程未响应，请检查模块作用域及进程是否已加载")

private fun trialError(message: String) = Bundle().apply { putString("error", message) }

@Suppress("DEPRECATION")
private fun Bundle.candidates(): List<Bundle> = getParcelableArrayList<Bundle>("candidates").orEmpty()

@Composable
internal fun VanStepHookTrialPage(context: Context, onBack: () -> Unit, onExport: () -> Unit) {
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    var symptom by remember { mutableStateOf(TrialSymptom.Home) }
    var reports by remember { mutableStateOf(emptyMap<String, Bundle>()) }
    var scan by remember { mutableIntStateOf(0) }
    var environment by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var time by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val active = reports.entries.firstNotNullOfOrNull { (target, report) -> report.activeTrial(target) }
    var manualConfirmation by remember(active?.token) { mutableStateOf(false) }
    val available = !scanning && !busy && active == null
    val issues = reports.flatMap { (target, report) ->
        (listOfNotNull(report.getString("error")) + report.getStringArrayList("issues").orEmpty())
            .map { "${processName(target)} · $it" }
    }
    val candidates = reports.flatMap { (target, report) -> report.candidates().map { target to it } }

    fun update(target: String, response: Bundle) {
        val old = reports[target] ?: Bundle()
        reports = reports + (target to Bundle(old).apply {
            remove("trial")
            putAll(response)
        })
        time = SystemClock.elapsedRealtime()
    }

    LaunchedEffect(symptom, scan) {
        scanning = true
        val (home, currentEnvironment) = withContext(Dispatchers.IO) {
            WorkspaceLauncherProfile.defaultPackage(app) to HookTrialProfiles.environment(app)
        }
        environment = currentEnvironment
        val targets = listOfNotNull("android", home?.takeIf(WorkspaceLauncherProfile::supports))
        val result = coroutineScope {
            targets.map { target ->
                async {
                    val scanPoint = target == "android" || symptom == TrialSymptom.Home
                    target to trialRequest(app, target, if (scanPoint) "scan" else "status", symptom.id)
                }
            }.map { it.await() }.toMap()
        }
        reports = result
        time = SystemClock.elapsedRealtime()
        scanning = false
        for ((target, report) in result) {
            val methods = report.candidates().map { it.getString("signature") }
            HookTrialProfiles.log(app, "scan ${symptom.id} $target candidates=$methods " +
                "issues=${report.getStringArrayList("issues")} ${report.getString("error").orEmpty()}")
            if (report.getString("outcome") == "timeout" && notice == null) {
                notice = "上一次试用已超时，已恢复原点位。" to true
                HookTrialProfiles.log(app, "timeout $target")
            }
        }
    }

    LaunchedEffect(active?.token, busy, scanning) {
        val trial = active ?: return@LaunchedEffect
        if (busy || scanning) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            time = SystemClock.elapsedRealtime()
            val reply = trialRequest(app, trial.target, "status")
            if (reply.getString("error") != null) {
                if (time < trial.deadline) continue
                val message = "试用已到期，暂时无法读取进程的回退状态。"
                notice = message to true
                HookTrialProfiles.log(app, "status ${trial.target} $message ${reply.getString("error")}")
                update(trial.target, reply)
                return@LaunchedEffect
            }
            update(trial.target, reply)
            if (reply.getBundle("trial") == null) {
                val reverted = reply.getString("outcome") == "timeout"
                notice = if (reverted) "试用已超时，已恢复原点位。" to true
                    else "试用已结束，请重新扫描点位。" to true
                HookTrialProfiles.log(app, "end ${trial.target} ${trial.id} " +
                    "outcome=${reply.getString("outcome")} hits=${active.hits}")
                scan++
                return@LaunchedEffect
            }
        }
    }

    fun runCommand(target: String, operation: String, trialSymptom: String, id: String, token: String = "",
                   manuallyConfirmed: Boolean = false) {
        if (busy || scanning) return
        busy = true
        notice = null
        scope.launch {
            try {
                // Finish writing or undoing a confirmed profile even if the page is disposed.
                val completion = if (operation == "confirm" || operation == "reset") NonCancellable
                    else EmptyCoroutineContext
                withContext(completion) {
                    val version = environment
                    val previous = HookTrialProfiles.savedId(app, version, target, id.substringBefore(':'))
                    val reply = trialRequest(app, target, operation, trialSymptom, id, token, manuallyConfirmed)
                    val failure = reply.getString("error")
                    HookTrialProfiles.log(app, "$operation $target $id " +
                        "token=${reply.getBundle("trial")?.getString("token") ?: token} " +
                        "result=${failure ?: reply.getString("outcome") ?: "ok"}")
                    if (failure != null) {
                        notice = failure to true
                        scan++
                        return@withContext
                    }
                    update(target, reply)
                    when (operation) {
                        "confirm" -> {
                            val saved = withContext(Dispatchers.IO) {
                                HookTrialProfiles.save(app, version, target, trialSymptom, id)
                            }
                            if (saved) {
                                val message = if (reply.getString("outcome") == "confirmed_manually") {
                                    "已保存为手动确认方案。"
                                } else "已保存，当前设备和桌面版本可继续使用。"
                                notice = message to false
                            } else {
                                val rollback = trialRequest(app, target, if (previous == null) "reset" else "restore",
                                    trialSymptom, previous ?: id)
                                val undoFailure = rollback.getString("error")
                                notice = (if (undoFailure == null) "无法保存，已恢复原点位。"
                                    else "无法保存，回退失败 · $undoFailure") to true
                                HookTrialProfiles.log(app, "save $target $id ${notice?.first}")
                            }
                        }
                        "cancel" -> notice = "已恢复试用前的点位。" to false
                        "reset" -> {
                            val forgotten = withContext(Dispatchers.IO) {
                                HookTrialProfiles.forget(app, target, id.substringBefore(':'))
                            }
                            notice = if (forgotten) "已恢复默认点位。" to false
                                else "无法删除已保存方案，请重试。" to true
                            if (!forgotten) {
                                trialRequest(app, target, "restore", trialSymptom, id)
                                HookTrialProfiles.log(app, "reset $target $id ${notice?.first}")
                            }
                        }
                    }
                    if (operation != "start") scan++
                }
            } finally {
                busy = false
            }
        }
    }

    PageScaffold(title = "兼容向导", onBack = if (busy) null else onBack, compact = true) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (active != null) item("trial") {
                val current = TrialSymptom.entries.firstOrNull { it.id == active.symptom } ?: symptom
                val role = active.id.substringBefore(':')
                val remaining = (active.deadline - time).coerceAtLeast(0L)
                Card {
                    Column(Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("正在试用 · ${roleName(role)}")
                        val instructions = when (role) {
                            "homeKey" -> "在焦点应用中按三大金刚键的 Home 键复测。"
                            "appToHome" -> "在焦点应用中从底部上滑，复测返回桌面。"
                            else -> current.instructions
                        }
                        Text(instructions + " 复测后返回这里确认。", fontSize = 13.sp)
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(),
                            progress = (remaining / active.duration.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f))
                        Text("${(remaining + 999) / 1000} 秒后回退 · 已处理 ${active.hits} 次", fontSize = 13.sp)
                        if (environment.isEmpty()) {
                            Text("无法读取当前桌面版本，请重新打开向导后保存。", fontSize = 13.sp)
                        } else if (active.hits == 0 && manualConfirmation) {
                            Text("日志尚未记录命中。确认原问题已消失后，可保存为手动确认方案。",
                                fontSize = 13.sp)
                        }
                        val saveText = when {
                            active.hits > 0 -> "复测正常，保存"
                            manualConfirmation -> "确认保存方案"
                            else -> "已复测，手动确认"
                        }
                        TextButton(text = saveText, modifier = Modifier.fillMaxWidth(),
                            enabled = !busy && !scanning && remaining > 0 && environment.isNotEmpty(),
                            onClick = {
                                if (active.hits == 0 && !manualConfirmation) manualConfirmation = true
                                else runCommand(active.target, "confirm", active.symptom, active.id, active.token,
                                    manuallyConfirmed = manualConfirmation)
                            })
                        TextButton(text = "结束试用并回退", modifier = Modifier.fillMaxWidth(),
                            enabled = !busy && !scanning,
                            onClick = { runCommand(active.target, "cancel", active.symptom, active.id, active.token) })
                    }
                }
            }
            item("symptoms") {
                Card {
                    TrialSymptom.entries.forEach { option ->
                        ArrowPreference(title = option.title, enabled = available,
                            summary = if (symptom == option) "当前扫描项" else null, onClick = { symptom = option; scan++ })
                    }
                }
            }
            if (scanning || busy) item("progress") {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Text(if (scanning) "正在扫描点位…" else "正在处理试用请求…")
                }
            }
            notice?.let { (message, _) ->
                item("notice") { Card { Text(message, modifier = Modifier.padding(16.dp)) } }
            }
            if (candidates.isNotEmpty() && active == null && !scanning) {
                item("candidatesTitle") { SmallTitle(text = "候选点位") }
                items(candidates.size, key = { i ->
                    val (target, row) = candidates[i]
                    "$target/${row.getString("id")}"
                }) { i ->
                    val (target, row) = candidates[i]
                    val id = row.getString("id", "")
                    val role = row.getString("role", "")
                    val saved = HookTrialProfiles.savedId(app, environment, target, role) == id
                    val state = when {
                        saved -> " · 已保存"
                        row.getBoolean("current") -> " · 当前使用"
                        else -> ""
                    }
                    Card {
                        ArrowPreference(title = "试用 ${roleName(role)}", enabled = available,
                            summary = "${processName(target)}$state\n${row.getString("signature")}",
                            onClick = { runCommand(target, "start", symptom.id, id) })
                        if (saved) ArrowPreference(title = "恢复默认点位", enabled = available,
                            onClick = { runCommand(target, "reset", symptom.id, id) })
                    }
                }
            }
            if (!scanning && active == null && (issues.isNotEmpty() || candidates.isEmpty() || notice?.second == true)) {
                item("help") {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (candidates.isEmpty()) Text("当前系统没有可试用的点位。")
                            issues.forEach { Text(it, fontSize = 12.sp) }
                            Text("问题仍存在时，请导出日志并联系开发者。", fontSize = 13.sp)
                        }
                        ArrowPreference(title = "导出日志", onClick = onExport)
                    }
                }
            }
            item("instructions") {
                Text("选择与问题相关的候选点位，在工作台复测。试用期间可离开本页，超时会自动回退。",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 13.sp)
            }
        }
    }
}
