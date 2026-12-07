package dev.pixelmotion.a11.motion;

import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderAppearance;
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderLayout;

/** Shared shortcut placement for the desktop preview and the resize animation. */
record FolderPreviewGeometry(LargeFolderSize shape, LargeFolderLayout layout, float width, float height,
        float diameter, float padding, float pitchX, float pitchY) {
    static FolderPreviewGeometry fit(LargeFolderSize shape, LargeFolderLayout preference, float width,
            float height, int homeIcon, int homeColumns, int iconScale) {
        var layout = layoutFor(shape, preference);
        if (layout != LargeFolderLayout.DEFAULT) {
            float edge = Math.min(width, height);
            boolean colorOs = layout == LargeFolderLayout.COLOROS;
            int cells = colorOs ? 3 : 2;
            float margin = edge * (colorOs ? 0.055f : 0.08f);
            float gap = edge * (colorOs ? 0.045f : 0.08f);
            float nominal = (edge - 2f * margin - (cells - 1) * gap) / cells;
            // Reserve a gap at the maximum setting and use the whole slider range up to that size.
            float max = (edge - margin - (cells - 1) * gap / 2f) / cells;
            float diameter = iconScale <= 100 ? nominal * iconScale / 100f
                    : nominal + (max - nominal) * (iconScale - 100f) / (LargeFolderAppearance.MAX_ICON_SCALE - 100f);
            gap = Math.min(gap, (edge - margin - cells * diameter) / (cells - 1));
            return new FolderPreviewGeometry(shape, layout, width, height, diameter, 0f,
                    diameter + gap, diameter + gap);
        }
        float ratio = switch (homeColumns) {
            case 3 -> 0.71f;
            case 5 -> 0.64f;
            default -> 0.69f;
        };
        float margin = switch (homeColumns) {
            case 3 -> 0.21f;
            case 5 -> 0.30f;
            default -> 0.214f;
        };
        float diameter = Math.max(1f, Math.min(homeIcon * ratio * iconScale / 100f,
                Math.min(width / (shape.columns() + margin * 2f), height / (shape.rows() + margin * 2f))));
        float padding = diameter * margin;
        return new FolderPreviewGeometry(shape, layout, width, height, diameter, padding,
                pitch(width, diameter, padding, shape.columns()), pitch(height, diameter, padding, shape.rows()));
    }

    private static LargeFolderLayout layoutFor(LargeFolderSize shape, LargeFolderLayout preference) {
        return shape == LargeFolderSize.SQUARE ? preference : LargeFolderLayout.DEFAULT;
    }

    static int directCount(LargeFolderSize shape, LargeFolderLayout preference, int itemCount) {
        return switch (layoutFor(shape, preference)) {
            case COLOROS -> itemCount > 6 ? 5 : itemCount;
            case HYPEROS -> Math.min(3, itemCount);
            case DEFAULT -> shape.directCount(itemCount);
        };
    }

    int directCount(int itemCount) {
        return directCount(shape, layout, itemCount);
    }

    Slot slot(int index, boolean rtl) {
        float x;
        float y;
        float size = diameter;
        switch (layout) {
            case COLOROS -> {
                // The first icon spans the leading 2×2 block of a 3×3 grid.
                int column = switch (index) {
                    case 3 -> 0;
                    case 4 -> 1;
                    default -> 2;
                };
                int row = index < 3 ? index - 1 : 2;
                x = width / 2f + (index == 0 ? -0.5f : column - 1f) * pitchX;
                y = height / 2f + (index == 0 ? -0.5f : row - 1f) * pitchY;
                if (index == 0) size += pitchX;
            }
            case HYPEROS -> {
                x = width / 2f + ((index & 1) - 0.5f) * pitchX;
                y = height / 2f + (index / 2 - 0.5f) * pitchY;
            }
            default -> {
                x = center(width, shape.columns(), index % shape.columns(), pitchX);
                y = center(height, shape.rows(), index / shape.columns(), pitchY);
            }
        }
        return new Slot(rtl ? width - x : x, y, size);
    }

    Slot miniSlot(Slot group, int index, boolean rtl) {
        float gap = group.diameter() * (layout == LargeFolderLayout.HYPEROS ? 0.07f : 0.095f);
        float offset = (group.diameter() + gap) / 4f;
        float x = group.x() + (((index & 1) == 0) == rtl ? offset : -offset);
        float y = group.y() + (index < 2 ? -offset : offset);
        return new Slot(x, y, (group.diameter() - gap) / 2f);
    }

    private float center(float available, int count, int index, float pitch) {
        return count == 1 ? available / 2f : padding + diameter / 2f + pitch * index;
    }

    private static float pitch(float available, float diameter, float padding, int count) {
        return count == 1 ? 0f : (available - diameter - padding * 2f) / (count - 1);
    }

    record Slot(float x, float y, float diameter) {}
}
