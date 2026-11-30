package com.hyper.onestep.data.settings;

import android.app.BroadcastOptions;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import com.hyper.onestep.feature.embedding.WorkspaceHostedTaskProvider;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** The settings app requests edits. The authenticated workspace receiver persists them. */
public final class WorkspaceGestureBlacklist {
    public static final String UPDATE =
            WorkspaceWindowProtocol.APP + ".action.UPDATE_GESTURE_BLACKLIST";
    private static final String KEY = "vanstep_gesture_blacklist";
    private static final String PACKAGE = "packageName";
    private static final String BLOCKED = "blocked";

    private WorkspaceGestureBlacklist() {}

    public static Uri uri() { return Settings.Secure.getUriFor(KEY); }

    public static Set<String> load(Context context) {
        String value = Settings.Secure.getString(context.getContentResolver(), KEY);
        if (value == null || value.isEmpty()) return Set.of();
        Set<String> entries = new HashSet<>();
        Collections.addAll(entries, value.split(","));
        return entries;
    }

    public static void requestUpdate(Context context, String packageName, boolean blocked) {
        if (Build.VERSION.SDK_INT < 34) {
            WorkspaceHostedTaskProvider.requestLegacyBlacklistEdit(context, packageName, blocked);
            return;
        }
        Intent intent = new Intent(UPDATE).setPackage("android")
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY)
                .putExtra(PACKAGE, packageName).putExtra(BLOCKED, blocked);
        BroadcastOptions options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true);
        context.sendBroadcast(intent, null, options.toBundle());
    }

    public static void applyUpdate(Context context, Intent intent) {
        if (intent.hasExtra(BLOCKED)) {
            applyUpdate(context, intent.getStringExtra(PACKAGE), intent.getBooleanExtra(BLOCKED, false));
        }
    }

    public static void applyUpdate(Context context, String packageName, boolean blocked) {
        if (packageName == null || !packageName.matches("[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)*")) return;
        Set<String> entries = new TreeSet<>(load(context));
        boolean changed = blocked ? entries.add(packageName) : entries.remove(packageName);
        if (changed) Settings.Secure.putString(context.getContentResolver(), KEY, String.join(",", entries));
    }
}
