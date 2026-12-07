package com.hyper.onestep.ui.settings

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import android.widget.ImageView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.hyper.onestep.BuildConfig
import com.hyper.onestep.R
import com.leaf.hyperdragshare.codex.DragShareBlurredTopBar
import com.leaf.hyperdragshare.codex.DragShareLinkAction
import com.leaf.hyperdragshare.codex.DragShareOs3Background
import com.leaf.hyperdragshare.codex.dragShareGlass
import com.leaf.hyperdragshare.codex.rememberDragShareBarBackdrop
import com.leaf.hyperdragshare.codex.rememberDragShareCardBackdrop
import com.leaf.hyperdragshare.codex.rememberDragShareGlassColors
import com.leaf.hyperdragshare.codex.BackNavigationIcon
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.blur.layerBackdrop

private val aboutAnimations = intArrayOf(
    R.drawable.van_step_about,
    R.drawable.van_step_about_01,
    R.drawable.van_step_about_02,
    R.drawable.van_step_about_03,
    R.drawable.van_step_about_04,
    R.drawable.van_step_about_05,
    R.drawable.van_step_about_06,
    R.drawable.van_step_about_07,
    R.drawable.van_step_about_08,
    R.drawable.van_step_about_09,
    R.drawable.van_step_about_10,
    R.drawable.van_step_about_11,
    R.drawable.van_step_about_12,
    R.drawable.van_step_about_13,
    R.drawable.van_step_about_14,
    R.drawable.van_step_about_15,
)

private data class VanStepRepoLink(
    val name: String,
    val summary: String,
    val url: String,
)

private data class VanStepRepoSection(
    val title: String,
    val links: List<VanStepRepoLink>,
)

private val VAN_STEP_REPO_SECTIONS = listOf(
    VanStepRepoSection(
        title = "项目",
        links = listOf(
            VanStepRepoLink(
                "VanStep",
                "当前项目 · onestep_on_hyper",
                "https://github.com/LAOBILAXI233/onestep_on_hyper",
            ),
        ),
    ),
    VanStepRepoSection(
        title = "上游与实现",
        links = listOf(
            VanStepRepoLink(
                "OneStep4",
                "基础建设与思路提供",
                "https://github.com/SangLuoCN/OneStep4",
            ),
            VanStepRepoLink(
                "Smartisan OneStep",
                "上游 · packages_apps_OneStep",
                "https://github.com/SmartisanTech/packages_apps_OneStep",
            ),
            VanStepRepoLink(
                "smartisan-launcher-maintained",
                "锤子桌面实现",
                "https://github.com/rianlu/smartisan-launcher-maintained",
            ),
            VanStepRepoLink(
                "HyperDragShare",
                "拖拽能力实现",
                "https://github.com/Leaf-lsgtky/HyperDragShare/tree/main",
            ),
            VanStepRepoLink(
                "MiStep",
                "感谢 JIUSIS · HyperOS 4 兼容性与真机验证参考",
                "https://github.com/JIUSIS/MiStep",
            ),
        ),
    ),
    VanStepRepoSection(
        title = "组件与运行环境",
        links = listOf(
            VanStepRepoLink(
                "Miuix",
                "Compose UI 框架",
                "https://github.com/compose-miuix-ui/miuix",
            ),
            VanStepRepoLink(
                "Lucide",
                "图标集",
                "https://lucide.dev/",
            ),
            VanStepRepoLink(
                "LSPosed",
                "可选增强框架",
                "https://github.com/LSPosed/LSPosed",
            ),
            VanStepRepoLink(
                "SukiSU-Ultra",
                "KernelSU 参考与基础建设",
                "https://github.com/SukiSU-Ultra/SukiSU-Ultra",
            ),
        ),
    ),
)

@Composable
internal fun VanStepAboutPage(
    page: OneStepSettingsPage,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    var heroHeightPx by remember { mutableIntStateOf(0) }
    val scrollProgress by remember {
        derivedStateOf {
            when {
                heroHeightPx <= 0 -> 0f
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> {
                    (listState.firstVisibleItemScrollOffset.toFloat() / heroHeightPx)
                        .coerceIn(0f, 1f)
                }
            }
        }
    }
    val barBackdrop = rememberDragShareBarBackdrop()
    val barBlurActive = barBackdrop != null && scrollProgress == 1f
    val barColor = when {
        barBlurActive -> Color.Transparent
        scrollProgress == 1f -> MiuixTheme.colorScheme.surface
        else -> Color.Transparent
    }

    Scaffold(
        topBar = {
            DragShareBlurredTopBar(
                backdrop = barBackdrop,
                blurActive = barBlurActive,
            ) {
                SmallTopAppBar(
                    title = "关于",
                    color = barColor,
                    titleColor = MiuixTheme.colorScheme.onSurface.copy(
                        alpha = ((scrollProgress - 0.35f) / 0.65f).coerceIn(0f, 1f),
                    ),
                    navigationIcon = { BackNavigationIcon(onClick = onBack) },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (barBackdrop != null) Modifier.layerBackdrop(barBackdrop) else Modifier),
        ) {
            VanStepAboutContent(
                page = page,
                dark = dark,
                paddingValues = paddingValues,
                listState = listState,
                scrollBehavior = scrollBehavior,
                scrollProgress = scrollProgress,
                onHeroSpacerHeightChanged = { heroHeightPx = it },
                onOpenLicenses = onOpenLicenses,
            )
        }
    }
}

@Composable
private fun VanStepAboutContent(
    page: OneStepSettingsPage,
    dark: Boolean,
    paddingValues: PaddingValues,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    scrollProgress: Float,
    onHeroSpacerHeightChanged: (Int) -> Unit,
    onOpenLicenses: () -> Unit,
) {
    val density = LocalDensity.current
    var heroHeight by remember { mutableStateOf(220.dp) }
    val cardBackdrop = rememberDragShareCardBackdrop()
    val glassColors = if (cardBackdrop != null) rememberDragShareGlassColors(dark) else null
    val cardColor = if (cardBackdrop != null) {
        Color.Transparent
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val scrollTop = paddingValues.calculateTopPadding()
    val heroTop = scrollTop + 32.dp

    DragShareOs3Background(
        dark = dark,
        modifier = Modifier.fillMaxSize(),
        backgroundModifier = if (cardBackdrop != null) {
            Modifier.layerBackdrop(cardBackdrop)
        } else {
            Modifier
        },
        alpha = { 1f - scrollProgress },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = heroTop + 32.dp, start = 32.dp, end = 32.dp)
                .onSizeChanged { size ->
                    with(density) { heroHeight = size.height.toDp() }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val iconProgress = aboutFadeProgress(scrollProgress, 0.35f, 0.50f)
            VanStepAboutAnimation(
                visible = iconProgress < 1f,
                modifier = Modifier
                    .clipToBounds()
                    .graphicsLayer {
                        alpha = 1f - iconProgress
                        scaleX = 1f - iconProgress * 0.05f
                        scaleY = 1f - iconProgress * 0.05f
                    },
            )
            val nameProgress = aboutFadeProgress(scrollProgress, 0.20f, 0.35f)
            Text(
                text = "VanStep",
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 5.dp)
                    .graphicsLayer {
                        alpha = 1f - nameProgress
                        scaleX = 1f - nameProgress * 0.05f
                        scaleY = 1f - nameProgress * 0.05f
                    },
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 35.sp,
                fontWeight = FontWeight.Bold,
            )
            val versionProgress = aboutFadeProgress(scrollProgress, 0.05f, 0.20f)
            Text(
                text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = 1f - versionProgress
                        scaleX = 1f - versionProgress * 0.05f
                        scaleY = 1f - versionProgress * 0.05f
                    },
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(top = scrollTop),
        ) {
            item(key = "van-step-about-hero-spacer") {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroHeight + heroTop - scrollTop + 96.dp)
                        .onSizeChanged { onHeroSpacerHeightChanged(it.height) },
                )
            }
            VAN_STEP_REPO_SECTIONS.forEach { section ->
                item(key = "van-step-about-${section.title}") {
                    SmallTitle(text = section.title)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .dragShareGlass(cardBackdrop, glassColors),
                        colors = CardDefaults.defaultColors(color = cardColor),
                    ) {
                        section.links.forEach { repo ->
                            ArrowPreference(
                                title = repo.name,
                                summary = repo.summary,
                                endActions = { DragShareLinkAction("GitHub") },
                                onClick = { page.openUrl(repo.url) },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            item(key = "van-step-about-licenses") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .dragShareGlass(cardBackdrop, glassColors),
                    colors = CardDefaults.defaultColors(color = cardColor),
                ) {
                    ArrowPreference(
                        title = "开源许可与第三方声明",
                        endActions = { DragShareLinkAction("查看") },
                        onClick = onOpenLicenses,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            item(key = "van-step-about-footer") {
                Text(
                    text = "© 2026 · VanStep · GPL-3.0",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = paddingValues.calculateBottomPadding() + 24.dp),
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun VanStepAboutAnimation(visible: Boolean, modifier: Modifier = Modifier) {
    val resource = remember { aboutAnimations.random() }
    val context = LocalContext.current
    val size = 100.dp
    val maxPixels = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    val drawable by produceState<Drawable?>(null, context, resource, maxPixels) {
        value = withContext(Dispatchers.IO) {
            try {
                val source = ImageDecoder.createSource(context.resources, resource)
                ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    val (width, height) = info.size.let { it.width to it.height }
                    val longestSide = maxOf(width, height)
                    if (longestSide > maxPixels) {
                        val scale = maxPixels.toFloat() / longestSide
                        decoder.setTargetSize(
                            (width * scale).roundToInt().coerceAtLeast(1),
                            (height * scale).roundToInt().coerceAtLeast(1),
                        )
                    }
                }.also {
                    (it as? AnimatedImageDrawable)?.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                }
            } catch (error: IOException) {
                Log.w("VanStepAbout", "Cannot decode about animation", error)
                context.getDrawable(R.mipmap.ic_launcher)
            }
        }
    }

    AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        modifier = Modifier.size(size).then(modifier),
        update = { imageView ->
            if (imageView.drawable !== drawable) {
                (imageView.drawable as? AnimatedImageDrawable)?.stop()
                imageView.setImageDrawable(drawable)
            }
            val animation = imageView.drawable as? AnimatedImageDrawable
            if (animation != null) {
                if (visible && !animation.isRunning) animation.start()
                if (!visible && animation.isRunning) animation.stop()
            }
        },
        onRelease = { imageView ->
            (imageView.drawable as? AnimatedImageDrawable)?.stop()
            imageView.setImageDrawable(null)
        },
    )
}

private fun aboutFadeProgress(progress: Float, start: Float, end: Float): Float =
    ((progress - start) / (end - start)).coerceIn(0f, 1f)
