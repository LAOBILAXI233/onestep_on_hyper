package com.hyper.onestep.ui.window;

import android.graphics.Rect;

import com.hyper.onestep.data.settings.WorkspaceExperimentalSettings;

import java.util.ArrayList;
import java.util.List;

public final class WorkspaceExperimentalLayout {
    private static final int UNIT = WorkspaceExperimentalSettings.UNIT;

    private WorkspaceExperimentalLayout() {}

    public static Rect defaultBounds(int position, int count, float aspect) {
        int columns = Math.max(1, Math.min(count, Math.round((float) Math.sqrt(count * Math.max(.15f, aspect)))));
        int rows = Math.max(1, (count + columns - 1) / columns);
        int column = position % columns;
        int row = position / columns;
        return new Rect(column * UNIT / columns, row * UNIT / rows,
                (column + 1) * UNIT / columns, (row + 1) * UNIT / rows);
    }

    public static void placeGrid(Rect[] result, Rect area, List<Integer> slots, int gap) {
        float aspect = area.width() / (float) Math.max(1, area.height());
        for (int position = 0; position < slots.size(); position++) {
            Rect frame = scaleToArea(defaultBounds(position, slots.size(), aspect), area);
            int inset = Math.max(0, Math.min(gap / 2, (Math.min(frame.width(), frame.height()) - 1) / 2));
            frame.inset(inset, inset);
            result[slots.get(position)] = frame;
        }
    }

    public static List<Rect> normalizedFrames(Rect[] frames, Rect area, List<Integer> slots) {
        List<Rect> result = new ArrayList<>(slots.size());
        for (int slot : slots) {
            Rect frame = frames[slot];
            result.add(new Rect(toUnits(frame.left - area.left, area.width()),
                    toUnits(frame.top - area.top, area.height()),
                    toUnits(frame.right - area.left, area.width()),
                    toUnits(frame.bottom - area.top, area.height())));
        }
        return result;
    }

    public static void placeFrames(Rect[] output, Rect area, List<Integer> slots, List<Rect> frames) {
        for (int i = 0; i < slots.size(); i++) {
            output[slots.get(i)] = scaleToArea(frames.get(i), area);
        }
    }

    private static int toUnits(int coordinate, int size) {
        return Math.max(0, Math.min(UNIT, Math.round(coordinate * (float) UNIT / size)));
    }

    private static Rect scaleToArea(Rect frame, Rect area) {
        return new Rect(area.left + Math.round(frame.left * (float) area.width() / UNIT),
                area.top + Math.round(frame.top * (float) area.height() / UNIT),
                area.left + Math.round(frame.right * (float) area.width() / UNIT),
                area.top + Math.round(frame.bottom * (float) area.height() / UNIT));
    }

    public static List<Rect> resolve(List<Rect> defaults, List<Rect> saved) {
        if (saved.isEmpty()) return defaults;
        boolean complete = saved.stream().noneMatch(frame -> frame == null || frame.isEmpty());
        if (complete && saved.size() != defaults.size()) return defaults;
        if (complete) {
            boolean valid = true;
            for (int i = 0; i < saved.size() && valid; i++) {
                valid = !intersectsOthers(saved, i, saved.get(i));
            }
            if (valid) return saved;
        }
        List<Rect> merged = new ArrayList<>(defaults);
        for (int i = 0; i < Math.min(saved.size(), merged.size()); i++) {
            Rect frame = saved.get(i);
            if (frame != null && !frame.isEmpty() && !intersectsOthers(merged, i, frame)) merged.set(i, frame);
        }
        return merged;
    }

    public static List<Rect> move(List<Rect> frames, int position, int dx, int dy) {
        Rect moved = new Rect(frames.get(position));
        moved.offset(dx, dy);
        moved = WorkspaceExperimentalSettings.normalize(moved);
        List<Rect> result = new ArrayList<>(frames);
        for (int other = 0; other < frames.size(); other++) {
            if (other != position && frames.get(other).contains(moved.centerX(), moved.centerY())) {
                result.set(position, frames.get(other));
                result.set(other, frames.get(position));
                return result;
            }
        }
        if (!intersectsOthers(frames, position, moved)) result.set(position, moved);
        return result;
    }

    private static boolean intersectsOthers(List<Rect> frames, int position, Rect rect) {
        for (int i = 0; i < frames.size(); i++) {
            if (i != position && Rect.intersects(rect, frames.get(i))) return true;
        }
        return false;
    }

    public static List<Rect> resize(List<Rect> frames, int position, int dx, int dy,
                                    boolean moveLeft, boolean moveTop) {
        List<Rect> resized = new ArrayList<>(frames.size());
        for (Rect frame : frames) resized.add(new Rect(frame));
        resizeAxis(resized, position, dx, moveLeft, true);
        resizeAxis(resized, position, dy, moveTop, false);
        return resized;
    }

    private static void resizeAxis(List<Rect> frames, int position, int delta,
                                   boolean leading, boolean horizontal) {
        if (delta == 0) return;
        Rect selected = frames.get(position);
        int start = horizontal ? selected.left : selected.top;
        int end = horizontal ? selected.right : selected.bottom;
        if (start == 0 && end == UNIT) return;
        if (start == 0) leading = false;
        else if (end == UNIT) leading = true;
        int edge = leading ? start : end;
        int low = leading ? 0 : start;
        int high = leading ? end : UNIT;
        int requestedEdge = Math.max(low + 1, Math.min(high - 1, edge + delta));
        int change = requestedEdge - edge;
        int direction = Integer.signum(change);
        int allowed = 0;
        int requested = Math.abs(change);
        while (allowed < requested) {
            int attempt = (allowed + requested + 1) / 2;
            if (fits(frames, horizontal, low, edge, high, edge + direction * attempt)) allowed = attempt;
            else requested = attempt - 1;
        }
        if (allowed == 0) return;
        int target = edge + direction * allowed;
        for (Rect frame : frames) {
            if (horizontal) {
                frame.left = mapCoordinate(frame.left, low, edge, high, target);
                frame.right = mapCoordinate(frame.right, low, edge, high, target);
            } else {
                frame.top = mapCoordinate(frame.top, low, edge, high, target);
                frame.bottom = mapCoordinate(frame.bottom, low, edge, high, target);
            }
        }
    }

    private static boolean fits(List<Rect> frames, boolean horizontal, int low, int edge, int high, int target) {
        for (Rect frame : frames) {
            int start = horizontal ? frame.left : frame.top;
            int end = horizontal ? frame.right : frame.bottom;
            int minimum = Math.min(end - start, WorkspaceExperimentalSettings.MIN_SIZE);
            if (mapCoordinate(end, low, edge, high, target) - mapCoordinate(start, low, edge, high, target)
                    < minimum) return false;
        }
        return true;
    }

    // Moving a shared boundary compresses one band and grows the other. Monotonic mapping
    // keeps every existing separation between rectangles, even across rows with unequal widths.
    private static int mapCoordinate(int coordinate, int low, int edge, int high, int target) {
        if (coordinate <= low || coordinate >= high) return coordinate;
        if (coordinate <= edge) return low + (coordinate - low) * (target - low) / (edge - low);
        return target + (coordinate - edge) * (high - target) / (high - edge);
    }

    public static void placeExtendedSplit(Rect[] result, Rect area, int first, int second,
                                          List<Integer> sides, boolean vertical, boolean mainOnLeft,
                                          float displayAspect, int gap) {
        int railWidth = vertical ? area.width() : Math.max(1, Math.round(area.width() * .42f) - gap);
        int railHeight = vertical ? Math.max(1, Math.round(area.height() * .38f) - gap) : area.height();
        RailGrid grid = fitRailGrid(railWidth, railHeight, sides.size(), displayAspect, gap);
        if (grid == null) return;
        Rect primary = new Rect(area);
        int left;
        int top;
        if (vertical) {
            left = area.left + (area.width() - grid.width(gap)) / 2;
            top = area.bottom - grid.height(gap);
            primary.bottom = Math.max(area.top + 1, top - gap);
        } else {
            left = mainOnLeft ? area.right - grid.width(gap) : area.left;
            top = area.top + (area.height() - grid.height(gap)) / 2;
            if (mainOnLeft) primary.right = Math.max(area.left + 1, left - gap);
            else primary.left = Math.min(area.right - 1, left + grid.width(gap) + gap);
        }
        result[first] = new Rect(primary);
        if (second >= 0) {
            int middle = primary.left + primary.width() / 2;
            result[first].right = Math.max(primary.left + 1, middle - gap / 2);
            result[second] = new Rect(Math.min(primary.right - 1, middle + gap / 2),
                    primary.top, primary.right, primary.bottom);
        }
        for (int i = 0; i < sides.size(); i++) {
            int x = left + i % grid.columns() * (grid.tileWidth() + gap);
            int y = top + i / grid.columns() * (grid.tileHeight() + gap);
            result[sides.get(i)] = new Rect(x, y, x + grid.tileWidth(), y + grid.tileHeight());
        }
    }

    private record RailGrid(int columns, int rows, int tileWidth, int tileHeight) {
        int width(int gap) { return columns * tileWidth + (columns - 1) * gap; }
        int height(int gap) { return rows * tileHeight + (rows - 1) * gap; }
        int tileArea() { return tileWidth * tileHeight; }
    }

    private static RailGrid fitRailGrid(int width, int height, int count, float aspect, int gap) {
        RailGrid best = null;
        for (int columns = 1; columns <= count; columns++) {
            int rows = (count + columns - 1) / columns;
            int maxWidth = (width - (columns - 1) * gap) / columns;
            int maxHeight = (height - (rows - 1) * gap) / rows;
            if (maxWidth < 1 || maxHeight < 1) continue;
            int tileWidth = Math.min(maxWidth, Math.max(1, Math.round(maxHeight * aspect)));
            int tileHeight = Math.min(maxHeight, Math.max(1, Math.round(maxWidth / aspect)));
            RailGrid candidate = new RailGrid(columns, rows, tileWidth, tileHeight);
            if (best == null || candidate.tileArea() > best.tileArea()) best = candidate;
        }
        return best;
    }
}
