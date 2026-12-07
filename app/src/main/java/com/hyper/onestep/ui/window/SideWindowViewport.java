package com.hyper.onestep.ui.window;

import java.util.List;

public final class SideWindowViewport {
    private SideWindowViewport() {}

    public static int clamp(int first, int count, int visibleCount) {
        return Math.max(0, Math.min(first, count - visibleCount));
    }

    public static int reveal(int first, int position, int count, int visibleCount) {
        if (position < first) return clamp(position, count, visibleCount);
        if (position >= first + visibleCount) return clamp(position - visibleCount + 1, count, visibleCount);
        return first;
    }

    public static List<Integer> visibleSlots(List<Integer> order, int first, int count, int visibleCount) {
        int start = clamp(first, count, visibleCount);
        return order.subList(start, Math.min(count, start + visibleCount));
    }

    public static int swipeStep(float along, float across, float threshold) {
        if (Math.abs(along) < threshold || Math.abs(along) <= Math.abs(across) * 1.25f) return 0;
        return along < 0 ? 1 : -1;
    }
}
