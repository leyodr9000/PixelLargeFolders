package dev.pixelmotion.a11.motion;

/** Desktop cells and preview slots use different grids. */
record LargeFolderSize(int width, int height, int columns, int rows) {
    static final LargeFolderSize COMPACT = new LargeFolderSize(1, 1, 0, 0);
    static final LargeFolderSize TALL = new LargeFolderSize(1, 2, 1, 3);
    static final LargeFolderSize WIDE = new LargeFolderSize(2, 1, 3, 1);
    static final LargeFolderSize SQUARE = new LargeFolderSize(2, 2, 3, 3);
    static final LargeFolderSize SUPER_WIDE = new LargeFolderSize(4, 2, 6, 3);

    static LargeFolderSize forSpan(int width, int height) {
        if (width == 1 && height == 1) return COMPACT;
        if (width == 1 && height == 2) return TALL;
        if (width == 2 && height == 1) return WIDE;
        if (width == 2 && height == 2) return SQUARE;
        if (width == 4 && height == 2) return SUPER_WIDE;
        return null;
    }

    int capacity() {
        return columns * rows;
    }

    int directCount(int itemCount) {
        return itemCount > capacity() ? capacity() - 1 : itemCount;
    }

    String previewLabel() {
        return capacity() == 0 ? "1×1" : columns + "×" + rows;
    }

    LargeFolderSize dragged(float dx, float dy, float thresholdX, float thresholdY) {
        return forSpan(draggedSpan(width, dx, thresholdX), draggedSpan(height, dy, thresholdY));
    }

    private static int draggedSpan(int current, float delta, float threshold) {
        if (delta > threshold) return 2;
        if (delta < -threshold) return 1;
        return current;
    }
}
