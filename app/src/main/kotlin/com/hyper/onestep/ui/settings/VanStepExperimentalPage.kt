package com.hyper.onestep.ui.settings

import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyper.onestep.data.settings.WorkspaceExperimentalSettings
import com.hyper.onestep.data.settings.WorkspaceExperimentalSettings.Config
import com.hyper.onestep.data.settings.WorkspaceExperimentalSettings.Layout
import com.hyper.onestep.data.settings.WorkspaceExperimentalSettings.Swipe
import com.hyper.onestep.ui.window.WorkspaceExperimentalLayout
import java.security.SecureRandom
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val CHALLENGE_SIZE = 64
private const val CONSENT = "我已知实验性功能存在的风险，并同意开启"

@Composable
internal fun VanStepExperimentalPage(page: OneStepSettingsPage, onBack: () -> Unit) {
    var config by remember { mutableStateOf(WorkspaceExperimentalSettings.read(page.context())) }
    var warning by remember { mutableStateOf(false) }
    var challenge by remember { mutableStateOf<List<Int>?>(null) }
    var verified by remember { mutableIntStateOf(0) }
    var agreement by remember { mutableStateOf("") }
    var editBounds by remember { mutableStateOf(false) }
    var showLayoutChoices by remember { mutableStateOf(false) }
    var showSwipeChoices by remember { mutableStateOf(false) }

    fun apply(next: Config) {
        config = next
        WorkspaceExperimentalSettings.save(page.context(), next)
        page.callbacks.applyExperimentalWorkspace(next)
    }

    if (editBounds) {
        val defaults = remember(config) { page.callbacks.workspaceLayoutDefaults() }
        WindowLayoutEditor(config, defaults, page.callbacks.workspaceLayoutAspect(),
            onBack = { editBounds = false }, onSave = {
                apply(config.bounds(it))
                editBounds = false
            })
        return
    }
    val sequence = challenge
    if (sequence != null) {
        val complete = verified == CHALLENGE_SIZE
        val scroll = rememberScrollState()
        LaunchedEffect(complete) { if (complete) scroll.scrollTo(0) }
        PageScaffold(title = if (complete) "确认使用" else "人机验证",
            onBack = onBack, compact = true) {
            val viewport = if (complete) Modifier.fillMaxSize().imePadding() else Modifier.fillMaxSize()
            Column(viewport.verticalScroll(scroll).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (complete) {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("请输入「$CONSENT」")
                            TextField(value = agreement, onValueChange = { agreement = it },
                                label = "输入确认语句", useLabelAsPlaceholder = true, minLines = 2, maxLines = 2,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.fillMaxWidth().workspaceTextInput(page))
                            TextButton("开启实验性功能", enabled = agreement == CONSENT,
                                modifier = Modifier.fillMaxWidth(), onClick = {
                                    if (challenge !== sequence || agreement != CONSENT) return@TextButton
                                    apply(config.activation(true, true))
                                    challenge = null
                                })
                        }
                    }
                }
                ChallengeGrid(sequence, verified)
                if (!complete) {
                    Text("已输入 $verified / $CHALLENGE_SIZE", fontSize = 13.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (bit in 0..1) {
                            TextButton(bit.toString(), modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                onClick = {
                                    if (challenge !== sequence || verified !in sequence.indices) return@TextButton
                                    if (sequence[verified] == bit) verified++
                                    else {
                                        challenge = null
                                        page.toast("验证失败")
                                        onBack()
                                    }
                                })
                        }
                    }
                }
            }
        }
        return
    }

    PageScaffold(title = "实验性功能", onBack = onBack, compact = true) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Card {
                SwitchPreference(title = "启用实验性功能", checked = config.enabled(),
                    onCheckedChange = { enabled ->
                        if (enabled && !config.approved()) warning = true
                        else apply(config.activation(config.approved(), enabled))
                    })
            }
            if (config.enabled()) {
                SmallTitle(text = "窗口与交互")
                Card {
                    SwitchPreference(title = "解锁更多小窗口", summary = "设置首页最多可选 20 个小窗口",
                        checked = config.unlockSideWindows(),
                        onCheckedChange = { apply(config.unlockSideWindows(it)) })
                    ArrowPreference(title = "窗口布局", summary = layoutName(config.layout()),
                        onClick = { showLayoutChoices = true })
                    SwitchPreference(title = "全窗口触摸", summary = "直接点击和滑动各应用窗口",
                        checked = config.directTouch(), onCheckedChange = { apply(config.directTouch(it)) })
                    SwitchPreference(title = "滚动副窗",
                        summary = if (config.canScrollSideWindows()) "沿副窗栏滑动切换可见小窗，朝外滑动把任务移到后台"
                        else "使用默认分栏布局并关闭全窗口触摸后可用",
                        checked = config.scrollSideWindows(), enabled = config.canScrollSideWindows(),
                        onCheckedChange = { apply(config.scrollSideWindows(it)) })
                    ArrowPreference(title = "编辑窗口位置和大小",
                        summary = layoutName(config.layout()),
                        onClick = { editBounds = true })
                    ArrowPreference(title = "小窗移到后台的滑动方向",
                        summary = swipeName(config.swipe()),
                        enabled = !config.directTouch(),
                        onClick = { showSwipeChoices = true })
                }
                SmallTitle(text = "顶部界面")
                Card {
                    SwitchPreference(title = "应用栏放在工具栏上方",
                        checked = config.appsBeforeTools(),
                        onCheckedChange = { apply(config.appsBeforeTools(it)) })
                }
            }
        }
        OverlayDialog(show = warning, title = "实验性功能说明", onDismissRequest = { warning = false },
            onDismissFinished = { warning = false }) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("实验性功能未经测试检验，使用时可能出现崩溃、卡顿等风险。请确认自己有能力承担并解决问题。")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton("取消", modifier = Modifier.weight(1f).height(48.dp), onClick = { warning = false })
                    TextButton("确认", modifier = Modifier.weight(1f).height(48.dp), onClick = {
                        val random = SecureRandom()
                        verified = 0
                        agreement = ""
                        warning = false
                        challenge = List(CHALLENGE_SIZE) { random.nextInt(2) }
                    })
                }
            }
        }
        OverlayDialog(show = showLayoutChoices, title = "窗口布局",
            onDismissRequest = { showLayoutChoices = false }, onDismissFinished = { showLayoutChoices = false }) {
            Column {
                Layout.entries.forEach { layout ->
                    ArrowPreference(title = layoutName(layout), summary = when (layout) {
                        Layout.STANDARD -> "主窗和侧窗分区排列"
                        Layout.TILED -> "窗口默认等大排列"
                        Layout.CUSTOM -> "按编辑器中保存的位置和宽高排列"
                    }, onClick = {
                        apply(config.layout(layout))
                        showLayoutChoices = false
                    })
                }
            }
        }
        OverlayDialog(show = showSwipeChoices, title = "移到后台的方向",
            onDismissRequest = { showSwipeChoices = false }, onDismissFinished = { showSwipeChoices = false }) {
            Column {
                Swipe.entries.forEach { swipe ->
                    ArrowPreference(title = swipeName(swipe), onClick = {
                        apply(config.swipe(swipe))
                        showSwipeChoices = false
                    })
                }
            }
        }
    }
}

@Composable
private fun ChallengeGrid(sequence: List<Int>, verified: Int) {
    Card {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            sequence.chunked(8).forEachIndexed { row, bits ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    bits.forEachIndexed { column, bit ->
                        val index = row * 8 + column
                        val colors = MiuixTheme.colorScheme
                        val (background, foreground) = when {
                            index < verified -> Color(0xff1d713f) to Color.White
                            index == verified -> colors.primary to colors.onPrimary
                            else -> colors.surfaceVariant to colors.onSurface
                        }
                        Box(Modifier.weight(1f).aspectRatio(1f).background(background, RoundedCornerShape(5.dp)),
                            contentAlignment = Alignment.Center) {
                            Text(bit.toString(), color = foreground, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun layoutName(layout: Layout): String = when (layout) {
    Layout.STANDARD -> "传统模式"
    Layout.TILED -> "平铺"
    Layout.CUSTOM -> "自定义"
}

private fun swipeName(swipe: Swipe): String = when (swipe) {
    Swipe.AUTO -> "自动"
    Swipe.LEFT -> "向左"
    Swipe.RIGHT -> "向右"
    Swipe.UP -> "向上"
    Swipe.DOWN -> "向下"
}

@Composable
private fun WindowLayoutEditor(config: Config, defaults: List<Rect>, aspect: Float, onBack: () -> Unit,
                               onSave: (List<Rect>) -> Unit) {
    var frames by remember(config, defaults) {
        mutableStateOf(WorkspaceExperimentalLayout.resolve(defaults, config.bounds()))
    }
    val count = defaults.size
    var position by remember { mutableIntStateOf(0) }
    var resizing by remember { mutableStateOf(false) }
    val currentFrames by rememberUpdatedState(frames)
    val currentPosition by rememberUpdatedState(position)
    val accent = MiuixTheme.colorScheme.primary
    val other = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val unit = WorkspaceExperimentalSettings.UNIT

    PageScaffold(title = "布局编辑器", onBack = onBack, compact = true) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton("上一个", enabled = position > 0, modifier = Modifier.weight(1f),
                            onClick = { position-- })
                        Text("${position + 1} / $count", fontSize = 13.sp)
                        TextButton("下一个", enabled = position < count - 1, modifier = Modifier.weight(1f),
                            onClick = { position++ })
                    }
                    Canvas(Modifier.fillMaxWidth().aspectRatio(aspect.coerceIn(.48f, 2.1f))
                        .background(MiuixTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                        .semantics { contentDescription = "窗口布局预览" }
                        .pointerInput(count) {
                            detectTapGestures { point ->
                                val x = (point.x * unit / size.width).roundToInt()
                                val y = (point.y * unit / size.height).roundToInt()
                                val latest = currentFrames
                                val target = latest.indices.reversed().firstOrNull { latest[it].contains(x, y) }
                                if (target != null) position = target
                            }
                        }
                        .pointerInput(resizing, count) {
                            var initialFrames = currentFrames
                            var total = Offset.Zero
                            var slot = 0
                            var moveLeft = false
                            var moveTop = false
                            detectDragGestures(onDragStart = { point ->
                                slot = currentPosition
                                initialFrames = currentFrames
                                val frame = initialFrames[slot]
                                moveLeft = point.x * unit / size.width < frame.centerX()
                                moveTop = point.y * unit / size.height < frame.centerY()
                                total = Offset.Zero
                            }) { change, distance ->
                                change.consume()
                                total += distance
                                val dx = (total.x * unit / size.width).roundToInt()
                                val dy = (total.y * unit / size.height).roundToInt()
                                frames = if (resizing) {
                                    WorkspaceExperimentalLayout.resize(initialFrames, slot, dx, dy, moveLeft, moveTop)
                                } else WorkspaceExperimentalLayout.move(initialFrames, slot, dx, dy)
                            }
                        }) {
                        fun drawWindow(frame: Rect, selected: Boolean) {
                            val color = if (selected) accent else other
                            val start = Offset(frame.left * size.width / unit, frame.top * size.height / unit)
                            val box = Size(frame.width() * size.width / unit, frame.height() * size.height / unit)
                            val radius = CornerRadius(3.dp.toPx())
                            drawRoundRect(color.copy(alpha = if (selected) .32f else .12f), start, box, radius)
                            drawRoundRect(color, start, box, radius, style = Stroke(if (selected) 2.dp.toPx() else .5.dp.toPx()))
                        }
                        frames.forEachIndexed { index, frame -> if (index != position) drawWindow(frame, false) }
                        drawWindow(frames[position], true)
                    }
                    SwitchPreference(title = "调整大小", summary = if (resizing) "拖动窗口边缘，相邻窗口会让出空间"
                        else "拖到其他窗口可交换位置", checked = resizing, onCheckedChange = { resizing = it })
                }
            }
            TextButton("保存并应用", modifier = Modifier.fillMaxWidth(), onClick = {
                onSave(if (frames == defaults) emptyList() else frames)
            })
            TextButton("重置布局", modifier = Modifier.fillMaxWidth(), onClick = { frames = defaults })
        }
    }
}
