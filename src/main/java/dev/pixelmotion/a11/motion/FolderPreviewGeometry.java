package dev.pixelmotion.a11.motion;

/** Places fixed-size shortcuts across each preview shape without stretching individual icons. */
record FolderPreviewGeometry(float diameter, float padding, float pitchX, float pitchY,
        float miniDiameter, float miniOffset) {
    static FolderPreviewGeometry fit(LargeFolderSize size, float width, float height, int homeIcon,
            int homeColumns, int iconScale) {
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
                Math.min(width / (size.columns() + margin * 2f), height / (size.rows() + margin * 2f))));
        float padding = diameter * margin;
        float stepX = pitch(width, diameter, padding, size.columns());
        float stepY = pitch(height, diameter, padding, size.rows());
        float miniGap = diameter * 0.095f;
        return new FolderPreviewGeometry(diameter, padding, stepX, stepY,
                (diameter - miniGap) / 2f, (diameter + miniGap) / 4f);
    }

    float centerX(float width, int columns, int column) {
        return center(width, columns, column, pitchX);
    }

    float centerY(float height, int rows, int row) {
        return center(height, rows, row, pitchY);
    }

    private float center(float available, int count, int index, float pitch) {
        return count == 1 ? available / 2f : padding + diameter / 2f + pitch * index;
    }

    private static float pitch(float available, float diameter, float padding, int count) {
        return count == 1 ? 0f : (available - diameter - padding * 2f) / (count - 1);
    }
}
