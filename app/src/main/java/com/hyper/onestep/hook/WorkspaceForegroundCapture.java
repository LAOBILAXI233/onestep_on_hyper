package com.hyper.onestep.hook;

/** Only a matching, fresh system_server capture can be adopted, and only once. */
final class WorkspaceForegroundCapture<T> {
    private int taskId;
    private Object top;
    private long capturedAt;
    private T value;

    void remember(int taskId, Object top, long capturedAt, T value) {
        this.taskId = taskId;
        this.top = top;
        this.capturedAt = capturedAt;
        this.value = value;
    }

    T claim(int taskId, Object top, long capturedAt, long now) {
        if (value == null || this.taskId != taskId || !this.top.equals(top)
                || this.capturedAt != capturedAt || capturedAt > now || now - capturedAt > 10_000L) {
            return null;
        }
        T result = value;
        clear();
        return result;
    }

    void clear() {
        value = null;
        top = null;
    }
}
