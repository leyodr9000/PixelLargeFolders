package dev.pixelmotion.a11.motion;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.PathInterpolator;
import java.util.Arrays;
import java.util.List;

/** Draws the active resize on DragLayer while the original handle keeps the touch stream. */
final class FolderResizePreview extends Drawable {
    private static final LargeFolderSize COMPACT_PREVIEW = new LargeFolderSize(1, 1, 2, 2);
    private static final int REFLOW_MS = 400;
    private static final int MINI_SLOTS = 4;
    private static final PathInterpolator REFLOW_CURVE = new PathInterpolator(0.27f, 0f, 0f, 1f);
    private final LargeFolderPreview preview;
    private final View layer;
    private final Rect position;
    private final float scale;
    private final LargeFolderSize from;
    private final List<Drawable> glyphs;
    private final int cellWidth;
    private final int cellHeight;
    private final boolean mirrored;
    private final boolean rtl;
    private final RectF small = new RectF();
    private final RectF large = new RectF();
    private final RectF panel = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Slot[] startSlots;
    private final Slot[] targetSlots;
    private final ValueAnimator reflow = ValueAnimator.ofFloat(0f, 1f);
    private LargeFolderSize target;
    private float reflowProgress = 1f;

    FolderResizePreview(LargeFolderPreview preview, View layer, Rect position, float scale,
            LargeFolderSize from, List<Drawable> glyphs, int cellWidth, int cellHeight, Point border,
            boolean mirrored) {
        this.preview = preview;
        this.layer = layer;
        this.position = position;
        this.scale = scale;
        this.from = from;
        this.glyphs = glyphs;
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        this.mirrored = mirrored;
        rtl = preview.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        startSlots = new Slot[glyphs.size() + MINI_SLOTS];
        targetSlots = new Slot[startSlots.length];
        reflow.setDuration(REFLOW_MS);
        reflow.setInterpolator(REFLOW_CURVE);
        reflow.addUpdateListener(animation -> {
            reflowProgress = (float) animation.getAnimatedValue();
            invalidateSelf();
        });
        int pitchX = cellWidth + border.x;
        int pitchY = cellHeight + border.y;
        int smallWidth = preview.getWidth() - (from.width() - 1) * pitchX;
        int smallHeight = preview.getHeight() - (from.height() - 1) * pitchY;
        preview.setPanelBounds(small, LargeFolderSize.COMPACT, smallWidth, smallHeight);
        preview.setPanelBounds(large, LargeFolderSize.SQUARE, smallWidth + pitchX, smallHeight + pitchY);
        if (mirrored) {
            small.offset((from.width() - 1) * pitchX, 0f);
            large.offset((from.width() - 2) * pitchX, 0f);
        }
        int padding = preview.dp(34);
        setBounds(position.left + (int) Math.floor(Math.min(small.left, large.left) * scale) - padding,
                position.top + (int) Math.floor(Math.min(small.top, large.top) * scale) - padding,
                position.left + (int) Math.ceil(Math.max(small.right, large.right) * scale) + padding,
                position.top + (int) Math.ceil(Math.max(small.bottom, large.bottom) * scale) + padding);
        update(0f, 0f);
    }

    void attach() {
        layer.getOverlay().add(this);
    }

    void detach() {
        reflow.cancel();
        layer.getOverlay().remove(this);
    }

    LargeFolderSize update(float rawDx, float rawDy) {
        float dx = rawDx / scale * (mirrored ? -1f : 1f);
        float dy = rawDy / scale;
        float travelX = mirrored ? small.left - large.left : large.right - small.right;
        float travelY = large.bottom - small.bottom;
        float x = Math.clamp(from.width() - 1f + dx / Math.max(1f, travelX), 0f, 1f);
        float y = Math.clamp(from.height() - 1f + dy / Math.max(1f, travelY), 0f, 1f);
        var next = from.dragged(dx, dy, cellWidth * 0.23f, cellHeight * 0.23f);
        boolean retarget = target != null && next != target;
        if (retarget) {
            reflow.cancel();
            // Preserve what was on screen, including partially visible glyphs, when the drag reverses.
            for (int i = 0; i < startSlots.length; i++) startSlots[i] = currentSlot(i);
        }
        panel.set(lerp(small.left, large.left, x), lerp(small.top, large.top, y),
                lerp(small.right, large.right, x), lerp(small.bottom, large.bottom, y));
        target = next;
        updateTargetSlots();
        if (retarget) {
            reflowProgress = 0f;
            reflow.start();
        }
        invalidateSelf();
        return target;
    }

    private void updateTargetSlots() {
        Arrays.fill(targetSlots, null);
        if (panel.isEmpty()) return;
        var shape = target == LargeFolderSize.COMPACT ? COMPACT_PREVIEW : target;
        var geometry = preview.previewGeometry(shape, panel);
        int direct = target == LargeFolderSize.COMPACT ? Math.min(glyphs.size(), shape.capacity())
                : shape.directCount(glyphs.size());
        boolean overflow = target != LargeFolderSize.COMPACT && direct < glyphs.size();
        for (int i = 0; i < direct + (overflow ? 1 : 0); i++) {
            int column = i % shape.columns();
            if (rtl) column = shape.columns() - 1 - column;
            float cx = geometry.centerX(panel.width(), shape.columns(), column);
            float cy = geometry.centerY(panel.height(), shape.rows(), i / shape.columns());
            if (i < direct) {
                targetSlots[i] = slot(cx, cy, geometry.diameter());
                continue;
            }
            for (int mini = 0; mini < MINI_SLOTS; mini++) {
                float miniX = cx + (((mini & 1) == 0) == rtl ? geometry.miniOffset() : -geometry.miniOffset());
                float miniY = cy + (mini < 2 ? -geometry.miniOffset() : geometry.miniOffset());
                int index = direct + mini;
                if (index >= glyphs.size() || glyphs.get(index) == null) index = glyphs.size() + mini;
                targetSlots[index] = slot(miniX, miniY, geometry.miniDiameter());
            }
        }
    }

    // Panel-relative positions keep tracking the pointer even while icon slots are reflowing.
    private Slot slot(float x, float y, float diameter) {
        return new Slot(x / panel.width(), y / panel.height(), diameter / panelLength(), 1f);
    }

    private float panelLength() {
        return Math.min(panel.width(), panel.height());
    }

    private Slot currentSlot(int index) {
        Slot end = targetSlots[index];
        if (reflowProgress >= 1f) return end;
        Slot start = startSlots[index];
        if (start == null && end == null) return null;
        if (start == null) start = end.hidden();
        if (end == null) end = start.hidden();
        return new Slot(lerp(start.x, end.x, reflowProgress), lerp(start.y, end.y, reflowProgress),
                lerp(start.diameter, end.diameter, reflowProgress), lerp(start.alpha, end.alpha, reflowProgress));
    }

    @Override public void draw(Canvas canvas) {
        if (panel.isEmpty()) return;
        int save = canvas.save();
        canvas.translate(position.left, position.top);
        canvas.scale(scale, scale);
        paint.setColor(preview.backgroundColor());
        canvas.drawRoundRect(panel, preview.panelRadius(), preview.panelRadius(), paint);
        int iconSave = canvas.save();
        canvas.clipRect(panel);
        for (int i = 0; i < targetSlots.length; i++) {
            Slot slot = currentSlot(i);
            if (slot == null || slot.diameter <= 0f || slot.alpha <= 0f) continue;
            float cx = panel.left + slot.x * panel.width();
            float cy = panel.top + slot.y * panel.height();
            float diameter = slot.diameter * panelLength();
            if (i < glyphs.size()) {
                drawGlyph(canvas, glyphs.get(i), cx, cy, diameter, slot.alpha);
            } else {
                float half = diameter / 2f;
                float radius = diameter * 0.19f;
                paint.setColor(preview.emptySlotColor());
                paint.setAlpha(Math.round(paint.getAlpha() * slot.alpha));
                canvas.drawRoundRect(cx - half, cy - half, cx + half, cy + half, radius, radius, paint);
            }
        }
        canvas.restoreToCount(iconSave);
        float gripX = panel.right - preview.dp(13);
        float gripY = panel.bottom - preview.dp(13);
        preview.drawResizeDot(canvas, gripX, gripY);
        preview.drawSizeLabel(canvas, panel, gripX, gripY, target.previewLabel());
        canvas.restoreToCount(save);
    }

    private static void drawGlyph(Canvas canvas, Drawable glyph, float cx, float cy, float size, float alpha) {
        if (glyph == null || glyph.getBounds().isEmpty()) return;
        float left = cx - size / 2f;
        float top = cy - size / 2f;
        int save = alpha >= 1f ? canvas.save()
                : canvas.saveLayerAlpha(left, top, left + size, top + size, Math.round(alpha * 255f));
        Rect bounds = glyph.getBounds();
        canvas.translate(left, top);
        canvas.scale(size / bounds.width(), size / bounds.height());
        canvas.translate(-bounds.left, -bounds.top);
        glyph.draw(canvas);
        canvas.restoreToCount(save);
    }

    private static float lerp(float from, float to, float fraction) {
        return from + (to - from) * fraction;
    }

    private record Slot(float x, float y, float diameter, float alpha) {
        Slot hidden() { return new Slot(x, y, 0f, 0f); }
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
