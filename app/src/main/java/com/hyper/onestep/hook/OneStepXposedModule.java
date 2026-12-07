package com.hyper.onestep.hook;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;

import com.hyper.onestep.BuildConfig;
import com.hyper.onestep.feature.logging.HookDiagnostics;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.WorkspaceLauncherProfile;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;

/** Installs the standalone workspace in system_server and supported HOME processes. */
public final class OneStepXposedModule extends XposedModule {
    private static final String TAG = "VanStepXposed";
    private static final String HOME = WorkspaceWindowProtocol.HOME;
    private String launcherProcess;
    private ClassLoader systemServerLoader;
    private ClassLoader homeLoader;
    private WorkspaceSystemTaskEngine taskEngine;
    private WorkspaceHomeInputArbitration inputArbitration;
    private HookDiagnostics.Responder diagnostics;
    private WorkspaceHookTrials homeTrials;
    private WorkspaceHookTrials.Role appHomeTrial;
    private final WorkspaceHomeEdgeBack edgeBack = new WorkspaceHomeEdgeBack();
    private String homePackage;
    private HookHandle corner;
    private List<HookHandle> navigation = List.of();
    private WorkspaceLauncherCompatibility.Installation launcherIcon;
    private WorkspaceColorOsNavigation colorOs;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        if (!param.isSystemServer() && WorkspaceLauncherProfile.supports(param.getProcessName())) {
            launcherProcess = param.getProcessName();
        }
        if (param.isSystemServer() || WorkspaceLauncherProfile.supports(param.getProcessName())) {
            WorkspaceDiagnostics.startup(param.isSystemServer() ? "system_server" : param.getProcessName(),
                    "module_loaded", moduleIdentity());
            log(Log.INFO, TAG, "Workspace module loaded in " + param.getProcessName()
                    + ", API " + getApiVersion());
        }
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        log(Log.INFO, TAG, "Installing workspace in system_server");
        installSystemServer(param.getClassLoader(), List.of());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        // PackageReady can run before ActivityThread has published its bound application.
        if (homeLoader != null || !param.getPackageName().equals(launcherProcess)) return;
        homePackage = launcherProcess;
        homeLoader = param.getClassLoader();
        WorkspaceDiagnostics.startup(homePackage, "package_ready", "firstPackage=" + param.isFirstPackage());
        installHome(List.of());
    }

    @Override
    public boolean onHotReloading(HotReloadingParam param) {
        if (systemServerLoader != null) {
            param.setSavedInstanceState(systemServerLoader);
            if (taskEngine != null && !taskEngine.close()) return false;
            if (inputArbitration != null) inputArbitration.stop();
        } else if (homeLoader != null) {
            param.setSavedInstanceState(homeLoader);
            if (colorOs != null) colorOs.close();
        }
        if (diagnostics != null) diagnostics.close();
        if (homeTrials != null) homeTrials.close();
        return true;
    }

    @Override
    public void onHotReloaded(HotReloadedParam param) {
        WorkspaceHookTrials.removeOldHooks(param.getOldHookHandles());
        if (param.isSystemServer()) {
            Object saved = param.getSavedInstanceState();
            if (saved instanceof ClassLoader loader) {
                installSystemServer(loader, param.getOldHookHandles());
            }
            for (HookHandle hook : param.getOldHookHandles()) {
                if ("workspace-corner-gesture".equals(hook.getId())) hook.unhook();
            }
        } else if (WorkspaceLauncherProfile.supports(param.getProcessName())) {
            homePackage = param.getProcessName();
            reloadHome(param);
        } else if ("com.android.systemui".equals(param.getProcessName())) {
            for (HookHandle hook : param.getOldHookHandles()) {
                if (hook.getId() != null && hook.getId().startsWith("vanstep.systemui.workspace.")) hook.unhook();
            }
        }
        log(Log.INFO, TAG, "Workspace module hot reloaded in " + param.getProcessName());
    }

    private void installSystemServer(ClassLoader loader, List<HookHandle> previous) {
        systemServerLoader = loader;
        logEnvironment("system_server", !previous.isEmpty());
        inputArbitration = new WorkspaceHomeInputArbitration();
        inputArbitration.install(this, loader, previous);
        taskEngine = new WorkspaceSystemTaskEngine(this, loader, inputArbitration, previous);
        WorkspaceSystemTaskEngine engine = taskEngine;
        String framework = frameworkVersion();
        diagnostics = new HookDiagnostics.Responder(() -> runtimeContext(true),
                () -> withFramework(engine.diagnostics(), framework),
                () -> withFramework(engine.repairCompatibility(this), framework),
                engine::trialCommand, engine::setEnabled);
    }

    private void reloadHome(HotReloadedParam param) {
        if (param.getSavedInstanceState() instanceof ClassLoader loader) homeLoader = loader;
        if (homeLoader == null) {
            for (HookHandle hook : param.getOldHookHandles()) {
                if (WorkspaceHomeGestureHook.ID.equals(hook.getId())
                        || WorkspaceHomeGestureHook.isNavigationHook(hook.getId())
                        || WorkspaceLauncherCompatibility.ID.equals(hook.getId())) {
                    homeLoader = hook.getExecutable().getDeclaringClass().getClassLoader();
                    break;
                }
            }
        }
        if (homeLoader == null) return;
        installHome(param.getOldHookHandles());
    }

    private void installHome(List<HookHandle> previousHooks) {
        logEnvironment(homePackage, !previousHooks.isEmpty());
        if (HOME.equals(homePackage)) {
            appHomeTrial = WorkspaceHomeGestureHook.appHomeTrial(this, homeLoader);
            homeTrials = new WorkspaceHookTrials(appHomeTrial);
        } else {
            homeTrials = new WorkspaceHookTrials();
            if (WorkspaceLauncherProfile.canBeColorOs(homePackage) && WorkspaceColorOsNavigation.matches(homeLoader)) {
                colorOs = new WorkspaceColorOsNavigation(homeLoader);
            }
        }
        repairHomeHooks();
        WorkspaceDiagnostics.info("launcher_hooks", "corner=" + (corner != null)
                + " navigation=" + navigation.stream().map(HookHandle::getId).collect(Collectors.joining(",")));
        for (HookHandle hook : navigation) {
            WorkspaceDiagnostics.info("launcher_method", "hook=" + hook.getId()
                    + " target=" + hook.getExecutable());
        }
        List<HookHandle> current = new ArrayList<>(navigation);
        if (corner != null) current.add(corner);
        if (launcherIcon != null && launcherIcon.handle() != null) current.add(launcherIcon.handle());
        for (HookHandle previous : previousHooks) {
            String id = previous.getId();
            if (!WorkspaceHomeGestureHook.ID.equals(id) && !WorkspaceHomeGestureHook.isNavigationHook(id)
                    && !WorkspaceLauncherCompatibility.ID.equals(id)) continue;
            HookHandle replacement = current.stream().filter(hook -> id.equals(hook.getId()))
                    .findFirst().orElse(null);
            if (replacement == null || !previous.getExecutable().equals(replacement.getExecutable())) previous.unhook();
        }
        String framework = frameworkVersion();
        diagnostics = new HookDiagnostics.Responder(() -> runtimeContext(false),
                () -> withFramework(homeDiagnostics(), framework), () -> {
                    repairHomeHooks();
                    Bundle report = homeDiagnostics();
                    if (HOME.equals(homePackage)) {
                        for (String key : List.of("appToHome", "homeToHome", "appToRecents", "homeToRecents")) {
                            if (report.getBundle(key).getBoolean("ok")) continue;
                            String name = "perform" + Character.toUpperCase(key.charAt(0)) + key.substring(1);
                            HookDiagnostics.point(report, key, false, "签名或关联点位未匹配。扫描结果："
                                    + WorkspacePlatformMethods.describeCandidates(homeLoader,
                                    "com.miui.home.recents.NavStubView", name));
                        }
                    }
                    return withFramework(report, framework);
                }, homeTrials::command, null);
    }

    private void repairHomeHooks() {
        if (HOME.equals(homePackage)) {
            if (corner == null) corner = WorkspaceHomeGestureHook.install(this, homeLoader);
            navigation = WorkspaceHomeGestureHook.installMissingNavigation(
                    this, homeLoader, navigation, appHomeTrial, edgeBack);
        } else {
            if (launcherIcon == null || launcherIcon.handle() == null) {
                launcherIcon = WorkspaceLauncherCompatibility.install(
                        this, homeLoader, runtimeContext(false), homePackage, colorOs != null);
            }
            if (colorOs != null) navigation = colorOs.installMissing(this);
        }
    }

    private Bundle homeDiagnostics() {
        Bundle report = new Bundle();
        if (!HOME.equals(homePackage)) {
            HookDiagnostics.point(report, "launcherIcon", launcherIcon != null && launcherIcon.handle() != null,
                    launcherIcon == null ? "桌面启动点位尚未扫描" : launcherIcon.detail());
            if (colorOs != null) {
                colorOs.addDiagnostics(report);
            } else {
                HookDiagnostics.point(report, "launcherNavigation", false,
                        "未识别桌面专用手势与多任务点位，系统框架处理通用手势");
            }
            return report;
        }
        diagnosticHook(report, "cornerRedirect", corner);
        diagnosticHook(report, "appToHome", appHomeTrial.effectiveHook());
        diagnosticHook(report, "homeToHome", byMethod(navigation, "performHomeToHome"));
        edgeBack.addDiagnostics(report);
        diagnosticHook(report, "appToRecents", byMethod(navigation, "performAppToRecents"));
        diagnosticHook(report, "homeToRecents", byMethod(navigation, "performHomeToRecents"));
        diagnosticHook(report, "recentsKey", navigation.stream()
                .filter(handle -> WorkspaceHomeGestureHook.RECENTS_KEY_ID.equals(handle.getId()))
                .findFirst().orElse(null));
        diagnosticHook(report, "selectRecents", byMethod(navigation, "startActivityFromRecents"));
        return report;
    }

    private static Bundle withFramework(Bundle report, String framework) {
        report.putString(HookDiagnostics.FRAMEWORK, framework);
        report.putString(HookDiagnostics.PROCESS_IDENTITY, moduleIdentity());
        return report;
    }

    private static String moduleIdentity() {
        return "PID " + Process.myPid() + " · VanStep " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")";
    }

    private static HookHandle byMethod(List<HookHandle> hooks, String name) {
        return hooks.stream().filter(handle -> name.equals(handle.getExecutable().getName()))
                .findFirst().orElse(null);
    }

    static void diagnosticHook(Bundle report, String key, HookHandle hook) {
        HookDiagnostics.point(report, key, hook != null, hook == null ? "未安装或签名未匹配"
                : hook.getExecutable().toString());
    }

    private static Context runtimeContext(boolean system) {
        try {
            Class<?> type = Class.forName("android.app.ActivityThread");
            if (!system) return (Context) type.getMethod("currentApplication").invoke(null);
            Object thread = type.getMethod("currentActivityThread").invoke(null);
            return thread == null ? null : (Context) type.getMethod("getSystemContext").invoke(thread);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            Log.d(TAG, "Diagnostic process context unavailable", unavailable);
            return null;
        }
    }

    private String frameworkVersion() {
        String framework = "unknown";
        try {
            framework = getFrameworkName() + " frameworkVersion=" + getFrameworkVersion()
                    + " api=" + getApiVersion();
        } catch (RuntimeException | LinkageError unavailable) {
            Log.d(TAG, "Cannot read Xposed framework version", unavailable);
        }
        return framework;
    }

    private void logEnvironment(String process, boolean reload) {
        WorkspaceDiagnostics.info("hook_environment", "process=" + process + " reload=" + reload
                + " device=" + Build.DEVICE + " sdk=" + Build.VERSION.SDK_INT
                + " rom=" + Build.VERSION.INCREMENTAL + " framework=" + frameworkVersion());
    }
}
