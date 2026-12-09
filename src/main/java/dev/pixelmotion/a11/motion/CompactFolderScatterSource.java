package dev.pixelmotion.a11.motion;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;

/** Captures the native panel and the positions Launcher 907 uses to draw its preview icons. */
final class CompactFolderScatterSource {
    private final Field itemId, background, offsetX, offsetY, previewSize, manager, firstPage, intrinsicSize;
    private final Field item, drawable, hidden, scale, transX, transY;
    private final Method updateBounds, scaledRadius, drawBackground;

    CompactFolderScatterSource(Class<?> folderIcon, Field itemId) throws ReflectiveOperationException {
        this.itemId = itemId;
        background = Motion.field(folderIcon, "mBackground");
        offsetX = Motion.field(background.getType(), "basePreviewOffsetX");
        offsetY = Motion.field(background.getType(), "basePreviewOffsetY");
        previewSize = Motion.field(background.getType(), "previewSize");
        scaledRadius = Motion.method(background.getType(), "getScaledRadius");
        drawBackground = Motion.method(background.getType(), "drawBackground", Canvas.class);
        updateBounds = Motion.method(folderIcon, "getWorkspaceVisualDragBounds", Rect.class);
        manager = Motion.field(folderIcon, "mPreviewItemManager");
        firstPage = Motion.field(manager.getType(), "mFirstPageParams");
        intrinsicSize = Motion.field(manager.getType(), "mIntrinsicIconSize");
        var params = Motion.load("com.android.launcher3.folder.PreviewItemDrawingParams", folderIcon.getClassLoader());
        item = Motion.field(params, "item");
        drawable = Motion.field(params, "drawable");
        hidden = Motion.field(params, "hidden");
        scale = Motion.field(params, "scale");
        transX = Motion.field(params, "transX");
        transY = Motion.field(params, "transY");
    }

    FolderDissolve.Source capture(View icon, Rect location, float viewScale) throws ReflectiveOperationException {
        // This refreshes native preview geometry after the view's latest layout.
        updateBounds.invoke(icon, new Rect());
        Object nativeBackground = background.get(icon);
        int x = offsetX.getInt(nativeBackground);
        int y = offsetY.getInt(nativeBackground);
        int size = previewSize.getInt(nativeBackground);
        int radius = (int) scaledRadius.invoke(nativeBackground);
        if (size <= 0 || radius <= 0) return null;
        int left = x + size / 2 - radius;
        int top = y + size / 2 - radius;
        int diameter = radius * 2;
        var bitmap = Bitmap.createBitmap(diameter, diameter, Bitmap.Config.ARGB_8888);
        var canvas = new Canvas(bitmap);
        canvas.translate(-left, -top);
        drawBackground.invoke(nativeBackground, canvas);

        var glyphs = new HashMap<Integer, RectF>();
        Object itemManager = manager.get(icon);
        float intrinsic = intrinsicSize.getFloat(itemManager);
        for (Object params : (List<?>) firstPage.get(itemManager)) {
            Object shortcut = item.get(params);
            if (shortcut == null || hidden.getBoolean(params) || drawable.get(params) == null) continue;
            float glyphLeft = x + transX.getFloat(params);
            float glyphTop = y + transY.getFloat(params);
            float length = intrinsic * scale.getFloat(params);
            if (length <= 0f) continue;
            glyphs.put(itemId.getInt(shortcut), FolderDissolve.inLayer(location, viewScale,
                    glyphLeft, glyphTop, glyphLeft + length, glyphTop + length));
        }
        return new FolderDissolve.Source(FolderDissolve.inLayer(location, viewScale,
                left, top, left + diameter, top + diameter), 0, 0f, bitmap, glyphs);
    }
}
