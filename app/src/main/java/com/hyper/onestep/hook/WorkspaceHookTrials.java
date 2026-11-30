package com.hyper.onestep.hook;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.error.HookFailedError;

/** A process-local lease over one allowlisted hook implementation. Commands run on the main looper. */
final class WorkspaceHookTrials implements AutoCloseable {
    static final String HOME = "home";
    static final String STATUS_BAR = "statusBar";
    private static final long TRIAL_MS = 120_000L;
    private static final String TRIAL_HOOK_PREFIX = "vanstep.compat.trial.";

    interface Resolver {
        List<Method> resolve() throws ReflectiveOperationException;
    }

    interface Installer {
        HookHandle install(Role role, Method method, String id) throws ReflectiveOperationException;
    }

    static final class Role {
        final String symptom;
        final String key;
        final String hookId;
        final Resolver resolver;
        final Installer installer;
        private volatile HookHandle baseline;
        private volatile Choice confirmed;
        private volatile Trial trial;

        Role(String symptom, String key, String hookId, Resolver resolver, Installer installer) {
            this.symptom = symptom;
            this.key = key;
            this.hookId = hookId;
            this.resolver = resolver;
            this.installer = installer;
        }

        HookHandle installBaseline() throws ReflectiveOperationException {
            List<Method> methods = resolver.resolve();
            if (methods.isEmpty()) throw new NoSuchMethodException(key);
            baseline = installer.install(this, methods.get(0), hookId);
            return baseline;
        }

        HookHandle effectiveHook() {
            Choice current = confirmed;
            return current == null ? baseline : current.handle() == null ? baseline : current.handle();
        }

        private Method effectiveMethod() {
            HookHandle handle = effectiveHook();
            return handle == null ? null : (Method) handle.getExecutable();
        }

        boolean accepts(Method method) {
            Trial current = trial;
            if (current != null && !current.expired()) return method.equals(current.choice.method());
            return method.equals(effectiveMethod());
        }

        void handled(Method method) {
            Trial current = trial;
            if (current != null && !current.expired() && method.equals(current.choice.method())
                    && current.hits.getAndIncrement() == 0) {
                WorkspaceDiagnostics.info("hook_trial_hit", current.description());
            }
        }

        private Choice attach(Method method) throws ReflectiveOperationException {
            Choice previous = confirmed;
            if (previous != null && previous.method().equals(method)) return previous;
            HookHandle defaultHook = baseline;
            HookHandle handle = defaultHook != null && method.equals(defaultHook.getExecutable())
                    ? null : installer.install(this, method, TRIAL_HOOK_PREFIX + key + "." + UUID.randomUUID());
            return new Choice(method, handle);
        }

        private String id(Method method) {
            return key + ":" + method.toString();
        }
    }

    private record Choice(Method method, HookHandle handle) {}

    private static final class Trial {
        final String token = UUID.randomUUID().toString();
        final Role role;
        final Choice choice;
        final long deadline = SystemClock.elapsedRealtime() + TRIAL_MS;
        final AtomicInteger hits = new AtomicInteger();

        Trial(Role role, Choice choice) {
            this.role = role;
            this.choice = choice;
        }

        boolean expired() {
            return SystemClock.elapsedRealtime() >= deadline;
        }

        String description() {
            return "token=" + token + " candidate=" + role.id(choice.method()) + " hits=" + hits.get();
        }

        Bundle report() {
            Bundle result = new Bundle();
            result.putString("token", token);
            result.putString("id", role.id(choice.method()));
            result.putString("symptom", role.symptom);
            result.putLong("deadline", deadline);
            result.putLong("duration", TRIAL_MS);
            result.putInt("hits", hits.get());
            return result;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> rollback("timeout");
    private final List<Role> roles;
    private Trial active;
    private String outcome;
    private volatile boolean closed;

    WorkspaceHookTrials(Role... roles) {
        this.roles = List.of(roles);
    }

    Bundle command(Bundle request) {
        if (closed) return failure("进程正在重新加载", null);
        if (active != null && active.expired()) rollback("timeout");
        String operation = request.getString("operation", "");
        String symptom = request.getString("symptom", "");
        if (SystemClock.elapsedRealtime() > request.getLong("notAfter", Long.MAX_VALUE)) {
            return failure("请求已超时，请重试", operation);
        }
        try {
            switch (operation) {
                case "scan": return scan(symptom);
                case "status": return status();
                case "start", "restore": {
                    if (active != null) return failure("已有点位正在试用", null);
                    String id = request.getString("id", "");
                    for (Role role : roles) {
                        if (!role.symptom.equals(symptom) || !id.startsWith(role.key + ":")) continue;
                        for (Method method : role.resolver.resolve()) {
                            if (!role.id(method).equals(id)) continue;
                            Choice choice = role.attach(method);
                            if ("restore".equals(operation)) {
                                if (role.confirmed != choice) {
                                    activate(role, choice);
                                    log(operation, id);
                                }
                            } else {
                                active = new Trial(role, choice);
                                role.trial = active;
                                main.postDelayed(timeout, TRIAL_MS);
                                outcome = null;
                                log(operation, active.description());
                            }
                            return status();
                        }
                    }
                    return failure("候选点位已失效，请重新扫描", null);
                }
                case "confirm", "cancel": {
                    Trial current = active;
                    if (current == null || !current.token.equals(request.getString("token"))) {
                        return failure("试用已结束，请重新扫描", null);
                    }
                    if ("confirm".equals(operation)) {
                        boolean observed = current.hits.get() > 0;
                        if (!observed && !request.getBoolean("manualConfirmation")) {
                            return failure("尚未观察到命中，需要手动确认复测结果", null);
                        }
                        activate(current.role, current.choice);
                        clear(current);
                        outcome = observed ? "confirmed" : "confirmed_manually";
                        log(operation, current.description());
                    } else {
                        rollback("cancel");
                    }
                    return status();
                }
                case "reset": {
                    if (active != null) return failure("请先结束试用", null);
                    String id = request.getString("id", "");
                    for (Role role : roles) {
                        Choice current = role.confirmed;
                        if (current != null && role.id(current.method()).equals(id)) {
                            activate(role, null);
                            log(operation, id);
                        }
                    }
                    return status();
                }
                default: return failure("未知诊断操作", null);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError error) {
            return failure("点位操作失败 · " + error, operation);
        }
    }

    private Bundle scan(String symptom) {
        Bundle result = status();
        ArrayList<Bundle> candidates = new ArrayList<>();
        ArrayList<String> issues = new ArrayList<>();
        for (Role role : roles) {
            if (!role.symptom.equals(symptom)) continue;
            try {
                List<Method> methods = role.resolver.resolve();
                if (methods.isEmpty()) issues.add(role.key + " · 未找到已支持的签名");
                for (Method method : methods) {
                    Bundle row = new Bundle();
                    row.putString("id", role.id(method));
                    row.putString("role", role.key);
                    row.putString("signature", method.toString());
                    row.putBoolean("current", method.equals(role.effectiveMethod()));
                    candidates.add(row);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                issues.add(role.key + " · " + error);
            }
        }
        if (candidates.isEmpty() && issues.isEmpty()) issues.add("此进程没有对此问题开放试用的点位");
        result.putParcelableArrayList("candidates", candidates);
        result.putStringArrayList("issues", issues);
        log("scan", "symptom=" + symptom + " candidates=" + candidates.size() + " issues=" + issues);
        return result;
    }

    private Bundle status() {
        Bundle response = new Bundle();
        if (active != null) response.putBundle("trial", active.report());
        response.putString("outcome", outcome);
        return response;
    }

    private Bundle failure(String message, String operation) {
        log("error", "operation=" + operation + " reason=" + message);
        Bundle result = status();
        result.putString("error", message);
        return result;
    }

    private void clear(Trial current) {
        current.role.trial = null;
        active = null;
        main.removeCallbacks(timeout);
    }

    private void rollback(String reason) {
        Trial current = active;
        if (current == null) return;
        clear(current);
        outcome = reason;
        if (current.choice != current.role.confirmed) detach(current.choice);
        log(reason, current.description());
    }

    private static void activate(Role role, Choice next) {
        Choice previous = role.confirmed;
        role.confirmed = next;
        if (previous != next) detach(previous);
    }

    private static void detach(Choice choice) {
        if (choice == null || choice.handle() == null) return;
        try {
            choice.handle().unhook();
        } catch (RuntimeException | LinkageError error) {
            log("unhook_error", choice.method() + " " + error);
        }
    }

    static void removeOldHooks(List<HookHandle> previous) {
        for (HookHandle handle : previous) {
            String id = handle.getId();
            if (id != null && id.startsWith(TRIAL_HOOK_PREFIX)) handle.unhook();
        }
    }

    @Override public void close() {
        closed = true;
        main.post(() -> {
            // The reload entry point unhooks the old handles supplied by libxposed.
            if (active != null) {
                log("reload", active.description());
                clear(active);
            }
            for (Role role : roles) role.confirmed = null;
        });
    }

    static boolean compatible(Method method, Class<?> returnType) {
        int flags = method.getModifiers();
        return !Modifier.isStatic(flags) && !Modifier.isAbstract(flags)
                && method.getReturnType().isAssignableFrom(returnType);
    }

    static List<Method> resolve(Class<?> owner, Class<?> returnType, String[] names,
                                Class<?>[]... signatures) {
        List<Method> matches = new ArrayList<>();
        for (String name : names) {
            for (Class<?>[] signature : signatures) {
                try {
                    Method method = WorkspacePlatformMethods.method(owner, name, signature);
                    if (compatible(method, returnType)) matches.add(method);
                } catch (NoSuchMethodException absent) {
                    // Another supported declaration may be present on this build.
                }
            }
        }
        return matches;
    }

    private static void log(String event, String details) {
        WorkspaceDiagnostics.info("hook_trial_" + event, details);
    }
}
