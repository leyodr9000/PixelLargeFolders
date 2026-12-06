package dev.pixelmotion.a11.motion;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.ViewTreeObserver;
import java.lang.reflect.Method;
import java.util.function.Consumer;

/** Draws a compositor blur region behind a translucent folder panel. */
final class FolderBackdropBlur {
    private static boolean apiUnavailable;
    private static Method rootOf;
    private static Method createBlur;
    private static Method setBlurRadius;
    private static Method setCornerRadius;

    private final View owner;
    private final Rect bounds = new Rect();
    private final Consumer<Boolean> blurListener = this::onBlurAvailabilityChanged;
    private WindowManager windows;
    private boolean blurEnabled;
    private Drawable region;
    private int radius;
    private float corner;
    private ViewTreeObserver observer;
    private float lastAlpha = -1f;
    private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
        float alpha = effectiveAlpha();
        if (alpha != lastAlpha) {
            lastAlpha = alpha;
            if (region != null) region.setAlpha(Math.round(alpha * 255f));
            invalidateOwner();
        }
        return true;
    };

    private void invalidateOwner() { owner.invalidate(); }

    private float effectiveAlpha() {
        float alpha = 1f;
        for (View view = owner; view != null;) {
            if (view.getVisibility() != View.VISIBLE) return 0f;
            alpha *= view.getAlpha();
            view = view.getParent() instanceof View parent ? parent : null;
        }
        return Math.clamp(alpha, 0f, 1f);
    }

    FolderBackdropBlur(View owner) {
        this.owner = owner;
    }

    void draw(Canvas canvas, RectF panel, float cornerRadius, int blurRadius, int fillColor) {
        if (!canvas.isHardwareAccelerated() || apiUnavailable) return;
        if (panel.isEmpty() || blurRadius <= 0 || (fillColor >>> 24) == 255 || !owner.isShown()
                || owner.getWindowVisibility() != View.VISIBLE) {
            hide();
            return;
        }
        try {
            if (windows == null) {
                windows = owner.getContext().getSystemService(WindowManager.class);
                if (windows == null) return;
                blurEnabled = windows.isCrossWindowBlurEnabled();
                windows.addCrossWindowBlurEnabledListener(owner.getContext().getMainExecutor(), blurListener);
            }
            if (!blurEnabled) return;
            if (region == null) {
                resolveApi();
                Object root = rootOf.invoke(owner);
                if (root == null) return;
                region = (Drawable) createBlur.invoke(root);
                if (region == null) return;
                observer = owner.getViewTreeObserver();
                observer.addOnPreDrawListener(preDraw);
                radius = -1;
                corner = -1f;
            }
            if (radius != blurRadius) {
                setBlurRadius.invoke(region, blurRadius);
                radius = blurRadius;
            }
            if (corner != cornerRadius) {
                setCornerRadius.invoke(region, cornerRadius);
                corner = cornerRadius;
            }
            panel.round(bounds);
            if (!bounds.equals(region.getBounds())) {
                region.setBounds(bounds.left, bounds.top, bounds.right, bounds.bottom);
            }
            region.setAlpha(Math.round(effectiveAlpha() * 255f));
            region.setVisible(true, false);
            region.draw(canvas);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            apiUnavailable = true;
            detach();
            Log.w("PixelLauncherTools", "Folder backdrop blur unavailable", error);
        }
    }

    void hide() {
        if (region != null) region.setVisible(false, false);
    }

    void detach() {
        hide();
        region = null;
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(preDraw);
        observer = null;
        if (windows != null) {
            windows.removeCrossWindowBlurEnabledListener(blurListener);
            windows = null;
        }
    }

    private void onBlurAvailabilityChanged(boolean enabled) {
        if (windows == null) return;
        blurEnabled = enabled;
        if (!enabled) hide();
        owner.invalidate();
    }

    private static void resolveApi() throws ReflectiveOperationException {
        if (createBlur != null) return;
        var getRoot = View.class.getMethod("getViewRootImpl");
        var create = getRoot.getReturnType().getMethod("createBackgroundBlurDrawable");
        var drawable = create.getReturnType();
        setBlurRadius = drawable.getMethod("setBlurRadius", int.class);
        setCornerRadius = drawable.getMethod("setCornerRadius", float.class);
        rootOf = getRoot;
        createBlur = create;
    }
}
