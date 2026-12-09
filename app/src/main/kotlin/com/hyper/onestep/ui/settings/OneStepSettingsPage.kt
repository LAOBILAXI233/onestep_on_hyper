
package com.hyper.onestep.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import java.text.Collator
import java.util.Locale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.hyper.onestep.data.settings.OneStepSettingsStore.DockOptions
import com.hyper.onestep.BuildConfig
import com.hyper.onestep.MainActivity
import com.hyper.onestep.data.settings.WorkspaceGestureBlacklist
import com.hyper.onestep.R
import com.hyper.onestep.data.settings.OneStepSettings.MIN_SIDE_WINDOWS
import com.hyper.onestep.data.settings.OneStepSettings.MAX_SIDE_WINDOWS
import com.hyper.onestep.data.settings.OneStepSettings.TOP_COMPONENT_SCALE_DEFAULT
import com.hyper.onestep.data.settings.OneStepSettings.TOP_COMPONENT_SCALE_MIN
import com.hyper.onestep.data.settings.OneStepSettings.TOP_COMPONENT_SCALE_MAX
import com.hyper.onestep.model.LauncherApp
import com.hyper.onestep.ui.window.OneStepWindowView
import com.hyper.onestep.ui.widget.FixedViewportFrameLayout
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.leaf.hyperdragshare.codex.DragShareSettings
import com.leaf.hyperdragshare.codex.DragShareSettingsApp
import com.leaf.hyperdragshare.codex.DraggableItem
import com.leaf.hyperdragshare.codex.dragContainer
import com.leaf.hyperdragshare.codex.rememberDragDropState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private val RANGE_TRIGGER_AREA = 50f..120f
private val RANGE_CORNER_SENSITIVITY = 60f..160f
private val RANGE_NAV_MARGIN = 40f..120f
private val RANGE_ICON_SCALE = 60f..120f
private val RANGE_STRIP_SPACING = 50f..120f
private val RANGE_STRIP_PADDING = 40f..120f
private val RANGE_TOP_COMPONENT = TOP_COMPONENT_SCALE_MIN.toFloat()..TOP_COMPONENT_SCALE_MAX.toFloat()

class OneStepSettingsPage(
    private val activity: MainActivity,
    internal val callbacks: SettingsPanelController.Callbacks,
) {

    internal class UiState {
        var dockOptions by mutableStateOf(
            DockOptions(false, false, false, false)
        )
        var triggerAreaPct by mutableIntStateOf(80)
        var cornerSensitivityPct by mutableIntStateOf(100)
        var navMarginPct by mutableIntStateOf(80)
        var iconScalePct by mutableIntStateOf(100)
        var stripSpacingPct by mutableIntStateOf(100)
        var stripPaddingPct by mutableIntStateOf(100)
        var topComponentsVisible by mutableStateOf(true)
        var topComponentScalePct by mutableIntStateOf(TOP_COMPONENT_SCALE_DEFAULT)
        var statusBarSpacingEnabled by mutableStateOf(false)
        var bottomGestureSpacingEnabled by mutableStateOf(false)
        var windowImeEnabled by mutableStateOf(false)
        var logRecordingEnabled by mutableStateOf(false)
        var sideWindowCount by mutableIntStateOf(4)
        var maxSideWindowCount by mutableIntStateOf(MAX_SIDE_WINDOWS)
        var topAppCandidates by mutableStateOf<List<LauncherApp>>(emptyList())
        var selectedTopAppKeys by mutableStateOf<List<String>>(emptyList())
        var rootGranted by mutableStateOf(false)
        var imageDragSharingEnabled by mutableStateOf(false)
        var workspaceConnected by mutableStateOf(false)
        var defaultHomeCandidates by mutableStateOf<List<LauncherApp>>(emptyList())
        var defaultHomeComponentKey by mutableStateOf<String?>(null)
        var topAppSortMode by mutableIntStateOf(0)
        var topAppPinnedKeys by mutableStateOf<List<String>>(emptyList())
        var topAppLastUsed by mutableStateOf<Map<String, Long>>(emptyMap())
        var topAppLaunchCounts by mutableStateOf<Map<String, Int>>(emptyMap())

        var backgroundRefreshTick by mutableIntStateOf(0)
        var backgroundBlurEnabled by mutableStateOf(true)
    }

    internal val state = UiState()
    private var pageView: FixedViewportFrameLayout? = null
    private var composeViewRef: ComposeView? = null
    private var lifecycleShim: OverlayLifecycleOwner? = null
    private var recomposerJob: Job? = null

    internal val overlayActivityResultRegistry: ActivityResultRegistry =
        OverlayActivityResultRegistry()

    fun show() {
        showInWindow(callbacks.activeMainWindowView())
    }

    fun showInWindow(targetWindowView: OneStepWindowView?) {
        syncFromCallbacks()
        if (targetWindowView == null) {
            return
        }
        val page = ensurePageView()
        val currentParent = page.parent
        if (currentParent !== targetWindowView) {
            if (currentParent is OneStepWindowView) {
                currentParent.hideInternalOverlay(page)
            } else if (currentParent is ViewGroup) {
                currentParent.removeView(page)
            }
            
            
            val compose = composeViewRef
            if (compose != null && compose.parent == null) {
                targetWindowView.showInternalOverlay(page)
                propagateOwnerUpToRoot(page)
                
                
                page.viewport.addView(
                    compose,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT),
                )
            } else {
                targetWindowView.showInternalOverlay(page)
            }
        }
        page.bringToFront()
    }

    private fun propagateOwnerUpToRoot(start: View) {
        val shim = lifecycleShim ?: return
        var parent = start.parent
        while (parent is View) {
            if (parent.findViewTreeLifecycleOwner() == null) {
                parent.setViewTreeLifecycleOwner(shim)
            }
            if (parent.findViewTreeSavedStateRegistryOwner() == null) {
                parent.setViewTreeSavedStateRegistryOwner(shim)
            }
            parent = parent.parent
        }
    }

    fun hide() {
        val wasVisible = isVisible()
        if (wasVisible) {
            dismissKeyboard()
            composeViewRef?.clearFocus()
        }
        pageView?.let { page ->
            when (val parent = page.parent) {
                is OneStepWindowView -> parent.hideInternalOverlay(page)
                is ViewGroup -> parent.removeView(page)
            }
        }
        if (wasVisible) callbacks.onSettingsClosed()
    }

    fun isVisible(): Boolean = pageView?.parent != null

    fun dismissKeyboard(): Boolean {
        val view = composeViewRef ?: return false
        if (!view.hasWindowFocus()) return false
        val insets = androidx.core.view.ViewCompat.getRootWindowInsets(view) ?: return false
        if (!insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())) return false
        return activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(view.windowToken, 0) == true
    }

    fun isShownInWindow(windowView: OneStepWindowView?): Boolean =
        windowView != null && pageView?.parent === windowView

    fun refresh() {
        syncFromCallbacks()
        state.backgroundRefreshTick++
    }

    fun prewarm() {
        ensurePageView()
        syncFromCallbacks()
    }

    fun dispose() {
        composeViewRef?.disposeComposition()
        recomposerJob?.cancel()
    }

    fun dispatchActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        overlayActivityResultRegistry.dispatchResult(requestCode, resultCode, data)
    }

    fun onRootAuthorizationGranted() {
        state.rootGranted = true
    }

    private fun ensurePageView(): FixedViewportFrameLayout {
        pageView?.let { return it }
        val page = FixedViewportFrameLayout(activity)
        page.isClickable = true
        val shim = OverlayLifecycleOwner()
        lifecycleShim = shim
        
        
        page.setViewTreeLifecycleOwner(shim)
        page.setViewTreeSavedStateRegistryOwner(shim)
        val composeView = ComposeView(activity)
        composeViewRef = composeView
        
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setViewTreeLifecycleOwner(shim)
        composeView.setViewTreeSavedStateRegistryOwner(shim)
        composeView.setViewTreeViewModelStoreOwner(shim)
        injectStandaloneRecomposer(composeView)
        composeView.setContent { VanStepSettingsApp(this@OneStepSettingsPage) }
        composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = shim.onHostAttached()
            override fun onViewDetachedFromWindow(v: View) = shim.onHostDetached()
        })
        
        
        pageView = page
        return page
    }

    private fun injectStandaloneRecomposer(composeView: ComposeView) {
        val dispatcher = AndroidUiDispatcher.CurrentThread
        val recomposer = Recomposer(dispatcher)
        composeView.setParentCompositionContext(recomposer)
        recomposerJob = CoroutineScope(dispatcher).launch {
            recomposer.runRecomposeAndApplyChanges()
        }
    }

    internal fun context(): Context = activity

    internal fun postUi(block: () -> Unit) {
        activity.runOnUiThread(block)
    }

    internal fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    internal fun openUrl(url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
        }
    }

    internal fun syncFromCallbacks() {
        state.triggerAreaPct = callbacks.oneStepTriggerAreaScalePct()
        state.cornerSensitivityPct = callbacks.cornerTriggerSensitivityPct()
        state.navMarginPct = callbacks.topNavVerticalMarginScalePct()
        state.iconScalePct = callbacks.topAppIconScalePct()
        state.stripSpacingPct = callbacks.topAppStripSpacingScalePct()
        state.stripPaddingPct = callbacks.topAppStripVerticalPaddingScalePct()
        state.topComponentsVisible = callbacks.topComponentsVisible()
        state.dockOptions = callbacks.dockOptions()
        state.topComponentScalePct = callbacks.topComponentScalePct()
        state.statusBarSpacingEnabled = callbacks.statusBarSpacingEnabled()
        state.bottomGestureSpacingEnabled = callbacks.bottomGestureSpacingEnabled()
        state.windowImeEnabled = callbacks.windowImeEnabled()
        state.backgroundBlurEnabled = callbacks.backgroundBlurEnabled()
        state.logRecordingEnabled = callbacks.logRecordingEnabled()
        state.sideWindowCount = callbacks.sideWindowCount()
        state.maxSideWindowCount = callbacks.maxSideWindowCount()
        state.topAppCandidates = callbacks.topAppCandidates()?.toList() ?: emptyList()
        state.selectedTopAppKeys =
            callbacks.selectedTopAppInstanceKeys()?.toList() ?: emptyList()
        state.defaultHomeCandidates = callbacks.defaultHomeCandidates()?.toList() ?: emptyList()
        state.defaultHomeComponentKey = callbacks.defaultHomeComponentKey()
        state.topAppSortMode = callbacks.topAppListSortMode()
        state.topAppPinnedKeys = callbacks.topAppPinnedKeys()?.toList() ?: emptyList()
        state.topAppLastUsed = callbacks.topAppLastUsedCached() ?: emptyMap()
        state.topAppLaunchCounts = callbacks.topAppLaunchCountsCached() ?: emptyMap()
        state.rootGranted = callbacks.rootAuthorizationGranted()
        state.imageDragSharingEnabled = DragShareSettings.readLocal(activity).masterEnabled
        updateWorkspaceConnection()
    }

    fun updateWorkspaceConnection() {
        state.workspaceConnected = callbacks.workspaceConnected()
    }

    internal fun setDragShareMasterEnabled(enabled: Boolean) {
        DragShareSettings.setMasterEnabled(activity.applicationContext, enabled)
    }

    internal fun requestRootAuthorization() {
        callbacks.requestRootAuthorization { result ->
            postUi {
                when (result) {
                    SettingsPanelController.RootAuthorizationResult.GRANTED ->
                        onRootAuthorizationGranted()
                    SettingsPanelController.RootAuthorizationResult.FAILED ->
                        toast("ROOT 授权失败")
                    else -> {}
                }
            }
        }
    }

    internal fun topAppListLabel(): String {
        if (state.topAppCandidates.isEmpty()) {
            return "无应用"
        }
        return "${state.selectedTopAppKeys.size}/${state.topAppCandidates.size}"
    }

    internal companion object {

        @JvmStatic
        fun isHyperOsDevice(): Boolean = try {
            val prop = Class.forName("android.os.SystemProperties")
                .getMethod("get", String::class.java)
                .invoke(null, "ro.mi.os.version.name") as? String ?: ""
            prop.startsWith("OS")
        } catch (_: Throwable) {
            false
        }
    }

    private inner class OverlayActivityResultRegistry : ActivityResultRegistry() {
        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            val intent = contract.createIntent(activity, input)
            activity.startActivityForResult(intent, requestCode, options?.toBundle())
        }
    }

    private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner,
        ViewModelStoreOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateRegistryController =
            SavedStateRegistryController.create(this)
        private val viewModelStoreImpl = ViewModelStore()
        private var restored = false

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateRegistryController.savedStateRegistry
        override val viewModelStore: ViewModelStore get() = viewModelStoreImpl

        fun onHostAttached() {
            
            
            if (!restored) {
                savedStateRegistryController.performRestore(null)
                restored = true
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            }
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun onHostDetached() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
    }
}

private enum class VanRoute {
    Main, HyperDrag, AppList, Dock, GestureBlacklist, ShareTargets, Experimental, Diagnostics,
    ShellCommands, About, License,
}

@Composable
internal fun VanStepSettingsApp(page: OneStepSettingsPage) {
    val controller = remember { ThemeController(ColorSchemeMode.System) }
    
    
    
    val dispatcherOwner = remember {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher: NavigationEventDispatcher =
                NavigationEventDispatcher()
        }
    }
    val registryOwner = remember {
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry =
                page.overlayActivityResultRegistry
        }
    }
    CompositionLocalProvider(
        LocalNavigationEventDispatcherOwner provides dispatcherOwner,
        LocalActivityResultRegistryOwner provides registryOwner,
    ) {
        MiuixTheme(controller = controller) {
            val backStack = remember { mutableStateListOf(VanRoute.Main) }
            when (backStack.last()) {
                VanRoute.Main -> MainPage(
                    page = page,
                    onOpenRoute = { backStack.add(it) },
                    onClose = { page.hide() },
                )
                VanRoute.HyperDrag -> HyperDragPage(
                    page = page,
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                )
                VanRoute.Dock -> DockSettingsPage(
                    page = page,
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                )
                VanRoute.AppList -> AppListPage(
                    page = page,
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                )
                VanRoute.GestureBlacklist -> GestureBlacklistPage(
                    page = page,
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                )
                VanRoute.ShareTargets -> ShareTargetsPage(
                    page = page,
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                )
                VanRoute.Experimental -> VanStepExperimentalPage(
                    page = page,
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                )
                VanRoute.Diagnostics -> VanStepDiagnosticsPage(
                    context = page.context(),
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                    onExport = page.callbacks::exportSessionLog,
                    recordingEnabled = page.state.logRecordingEnabled,
                    onRecordingChanged = { enabled ->
                        page.state.logRecordingEnabled = enabled
                        page.callbacks.saveLogRecordingEnabled(enabled)
                    },
                )
                VanRoute.ShellCommands -> VanStepShellCommandsPage(
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                )
                VanRoute.About -> VanStepAboutPage(
                    page = page,
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                    onOpenLicenses = { backStack.add(VanRoute.License) },
                )
                VanRoute.License -> LicensePage(
                    page = page,
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                )
            }
        }
    }
}

@Composable
internal fun PageScaffold(
    title: String,
    onBack: (() -> Unit)?,
    compact: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = MiuixScrollBehavior(state = topAppBarState)
    val navigationIcon: @Composable () -> Unit = {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(imageVector = MiuixIcons.Back, contentDescription = "返回")
            }
        }
    }
    Scaffold(topBar = {
        if (compact) {
            SmallTopAppBar(title = title, navigationIcon = navigationIcon, actions = actions)
        } else {
            TopAppBar(title = title, largeTitle = title, scrollBehavior = scrollBehavior,
                navigationIcon = navigationIcon, actions = actions)
        }
    }) { paddingValues ->
        Box(Modifier.fillMaxSize().padding(paddingValues)) {
            content()
        }
    }
}

@Composable
private fun MainPage(
    page: OneStepSettingsPage,
    onOpenRoute: (VanRoute) -> Unit,
    onClose: () -> Unit,
) {
    val callbacks = page.callbacks
    val state = page.state
    var showDefaultHomeDialog by remember { mutableStateOf(false) }
    var showTopAppSortDialog by remember { mutableStateOf(false) }
    val hyperOs = remember { OneStepSettingsPage.isHyperOsDevice() }
    
    
    val appName = stringResource(R.string.app_name)
    PageScaffold(title = "$appName 设置", onBack = onClose) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item(key = "enhance-card") {
                EnhancementStatusCard(page)
            }
            item(key = "master-switch") {
                Card(Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    WorkspaceMasterSwitch { enabled ->
                        if (!enabled) callbacks.onVanStepDisabled()
                    }
                }
            }
            item(key = "desktop-title") { SmallTitle(text = "桌面") }
            item(key = "desktop-card") {
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    
                    
                    
                    val backgroundTick = state.backgroundRefreshTick
                    AndroidView(
                        factory = { context ->
                            ImageView(context).apply {
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                clipToOutline = true
                                setOnClickListener { callbacks.pickBackground() }
                            }
                        },
                        update = { view ->
                            view.tag = backgroundTick
                            callbacks.applyBackground(view)
                            
                            
                            view.scaleType = ImageView.ScaleType.FIT_CENTER
                        },
                        modifier = Modifier.fillMaxWidth().height(160.dp),
                    )
                    ArrowPreference(
                        title = "背景设置",
                        summary = "自定义工作区背景",
                        onClick = { callbacks.pickBackground() },
                    )
                    SwitchPreference(
                        title = "背景模糊",
                        summary = "关闭后显示清晰的工作台背景",
                        checked = state.backgroundBlurEnabled,
                        onCheckedChange = { enabled ->
                            state.backgroundBlurEnabled = enabled
                            callbacks.saveBackgroundBlurEnabled(enabled)
                        },
                    )
                    ArrowPreference(
                        title = "系统默认桌面",
                        summary = "设置系统默认桌面",
                        onClick = {
                            state.defaultHomeCandidates =
                                callbacks.defaultHomeCandidates()?.toList() ?: emptyList()
                            showDefaultHomeDialog = true
                        },
                    )
                    if (hyperOs) {
                        ArrowPreference(
                            title = "全面屏手势",
                            summary = "一键开启 HyperOS 全面屏手势",
                            onClick = {
                                if (!state.rootGranted) {
                                    page.toast("需要先授权 ROOT")
                                } else {
                                    callbacks.enableHyperOsGestureNavigation { _, message ->
                                        page.postUi { page.toast(message ?: "") }
                                    }
                                }
                            },
                        )
                    }
                }
            }

            item(key = "layout-title") { SmallTitle(text = "布局") }
            item(key = "layout-card") {
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    ArrowPreference(
                        title = "应用列表显示",
                        summary = "选择顶部图标栏显示的应用并调整顺序",
                        endActions = { DialogValueText(page.topAppListLabel()) },
                        onClick = { onOpenRoute(VanRoute.AppList) },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.workspace_dock_menu),
                        summary = stringResource(R.string.workspace_dock_menu_summary),
                        onClick = { onOpenRoute(VanRoute.Dock) },
                    )
                    ArrowPreference(
                        title = "应用列表排序",
                        summary = when (state.topAppSortMode) {
                            1 -> "按使用频率"
                            2 -> "按首字母"
                            else -> "默认（手动拖动顺序）"
                        },
                        onClick = { showTopAppSortDialog = true },
                    )
                    SliderPreference(
                        title = "小窗口数量",
                        value = state.sideWindowCount.toFloat(),
                        valueText = "${state.sideWindowCount}个",
                        valueRange = MIN_SIDE_WINDOWS.toFloat()..state.maxSideWindowCount.toFloat(),
                        steps = state.maxSideWindowCount - MIN_SIDE_WINDOWS - 1,
                        onValueChange = { raw ->
                            state.sideWindowCount = raw.roundToInt().coerceIn(MIN_SIDE_WINDOWS, state.maxSideWindowCount)
                        },
                        onValueChangeFinished = {
                            callbacks.saveSideWindowCount(state.sideWindowCount)
                        },
                    )
                    SwitchPreference(
                        title = "顶部组件显示",
                        checked = state.topComponentsVisible,
                        onCheckedChange = { checked ->
                            state.topComponentsVisible = checked
                            callbacks.saveTopComponentsVisible(checked)
                        },
                    )
                    SwitchPreference(
                        title = "状态栏显示",
                        checked = state.statusBarSpacingEnabled,
                        onCheckedChange = { checked ->
                            state.statusBarSpacingEnabled = checked
                            callbacks.saveStatusBarSpacingEnabled(checked)
                        },
                    )
                    SwitchPreference(
                        title = "底部手势避让",
                        checked = state.bottomGestureSpacingEnabled,
                        onCheckedChange = { checked ->
                            state.bottomGestureSpacingEnabled = checked
                            callbacks.saveBottomGestureSpacingEnabled(checked)
                        },
                    )
                    SwitchPreference(
                        title = "输入法跟随窗口",
                        summary = "键盘显示在当前输入的应用窗口内",
                        checked = state.windowImeEnabled,
                        onCheckedChange = { checked ->
                            state.windowImeEnabled = checked
                            callbacks.saveWindowImeEnabled(checked)
                        },
                    )
                }
            }

            item(key = "sliders-card") {
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    WorkspaceGestureLaunchSwitch()
                    ArrowPreference(
                        title = "手势黑名单",
                        summary = "在选中的应用内滑动屏幕边角时，不进入 $appName",
                        onClick = { onOpenRoute(VanRoute.GestureBlacklist) },
                    )
                    PercentSlider(
                        title = "$appName 触发区域",
                        value = state.triggerAreaPct,
                        range = RANGE_TRIGGER_AREA,
                        onFinished = { value ->
                            callbacks.saveOneStepTriggerAreaScale(value)
                            callbacks.previewCornerTrigger()
                        },
                    ) { state.triggerAreaPct = it }
                    PercentSlider(
                        title = "角落触发灵敏度",
                        value = state.cornerSensitivityPct,
                        range = RANGE_CORNER_SENSITIVITY,
                        onFinished = { value ->
                            callbacks.saveCornerTriggerSensitivity(value)
                        },
                    ) { state.cornerSensitivityPct = it }
                    PercentSlider(
                        title = "导航栏高度",
                        value = state.navMarginPct,
                        range = RANGE_NAV_MARGIN,
                        onFinished = { value ->
                            callbacks.saveTopNavVerticalMarginScale(value)
                        },
                    ) { state.navMarginPct = it }
                    PercentSlider(
                        title = "图标栏图标大小",
                        value = state.iconScalePct,
                        range = RANGE_ICON_SCALE,
                        onFinished = { value ->
                            callbacks.saveTopAppIconScale(value)
                        },
                    ) { state.iconScalePct = it }
                    PercentSlider(
                        title = "图标栏间距",
                        value = state.stripSpacingPct,
                        range = RANGE_STRIP_SPACING,
                        onFinished = { value ->
                            callbacks.saveTopAppStripSpacingScale(value)
                        },
                    ) { state.stripSpacingPct = it }
                    PercentSlider(
                        title = "图标栏高度",
                        value = state.stripPaddingPct,
                        range = RANGE_STRIP_PADDING,
                        onFinished = { value ->
                            callbacks.saveTopAppStripVerticalPaddingScale(value)
                        },
                    ) { state.stripPaddingPct = it }
                    PercentSlider(
                        title = "顶部组件高度",
                        value = state.topComponentScalePct,
                        range = RANGE_TOP_COMPONENT,
                        onFinished = { value ->
                            callbacks.saveTopComponentScale(value)
                        },
                    ) { state.topComponentScalePct = it }
                }
            }

            item(key = "hook-title") { SmallTitle(text = "扩展功能") }
            item(key = "hook-card") {
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    ArrowPreference(
                        title = "ROOT 权限",
                        summary = "用于一键切换系统手势等扩展功能",
                        endActions = {
                            DialogValueText(if (state.rootGranted) "已授权" else "未授权")
                        },
                        onClick = { if (!state.rootGranted) page.requestRootAuthorization() },
                    )
                    SwitchPreference(
                        title = "拖拽分享",
                        summary = "长按文字或图片，拖到目标即可分享",
                        checked = state.imageDragSharingEnabled,
                        onCheckedChange = { checked ->
                            state.imageDragSharingEnabled = checked
                            page.setDragShareMasterEnabled(checked)
                        },
                    )
                    ArrowPreference(
                        title = "拖拽分享设置",
                        summary = "分享目标、排序、黑名单与关于",
                        enabled = state.imageDragSharingEnabled,
                        onClick = { onOpenRoute(VanRoute.HyperDrag) },
                    )
                    ArrowPreference(
                        title = "分享列表排序",
                        summary = "调整拖拽分享目标顺序与置顶",
                        enabled = state.imageDragSharingEnabled,
                        onClick = { onOpenRoute(VanRoute.ShareTargets) },
                    )
                    ArrowPreference(
                        title = "实验性功能",
                        summary = "自定义布局、平铺与窗口数量",
                        onClick = { onOpenRoute(VanRoute.Experimental) },
                    )
                    ArrowPreference(
                        title = "诊断",
                        summary = "设备信息、Hook 点位与日志导出",
                        onClick = { onOpenRoute(VanRoute.Diagnostics) },
                    )
                    ArrowPreference(
                        title = "Shell 命令",
                        summary = "查看和复制启动、关闭及切换命令",
                        onClick = { onOpenRoute(VanRoute.ShellCommands) },
                    )
                    ArrowPreference(
                        title = "开源许可与第三方声明",
                        endActions = { DialogValueText("查看") },
                        onClick = { onOpenRoute(VanRoute.License) },
                    )
                }
            }

            item(key = "footer") {
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    ArrowPreference(
                        title = "关于",
                        summary = "版本 v${BuildConfig.VERSION_NAME} · 项目仓库与开源许可",
                        onClick = { onOpenRoute(VanRoute.About) },
                    )
                }
            }
            item(key = "footer-space") { Spacer(Modifier.height(24.dp)) }
        }

        
        
        
        DefaultHomeDialog(page, showDefaultHomeDialog) { showDefaultHomeDialog = false }
        TopAppSortModeDialog(page, showTopAppSortDialog) { showTopAppSortDialog = false }
    }
}

@Composable
private fun EnhancementStatusCard(page: OneStepSettingsPage) {
    val workspaceConnected = page.state.workspaceConnected
    VanStepStatusCard(
        title = "LSPosed",
        summary = if (workspaceConnected) "工作台窗口服务已连接" else "工作台窗口服务未连接",
        ok = workspaceConnected,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Row {
            StatusCheck(name = "LSPosed", ok = workspaceConnected, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun VanStepStatusCard(
    title: String,
    summary: String,
    ok: Boolean?,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
) {
    val dark = isSystemInDarkTheme()
    val containerColor = when (ok) {
        true -> if (dark) Color(0xFF1A3825) else Color(0xFFDFFAE4)
        false -> if (dark) Color(0xFF381A1A) else Color(0xFFFAEEEE)
        null -> MiuixTheme.colorScheme.surface
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = containerColor),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (ok != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .offset(x = 50.dp, y = 30.dp),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(
                            if (ok) R.drawable.ic_van_check_circle_outline else R.drawable.ic_van_error_outline,
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(150.dp),
                        tint = (if (ok) Color(0xFF36D167) else Color(0xFFD13636)).copy(alpha = 0.85f),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (footer == null) Modifier.heightIn(min = 112.dp) else Modifier)
                    .padding(
                        start = 16.dp, top = 16.dp, bottom = 16.dp,
                        end = if (footer == null && ok != null) 88.dp else 16.dp,
                    ),
                verticalArrangement = if (footer == null) Arrangement.Center else Arrangement.Top,
            ) {
                Text(
                    text = title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (footer != null) {
                    Spacer(Modifier.height(14.dp))
                    footer()
                }
            }
        }
    }
}

@Composable
private fun StatusCheck(name: String, ok: Boolean, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (ok) {
                Icons.Rounded.CheckCircle
            } else {
                ImageVector.vectorResource(R.drawable.ic_van_cancel)
            },
            contentDescription = null,
            tint = if (ok) Color(0xFF36D167) else Color(0xFFD13636),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = name,
            fontSize = 14.sp,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun DialogValueText(text: String) {
    Text(
        text = text,
        fontSize = 15.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun PercentSlider(
    title: String,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    onFinished: (Int) -> Unit,
    onLiveChange: (Int) -> Unit,
) {
    SliderPreference(
        title = title,
        value = value.toFloat(),
        valueText = "$value%",
        valueRange = range,
        onValueChange = { raw -> onLiveChange(raw.toInt()) },
        onValueChangeFinished = { onFinished(value) },
    )
}

@Composable
private fun AppIconView(icon: Drawable?) {
    val drawable = remember(icon) { icon?.constantState?.newDrawable()?.mutate() ?: icon }
    AndroidView(
        factory = { context ->
            ImageView(context)
        },
        update = { view -> view.setImageDrawable(drawable) },
        onReset = { view -> view.setImageDrawable(null) },
        onRelease = { view -> view.setImageDrawable(null) },
        modifier = Modifier.size(38.dp),
    )
}

@Composable
private fun ChoiceRow(
    text: String,
    selected: Boolean,
    enabled: Boolean = true,
    icon: Drawable? = null,
    subtitle: String? = null,
    radio: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            AppIconView(icon = icon)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = text,
                fontSize = 16.sp,
                color = if (enabled) {
                    MiuixTheme.colorScheme.onSurface
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (radio) {
            
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.25f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                    )
                }
            }
        } else if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun DefaultHomeDialog(
    page: OneStepSettingsPage,
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val candidates = page.state.defaultHomeCandidates
    OverlayDialog(
        show = show,
        title = "系统默认桌面",
        onDismissRequest = onDismiss,
        onDismissFinished = onDismiss,
    ) {
        if (candidates.isEmpty()) {
            Text(
                text = "未找到可用的桌面应用",
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
        } else {
            Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 420.dp)) {
                candidates.forEach { app ->
                    
                    
                    ChoiceRow(
                        text = app.label,
                        selected = app.componentKey() == page.state.defaultHomeComponentKey,
                        radio = true,
                    ) {
                        page.callbacks.setDefaultHome(app) { success, message ->
                            page.postUi {
                                page.toast(message ?: if (success) "已设置" else "设置失败")
                                page.syncFromCallbacks()
                            }
                        }
                        onDismiss()
                    }
                }
            }
        }
    }
}

@Composable
private fun TopAppSortModeDialog(
    page: OneStepSettingsPage,
    show: Boolean,
    onDismiss: () -> Unit,
) {
    OverlayDialog(
        show = show,
        title = "应用列表排序",
        onDismissRequest = onDismiss,
        onDismissFinished = onDismiss,
    ) {
        Column {
            listOf(
                0 to "默认（手动拖动顺序）",
                1 to "按使用频率",
                2 to "按应用首字母",
            ).forEach { (mode, label) ->
                ChoiceRow(
                    text = label,
                    selected = page.state.topAppSortMode == mode,
                    radio = true,
                ) {
                    page.state.topAppSortMode = mode
                    page.callbacks.applyTopAppListSortMode(mode)
                    page.syncFromCallbacks()
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun DockSettingsPage(page: OneStepSettingsPage, onBack: () -> Unit) {
    val options = page.state.dockOptions
    fun save(hideComponents: Boolean, hideAppList: Boolean, forceStop: Boolean, glass: Boolean) {
        val next = DockOptions(hideComponents, hideAppList, forceStop, glass)
        page.state.dockOptions = next
        page.callbacks.saveDockOptions(next)
    }
    PageScaffold(title = stringResource(R.string.workspace_dock_menu), onBack = onBack) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item(key = "dock-options") {
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    SwitchPreference(
                        title = stringResource(R.string.workspace_dock_hide_components),
                        summary = stringResource(R.string.workspace_dock_hide_components_summary),
                        checked = options.hideComponents(),
                        onCheckedChange = { save(it, options.hideAppList(), options.forceStop(), options.glass()) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.workspace_dock_hide_app_list),
                        summary = stringResource(R.string.workspace_dock_hide_app_list_summary),
                        checked = options.hideAppList(),
                        onCheckedChange = { save(options.hideComponents(), it, options.forceStop(), options.glass()) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.workspace_dock_force_stop),
                        summary = stringResource(R.string.workspace_dock_force_stop_summary),
                        checked = options.forceStop(),
                        onCheckedChange = { save(options.hideComponents(), options.hideAppList(), it, options.glass()) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.workspace_dock_glass),
                        summary = stringResource(R.string.workspace_dock_glass_summary),
                        checked = options.glass(),
                        onCheckedChange = { save(options.hideComponents(), options.hideAppList(), options.forceStop(), it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HyperDragPage(page: OneStepSettingsPage, onBack: () -> Unit) {
    
    
    Box(Modifier.fillMaxSize()) {
        DragShareSettingsApp(context = page.context(), onExitRoot = onBack)
    }
}

@Composable
private fun GestureBlacklistPage(page: OneStepSettingsPage, onBack: () -> Unit) {
    val context = page.context()
    val resolver = context.contentResolver
    var blocked by remember(context) { mutableStateOf(WorkspaceGestureBlacklist.load(context)) }
    var search by remember { mutableStateOf("") }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                blocked = WorkspaceGestureBlacklist.load(context)
            }
        }
        resolver.registerContentObserver(WorkspaceGestureBlacklist.uri(), false, observer)
        blocked = WorkspaceGestureBlacklist.load(context)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    val apps = remember(page.state.topAppCandidates, page.state.defaultHomeCandidates) {
        (page.state.topAppCandidates + page.state.defaultHomeCandidates)
            .filter { it.packageName != context.packageName }
            .associateBy { it.packageName }
    }
    val packages = remember(apps, blocked, search) {
        (apps.keys + blocked).filter { name ->
            name.contains(search, ignoreCase = true) || apps[name]?.label?.contains(search, ignoreCase = true) == true
        }.sortedWith(compareByDescending<String> { it in blocked }.thenBy { apps[it]?.label?.lowercase() ?: it })
    }
    PageScaffold(title = "手势黑名单", onBack = onBack, compact = true) {
        Column(Modifier.fillMaxSize()) {
            TextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    .workspaceTextInput(page),
                label = "搜索应用名称或包名",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            if (packages.isEmpty()) {
                Text("没有匹配的应用", modifier = Modifier.padding(16.dp))
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    items(packages, key = { it }) { name ->
                        val app = apps[name]
                        var icon by remember(name, app?.icon) { mutableStateOf(app?.icon) }
                        LaunchedEffect(name, app?.icon) {
                            if (icon == null) {
                                icon = withContext(Dispatchers.IO) {
                                    runCatching { context.packageManager.getApplicationIcon(name) }.getOrNull()
                                        ?: context.packageManager.defaultActivityIcon
                                }
                            }
                        }
                        Card {
                            SwitchPreference(
                                title = app?.label ?: name,
                                summary = name.takeIf { app != null },
                                startAction = { AppIconView(icon) },
                                checked = name in blocked,
                                onCheckedChange = { WorkspaceGestureBlacklist.requestUpdate(context, name, it) },
                            )
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
internal fun Modifier.workspaceTextInput(page: OneStepSettingsPage): Modifier {
    val view = LocalView.current
    val keyboard = LocalSoftwareKeyboardController.current
    var editing by remember { mutableStateOf(false) }
    var windowFocused by remember(view) { mutableStateOf(view.hasWindowFocus()) }
    DisposableEffect(view, page) {
        val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { windowFocused = it }
        val observer = view.viewTreeObserver
        observer.addOnWindowFocusChangeListener(listener)
        onDispose {
            if (observer.isAlive) observer.removeOnWindowFocusChangeListener(listener)
            if (editing) page.callbacks.setWorkspaceSettingsEditing(false)
        }
    }
    LaunchedEffect(page, editing) {
        page.callbacks.setWorkspaceSettingsEditing(editing)
    }
    LaunchedEffect(editing, windowFocused) {
        if (editing && windowFocused) {
            withFrameNanos { }
            if (view.hasWindowFocus()) keyboard?.show()
        }
    }
    return onFocusChanged { editing = it.hasFocus }
}

@Composable
private fun AppListPage(page: OneStepSettingsPage, onBack: () -> Unit) {
    val candidates = page.state.topAppCandidates
    val candidatesByKey = remember(candidates) { candidates.associateBy { it.instanceKey() } }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var search by remember { mutableStateOf("") }
    var showAdded by remember { mutableStateOf(true) }
    var sortMode by remember { mutableIntStateOf(page.state.topAppSortMode) }
    var moved by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showAlphabet by remember { mutableStateOf(false) }
    var initials by remember(candidates) { mutableStateOf(emptyMap<String, Char>()) }
    LaunchedEffect(candidates) {
        initials = withContext(Dispatchers.Default) {
            candidates.associate { app -> app.instanceKey() to appNameInitial(app.label) }
        }
    }

    val selectedOrder = remember(candidates, page.state.selectedTopAppKeys) {
        val keys = page.state.selectedTopAppKeys.toHashSet()
        mutableStateListOf<String>().apply { addAll(candidatesByKey.keys.filter(keys::contains)) }
    }
    val selectedKeys = remember(selectedOrder.toList()) { selectedOrder.toHashSet() }
    val pinnedKeys = remember(page.state.topAppPinnedKeys) { page.state.topAppPinnedKeys.toHashSet() }
    val lastUsed = page.state.topAppLastUsed
    val launchCounts = page.state.topAppLaunchCounts
    val comparator = remember(sortMode, initials, launchCounts, lastUsed) {
        when (sortMode) {
            1 -> compareByDescending<LauncherApp> { launchCounts[it.packageName] ?: 0 }
                .then(compareByDescending { lastUsed[it.packageName] ?: 0L })
                .then(alphabeticalComparator(initials))
            2 -> alphabeticalComparator(initials)
            else -> null
        }
    }
    val addedOrder = remember(selectedOrder.toList(), pinnedKeys, candidatesByKey, comparator) {
        val (pinned, rest) = selectedOrder.mapNotNull(candidatesByKey::get)
            .partition { it.instanceKey() in pinnedKeys }
        pinned + (comparator?.let { rest.sortedWith(it) } ?: rest)
    }
    val unadded = remember(candidates, selectedKeys, comparator) {
        val rest = candidates.filter { it.instanceKey() !in selectedKeys }
        comparator?.let { rest.sortedWith(it) } ?: rest
    }
    val query = search.trim()
    val visibleApps = remember(addedOrder, unadded, query, showAdded) {
        val apps = if (showAdded) addedOrder else unadded
        if (query.isEmpty()) apps else apps.filter {
            it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
    }
    val indexByLetter = remember(visibleApps, initials) {
        buildMap {
            visibleApps.forEachIndexed { index, app ->
                initials[app.instanceKey()]?.let { putIfAbsent(it, index) }
            }
        }
    }

    fun save(manual: Boolean = false) {
        val selected = LinkedHashSet(selectedOrder)
        page.callbacks.saveTopAppList(selectedOrder.toList() + candidatesByKey.keys.filter { it !in selected },
            selected, manual)
    }

    val dragDrop = rememberDragDropState(
        lazyListState = listState,
        canDrag = { key -> showAdded && key is String && key in selectedKeys },
        onMove = move@{ from, to ->
            if (from !is String || to !is String || (from in pinnedKeys) != (to in pinnedKeys)) return@move false
            if (sortMode != 0) {
                selectedOrder.clear()
                selectedOrder.addAll(addedOrder.map { it.instanceKey() })
                sortMode = 0
            }
            val fromIndex = selectedOrder.indexOf(from)
            val toIndex = selectedOrder.indexOf(to)
            if (fromIndex < 0 || toIndex < 0 || fromIndex == toIndex) return@move false
            selectedOrder.add(toIndex, selectedOrder.removeAt(fromIndex))
            moved = true
            true
        },
        onDragFinished = {
            if (moved) {
                moved = false
                save(manual = true)
            }
        },
    )

    PageScaffold(
        title = "应用列表",
        onBack = onBack,
        compact = true,
        actions = {
            IconButton(onClick = { showMenu = !showMenu }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "更多")
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            TextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                    .workspaceTextInput(page),
                label = "搜索应用名称或包名",
                useLabelAsPlaceholder = true,
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                trailingIcon = if (search.isNotEmpty()) {
                    {
                        IconButton(onClick = { search = "" }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "清空搜索", modifier = Modifier.size(16.dp))
                        }
                    }
                } else null,
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(true, false).forEach { added ->
                    val selected = added == showAdded
                    Box(Modifier.weight(1f).height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceVariant)
                        .selectable(selected = selected, role = Role.Tab) {
                            showAdded = added
                            showAlphabet = false
                            listState.requestScrollToItem(0)
                        }, contentAlignment = Alignment.Center) {
                        Text(if (added) "已添加 · ${selectedKeys.size}" else "未添加 · ${unadded.size}",
                            fontSize = 13.sp,
                            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface)
                    }
                }
            }
            if (showAdded && visibleApps.isNotEmpty()) {
                Text("长按应用调整顺序", modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
                    fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            if (showAlphabet && indexByLetter.isNotEmpty()) {
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        INDEX_LETTERS.filter(indexByLetter::containsKey).chunked(6).forEach { letters ->
                            Row {
                                letters.forEach { letter ->
                                    Box(Modifier.weight(1f).height(42.dp).clickable {
                                        showAlphabet = false
                                        scope.launch { listState.scrollToItem(indexByLetter.getValue(letter)) }
                                    }, contentAlignment = Alignment.Center) {
                                        Text(letter.toString(), color = MiuixTheme.colorScheme.primary)
                                    }
                                }
                                repeat(6 - letters.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            if (visibleApps.isEmpty()) {
                Text(if (query.isNotEmpty()) "没有匹配的应用" else if (showAdded) "尚未添加应用" else "应用已全部添加",
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    textAlign = TextAlign.Center, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            } else {
                val listModifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)
                LazyColumn(
                    state = listState,
                    modifier = if (showAdded) listModifier.dragContainer(dragDrop) else listModifier,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    items(visibleApps, key = { it.instanceKey() }, contentType = { "app" }) { app ->
                        val key = app.instanceKey()
                        if (showAdded) {
                            DraggableItem(dragDrop, itemKey = key) {
                                CandidateRow(app = app, selected = true, pinned = key in pinnedKeys, onPinToggle = {
                                    val next = LinkedHashSet(pinnedKeys)
                                    if (!next.remove(key)) next.add(key)
                                    page.callbacks.saveTopAppPinnedKeys(next)
                                }, onToggle = {
                                    if (selectedOrder.remove(key)) save()
                                })
                            }
                        } else {
                            CandidateRow(app = app, selected = false, onToggle = {
                                if (key !in selectedKeys) {
                                    selectedOrder.add(key)
                                    save()
                                }
                            })
                        }
                    }
                    item(key = "bottom-space") { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
        if (showMenu) {
            AppListMenuPopup(onDismiss = { showMenu = false }) {
                AppListMenuItem(text = "全选", onClick = {
                    showMenu = false
                    selectedOrder.clear()
                    selectedOrder.addAll(candidatesByKey.keys)
                    save()
                })
                AppListMenuItem(text = "反选", onClick = {
                    showMenu = false
                    val inverted = candidatesByKey.keys.filterNot(selectedKeys::contains)
                    selectedOrder.clear()
                    selectedOrder.addAll(inverted)
                    save()
                })
                if (indexByLetter.isNotEmpty()) {
                    AppListMenuItem(text = if (showAlphabet) "收起字母索引" else "按首字母跳转",
                        onClick = { showMenu = false; showAlphabet = !showAlphabet })
                }
            }
        }
    }
}

@Composable
private fun ShareTargetsPage(page: OneStepSettingsPage, onBack: () -> Unit) {
    val listState = rememberLazyListState()
    val initial = remember { page.callbacks.shareTargetEntries() }
    val order = remember {
        mutableStateListOf<String>().apply { initial.forEach { add(it.key) } }
    }
    val pinned = remember {
        mutableStateListOf<String>().apply { initial.forEach { if (it.pinned) add(it.key) } }
    }
    val keyToEntry = remember { initial.associateBy { it.key } }

    fun persist() {
        page.callbacks.saveShareTargetLayout(ArrayList(order), LinkedHashSet(pinned))
    }
    fun togglePinned(key: String) {
        if (!pinned.remove(key)) {
            pinned.add(key)
        }
        
        val pinnedOrdered = order.filter { it in pinned }
        val unpinnedOrdered = order.filter { it !in pinned }
        order.clear()
        order.addAll(pinnedOrdered + unpinnedOrdered)
        persist()
    }

    val dragDropState = rememberDragDropState(
        lazyListState = listState,
        canDrag = { it is String && keyToEntry.containsKey(it) },
        onMove = move@{ fromKey, toKey ->
            if (fromKey !is String || toKey !is String) return@move false
            val from = order.indexOf(fromKey)
            val to = order.indexOf(toKey)
            if (from < 0 || to < 0 || from == to) return@move false
            order.add(to, order.removeAt(from))
            true
        },
        onDragFinished = { persist() },
    )

    PageScaffold(
        title = "分享列表排序",
        onBack = onBack,
    ) {
        Column(Modifier.fillMaxSize()) {
            Text(
                text = "长按拖动调整顺序，点图钉置顶；" +
                    "内置动作不参与排序",
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().dragContainer(dragDropState),
            ) {
                items(order, key = { it }) { key ->
                    val entry = keyToEntry[key] ?: return@items
                    val isPinned = key in pinned
                    DraggableItem(dragDropState, itemKey = key) {
                        ShareTargetRow(entry, isPinned) { togglePinned(key) }
                    }
                }
                item(key = "bottom-space") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun ShareTargetRow(
    entry: SettingsPanelController.ShareTargetEntry,
    pinned: Boolean,
    onPinToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        
        DragHandleIcon()
        Spacer(Modifier.width(10.dp))
        AppIconView(icon = entry.icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.label,
                fontSize = 16.sp,
                color = if (entry.available) MiuixTheme.colorScheme.onSurface
                else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (!entry.available) {
                Text(
                    text = "未安装或不可用",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        IconButton(
            onClick = onPinToggle,
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_van_push_pin),
                contentDescription = if (pinned) "取消置顶" else "置顶",
                tint = if (pinned) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun CandidateRow(
    app: LauncherApp,
    selected: Boolean,
    pinned: Boolean = false,
    onPinToggle: (() -> Unit)? = null,
    onToggle: (Boolean) -> Unit,
) {
    Card {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 12.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconView(icon = app.icon)
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(text = app.label, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = app.packageName,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            if (onPinToggle != null) {
                IconButton(onClick = onPinToggle, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_van_push_pin),
                        contentDescription = if (pinned) "取消置顶" else "置顶",
                        tint = if (pinned) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Checkbox(
                state = if (selected) ToggleableState.On else ToggleableState.Off,
                onClick = { onToggle(!selected) },
            )
        }
    }
}

@Composable
private fun DragHandleIcon() {
    val handleColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    androidx.compose.foundation.Canvas(
        modifier = Modifier.size(width = 16.dp, height = 12.dp),
    ) {
        val stroke = 1.8.dp.toPx()
        val gap = 4.2.dp.toPx()
        val midY = size.height / 2f
        val radius = CornerRadius(stroke / 2f)
        listOf(midY - gap, midY, midY + gap).forEach { y ->
            drawRoundRect(
                color = handleColor,
                topLeft = Offset(0f, y - stroke / 2f),
                size = Size(size.width, stroke),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun AppListMenuPopup(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Popup(
        alignment = Alignment.TopEnd,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Card(modifier = Modifier.padding(8.dp).width(IntrinsicSize.Max)) {
            Column(modifier = Modifier.padding(vertical = 6.dp), content = content)
        }
    }
}

@Composable
private fun AppListMenuItem(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = text, fontSize = 15.sp)
    }
}

private val INDEX_LETTERS: List<Char> = ('A'..'Z') + '#'

private fun alphabeticalComparator(initialByKey: Map<String, Char>): Comparator<LauncherApp> {
    val collator = Collator.getInstance(Locale.CHINA)
    return Comparator { a, b ->
        val ia = initialByKey[a.instanceKey()] ?: '#'
        val ib = initialByKey[b.instanceKey()] ?: '#'
        if (ia != ib) ia.compareTo(ib) else collator.compare(a.label, b.label)
    }
}

private val pinyinTransliterator by lazy {
    try {
        android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII")
    } catch (t: Throwable) {
        null
    }
}

private fun appNameInitial(label: String): Char {
    val trimmed = label.trim()
    if (trimmed.isEmpty()) return '#'
    val latin = pinyinTransliterator?.transliterate(trimmed)?.trim().orEmpty().ifEmpty { trimmed }
    val upper = latin.firstOrNull { it.isLetter() }?.uppercaseChar() ?: return '#'
    return if (upper in 'A'..'Z') upper else '#'
}

@Composable
private fun LicensePage(page: OneStepSettingsPage, onBack: () -> Unit) {
    var notices by remember { mutableStateOf("正在加载…") }
    LaunchedEffect(Unit) {
        notices = withContext(Dispatchers.IO) {
            try {
                page.context().assets.open("legal/THIRD_PARTY_NOTICES.md")
                    .bufferedReader().use { it.readText() }
            } catch (t: Throwable) {
                "无法读取第三方声明：" + (t.message ?: t.javaClass.simpleName)
            }
        }
    }
    PageScaffold(title = "开源许可与第三方声明", onBack = onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text(
                text = notices,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(16.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
