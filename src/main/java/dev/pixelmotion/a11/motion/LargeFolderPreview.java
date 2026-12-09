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
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderLayout;
import java.util.ArrayList;
import java.util.List;

final class LargeFolderPreview extends ViewGroup {
    static final int OVERFLOW_CAPACITY = 4;
    private static final int MAX_BACKDROP_BLUR_DP = 32;

    private final LargeFolders hooks;
    private final FolderBackdropBlur backdropBlur = new FolderBackdropBlur(this);
    private final FrameLayout folder;
    private final TextView label;
    private final int captionHeight;
    private final FrameLayout.LayoutParams originalLabel;
    private int originalLabelPaddingTop;
    private boolean originalLabelCentering;
    private int labelBottomInset;
    private boolean dockSearchVisible;
    private int columnPitch;
    private int rowPitch;
    private int workspaceLabelGap;
    private int workspaceIconBottomInset;
    private LegacyGrid legacyGrid;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF panel = new RectF();
    private final RectF legacyPanel = new RectF();
    private final View overflow;
    private final View[] resizeHandles = new View[4];
    private final View[] icons = new View[LargeFolderSize.SUPER_WIDE.capacity()];
    private final View[] smallIcons = new View[OVERFLOW_CAPACITY];
    private final FolderPreviewGeometry.Slot[] miniSlots = new FolderPreviewGeometry.Slot[smallIcons.length];
    private int surface;
    private int accent;
    private final int touchSlop;
    private final int homeIcon;
    private final int homeColumns;
    private int directCount;
    private final OnBackInvokedCallback exitResize = () -> finishResize();
    private LargeFolderSize size;
    private FolderResizePreview dragPreview;
    private ViewParent touchParent;
    private boolean showOverflow;
    private boolean resizing;
    private boolean committingResize;
    private Float compactIconAlpha;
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
        captionHeight = Math.max(dp(21), label.getLineHeight() + dp(5));
        surface = resolveColor(android.R.attr.colorBackground, Color.DKGRAY);
        accent = resolveColor(android.R.attr.colorAccent, Color.LTGRAY);
        touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        setWillNotDraw(false);
        // Both open targets forward to FolderIcon.performClick(), which plays the native click sound.
        setSoundEffectsEnabled(false);
        setOnClickListener(view -> openFolder());
        setOnLongClickListener(view -> hooks.longPress(folder));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        overflow = new View(getContext());
        overflow.setContentDescription(LargeFolders.label(folder, "打开文件夹", "Open folder"));
        overflow.setSoundEffectsEnabled(false);
        overflow.setOnClickListener(view -> openFolder());
        overflow.setOnLongClickListener(view -> hooks.longPress(folder));
        addView(overflow);

        for (int i = 0; i < resizeHandles.length; i++) {
            boolean left = i % 2 == 0;
            boolean top = i < 2;
            View handle = new View(getContext());
            handle.setContentDescription(LargeFolders.label(folder, "拖动以调整大小", "Drag to resize folder"));
            handle.setBackground(new RippleDrawable(ColorStateList.valueOf(accent), null,
                    roundedBackground(Color.WHITE, dp(20))));
            handle.setOnTouchListener((view, event) -> resizeTouch(view, event, left, top));
            handle.setOnClickListener(view -> hooks.showSizes(folder, this));
            handle.setVisibility(INVISIBLE);
            addView(handle);
            resizeHandles[i] = handle;
        }
    }

    void prepareLabel() throws ReflectiveOperationException {
        originalLabelCentering = hooks.setLabelCentering(label, false);
        originalLabelPaddingTop = label.getPaddingTop();
        label.setPaddingRelative(label.getPaddingStart(), 0, label.getPaddingEnd(), label.getPaddingBottom());
        var caption = new FrameLayout.LayoutParams(originalLabel);
        caption.width = LayoutParams.MATCH_PARENT;
        caption.height = captionHeight;
        caption.topMargin = 0;
        caption.bottomMargin = 0;
        caption.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        label.setLayoutParams(caption);
    }

    void restoreLabel() throws ReflectiveOperationException {
        hooks.setLabelCentering(label, originalLabelCentering);
        label.setPaddingRelative(label.getPaddingStart(), originalLabelPaddingTop, label.getPaddingEnd(),
                label.getPaddingBottom());
        label.setLayoutParams(originalLabel);
    }

    void positionLabel(int top, int height, boolean dockSearchVisible, int columnPitch, int rowPitch,
            int workspaceLabelGap, int workspaceIconBottomInset, LegacyGrid legacyGrid) {
        if (!isCompactEditor()) {
            var caption = (FrameLayout.LayoutParams) label.getLayoutParams();
            caption.topMargin = top - folder.getPaddingTop();
        }
        labelBottomInset = height - top;
        this.dockSearchVisible = dockSearchVisible;
        this.columnPitch = columnPitch;
        this.rowPitch = rowPitch;
        this.workspaceLabelGap = workspaceLabelGap;
        this.workspaceIconBottomInset = workspaceIconBottomInset;
        this.legacyGrid = legacyGrid;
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

    void bindCompactEditor() {
        size = LargeFolderSize.COMPACT;
    }

    boolean isCompactEditor() {
        return size == LargeFolderSize.COMPACT;
    }

    void bind(LargeFolderSize size, List<?> items) throws ReflectiveOperationException {
        boolean finishEditing = this.size != size && resizing && !committingResize;
        this.size = size;
        if (finishEditing) finishResize();
        directCount = FolderPreviewGeometry.directCount(size, hooks.previewLayout(), items.size());
        showOverflow = directCount < items.size();
        bindIcons(icons, items, 0, directCount, true);
        bindIcons(smallIcons, items, directCount, showOverflow ? Math.min(4, items.size() - directCount) : 0,
                false);
        overflow.setVisibility(showOverflow ? VISIBLE : GONE);
        bringChildToFront(overflow);
        for (View handle : resizeHandles) bringChildToFront(handle);
        requestLayout();
        invalidate();
    }

    void setResizing(boolean active) {
        if (active == resizing) return;
        resizing = active;
        if (isCompactEditor()) setVisibility(active ? VISIBLE : GONE);
        int compactHandle = hooks.isWorkspaceMirrored(folder) ? 2 : 3;
        for (int i = 0; i < resizeHandles.length; i++) {
            resizeHandles[i].setVisibility(active && (!isCompactEditor() || i == compactHandle)
                    ? VISIBLE : INVISIBLE);
        }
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
        for (View handle : resizeHandles) {
            if (handle.getBackground() instanceof RippleDrawable ripple) {
                ripple.setColor(ColorStateList.valueOf(accent));
            }
        }
        // Recreate the native icon drawables with the current context, before opening
        // can copy the preview glyphs into the morph animation.
        hooks.refreshPreviewTheme(this);
    }

    @Override protected void onDetachedFromWindow() {
        hooks.endResize(this);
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
        if (!isCompactEditor()) {
            var geometry = previewGeometry(size, panel);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            for (int i = 0; i < directCount; i++) {
                if (icons[i] != null) layoutIcon(icons[i], geometry.slot(i, rtl));
            }
            if (showOverflow) layoutOverflow(geometry, rtl);
        }
        if (resizing && touchParent == null) {
            int handleSize = isCompactEditor() ? dp(44)
                    : Math.min(dp(44), Math.round(Math.min(panel.width(), panel.height()) / 2f));
            int inset = dp(13);
            for (int i = 0; i < resizeHandles.length; i++) {
                if (resizeHandles[i].getVisibility() != VISIBLE) continue;
                float handleX = i % 2 == 0 ? panel.left + inset : panel.right - inset;
                float handleY = i < 2 ? panel.top + inset : panel.bottom - inset;
                layoutCentered(resizeHandles[i], handleX, handleY, handleSize);
            }
        }
    }

    void setPanelBounds(RectF bounds, LargeFolderSize shape, int viewWidth, int viewHeight) {
        setPanelBounds(bounds, shape, viewWidth, viewHeight, dockSearchVisible, homeIcon, labelBottomInset);
    }

    private void setPanelBounds(RectF bounds, LargeFolderSize shape, int viewWidth, int viewHeight,
            boolean searchVisible, int iconSize, int titleInset) {
        int gutter = dp(5);
        int defaultBottomInset = Math.max(gutter + captionHeight, titleInset + dp(2));
        float labelGap = searchVisible ? scaledFolderLabelGap(shape) : -1f;
        int bottomInset = labelGap >= 0f ? Math.max(0, labelBottomInset + Math.round(labelGap)) : defaultBottomInset;
        float width = viewWidth - 2f * gutter;
        float height = viewHeight - gutter - bottomInset;
        if (width < 1 || height < 1) {
            bounds.setEmpty();
            return;
        }
        float panelWidth = shape.width() == 1 ? Math.min(iconSize, width) : width;
        float panelHeight = shape.height() == 1 ? Math.min(iconSize, height) : height;
        if (searchVisible && shape == LargeFolderSize.SQUARE) {
            float edge = Math.min(panelWidth, panelHeight);
            float left = (viewWidth - edge) / 2f;
            bounds.set(left, gutter, left + edge, gutter + edge);
            return;
        }
        if (labelGap >= 0f && (shape == LargeFolderSize.WIDE || shape == LargeFolderSize.TALL)
                && columnPitch > 0 && rowPitch > 0) {
            // The two strips use the same dimensions with their axes swapped.
            float singleWidth = width - (shape.width() - 1) * columnPitch;
            float singleHeight = height - (shape.height() - 1) * rowPitch;
            float shortEdge = Math.min(iconSize, Math.min(singleWidth, singleHeight));
            float longEdge = Math.min(singleWidth + columnPitch, singleHeight + rowPitch);
            if (shortEdge > 0f) {
                panelWidth = shape == LargeFolderSize.WIDE ? longEdge : shortEdge;
                panelHeight = shape == LargeFolderSize.WIDE ? shortEdge : longEdge;
            }
        }
        float panelLeft = (viewWidth - panelWidth) / 2f;
        float panelBottom = viewHeight - bottomInset;
        float panelTop = panelBottom - panelHeight;
        if (labelGap >= 0f && shape == LargeFolderSize.WIDE) {
            panelBottom = Math.max(panelTop + 1f, viewHeight - workspaceIconBottomInset);
        }
        bounds.set(panelLeft, panelTop, panelLeft + panelWidth, panelBottom);
    }

    boolean usesSearchVisibleLayout() {
        return dockSearchVisible;
    }

    private float scaledFolderLabelGap(LargeFolderSize shape) {
        if (shape == LargeFolderSize.COMPACT || shape == LargeFolderSize.SUPER_WIDE) return -1f;
        return Math.max(0, workspaceLabelGap) * previewScale();
    }

    private float previewScale() {
        return FolderPreviewGeometry.workspaceIconRatio(homeColumns) * hooks.appearance().iconScale() / 100f;
    }

    FolderPreviewGeometry previewGeometry(LargeFolderSize shape, RectF bounds) {
        var layout = hooks.previewLayout();
        int iconScale = hooks.appearance().iconScale();
        if (legacyGrid != null && (shape.width() > 1 || shape.height() > 1)
                && (shape != LargeFolderSize.SQUARE || layout == LargeFolderLayout.DEFAULT)
                && columnPitch > 0 && rowPitch > 0) {
            var square = workspacePreviewGrid(iconScale);
            if (square != null) return square.fitWithin(shape, bounds.width(), bounds.height(), 1f);
        }
        return FolderPreviewGeometry.fit(shape, layout, bounds.width(), bounds.height(), homeIcon, homeColumns, iconScale);
    }

    private FolderPreviewGeometry workspacePreviewGrid(int iconScale) {
        var square = LargeFolderSize.SQUARE;
        int oldWidth = legacyGrid.cellWidth() + legacyGrid.columnPitch();
        int oldHeight = legacyGrid.cellHeight() + legacyGrid.rowPitch();
        int oldIconSize = legacyGrid.iconSize();
        setPanelBounds(legacyPanel, square, oldWidth, oldHeight, false, oldIconSize, legacyGrid.titleInset());
        if (legacyPanel.isEmpty()) return null;
        var reference = FolderPreviewGeometry.fit(square, LargeFolderLayout.DEFAULT, legacyPanel.width(),
                legacyPanel.height(), oldIconSize, homeColumns, iconScale);
        int width = getWidth() + (square.width() - size.width()) * columnPitch;
        int height = getHeight() + (square.height() - size.height()) * rowPitch;
        setPanelBounds(legacyPanel, square, width, height);
        return legacyPanel.isEmpty() ? null
                : reference.fitWithin(square, legacyPanel.width(), legacyPanel.height(), (float) homeIcon / oldIconSize);
    }

    record LegacyGrid(int cellWidth, int cellHeight, int columnPitch, int rowPitch, int iconSize, int titleInset) {}

    int emptySlotColor() {
        return withAlpha(accent, Math.round(57f * hooks.appearance().opacity() / 100f));
    }

    void refreshLayoutStyle() {
        if (size == LargeFolderSize.SQUARE) hooks.refreshSafely(folder);
    }

    private void layoutOverflow(FolderPreviewGeometry geometry, boolean rtl) {
        var group = geometry.slot(directCount, rtl);
        layoutCentered(overflow, panel.left + group.x(), panel.top + group.y(), Math.round(group.diameter()));
        for (int i = 0; i < smallIcons.length; i++) {
            miniSlots[i] = geometry.miniSlot(group, i, rtl);
            if (smallIcons[i] != null) layoutIcon(smallIcons[i], miniSlots[i]);
        }
    }

    private void layoutIcon(View icon, FolderPreviewGeometry.Slot slot) {
        int size = Math.max(1, Math.round(slot.diameter()));
        hooks.setIconSize(icon, size);
        layoutCentered(icon, panel.left + slot.x(), panel.top + slot.y(), size);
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
        if (dragPreview != null || isCompactEditor()) return;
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
            for (int i = 0; i < smallIcons.length; i++) {
                var slot = miniSlots[i];
                if (smallIcons[i] != null || slot == null) continue;
                float half = slot.diameter() / 2f;
                float miniRadius = slot.diameter() * 0.19f;
                float x = panel.left + slot.x();
                float y = panel.top + slot.y();
                canvas.drawRoundRect(x - half, y - half, x + half, y + half, miniRadius, miniRadius, paint);
            }
        }
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (dragPreview != null) return;
        super.dispatchDraw(canvas);
        if (resizing) {
            for (View handle : resizeHandles) {
                if (handle.getVisibility() != VISIBLE) continue;
                float cx = (handle.getLeft() + handle.getRight()) * 0.5f;
                float cy = (handle.getTop() + handle.getBottom()) * 0.5f;
                drawResizeDot(canvas, cx, cy);
            }
        }
    }

    void drawResizeDot(Canvas canvas, float cx, float cy) {
        paint.setColor(surface);
        canvas.drawCircle(cx, cy, dp(11), paint);
        paint.setColor(accent);
        canvas.drawCircle(cx, cy, dp(4), paint);
    }

    private boolean resizeTouch(View handle, MotionEvent event, boolean left, boolean top) {
        if (!resizing || committingResize) return true;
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
                    dragPreview = hooks.beginDrag(folder, this, size, left, top);
                    if (dragPreview == null) {
                        finishResize();
                        return true;
                    }
                    backdropBlur.hide();
                    dragPreview.attach();
                    if (isCompactEditor()) {
                        compactIconAlpha = folder.getAlpha();
                        folder.setAlpha(0f);
                    }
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

    void holdResizePreview() {
        committingResize = true;
        releaseResizeTouch();
    }

    private void endResizeTouch() {
        committingResize = false;
        if (dragPreview != null) {
            dragPreview.detach();
            dragPreview = null;
        }
        if (compactIconAlpha != null) {
            folder.setAlpha(compactIconAlpha);
            compactIconAlpha = null;
        }
        releaseResizeTouch();
        invalidate();
    }

    private void releaseResizeTouch() {
        for (View handle : resizeHandles) handle.setPressed(false);
        if (touchParent != null) {
            touchParent.requestDisallowInterceptTouchEvent(false);
            touchParent = null;
        }
    }

    void drawSizeLabel(Canvas canvas, RectF bounds, float gripX, float gripY, String label) {
        paint.setTextSize(dp(13));
        float width = paint.measureText(label) + dp(14);
        float left = Math.max(bounds.left + dp(3), Math.min(gripX - dp(46), bounds.right - width - dp(3)));
        float top = Math.max(bounds.top + dp(3), gripY - dp(30));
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
