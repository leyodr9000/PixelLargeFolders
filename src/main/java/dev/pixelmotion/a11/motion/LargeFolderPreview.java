package dev.pixelmotion.a11.motion;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.FrameLayout;
import android.widget.TextView;
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderAppearance;
import java.util.ArrayList;
import java.util.List;

final class LargeFolderPreview extends ViewGroup {
    private static final int MAX_BACKDROP_BLUR_DP = 32;

    private final LargeFolders hooks;
    private final FolderBackdropBlur backdropBlur = new FolderBackdropBlur(this);
    private final FrameLayout folder;
    private final TextView label;
    private final int captionHeight;
    private final FrameLayout.LayoutParams originalLabel;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF panel = new RectF();
    private final RectF overflowBounds = new RectF();
    private final View overflow;
    private final View resizeHandle;
    private final View[] icons = new View[9];
    private final View[] smallIcons = new View[4];
    private int surface;
    private int accent;
    private final int touchSlop;
    private final int homeIcon;
    private final int homeColumns;
    private float miniOffset;
    private float miniTileSize;
    private final OnBackInvokedCallback exitResize = () -> finishResize();
    private LargeFolderSize size;
    private FolderResizePreview dragPreview;
    private ViewParent touchParent;
    private boolean showOverflow;
    private boolean resizing;
    private OnBackInvokedDispatcher backDispatcher;
    private float dragX;
    private float dragY;

    LargeFolderPreview(LargeFolders hooks, FrameLayout folder, TextView label, int homeIcon, int homeColumns) {
        super(folder.getContext());
        this.hooks = hooks;
        this.folder = folder;
        this.label = label;
        this.homeIcon = homeIcon;
        this.homeColumns = homeColumns;
        originalLabel = new FrameLayout.LayoutParams((FrameLayout.LayoutParams) label.getLayoutParams());
        var caption = new FrameLayout.LayoutParams(originalLabel);
        captionHeight = Math.max(dp(21), label.getLineHeight() + dp(5));
        caption.width = LayoutParams.MATCH_PARENT;
        caption.height = captionHeight;
        caption.topMargin = 0;
        caption.bottomMargin = dp(2);
        caption.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        label.setLayoutParams(caption);
        surface = resolveColor(android.R.attr.colorBackground, Color.DKGRAY);
        accent = resolveColor(android.R.attr.colorAccent, Color.LTGRAY);
        touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        setWillNotDraw(false);
        setOnClickListener(view -> openFolder());
        setOnLongClickListener(view -> hooks.longPress(folder));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        overflow = new View(getContext());
        overflow.setContentDescription(LargeFolders.label(folder, "打开文件夹", "Open folder"));
        overflow.setOnClickListener(view -> openFolder());
        overflow.setOnLongClickListener(view -> hooks.longPress(folder));
        addView(overflow);

        resizeHandle = new View(getContext());
        resizeHandle.setContentDescription(LargeFolders.label(folder, "拖动以调整大小", "Drag to resize folder"));
        resizeHandle.setBackground(new RippleDrawable(ColorStateList.valueOf(accent), null,
                roundedBackground(Color.WHITE, dp(20))));
        resizeHandle.setOnTouchListener(this::resizeTouch);
        resizeHandle.setOnClickListener(view -> hooks.showSizes(folder, this));
        resizeHandle.setVisibility(INVISIBLE);
        addView(resizeHandle);
    }

    void restoreLabel() {
        label.setLayoutParams(originalLabel);
    }

    boolean copyPanelBounds(Rect bounds) {
        if (panel.isEmpty()) return false;
        panel.roundOut(bounds);
        bounds.offset(getLeft(), getTop());
        return true;
    }

    List<View> animationIcons() {
        var result = new ArrayList<>(directIcons());
        if (showOverflow) {
            for (View icon : smallIcons) if (icon != null) result.add(icon);
        }
        return result;
    }

    List<View> directIcons() {
        var result = new ArrayList<View>();
        for (View icon : icons) if (icon != null) result.add(icon);
        return result;
    }

    int backgroundColor() {
        LargeFolderAppearance appearance = hooks.appearance();
        int color = appearance.color() == LargeFolderAppearance.THEME_COLOR ? surface : appearance.color();
        return withAlpha(color, Math.round(255f * appearance.opacity() / 100f));
    }

    float panelRadius() {
        return dp(17);
    }

    void bind(LargeFolderSize size, List<?> items) throws ReflectiveOperationException {
        if (this.size != size && resizing) finishResize();
        this.size = size;
        int directCount = size.directCount(items.size());
        showOverflow = directCount < items.size();
        bindIcons(icons, items, 0, directCount, true);
        bindIcons(smallIcons, items, directCount, showOverflow ? Math.min(4, items.size() - directCount) : 0,
                false);
        overflow.setVisibility(showOverflow ? VISIBLE : GONE);
        bringChildToFront(overflow);
        bringChildToFront(resizeHandle);
        requestLayout();
        invalidate();
    }

    void setResizing(boolean active) {
        if (active == resizing) return;
        resizing = active;
        resizeHandle.setVisibility(active ? VISIBLE : INVISIBLE);
        if (active) {
            backDispatcher = findOnBackInvokedDispatcher();
            if (backDispatcher != null) {
                backDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, exitResize);
            }
        } else {
            endResizeTouch();
            if (backDispatcher != null) {
                backDispatcher.unregisterOnBackInvokedCallback(exitResize);
                backDispatcher = null;
            }
        }
        requestLayout();
        invalidate();
    }

    @Override protected void onConfigurationChanged(android.content.res.Configuration configuration) {
        super.onConfigurationChanged(configuration);
        surface = resolveColor(android.R.attr.colorBackground, Color.DKGRAY);
        accent = resolveColor(android.R.attr.colorAccent, Color.LTGRAY);
        if (resizeHandle.getBackground() instanceof RippleDrawable ripple) {
            ripple.setColor(ColorStateList.valueOf(accent));
        }
        // Recreate the native icon drawables with the current context, before opening
        // can copy the preview glyphs into the morph animation.
        hooks.refreshPreviewTheme(this);
    }

    @Override protected void onDetachedFromWindow() {
        hooks.stopResize(this);
        backdropBlur.detach();
        super.onDetachedFromWindow();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (backdropBlur == null) return;
        if (!visible) backdropBlur.hide();
        else invalidate();
    }

    @Override public void setAlpha(float alpha) {
        float previous = getAlpha();
        super.setAlpha(alpha);
        if (previous == alpha || backdropBlur == null) return;
        if (alpha == 0f) backdropBlur.hide();
        invalidate();
    }

    int backdropRadius() {
        return dp(Math.clamp(hooks.appearance().blur(), 0, 100) * MAX_BACKDROP_BLUR_DP / 100f);
    }

    private void finishResize() {
        if (resizing) hooks.stopResize(this);
    }

    private void openFolder() {
        finishResize();
        folder.performClick();
    }

    private void bindIcons(View[] views, List<?> items, int offset, int count, boolean direct)
            throws ReflectiveOperationException {
        for (int i = 0; i < views.length; i++) {
            if (views[i] != null) removeView(views[i]);
            views[i] = i < count ? hooks.makeIcon(folder, items.get(offset + i), direct) : null;
            if (views[i] != null) {
                addView(views[i]);
                hooks.verifyPreviewIcon(views[i]);
            }
        }
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (size == null) return;
        setPanelBounds(panel, size, getWidth(), getHeight());
        if (panel.isEmpty()) return;
        float panelWidth = panel.width();
        float panelHeight = panel.height();
        var geometry = previewGeometry(size, panel);
        int iconSize = Math.round(geometry.diameter());
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < size.capacity(); i++) {
            int column = i % size.columns();
            if (rtl) column = size.columns() - 1 - column;
            float cx = panel.left + geometry.centerX(panelWidth, size.columns(), column);
            float cy = panel.top + geometry.centerY(panelHeight, size.rows(), i / size.columns());
            if (i == size.capacity() - 1 && showOverflow) {
                layoutOverflow(cx, cy, iconSize, geometry);
            } else if (icons[i] != null) {
                layoutIcon(icons[i], cx, cy, iconSize);
            }
        }
        if (resizing && touchParent == null) {
            int handleSize = dp(44);
            layoutCentered(resizeHandle, panel.right - dp(13), panel.bottom - dp(13), handleSize);
        }
    }

    void setPanelBounds(RectF bounds, LargeFolderSize shape, int viewWidth, int viewHeight) {
        int gutter = dp(5);
        float width = viewWidth - 2f * gutter;
        float height = viewHeight - 2f * gutter - captionHeight;
        if (width < 1 || height < 1) {
            bounds.setEmpty();
            return;
        }
        float panelWidth = shape.width() == 1 ? Math.min(homeIcon, width) : width;
        float panelHeight = shape.height() == 1 ? Math.min(homeIcon, height) : height;
        float panelLeft = (viewWidth - panelWidth) / 2f;
        float panelBottom = viewHeight - gutter - captionHeight;
        bounds.set(panelLeft, panelBottom - panelHeight, panelLeft + panelWidth, panelBottom);
    }

    FolderPreviewGeometry previewGeometry(LargeFolderSize shape, RectF bounds) {
        return FolderPreviewGeometry.fit(shape, bounds.width(), bounds.height(), homeIcon, homeColumns,
                hooks.appearance().iconScale());
    }

    int emptySlotColor() {
        return withAlpha(accent, Math.round(57f * hooks.appearance().opacity() / 100f));
    }

    private void layoutOverflow(float cx, float cy, int size, FolderPreviewGeometry geometry) {
        layoutCentered(overflow, cx, cy, size);
        overflowBounds.set(overflow.getLeft(), overflow.getTop(), overflow.getRight(), overflow.getBottom());
        miniOffset = geometry.miniOffset();
        miniTileSize = geometry.miniDiameter();
        int smallSize = Math.max(1, Math.round(miniTileSize));
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < smallIcons.length; i++) {
            View icon = smallIcons[i];
            if (icon == null) continue;
            layoutIcon(icon, cx + miniX(i, rtl), cy + (i < 2 ? -miniOffset : miniOffset), smallSize);
        }
    }

    private void layoutIcon(View icon, float cx, float cy, int size) {
        hooks.setIconSize(icon, size);
        layoutCentered(icon, cx, cy, size);
    }

    private static void layoutCentered(View view, float cx, float cy, int size) {
        int spec = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY);
        view.measure(spec, spec);
        int left = Math.round(cx - size / 2f);
        int top = Math.round(cy - size / 2f);
        view.layout(left, top, left + size, top + size);
    }

    private boolean acceptingDrop;

    void setAcceptingDrop(boolean accepting) {
        if (acceptingDrop == accepting) return;
        acceptingDrop = accepting;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (dragPreview != null) return;
        super.onDraw(canvas);
        int color = backgroundColor();
        float radius = panelRadius();
        int blurRadius = backdropRadius();
        backdropBlur.draw(canvas, panel, radius, blurRadius, color);
        paint.setColor(color);
        canvas.drawRoundRect(panel, radius, radius, paint);
        if (acceptingDrop) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(withAlpha(accent, 210));
            var outline = new RectF(panel);
            outline.inset(dp(1), dp(1));
            canvas.drawRoundRect(outline, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        if (showOverflow) {
            paint.setColor(emptySlotColor());
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float miniRadius = miniTileSize * 0.19f;
            float half = miniTileSize / 2f;
            for (int i = 0; i < smallIcons.length; i++) {
                if (smallIcons[i] != null) continue;
                float x = overflowBounds.centerX() + miniX(i, rtl);
                float y = overflowBounds.centerY() + (i < 2 ? -miniOffset : miniOffset);
                canvas.drawRoundRect(x - half, y - half, x + half, y + half, miniRadius, miniRadius, paint);
            }
        }
    }

    private float miniX(int index, boolean rtl) {
        return ((index & 1) == 0) == rtl ? miniOffset : -miniOffset;
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (dragPreview != null) return;
        super.dispatchDraw(canvas);
        if (resizing) {
            float cx = (resizeHandle.getLeft() + resizeHandle.getRight()) * 0.5f;
            float cy = (resizeHandle.getTop() + resizeHandle.getBottom()) * 0.5f;
            drawResizeDot(canvas, cx, cy);
        }
    }

    void drawResizeDot(Canvas canvas, float cx, float cy) {
        paint.setColor(surface);
        canvas.drawCircle(cx, cy, dp(11), paint);
        paint.setColor(accent);
        canvas.drawCircle(cx, cy, dp(4), paint);
    }

    private boolean resizeTouch(View handle, MotionEvent event) {
        if (!resizing) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                dragX = event.getRawX();
                dragY = event.getRawY();
                handle.setPressed(true);
                touchParent = getParent();
                if (touchParent != null) touchParent.requestDisallowInterceptTouchEvent(true);
            }
            case MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (touchParent == null) return true;
                boolean released = event.getActionMasked() == MotionEvent.ACTION_UP;
                float dx = event.getRawX() - dragX;
                float dy = event.getRawY() - dragY;
                if (dragPreview == null && Math.hypot(dx, dy) > touchSlop) {
                    dragPreview = hooks.beginDrag(folder, this, size);
                    if (dragPreview == null) {
                        finishResize();
                        return true;
                    }
                    backdropBlur.hide();
                    dragPreview.attach();
                    invalidate();
                }
                if (dragPreview == null) {
                    if (released) {
                        endResizeTouch();
                        handle.performClick();
                    }
                    return true;
                }
                var target = dragPreview.update(dx, dy);
                if (released) hooks.commitDrag(folder, this, size, target);
            }
            case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> finishResize();
        }
        return true;
    }

    private void endResizeTouch() {
        if (dragPreview != null) {
            dragPreview.detach();
            dragPreview = null;
        }
        resizeHandle.setPressed(false);
        if (touchParent != null) {
            touchParent.requestDisallowInterceptTouchEvent(false);
            touchParent = null;
        }
        invalidate();
    }

    void drawSizeLabel(Canvas canvas, RectF bounds, float gripX, float gripY, String label) {
        paint.setTextSize(dp(13));
        float left = Math.max(bounds.left + dp(3), gripX - dp(46));
        float top = gripY - dp(30);
        float width = paint.measureText(label) + dp(14);
        paint.setColor(accent);
        canvas.drawRoundRect(left, top, left + width, top + dp(19), dp(7), dp(7), paint);
        paint.setColor(surface);
        canvas.drawText(label, left + dp(7), top + dp(14), paint);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | (alpha << 24);
    }

    int dp(float value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private int resolveColor(int attr, int fallback) {
        TypedValue color = new TypedValue();
        return getContext().getTheme().resolveAttribute(attr, color, true)
                && color.type >= TypedValue.TYPE_FIRST_COLOR_INT && color.type <= TypedValue.TYPE_LAST_COLOR_INT
                ? color.data : fallback;
    }

    private static GradientDrawable roundedBackground(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }
}
