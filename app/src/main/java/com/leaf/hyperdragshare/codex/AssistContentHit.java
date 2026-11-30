package com.leaf.hyperdragshare.codex;

import android.app.assist.AssistStructure;
import android.content.ComponentName;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;

/** Hit-tests the Assist tree in app coordinates, then maps the hit back to the screen. */
final class AssistContentHit {
    private static final int MAX_NODES = 4000;
    private static final int MAX_DEPTH = 64;
    private static final int MAX_TEXT = 16000;

    record Candidate(String text, String packageName, Rect screen, RectF imageCrop, int rotation) {}

    static Candidate find(Bundle sample, DragShareSettings settings) {
        AssistStructure structure = sample.getParcelable(HyperDragCapture.STRUCTURE, AssistStructure.class);
        ComponentName source = sample.getParcelable(HyperDragCapture.COMPONENT, ComponentName.class);
        Rect logical = sample.getParcelable(HyperDragCapture.LOGICAL_BOUNDS, Rect.class);
        RectF screen = sample.getParcelable(HyperDragCapture.SCREEN_BOUNDS, RectF.class);
        Rect clip = sample.getParcelable(HyperDragCapture.CLIP, Rect.class);
        if (structure == null || logical == null || logical.isEmpty() || screen == null || screen.isEmpty()
                || clip == null || source == null || !source.equals(structure.getActivityComponent())) return null;
        int rotation = sample.getInt(HyperDragCapture.ROTATION);
        Matrix toScreen = new Matrix();
        toScreen.setRotate(rotation);
        RectF rotated = new RectF(logical);
        toScreen.mapRect(rotated);
        Matrix fit = new Matrix();
        fit.setRectToRect(rotated, screen, Matrix.ScaleToFit.FILL);
        toScreen.postConcat(fit);
        Matrix toLogical = new Matrix();
        if (!toScreen.invert(toLogical)) return null;
        float[] point = {sample.getFloat(HyperDragCapture.X), sample.getFloat(HyperDragCapture.Y)};
        toLogical.mapPoints(point);
        int[] budget = {MAX_NODES};
        for (int i = structure.getWindowNodeCount() - 1; i >= 0 && budget[0] > 0; i--) {
            AssistStructure.WindowNode window = structure.getWindowNodeAt(i);
            RectF windowBounds = new RectF(window.getLeft(), window.getTop(),
                    window.getLeft() + window.getWidth(), window.getTop() + window.getHeight());
            if (!windowBounds.intersect(new RectF(logical)) || !windowBounds.contains(point[0], point[1])) continue;
            Matrix origin = new Matrix();
            origin.setTranslate(window.getLeft(), window.getTop());
            Hit hit = visit(window.getRootViewNode(), origin, windowBounds, point, budget, 0, settings);
            // Only consider the top window at this point, including blank or redacted areas.
            if (hit == null || hit == Hit.BLOCKED) return null;
            RectF visible = new RectF(hit.bounds);
            toScreen.mapRect(visible);
            if (!visible.intersect(new RectF(clip))) return null;
            Rect bounds = new Rect();
            visible.roundOut(bounds);
            RectF crop = hit.text == null ? new RectF(
                    (visible.left - screen.left) / screen.width(), (visible.top - screen.top) / screen.height(),
                    (visible.right - screen.left) / screen.width(), (visible.bottom - screen.top) / screen.height()) : null;
            return new Candidate(hit.text, source.getPackageName(), bounds, crop, rotation);
        }
        return null;
    }

    private static Hit visit(AssistStructure.ViewNode node, Matrix parent, RectF clip,
                             float[] point, int[] budget, int depth, DragShareSettings settings) {
        if (node == null || depth > MAX_DEPTH || --budget[0] < 0 || node.getVisibility() != View.VISIBLE) return null;
        Matrix transform = new Matrix(parent);
        transform.preTranslate(node.getLeft(), node.getTop());
        if (node.getTransformation() != null) transform.preConcat(node.getTransformation());
        RectF view = new RectF(0, 0, node.getWidth(), node.getHeight());
        transform.mapRect(view);
        if (!view.intersect(clip) || !view.contains(point[0], point[1])) return null;
        if (node.isAssistBlocked() || isPassword(node.getInputType())) return Hit.BLOCKED;
        transform.preTranslate(-node.getScrollX(), -node.getScrollY());
        for (int i = node.getChildCount() - 1; i >= 0 && budget[0] > 0; i--) {
            Hit hit = visit(node.getChildAt(i), transform, view, point, budget, depth + 1, settings);
            if (hit != null) return hit;
        }
        String type = node.getClassName();
        if (settings.isSharingEnabled(true) && type != null
                && (type.endsWith("ImageView") || type.endsWith("ImageButton")
                    || type.equals("android.widget.Image"))) return new Hit(view, null);
        CharSequence text = node.getText();
        if (!settings.isSharingEnabled(false) || text == null || text.length() == 0) return null;
        int end = Math.min(MAX_TEXT, text.length());
        if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        String content = text.subSequence(0, end).toString().strip();
        return content.isEmpty() ? null : new Hit(view, content);
    }

    private static boolean isPassword(int inputType) {
        int type = inputType & InputType.TYPE_MASK_CLASS;
        int variation = inputType & InputType.TYPE_MASK_VARIATION;
        return (type == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                || (type == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD));
    }

    private record Hit(RectF bounds, String text) {
        private static final Hit BLOCKED = new Hit(null, null);
    }
}
