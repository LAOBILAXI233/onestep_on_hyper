package com.hyper.onestep.model;

import android.content.ComponentName;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Process;
import android.os.UserHandle;

import com.hyper.onestep.hook.OneStepPrimaryHomePolicy;

public final class LauncherApp {
    public final String label;
    public final String packageName;
    public final ComponentName componentName;
    public final Drawable icon;
    public final UserHandle userHandle;
    private final boolean systemHome;
    private final String launchCategory;
    private final String flattenedComponent;
    private final String key;
    private final int userId;

    public LauncherApp(String label, ComponentName componentName, Drawable icon) {
        this(label, componentName, icon, Process.myUserHandle());
    }

    public LauncherApp(String label, ComponentName componentName, Drawable icon,
                       UserHandle userHandle) {
        this(label, componentName, icon, Intent.CATEGORY_LAUNCHER, userHandle, false);
    }

    public static LauncherApp createHomeEntry(
            String label, ComponentName componentName, Drawable icon) {
        return createHomeEntry(label, componentName, icon, false);
    }

    public static LauncherApp createHomeEntry(
            String label, ComponentName componentName, Drawable icon, boolean systemHome) {
        return new LauncherApp(label, componentName, icon, Intent.CATEGORY_HOME,
                Process.myUserHandle(), systemHome);
    }

    private LauncherApp(String label, ComponentName componentName, Drawable icon,
                        String launchCategory) {
        this(label, componentName, icon, launchCategory, Process.myUserHandle(), false);
    }

    private LauncherApp(String label, ComponentName componentName, Drawable icon,
                        String launchCategory, UserHandle userHandle, boolean systemHome) {
        this.label = label;
        this.componentName = componentName;
        this.packageName = componentName.getPackageName();
        this.icon = icon;
        this.userHandle = userHandle == null ? Process.myUserHandle() : userHandle;
        this.systemHome = systemHome;
        this.launchCategory = launchCategory;
        this.userId = this.userHandle.hashCode();
        this.flattenedComponent = componentName.flattenToString();
        this.key = flattenedComponent + "@" + userId;
    }

    public Intent createLaunchIntent() {
        return createLaunchIntent(false);
    }

    public Intent createLaunchIntent(boolean primaryHomeEnhancementActive) {
        boolean enhancedHomeLaunch = isHomeEntry() && primaryHomeEnhancementActive;
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .addCategory(enhancedHomeLaunch
                        ? Intent.CATEGORY_HOME : Intent.CATEGORY_LAUNCHER)
                .setComponent(componentName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        if (enhancedHomeLaunch) {
            intent.putExtra(OneStepPrimaryHomePolicy.EXTRA_EMBEDDED_PRIMARY_HOME, true);
        }
        return intent;
    }

    public boolean isHomeEntry() {
        return Intent.CATEGORY_HOME.equals(launchCategory);
    }

    public boolean isSystemHome() {
        return systemHome;
    }

    public String componentKey() {
        return flattenedComponent;
    }

    public String instanceKey() {
        return key;
    }

    public int userId() {
        return userId;
    }

    public boolean isSameInstance(LauncherApp other) {
        return other != null
                && componentName.equals(other.componentName)
                && userHandle.equals(other.userHandle);
    }

    public boolean isCurrentUser() {
        return Process.myUserHandle().equals(userHandle);
    }
}
