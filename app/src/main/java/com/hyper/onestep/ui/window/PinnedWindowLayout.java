package com.hyper.onestep.ui.window;

public final class PinnedWindowLayout {
    private PinnedWindowLayout() {}

    public record Frame(int left, int top, int right, int bottom) {}

    public static int adaptiveHeight(int base, int max, int usableWidth, int controls,
                                     float aspect, int portraitHeight) {
        int limit = Math.max(base, max);
        int desired = Float.isFinite(aspect) && aspect > 1.02f && usableWidth > 0
                ? (int) Math.ceil(usableWidth / (double) aspect) + controls
                : portraitHeight;
        return Math.max(base, Math.min(limit, desired));
    }

    public static Frame inComponentPage(int width, int pageTop, int pageHeight, int statusBarBottom,
                                        int leftInset, int rightInset) {
        int pageBottom = pageTop + pageHeight;
        if (width <= 0 || pageHeight <= 0 || statusBarBottom >= pageBottom) {
            return new Frame(0, 0, 0, 0);
        }
        int edgeLimit = (width - 1) / 2;
        return new Frame(Math.min(leftInset, edgeLimit), Math.max(pageTop, statusBarBottom),
                width - Math.min(rightInset, edgeLimit), pageBottom);
    }
}
