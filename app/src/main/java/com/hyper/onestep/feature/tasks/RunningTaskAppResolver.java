package com.hyper.onestep.feature.tasks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class RunningTaskAppResolver {
    private RunningTaskAppResolver() {
    }

    public static Set<String> resolve(List<AppIdentity> apps, List<TaskIdentity> tasks) {
        if (apps == null || apps.isEmpty() || tasks == null || tasks.isEmpty()) {
            return Collections.emptySet();
        }
        Map<Integer, UserApps> byUser = new HashMap<>();
        for (AppIdentity app : apps) {
            if (app == null) continue;
            UserApps index = byUser.computeIfAbsent(app.userId, ignored -> new UserApps());
            index.byComponent.computeIfAbsent(app.component, ignored -> new ArrayList<>(1)).add(app.instanceKey);
            index.byPackage.computeIfAbsent(app.packageName, ignored -> new ArrayList<>(1)).add(app.instanceKey);
        }
        Set<String> result = new LinkedHashSet<>();
        for (TaskIdentity task : tasks) {
            if (task == null) continue;
            UserApps index = byUser.get(task.userId);
            if (index == null) continue;
            List<String> matches = exact(index, task.launchComponent);
            if (matches == null) matches = exact(index, task.originalComponent);
            if (matches == null) matches = exact(index, task.baseComponent);
            if (matches == null) matches = exact(index, task.topComponent);
            if (matches == null) {
                String pkg = firstComponentPackage(task.launchComponent, task.originalComponent,
                        task.baseComponent, task.topComponent);
                if (!pkg.isEmpty()) matches = index.byPackage.get(pkg);
            }
            if (matches != null) result.addAll(matches);
        }
        return result;
    }

    private static List<String> exact(UserApps index, String component) {
        return component.isEmpty() ? null : index.byComponent.get(component);
    }

    private static final class UserApps {
        final Map<String, List<String>> byComponent = new HashMap<>();
        final Map<String, List<String>> byPackage = new HashMap<>();
    }

    private static String firstComponentPackage(String... components) {
        for (String component : components) {
            if (component == null) {
                continue;
            }
            int separator = component.indexOf('/');
            if (separator > 0) {
                return component.substring(0, separator);
            }
        }
        return "";
    }

    public static final class AppIdentity {
        public final String instanceKey;
        public final String component;
        public final String packageName;
        public final int userId;

        public AppIdentity(String instanceKey, String component,
                           String packageName, int userId) {
            this.instanceKey = valueOrEmpty(instanceKey);
            this.component = valueOrEmpty(component);
            this.packageName = valueOrEmpty(packageName);
            this.userId = userId;
        }
    }

    public static final class TaskIdentity {
        public final int userId;
        public final String launchComponent;
        public final String originalComponent;
        public final String baseComponent;
        public final String topComponent;

        public TaskIdentity(int userId, String launchComponent,
                            String originalComponent, String baseComponent,
                            String topComponent) {
            this.userId = userId;
            this.launchComponent = valueOrEmpty(launchComponent);
            this.originalComponent = valueOrEmpty(originalComponent);
            this.baseComponent = valueOrEmpty(baseComponent);
            this.topComponent = valueOrEmpty(topComponent);
        }
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value;
    }
}
