package com.hyper.onestep.hook;

/** One-way presentation gate for a task launched by a workspace slot. */
final class WorkspaceLaunchReveal {
    // Watchdog only: on unknown/special startup behavior, let the normal framed surface recover.
    private static final long WATCHDOG_MS = 1_500L;
    enum Readiness { WAITING, DRAWN, UNSUPPORTED }

    private final long startedAt;
    private boolean revealed;

    WorkspaceLaunchReveal(long startedAt) {
        this.startedAt = startedAt;
    }

    boolean hold(Readiness readiness, long now) {
        if (readiness != Readiness.WAITING || now - startedAt >= WATCHDOG_MS) {
            revealed = true;
        }
        return !revealed;
    }
}
