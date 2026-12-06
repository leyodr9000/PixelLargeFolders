package dev.pixelmotion.a11.motion;

import android.animation.ArgbEvaluator;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;

import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Moves icons independently of the folder background, so wide and tall previews keep round icons. */
final class FolderItemMorph extends Drawable {

    private static final ArgbEvaluator COLORS = new ArgbEvaluator();
    private final ViewGroup layer;
    private final View folder;
    private final View panelView;
    private final FolderBackdropBlur backdropBlur;
    private final int previewBlur;
    private final GradientDrawable background;
    private final ColorStateList backgroundColors;
    private boolean started;
    private final List<Item> items;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect originalPosition;
    private final RectF from;
    private final RectF to;
    private final RectF shape = new RectF();
    private final Path clipPath = new Path();
    private final Rect contentClip = new Rect();
    private Rect originalClip;
    private float radius;
    private float bounceScale = 1f;
    private final int previewColor;
    private final int openedColor;
    private final float previewRadius;
    private final float openedRadius;
    private final int backgroundAlpha;
    private float previewShiftX;
    private float previewShiftY;
    private float previewScale = 1f;
    private float progress;

    static FolderItemMorph create(ViewGroup layer, View folder, View icon, LargeFolderPreview preview, Rect panel,
            Rect destination, ViewGroup.LayoutParams panelLayout, List<?> folderItems, Method map, Method iconBounds,
            Field drawable, Field itemId,
            GradientDrawable background) throws ReflectiveOperationException {
        Rect position = new Rect();
        float scale = (float) map.invoke(layer, icon, position);
        var from = new RectF(position.left + panel.left * scale, position.top + panel.top * scale,
                position.left + panel.right * scale, position.top + panel.bottom * scale);
        var items = new ArrayList<Item>();
        var openedIcons = new java.util.HashMap<Integer, View>();
        for (Object child : folderItems) {
            if (!(child instanceof View view) || !iconBounds.getDeclaringClass().isInstance(view)
                    || view.getTag() == null || !view.isAttachedToWindow()
                    || view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0f) continue;
            openedIcons.put(itemId.getInt(view.getTag()), view);
        }
        for (View source : preview.animationIcons()) {
            if (source.getTag() == null) continue;
            View target = openedIcons.get(itemId.getInt(source.getTag()));
            if (target == null || !(drawable.get(source) instanceof Drawable sourceIcon)) continue;
            var state = sourceIcon.getConstantState();
            if (state == null) continue;
            RectF start = drawableBounds(layer, source, map, iconBounds);
            RectF end = drawableBounds(layer, target, map, iconBounds);
            if (start.isEmpty() || end.isEmpty() || !destination.contains((int) end.centerX(), (int) end.centerY())) {
                continue;
            }
            if (target instanceof TextView label && label.getCompoundDrawables()[1] != null) {
                items.add(new Item(label, state.newDrawable(folder.getResources()).mutate(), start, end));
            }
        }
        return new FolderItemMorph(layer, folder, preview, position, from, new RectF(destination), items,
                background, panelLayout);
    }

    private FolderItemMorph(ViewGroup layer, View folder, LargeFolderPreview preview, Rect position, RectF from, RectF to,
            List<Item> items, GradientDrawable background, ViewGroup.LayoutParams panelLayout) {
        this.layer = layer;
        this.folder = folder;
        this.from = from;
        this.to = to;
        originalPosition = new Rect(position);
        this.items = items;
        this.background = background;
        backgroundAlpha = background.getAlpha();
        backgroundColors = background.getColor();
        previewBlur = preview.backdropRadius();
        previewColor = preview.backgroundColor();
        previewRadius = preview.panelRadius();
        int fill = backgroundColors == null ? previewColor : backgroundColors.getColorForState(
                background.getState(), backgroundColors.getDefaultColor());
        int alpha = Math.round((fill >>> 24) * (backgroundAlpha / 255f));
        openedColor = (fill & 0x00FFFFFF) | (alpha << 24);
        openedRadius = background.getCornerRadius();
        panelView = new View(layer.getContext()) {
            @Override protected void onDraw(Canvas canvas) {
                canvas.save();
                canvas.translate(-getLeft(), -getTop());
                drawPanel(canvas);
                canvas.restore();
            }
        };
        backdropBlur = new FolderBackdropBlur(panelView);
        panelView.setLayoutParams(panelLayout);
        panelView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        setBounds(0, 0, layer.getWidth(), layer.getHeight());
    }

    void start() {
        int folderIndex = layer.indexOfChild(folder);
        if (folderIndex < 0) return;
        panelView.setZ(folder.getZ());
        layer.addView(panelView, folderIndex);
        panelView.layout(0, 0, layer.getWidth(), layer.getHeight());
        started = true;
        background.setColor(0);
        background.setAlpha(0);
        originalClip = folder.getClipBounds();
        for (Item item : items) item.hideGlyph();
        folder.invalidate();
        layer.getOverlay().add(this);
    }

    void update(float towardPanel, Rect iconPosition, float sourceScale, float bounce) {
        progress = towardPanel;
        previewShiftX = iconPosition.left - originalPosition.left;
        previewShiftY = iconPosition.top - originalPosition.top;
        previewScale = sourceScale;
        if (!started) return;
        bounceScale = 1f + bounce;
        updateShape();
        contentClip.set((int) Math.floor(shape.left) - folder.getLeft(),
                (int) Math.floor(shape.top) - folder.getTop(), (int) Math.ceil(shape.right) - folder.getLeft(),
                (int) Math.ceil(shape.bottom) - folder.getTop());
        if (originalClip != null && !contentClip.intersect(originalClip)) contentClip.setEmpty();
        folder.setClipBounds(contentClip);
        panelView.invalidate();
        invalidateSelf();
    }

    void finish() {
        if (!started) return;
        started = false;
        layer.getOverlay().remove(this);
        backdropBlur.detach();
        layer.removeView(panelView);
        if (backgroundColors != null) background.setColor(backgroundColors);
        background.setAlpha(backgroundAlpha);
        folder.invalidate();
        folder.setClipBounds(originalClip);
        for (Item item : items) item.restoreGlyph();
    }

    private void updateShape() {
        shape.set(lerp(scaled(from.left, originalPosition.left, previewShiftX), to.left, progress),
                lerp(scaled(from.top, originalPosition.top, previewShiftY), to.top, progress),
                lerp(scaled(from.right, originalPosition.left, previewShiftX), to.right, progress),
                lerp(scaled(from.bottom, originalPosition.top, previewShiftY), to.bottom, progress));
        shape.inset(shape.width() * (1f - bounceScale) / 2f, shape.height() * (1f - bounceScale) / 2f);
        radius = lerp(previewRadius * previewScale, openedRadius, progress) * bounceScale;
        clipPath.rewind();
        clipPath.addRoundRect(shape, radius, radius, Path.Direction.CW);
    }

    private void drawPanel(Canvas canvas) {
        int color = (int) COLORS.evaluate(progress, previewColor, openedColor);
        backdropBlur.draw(canvas, shape, radius, Math.round(previewBlur * (1f - progress)), color);
        paint.setColor(color);
        canvas.drawRoundRect(shape, radius, radius, paint);
    }

    @Override public void draw(Canvas canvas) {
        int save = canvas.save();
        canvas.clipPath(clipPath);
        for (Item item : items) {
            float x = lerp(scaled(item.start.centerX(), originalPosition.left, previewShiftX), item.end.centerX(), progress);
            float y = lerp(scaled(item.start.centerY(), originalPosition.top, previewShiftY), item.end.centerY(), progress);
            float half = lerp(Math.min(item.start.width(), item.start.height()) * previewScale,
                    Math.min(item.end.width(), item.end.height()), progress) * bounceScale / 2f;
            x = shape.centerX() + (x - shape.centerX()) * bounceScale;
            y = shape.centerY() + (y - shape.centerY()) * bounceScale;
            item.icon.setBounds(Math.round(x - half), Math.round(y - half), Math.round(x + half), Math.round(y + half));
            item.icon.draw(canvas);
        }
        canvas.restoreToCount(save);
    }

    private float scaled(float point, int origin, float offset) {
        return origin + offset + (point - origin) * previewScale;
    }

    private static RectF drawableBounds(View layer, View view, Method map, Method iconBounds)
            throws ReflectiveOperationException {
        var frame = new Rect();
        float scale = (float) map.invoke(layer, view, frame);
        var glyph = new Rect();
        iconBounds.invoke(view, glyph);
        return new RectF(frame.left + glyph.left * scale, frame.top + glyph.top * scale,
                frame.left + glyph.right * scale, frame.top + glyph.bottom * scale);
    }

    static float phase(float value, float start, float end) {
        return Math.clamp((value - start) / (end - start), 0f, 1f);
    }

    private static float lerp(float first, float last, float fraction) {
        return first + (last - first) * fraction;
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    private record Item(TextView view, Drawable icon, RectF start, RectF end,
                        Drawable placeholder, Drawable glyph) {
        Item(TextView view, Drawable icon, RectF start, RectF end) {
            this(view, icon, start, end, new ColorDrawable(0), view.getCompoundDrawables()[1]);
        }

        void hideGlyph() {
            placeholder.setBounds(glyph.getBounds());
            replaceTop(placeholder);
        }

        void restoreGlyph() {
            if (view.getCompoundDrawables()[1] == placeholder) replaceTop(glyph);
        }

        private void replaceTop(Drawable top) {
            var drawables = view.getCompoundDrawablesRelative();
            view.setCompoundDrawablesRelative(drawables[0], top, drawables[2], drawables[3]);
        }
    }
}
