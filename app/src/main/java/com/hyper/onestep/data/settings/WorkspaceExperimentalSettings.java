package com.hyper.onestep.data.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class WorkspaceExperimentalSettings {
    public static final int MAX_WINDOWS = 99;
    public static final int NORMAL_CAPACITY = OneStepSettings.MAX_SIDE_WINDOWS + 2;
    public static final int UNIT = 10_000;
    public static final int MIN_SIZE = 250;

    public enum Layout { STANDARD, TILED, CUSTOM }
    public enum Swipe { AUTO, LEFT, RIGHT, UP, DOWN }

    public record Config(boolean approved, boolean enabled, boolean unlockSideWindows, Layout layout, Swipe swipe,
                         boolean appsBeforeTools, boolean directTouch, boolean scrollSideWindows,
                         Map<Layout, List<Rect>> modeBounds) {
        public Config {
            enabled = approved && enabled;
            layout = layout == null ? Layout.STANDARD : layout;
            swipe = swipe == null ? Swipe.AUTO : swipe;
            EnumMap<Layout, List<Rect>> copy = new EnumMap<>(Layout.class);
            modeBounds.forEach((mode, bounds) -> copy.put(mode, copyBounds(bounds)));
            modeBounds = Collections.unmodifiableMap(copy);
        }

        public boolean tiled() { return enabled && layout == Layout.TILED; }
        public boolean custom() { return enabled && layout == Layout.CUSTOM; }
        public boolean preserveTaskCanvas() {
            return enabled && (layout != Layout.STANDARD || !bounds().isEmpty());
        }
        public boolean appsFirst() { return enabled && appsBeforeTools; }
        public boolean allWindowsTouch() { return enabled && directTouch; }
        public boolean canScrollSideWindows() {
            return enabled && layout == Layout.STANDARD && bounds().isEmpty() && !directTouch;
        }
        public List<Rect> bounds() { return modeBounds.getOrDefault(layout, List.of()); }
        public int sideWindowLimit() {
            return enabled && unlockSideWindows ? OneStepSettings.MAX_UNLOCKED_SIDE_WINDOWS
                    : OneStepSettings.MAX_SIDE_WINDOWS;
        }

        public Config activation(boolean approved, boolean enabled) {
            return new Config(approved, enabled, unlockSideWindows, layout, swipe, appsBeforeTools, directTouch,
                    scrollSideWindows, modeBounds);
        }

        public Config layout(Layout next) {
            return new Config(approved, enabled, unlockSideWindows, next, swipe, appsBeforeTools, directTouch,
                    scrollSideWindows, modeBounds);
        }

        public Config unlockSideWindows(boolean next) {
            return new Config(approved, enabled, next, layout, swipe, appsBeforeTools, directTouch,
                    scrollSideWindows, modeBounds);
        }

        public Config swipe(Swipe next) {
            return new Config(approved, enabled, unlockSideWindows, layout, next, appsBeforeTools, directTouch,
                    scrollSideWindows, modeBounds);
        }

        public Config appsBeforeTools(boolean next) {
            return new Config(approved, enabled, unlockSideWindows, layout, swipe, next, directTouch,
                    scrollSideWindows, modeBounds);
        }

        public Config directTouch(boolean next) {
            return new Config(approved, enabled, unlockSideWindows, layout, swipe, appsBeforeTools, next,
                    scrollSideWindows, modeBounds);
        }

        public Config scrollSideWindows(boolean next) {
            return new Config(approved, enabled, unlockSideWindows, layout, swipe, appsBeforeTools, directTouch,
                    next, modeBounds);
        }

        public Config bounds(List<Rect> next) {
            EnumMap<Layout, List<Rect>> updated = new EnumMap<>(Layout.class);
            updated.putAll(modeBounds);
            if (next.isEmpty()) updated.remove(layout);
            else updated.put(layout, next);
            return new Config(approved, enabled, unlockSideWindows, layout, swipe, appsBeforeTools, directTouch,
                    scrollSideWindows, updated);
        }
    }

    private WorkspaceExperimentalSettings() {}

    public static Config defaults() {
        return new Config(false, false, false, Layout.STANDARD, Swipe.AUTO, false, false, false, Map.of());
    }

    public static Config read(Context context) {
        SharedPreferences prefs = preferences(context);
        Layout layout = enumValue(Layout.class, prefs.getString("layout", ""), Layout.STANDARD);
        EnumMap<Layout, List<Rect>> bounds = new EnumMap<>(Layout.class);
        try {
            if (prefs.contains("modeBounds")) {
                JSONObject profiles = new JSONObject(prefs.getString("modeBounds", "{}"));
                for (Layout mode : Layout.values()) {
                    JSONArray frames = profiles.optJSONArray(mode.name());
                    if (frames != null) bounds.put(mode, readBounds(frames));
                }
            } else {
                bounds.put(Layout.CUSTOM, readBounds(new JSONArray(prefs.getString("bounds", "[]"))));
            }
        } catch (JSONException ignored) {
            bounds.clear();
        }
        return new Config(prefs.getBoolean("approved", false), prefs.getBoolean("enabled", false),
                prefs.getBoolean("unlockSideWindows", prefs.getInt("count", 0) > OneStepSettings.MAX_SIDE_WINDOWS + 1),
                layout,
                enumValue(Swipe.class, prefs.getString("swipe", ""), Swipe.AUTO),
                prefs.getBoolean("appsBeforeTools", false), prefs.getBoolean("directTouch", layout == Layout.TILED),
                prefs.getBoolean("scrollSideWindows", false), bounds);
    }

    public static void save(Context context, Config config) {
        Map<String, JSONArray> profiles = new HashMap<>();
        config.modeBounds().forEach((mode, frames) -> {
            JSONArray array = new JSONArray();
            for (Rect frame : frames) {
                array.put(frame == null ? JSONObject.NULL : new JSONArray().put(frame.left).put(frame.top)
                        .put(frame.right).put(frame.bottom));
            }
            profiles.put(mode.name(), array);
        });
        preferences(context).edit().putBoolean("approved", config.approved())
                .putBoolean("enabled", config.enabled()).putBoolean("unlockSideWindows", config.unlockSideWindows())
                .putString("layout", config.layout().name()).putString("swipe", config.swipe().name())
                .putBoolean("appsBeforeTools", config.appsBeforeTools()).putBoolean("directTouch", config.directTouch())
                .putBoolean("scrollSideWindows", config.scrollSideWindows())
                .putString("modeBounds", new JSONObject(profiles).toString()).remove("bounds").remove("count").apply();
    }

    public static int legacyWindowCount(Context context) { return preferences(context).getInt("count", 0); }

    private static List<Rect> copyBounds(List<Rect> bounds) {
        ArrayList<Rect> copy = new ArrayList<>(Math.min(MAX_WINDOWS, bounds.size()));
        for (int i = 0; i < bounds.size() && i < MAX_WINDOWS; i++) {
            Rect item = bounds.get(i);
            copy.add(item == null || item.isEmpty() ? null : normalize(item));
        }
        return Collections.unmodifiableList(copy);
    }

    private static List<Rect> readBounds(JSONArray array) {
        List<Rect> frames = new ArrayList<>();
        for (int i = 0; i < array.length() && i < MAX_WINDOWS; i++) {
            JSONArray row = array.optJSONArray(i);
            frames.add(row != null && row.length() == 4
                    ? new Rect(row.optInt(0), row.optInt(1), row.optInt(2), row.optInt(3)) : null);
        }
        return frames;
    }

    public static Rect normalize(Rect bounds) {
        int width = Math.max(1, Math.min(UNIT, bounds.width()));
        int height = Math.max(1, Math.min(UNIT, bounds.height()));
        int left = Math.max(0, Math.min(UNIT - width, bounds.left));
        int top = Math.max(0, Math.min(UNIT - height, bounds.top));
        return new Rect(left, top, left + width, top + height);
    }

    private static <T extends Enum<T>> T enumValue(Class<T> type, String value, T fallback) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException failure) {
            return fallback;
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("workspace_experimental", Context.MODE_PRIVATE);
    }
}
