package dev.pixelmotion.a11.motion;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.FloatProperty;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.TextView;
import androidx.core.view.OneShotPreDrawListener;
import java.lang.reflect.Method;
import java.util.List;

/** Shows the original panel until commit, then animates the actual workspace views into place. */
final class FolderScatterAnimation extends Drawable implements View.OnAttachStateChangeListener {
    private static final float DURATION_MS = 430f;
    private static final float STAGGER_MS = 75f;
    private static final PathInterpolator FLIGHT = new PathInterpolator(0.18f, 0.7f, 0.24f, 1f);
    private final View layer;
    private final RectF panel;
    private final int panelColor;
    private final float radius;
    private final Bitmap panelBitmap;
    private final List<App> apps;
    private final Method map, iconBounds;
    private final LabelAlpha labelAlpha;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF frame = new RectF();
    private ValueAnimator animator;
    private boolean attached;
    private boolean arrived;
    private float elapsed;

    FolderScatterAnimation(View layer, FolderDissolve.Source source, List<App> apps,
            Method map, Method iconBounds, LabelAlpha labelAlpha) {
        this.layer = layer;
        panel = source.panel();
        panelColor = source.color();
        radius = source.radius();
        panelBitmap = source.background();
        this.apps = apps;
        this.map = map;
        this.iconBounds = iconBounds;
        this.labelAlpha = labelAlpha;
    }

    void attach() {
        attached = true;
        setBounds(0, 0, layer.getWidth(), layer.getHeight());
        layer.addOnAttachStateChangeListener(this);
        layer.getOverlay().add(this);
    }

    void start() {
        if (!attached || !layer.isAttachedToWindow()) {
            finish();
            return;
        }
        // Invisible workspace views still participate in the layout pass.
        OneShotPreDrawListener.add(layer, () -> {
            if (!attached) return;
            try {
                for (App app : apps) {
                    app.prepare(layer, map, iconBounds, labelAlpha);
                    app.update(panel, 0f, labelAlpha);
                    app.view.setVisibility(View.VISIBLE);
                }
                arrived = true;
                animator = ValueAnimator.ofFloat(0f, DURATION_MS);
                animator.setDuration((long) DURATION_MS);
                animator.setInterpolator(new LinearInterpolator());
                animator.addUpdateListener(value -> {
                    elapsed = (float) value.getAnimatedValue();
                    for (int i = 0; i < apps.size(); i++) {
                        apps.get(i).update(panel, progress(i), labelAlpha);
                    }
                    invalidateSelf();
                });
                animator.addListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        animator = null;
                        finish();
                    }
                });
                animator.start();
            } catch (ReflectiveOperationException | RuntimeException error) {
                LargeFolders.report(error);
                finish();
            }
        });
    }

    void finish() {
        if (attached) {
            attached = false;
            layer.removeOnAttachStateChangeListener(this);
            layer.getOverlay().remove(this);
        }
        if (animator != null) {
            animator.removeAllListeners();
            animator.cancel();
            animator = null;
        }
        for (App app : apps) {
            app.restore(labelAlpha);
            app.view.setVisibility(View.VISIBLE);
        }
    }

    private float progress(int i) {
        float delay = i * STAGGER_MS / Math.max(1, apps.size() - 1);
        return FolderItemMorph.phase(elapsed, delay, DURATION_MS - STAGGER_MS + delay);
    }

    @Override public void draw(Canvas canvas) {
        float fade = FolderItemMorph.phase(elapsed, 0f, 220f);
        frame.set(panel);
        frame.inset(panel.width() * fade * 0.08f, panel.height() * fade * 0.08f);
        if (panelBitmap == null) {
            paint.setColor(panelColor);
            paint.setAlpha(Math.round(paint.getAlpha() * (1f - fade)));
            canvas.drawRoundRect(frame, radius, radius, paint);
        } else {
            paint.setAlpha(Math.round(255f * (1f - fade)));
            canvas.drawBitmap(panelBitmap, null, frame, paint);
        }
        if (arrived) return;
        for (App app : apps) {
            if (app.glyph == null || app.start == null) continue;
            app.glyph.setBounds(Math.round(app.start.left), Math.round(app.start.top),
                    Math.round(app.start.right), Math.round(app.start.bottom));
            app.glyph.draw(canvas);
        }
    }

    private static float lerp(float first, float last, float fraction) {
        return first + (last - first) * fraction;
    }

    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void onViewDetachedFromWindow(View view) { finish(); }
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    static final class App {
        final View view;
        final RectF start;
        final Drawable glyph;
        private final float originalAlpha;
        private RectF end;
        private float parentScale, baseX, baseY, scaleX, scaleY, pivotX, pivotY;
        private float motionBaseX, motionBaseY, baseLabelAlpha;
        private boolean explicitPivot;
        private Object labelTrack;

        App(View view, RectF start) {
            this.view = view;
            this.start = start;
            originalAlpha = view.getAlpha();
            Drawable icon = view instanceof TextView label ? label.getCompoundDrawables()[1] : null;
            Drawable.ConstantState state = icon == null ? null : icon.getConstantState();
            glyph = state == null ? null : state.newDrawable(view.getResources()).mutate();
        }

        void prepare(View layer, Method map, Method iconBounds, LabelAlpha labelAlpha)
                throws ReflectiveOperationException {
            if (!view.isAttachedToWindow() || !(view.getParent() instanceof View parent)
                    || !iconBounds.getDeclaringClass().isInstance(view)) return;
            parentScale = (float) map.invoke(layer, parent, new Rect());
            if (parentScale <= 0f) return;
            RectF destination = FolderItemMorph.drawableBounds(layer, view, map, iconBounds);
            if (destination.isEmpty()) return;
            var localIcon = new Rect();
            iconBounds.invoke(view, localIcon);
            labelTrack = labelAlpha.track.invoke(view);
            if (labelTrack != null) baseLabelAlpha = labelAlpha.value.get(labelTrack);
            explicitPivot = view.isPivotSet();
            pivotX = view.getPivotX();
            pivotY = view.getPivotY();
            baseX = view.getTranslationX();
            baseY = view.getTranslationY();
            scaleX = view.getScaleX();
            scaleY = view.getScaleY();
            motionBaseX = baseX + (pivotX - localIcon.exactCenterX()) * (1f - scaleX);
            motionBaseY = baseY + (pivotY - localIcon.exactCenterY()) * (1f - scaleY);
            end = destination;
            view.setPivotX(localIcon.exactCenterX());
            view.setPivotY(localIcon.exactCenterY());
        }

        void update(RectF panel, float progress, LabelAlpha labelAlpha) {
            if (end == null) {
                view.setAlpha(originalAlpha * FolderItemMorph.phase(progress, 0.76f, 1f));
                return;
            }
            float t = FLIGHT.getInterpolation(progress);
            float startX = start == null ? panel.centerX() : start.centerX();
            float startY = start == null ? panel.centerY() : start.centerY();
            float startSize = start == null ? Math.min(panel.width(), panel.height()) * 0.12f : start.width();
            float x = lerp(startX, end.centerX(), t);
            float y = lerp(startY, end.centerY(), t);
            float size = lerp(startSize, end.width(), t);
            y -= (float) Math.sin(Math.PI * t) * Math.min(size * 0.24f, Math.abs(y - startY) * 0.25f + size * 0.1f);
            view.setTranslationX(motionBaseX + (x - end.centerX()) / parentScale);
            view.setTranslationY(motionBaseY + (y - end.centerY()) / parentScale);
            float scale = size / end.width();
            view.setScaleX(scaleX * scale);
            view.setScaleY(scaleY * scale);
            if (start == null) view.setAlpha(originalAlpha * FolderItemMorph.phase(progress, 0f, 0.17f));
            if (labelTrack != null) {
                labelAlpha.value.setValue(labelTrack, baseLabelAlpha * FolderItemMorph.phase(progress, 0.76f, 0.97f));
            }
        }

        void restore(LabelAlpha labelAlpha) {
            view.setAlpha(originalAlpha);
            if (end == null) return;
            view.setTranslationX(baseX);
            view.setTranslationY(baseY);
            view.setScaleX(scaleX);
            view.setScaleY(scaleY);
            if (explicitPivot) {
                view.setPivotX(pivotX);
                view.setPivotY(pivotY);
            } else {
                view.resetPivot();
            }
            if (labelTrack != null) labelAlpha.value.setValue(labelTrack, baseLabelAlpha);
            end = null;
        }
    }

    static final class LabelAlpha {
        final Method track;
        final FloatProperty<Object> value;

        @SuppressWarnings("unchecked")
        LabelAlpha(Class<?> bubble) throws ReflectiveOperationException {
            track = Motion.method(bubble, "getFloatingViewTextAlpha");
            var factory = Motion.load("com.android.launcher3.util.MultiPropertyFactory", bubble.getClassLoader());
            value = (FloatProperty<Object>) Motion.field(factory, "MULTI_PROPERTY_VALUE").get(null);
        }
    }
}
