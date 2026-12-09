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
    private static final float SUPER_WIDE_ENTER = 0.55f;
    private static final float SUPER_WIDE_EXIT = 0.45f;
    private static final PathInterpolator REFLOW_CURVE = new PathInterpolator(0.27f, 0f, 0f, 1f);
    private final LargeFolderPreview preview;
    private final View layer;
    private final Rect position;
    private final float scale;
    private final LargeFolderSize from;
    private final List<Drawable> glyphs;
    private final int cellWidth;
    private final int cellHeight;
    private final int pitchX;
    private final int pitchY;
    private final boolean mirrored;
    private final boolean rtl;
    private final boolean movingLeft;
    private final boolean movingTop;
    private final boolean searchVisibleLayout;
    private final Rect room;
    private final RectF small = new RectF();
    private final RectF wide = new RectF();
    private final RectF tall = new RectF();
    private final RectF large = new RectF();
    private final RectF superWide = new RectF();
    private final RectF panel = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Slot[] startSlots;
    private final Slot[] targetSlots;
    private final ValueAnimator reflow = ValueAnimator.ofFloat(0f, 1f);
    private Target target;
    private boolean gripLeft;
    private boolean gripTop;
    private float reflowProgress = 1f;

    FolderResizePreview(LargeFolderPreview preview, View layer, Rect position, float scale,
            LargeFolderSize from, List<Drawable> glyphs, int cellWidth, int cellHeight, Point border,
            boolean mirrored, boolean movingLeft, boolean movingTop, boolean canExpandToSuperWide, Rect room) {
        this.preview = preview;
        this.layer = layer;
        this.position = position;
        this.scale = scale;
        this.from = from;
        this.glyphs = glyphs;
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        this.mirrored = mirrored;
        this.movingLeft = movingLeft;
        this.movingTop = movingTop;
        searchVisibleLayout = preview.usesSearchVisibleLayout();
        this.room = room;
        rtl = preview.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        startSlots = new Slot[glyphs.size() + LargeFolderPreview.OVERFLOW_CAPACITY];
        targetSlots = new Slot[startSlots.length];
        reflow.setDuration(REFLOW_MS);
        reflow.setInterpolator(REFLOW_CURVE);
        reflow.addUpdateListener(animation -> {
            reflowProgress = (float) animation.getAnimatedValue();
            invalidateSelf();
        });
        pitchX = cellWidth + border.x;
        pitchY = cellHeight + border.y;
        int smallWidth = preview.getWidth() - (from.width() - 1) * pitchX;
        int smallHeight = preview.getHeight() - (from.height() - 1) * pitchY;
        setPanelBounds(small, LargeFolderSize.COMPACT, smallWidth, smallHeight, pitchX, pitchY);
        if (searchVisibleLayout) {
            setPanelBounds(wide, LargeFolderSize.WIDE, smallWidth, smallHeight, pitchX, pitchY);
            setPanelBounds(tall, LargeFolderSize.TALL, smallWidth, smallHeight, pitchX, pitchY);
        }
        setPanelBounds(large, LargeFolderSize.SQUARE, smallWidth, smallHeight, pitchX, pitchY);
        if (from == LargeFolderSize.SUPER_WIDE || (from == LargeFolderSize.SQUARE && canExpandToSuperWide)) {
            setPanelBounds(superWide, LargeFolderSize.SUPER_WIDE, smallWidth, smallHeight, pitchX, pitchY);
        }
        RectF bounds = new RectF(small);
        bounds.union(wide);
        bounds.union(tall);
        bounds.union(large);
        bounds.union(superWide);
        if (from == LargeFolderSize.COMPACT) {
            RectF horizontal = searchVisibleLayout ? wide : large;
            RectF vertical = searchVisibleLayout ? tall : large;
            if (movingLeft) bounds.right = Math.max(bounds.right, Math.max(horizontal.right, large.right) + pitchX);
            else bounds.left = Math.min(bounds.left, Math.min(horizontal.left, large.left) - pitchX);
            bounds.top = Math.min(bounds.top, Math.min(vertical.top, large.top) - pitchY);
        }
        int padding = (int) Math.ceil(preview.dp(34) * Math.max(1f, scale));
        setBounds(position.left + (int) Math.floor(bounds.left * scale) - padding,
                position.top + (int) Math.floor(bounds.top * scale) - padding,
                position.left + (int) Math.ceil(bounds.right * scale) + padding,
                position.top + (int) Math.ceil(bounds.bottom * scale) + padding);
        update(0f, 0f);
    }

    private void setPanelBounds(RectF bounds, LargeFolderSize shape, int smallWidth, int smallHeight,
            int pitchX, int pitchY) {
        preview.setPanelBounds(bounds, shape, smallWidth + (shape.width() - 1) * pitchX,
                smallHeight + (shape.height() - 1) * pitchY);
        if (movingLeft) bounds.offset((from.width() - shape.width()) * pitchX, 0f);
        if (movingTop) bounds.offset(0f, (from.height() - shape.height()) * pitchY);
    }

    void attach() {
        layer.getOverlay().add(this);
    }

    void detach() {
        reflow.cancel();
        layer.getOverlay().remove(this);
    }

    Target update(float rawDx, float rawDy) {
        boolean fromCompact = from == LargeFolderSize.COMPACT;
        boolean fromSuperWide = from == LargeFolderSize.SUPER_WIDE;
        gripLeft = fromCompact && rawDx != 0f ? rawDx < 0f : movingLeft;
        gripTop = fromCompact && rawDy != 0f ? rawDy < 0f : movingTop;
        boolean lowerX = gripLeft != mirrored;
        float dx = rawDx / scale * (gripLeft ? -1f : 1f);
        float dy = rawDy / scale * (gripTop ? -1f : 1f);
        if (dx > 0f && (lowerX ? room.left : room.right) == 0) dx = 0f;
        if (dy > 0f && (gripTop ? room.top : room.bottom) == 0) dy = 0f;
        RectF horizontal = searchVisibleLayout ? wide : large;
        RectF vertical = searchVisibleLayout ? tall : large;
        float travelX = movingLeft ? small.left - horizontal.left : horizontal.right - small.right;
        float travelY = movingTop ? small.top - vertical.top : vertical.bottom - small.bottom;
        float thresholdX = cellWidth * 0.23f;
        float thresholdY = cellHeight * 0.23f;
        float x = fromSuperWide ? 1f : Math.clamp(from.width() - 1f + dx / Math.max(1f, travelX), 0f, 1f);
        float y = Math.clamp(from.height() - 1f + dy / Math.max(1f, travelY), 0f, 1f);
        LargeFolderSize nextSize = fromSuperWide ? LargeFolderSize.SQUARE.dragged(0f, dy, thresholdX, thresholdY)
                : from.dragged(dx, dy, thresholdX, thresholdY);
        float panelOffsetX = fromCompact && gripLeft != movingLeft ? (gripLeft ? -pitchX : pitchX) : 0f;
        float panelOffsetY = fromCompact && gripTop ? -pitchY : 0f;
        float expansion = 0f;
        if (!superWide.isEmpty() && (fromSuperWide || nextSize == LargeFolderSize.SQUARE)) {
            float travel = movingLeft ? large.left - superWide.left : superWide.right - large.right;
            expansion = Math.clamp((fromSuperWide ? 1f : 0f) + dx / Math.max(1f, travel), 0f, 1f);
            if (fromSuperWide) {
                // The extra width is supported only while the folder spans two rows.
                expansion *= Math.clamp(1f + dy / thresholdY, 0f, 1f);
            }
            // Hysteresis across the midway point keeps a small reversal from flipping the grid again.
            float threshold = target != null && target.size() == LargeFolderSize.SUPER_WIDE
                    ? SUPER_WIDE_EXIT : SUPER_WIDE_ENTER;
            if (nextSize == LargeFolderSize.SQUARE && expansion >= threshold) nextSize = LargeFolderSize.SUPER_WIDE;
        }
        int offsetX = lowerX ? from.width() - nextSize.width() : 0;
        int offsetY = gripTop ? from.height() - nextSize.height() : 0;
        var next = new Target(nextSize, offsetX, offsetY);
        boolean retarget = target != null && !target.equals(next);
        if (retarget) {
            reflow.cancel();
            // Preserve what was on screen, including partially visible glyphs, when the drag reverses.
            for (int i = 0; i < startSlots.length; i++) startSlots[i] = currentSlot(i);
        }
        if (searchVisibleLayout) {
            // Use the same square and strip bounds as the workspace preview.
            panel.set(lerp(lerp(small.left, wide.left, x), lerp(tall.left, large.left, x), y) + panelOffsetX * x,
                    lerp(lerp(small.top, wide.top, x), lerp(tall.top, large.top, x), y) + panelOffsetY * y,
                    lerp(lerp(small.right, wide.right, x), lerp(tall.right, large.right, x), y) + panelOffsetX * x,
                    lerp(lerp(small.bottom, wide.bottom, x), lerp(tall.bottom, large.bottom, x), y) + panelOffsetY * y);
            if (expansion > 0f) {
                panel.set(lerp(panel.left, superWide.left, expansion), lerp(panel.top, superWide.top, expansion),
                        lerp(panel.right, superWide.right, expansion), lerp(panel.bottom, superWide.bottom, expansion));
            }
        } else {
            panel.set(lerp(lerp(small.left, large.left + panelOffsetX, x), superWide.left, expansion),
                    lerp(lerp(small.top, large.top + panelOffsetY, y), superWide.top, expansion),
                    lerp(lerp(small.right, large.right + panelOffsetX, x), superWide.right, expansion),
                    lerp(lerp(small.bottom, large.bottom + panelOffsetY, y), superWide.bottom, expansion));
        }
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
        boolean compact = target.size() == LargeFolderSize.COMPACT;
        var shape = compact ? COMPACT_PREVIEW : target.size();
        var geometry = preview.previewGeometry(shape, panel);
        int direct = compact ? Math.min(glyphs.size(), shape.capacity())
                : geometry.directCount(glyphs.size());
        boolean overflow = !compact && direct < glyphs.size();
        for (int i = 0; i < direct; i++) {
            var position = geometry.slot(i, rtl);
            targetSlots[i] = slot(position.x(), position.y(), position.diameter());
        }
        if (overflow) {
            var group = geometry.slot(direct, rtl);
            for (int mini = 0; mini < LargeFolderPreview.OVERFLOW_CAPACITY; mini++) {
                var position = geometry.miniSlot(group, mini, rtl);
                int index = direct + mini;
                if (index >= glyphs.size() || glyphs.get(index) == null) index = glyphs.size() + mini;
                targetSlots[index] = slot(position.x(), position.y(), position.diameter());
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
        int gripInset = preview.dp(13);
        float gripX = gripLeft ? panel.left + gripInset : panel.right - gripInset;
        float gripY = gripTop ? panel.top + gripInset : panel.bottom - gripInset;
        preview.drawResizeDot(canvas, gripX, gripY);
        preview.drawSizeLabel(canvas, panel, gripX, gripY, target.size().previewLabel());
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

    record Target(LargeFolderSize size, int offsetX, int offsetY) {}

    private record Slot(float x, float y, float diameter, float alpha) {
        Slot hidden() { return new Slot(x, y, 0f, 0f); }
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
