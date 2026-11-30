package com.hyper.onestep.feature.tasks;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.Map;

public final class WorkspaceLauncherProfile {
    private static final Map<String, String> DESKTOPS = Map.of(
            WorkspaceWindowProtocol.HOME, "MIUI / HyperOS",
            "com.android.launcher", "系统桌面",
            "com.android.launcher3", "Launcher3",
            "com.oplus.launcher", "ColorOS / OxygenOS / realme UI",
            "com.bbk.launcher2", "vivo",
            "com.vivo.launcher", "vivo",
            "com.hihonor.android.launcher", "荣耀",
            "com.zui.launcher", "ZUI",
            "com.motorola.launcher3", "Motorola",
            "com.meizu.flyme.launcher", "Flyme");

    private WorkspaceLauncherProfile() {}

    public static boolean supports(String pkg) { return pkg != null && DESKTOPS.containsKey(pkg); }

    public static boolean canBeColorOs(String pkg) {
        return "com.android.launcher".equals(pkg) || "com.oplus.launcher".equals(pkg);
    }

    public static String family(String pkg) { return supports(pkg) ? DESKTOPS.get(pkg) : "未知桌面"; }

    public static String defaultPackage(Context context) {
        android.content.pm.ActivityInfo home = defaultActivity(context);
        return home == null ? null : home.packageName;
    }

    public static android.content.pm.ActivityInfo defaultActivity(Context context) {
        try {
            ResolveInfo home = context.getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                    PackageManager.MATCH_DEFAULT_ONLY);
            if (home == null || home.activityInfo == null || "android".equals(home.activityInfo.packageName)) {
                return null;
            }
            return home.activityInfo;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }
}
