package com.hyper.onestep.hook;

final class WorkspacePinnedInputPolicy {
    private WorkspacePinnedInputPolicy() {}

    static boolean acceptsDirectTouch(boolean allWindows, boolean focused, boolean visiblePin, boolean pinnedPair) {
        return allWindows || focused || (visiblePin && pinnedPair);
    }
}
