package com.hyper.onestep.dragshare;

import android.graphics.Rect;
import android.net.Uri;

import androidx.annotation.Nullable;

import java.io.File;

public final class HyperDragDropBridge {

    public enum Outcome {

        NONE,

        CONSUMED,

        BUILTIN_TEXT_SEGMENTATION,
        BUILTIN_SAVE_LOCAL,
        BUILTIN_COPY
    }

    @FunctionalInterface
    public interface DockImageDrop {
        void deliver(Uri uri, @Nullable File file, @Nullable String mime);
    }

    public interface Host {
        default boolean handlesDockDrag(float x, float y) { return false; }
        default DockImageDrop prepareDockImageDrop(float x, float y) { return null; }
        boolean isWorkspacePoint(float x, float y);

        boolean onHyperDragStarted(String mimeType, boolean image, boolean textDirectToSlot);

        void onHyperDragMoved(float x, float y);

        int shareControlsBottomOnScreen();

        boolean transferStationAt(float x, float y, Rect destination);

        void onHyperDragEnded(boolean transferredToStation);

        void onTransferStationAnimationFinished();

        Outcome onHyperDragDropped(float x, float y, @Nullable String text,
                @Nullable Uri stagedImageUri, @Nullable File stagedImageFile,
                @Nullable String imageMime, boolean textDirectToSlot);
    }

    private static volatile Host host;

    private HyperDragDropBridge() {
    }

    public static void register(Host h) {
        host = h;
    }

    public static void unregister(Host h) {
        if (host == h) {
            host = null;
        }
    }

    public static boolean insideWorkspace(float x, float y) {
        Host h = host;
        return h != null && h.isWorkspacePoint(x, y);
    }

    public static boolean dragStarted(String mimeType, boolean image, boolean textDirectToSlot) {
        Host h = host;
        return h != null && h.onHyperDragStarted(mimeType, image, textDirectToSlot);
    }

    public static void dragMoved(float x, float y) {
        Host h = host;
        if (h != null) {
            h.onHyperDragMoved(x, y);
        }
    }

    public static boolean handlesDockDrag(float x, float y) {
        Host h = host;
        return h != null && h.handlesDockDrag(x, y);
    }

    public static DockImageDrop prepareDockImageDrop(float x, float y) {
        Host h = host;
        return h == null ? null : h.prepareDockImageDrop(x, y);
    }

    public static int shareControlsBottomOnScreen() {
        Host h = host;
        return h == null ? 0 : h.shareControlsBottomOnScreen();
    }

    public static void dragEnded() {
        dragEnded(false);
    }

    public static void dragEnded(boolean transferredToStation) {
        Host h = host;
        if (h != null) {
            h.onHyperDragEnded(transferredToStation);
        }
    }

    public static boolean transferStationAt(float x, float y, Rect destination) {
        Host h = host;
        return h != null && h.transferStationAt(x, y, destination);
    }

    public static void transferStationAnimationFinished() {
        Host h = host;
        if (h != null) h.onTransferStationAnimationFinished();
    }

    public static Outcome dispatchDrop(float x, float y, @Nullable String text,
            @Nullable Uri stagedImageUri, @Nullable File stagedImageFile,
            @Nullable String imageMime, boolean textDirectToSlot) {
        Host h = host;
        return h == null ? Outcome.NONE
                : h.onHyperDragDropped(x, y, text, stagedImageUri, stagedImageFile,
                        imageMime, textDirectToSlot);
    }
}
