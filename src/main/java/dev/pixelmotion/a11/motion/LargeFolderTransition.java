package dev.pixelmotion.a11.motion;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.view.animation.PathInterpolator;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.util.FloatProperty;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Animates an expanded folder while Launcher owns its lifecycle. */
final class LargeFolderTransition {
    private static final String LAUNCHER = "com.android.launcher3.";
    private static final int FOLDER_SCALE_INDEX = 5;
    private static final long DURATION_MS = 280;

    private LargeFolderTransition() {}

    static void install(ClassLoader loader) throws ReflectiveOperationException {
        var builder = Motion.load(LAUNCHER + "folder.FolderAnimationSpringBuilderManager", loader);
        var folderField = Motion.field(builder, "folder");
        var folderType = folderField.getType();
        var iconField = Motion.field(folderType, "mFolderIcon");
        var folderBackground = Motion.field(folderType, "mBackground");
        var readingOrder = Motion.method(folderType, "getIconsInReadingOrder");
        var bubble = Motion.load(LAUNCHER + "BubbleTextView", loader);
        var iconBounds = Motion.method(bubble, "getIconBounds", Rect.class);
        var iconDrawable = Motion.field(bubble, "mIcon");
        var getLabelAlpha = Motion.method(bubble, "getFloatingViewTextAlpha");
        var labelAlphaValue = Motion.field(getLabelAlpha.getReturnType(), "mValue");
        var itemId = Motion.field(Motion.load(LAUNCHER + "model.data.ItemInfo", loader), "id");
        var activeDrag = Motion.field(folderType, "mIsDragInProgress");
        var activity = Motion.field(folderType, "mActivityContext");
        var dragLayer = Motion.method(activity.getType(), "getDragLayer");
        var map = Motion.method(dragLayer.getReturnType(), "getDescendantRectRelativeToSelf", View.class, Rect.class);
        var params = Motion.load(LAUNCHER + "views.BaseDragLayer$LayoutParams", loader);
        var layoutX = Motion.field(params, "x");
        var layoutY = Motion.field(params, "y");
        var panelParams = params.getConstructor(int.class, int.class);
        var ignoreInsets = Motion.field(params.getSuperclass(), "ignoreInsets");
        var launcher = Motion.load(LAUNCHER + "Launcher", loader);
        var workspace = Motion.field(launcher, "mWorkspace");
        var hotseat = Motion.field(launcher, "mHotseat");
        var scrim = Motion.field(launcher, "mScrimView");
        var animUtils = Motion.load(LAUNCHER + "LauncherAnimUtils", loader);
        var workspaceFactory = Motion.field(animUtils, "WORKSPACE_SCALE_PROPERTY_FACTORY");
        var hotseatFactory = Motion.field(animUtils, "HOTSEAT_SCALE_PROPERTY_FACTORY");
        var getScaleProperty = Motion.method(workspaceFactory.getType(), "get", Integer.class);
        var workspaceScale = scaleProperty(getScaleProperty, workspaceFactory.get(null));
        var hotseatScale = scaleProperty(getScaleProperty, hotseatFactory.get(null));
        var scaleValue = Motion.field(workspaceScale.getClass(), "mValue");
        var quickstep = Motion.load(LAUNCHER + "uioverrides.QuickstepLauncher", loader);
        var depth = Motion.field(quickstep, "mDepthController");
        var getFolderZoom = Motion.method(Motion.load(LAUNCHER + "statehandlers.BaseDepthController", loader),
                "getFolderZoom");
        var depthValue = Motion.field(getFolderZoom.getReturnType(), "mValue");
        var depthProperty = Motion.field(Motion.load(LAUNCHER + "util.MultiPropertyFactory", loader),
                "MULTI_PROPERTY_VALUE");
        @SuppressWarnings("unchecked")
        var multiValue = (FloatProperty<Object>) depthProperty.get(null);

        LauncherHooks.hook(Motion.method(builder, "createAnimatorSet", boolean.class), new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                boolean opening = (boolean) call.args[0];
                View folder = (View) folderField.get(call.thisObject);
                if (folder == null || activeDrag.getBoolean(folder)) return;
                var full = LargeFolderFullscreen.forFolder(folder);
                if (!opening && (folder.getWidth() == 0 || folder.getHeight() == 0)) return;
                var icon = (FrameLayout) iconField.get(folder);
                var preview = icon == null ? null : LargeFolders.preview(icon);
                Rect panel = new Rect();
                if (preview == null || !icon.isAttachedToWindow() || !preview.copyPanelBounds(panel)) return;
                Object context = activity.get(folder);
                Object root = dragLayer.invoke(context);
                if (folder.getParent() != root || !launcher.isInstance(context)) return;

                Rect openBounds = full == null ? null : full.bounds;
                if (opening && openBounds == null) {
                    ViewGroup.LayoutParams layout = folder.getLayoutParams();
                    if (!params.isInstance(layout) || layout.width <= 0 || layout.height <= 0) return;
                    int left = layoutX.getInt(layout);
                    int top = layoutY.getInt(layout);
                    openBounds = new Rect(left, top, left + layout.width, top + layout.height);
                }
                if (opening) {
                    folder.measure(View.MeasureSpec.makeMeasureSpec(openBounds.width(), View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(openBounds.height(), View.MeasureSpec.EXACTLY));
                    folder.layout(openBounds.left, openBounds.top, openBounds.right, openBounds.bottom);
                }
                Rect target = new Rect(folder.getLeft(), folder.getTop(), folder.getRight(), folder.getBottom());
                var folderItems = (List<?>) readingOrder.invoke(folder);
                var labels = new ArrayList<LabelAlpha>();
                for (Object entry : folderItems) {
                    if (!bubble.isInstance(entry)) continue;
                    Object track = getLabelAlpha.invoke(entry);
                    if (track != null) labels.add(new LabelAlpha(track, labelAlphaValue.getFloat(track)));
                }
                FolderItemMorph items = null;
                try {
                    var panelLayout = (ViewGroup.LayoutParams) panelParams.newInstance(-1, -1);
                    ignoreInsets.setBoolean(panelLayout, true);
                    items = FolderItemMorph.create((ViewGroup) root, folder, icon, preview, panel, target, panelLayout,
                            folderItems, map, iconBounds, iconDrawable, itemId,
                            (GradientDrawable) folderBackground.get(folder));
                } catch (ReflectiveOperationException | RuntimeException error) {
                    LargeFolders.report(error);
                }
                var animation = create(folder, icon, preview, panel, root, map,
                        (View) workspace.get(context), workspaceScale, scaleValue.getFloat(workspaceScale),
                        (View) hotseat.get(context), hotseatScale, scaleValue.getFloat(hotseatScale),
                        (View) scrim.get(context), full, openBounds, opening, items, labels, multiValue);
                if (quickstep.isInstance(context)) {
                    Object controller = depth.get(context);
                    Object zoom = controller == null ? null : getFolderZoom.invoke(controller);
                    if (zoom != null) {
                        // Pixel maps depth 0–0.3 to its full wallpaper blur range.
                        float endDepth = opening && full == null ? 0.125f : 0f;
                        var depthTrack = ObjectAnimator.ofFloat(zoom, multiValue, depthValue.getFloat(zoom), endDepth);
                        // Keep the same native depth effect through the final frame and the open state.
                        depthTrack.setDuration(DURATION_MS);
                        animation.play(depthTrack);
                    }
                }
                animation.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
                call.setResult(animation);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static FloatProperty<View> scaleProperty(Method get, Object factory) throws ReflectiveOperationException {
        return (FloatProperty<View>) get.invoke(factory, FOLDER_SCALE_INDEX);
    }

    private static AnimatorSet create(View folder, FrameLayout icon, LargeFolderPreview preview, Rect panel,
            Object root, Method map, View workspace, FloatProperty<View> workspaceScale, float fromWorkspace,
            View hotseat, FloatProperty<View> hotseatScale, float fromHotseat, View scrim,
            LargeFolderFullscreen.Session full, Rect openBounds, boolean opening, FolderItemMorph items,
            List<LabelAlpha> labels, FloatProperty<Object> labelProperty)
            throws ReflectiveOperationException {
        float pivotX = folder.getPivotX();
        float pivotY = folder.getPivotY();
        float translationX = folder.getTranslationX();
        float translationY = folder.getTranslationY();
        float scaleX = folder.getScaleX();
        float scaleY = folder.getScaleY();
        float startAlpha = folder.getAlpha();
        float scrimAlpha = opening ? 0f : scrim.getAlpha();
        float startX = translationX + pivotX * (1f - scaleX);
        float startY = translationY + pivotY * (1f - scaleY);
        int width = opening ? openBounds.width() : folder.getWidth();
        int height = opening ? openBounds.height() : folder.getHeight();
        int left = opening ? openBounds.left : folder.getLeft();
        int top = opening ? openBounds.top : folder.getTop();
        Rect iconInLayer = new Rect();
        float initialScale = (float) map.invoke(root, icon, iconInLayer);
        float[] target = new float[4];
        fillTarget(target, panel, iconInLayer, initialScale, left, top, width, height);

        ValueAnimator progress = ValueAnimator.ofFloat(0f, 1f);
        progress.setDuration(DURATION_MS);
        progress.addUpdateListener(animation -> {
            float fraction = animation.getAnimatedFraction();
            float toPreview = opening ? 1f - fraction : fraction;
            updateLabels(labels, labelProperty, animation.getCurrentPlayTime(), opening);
            workspaceScale.setValue(workspace, lerp(fromWorkspace, opening ? 0.975f : 1f, fraction));
            hotseatScale.setValue(hotseat, lerp(fromHotseat, opening ? 0.975f : 1f, fraction));
            scrim.setAlpha(lerp(scrimAlpha, opening ? 0.18f : 0f, fraction));
            if (full != null) full.desktopAlpha(FolderItemMorph.phase(toPreview, 0.15f, 1f));
            try {
                float scale = (float) map.invoke(root, icon, iconInLayer);
                if (items != null) {
                    float elapsed = animation.getCurrentPlayTime() / (float) DURATION_MS;
                    items.update(1f - toPreview, iconInLayer, scale / initialScale, settleBounce(elapsed, opening));
                }
                else fillTarget(target, panel, iconInLayer, scale, left, top, width, height);
            } catch (ReflectiveOperationException ignored) {
                // The last valid target is still usable if the workspace is detaching.
            }
            if (items != null) {
                folder.setAlpha(startAlpha * FolderItemMorph.phase(1f - toPreview, 0.34f, 0.78f));
                return;
            }
            folder.setTranslationX(lerp(startX, target[0], toPreview));
            folder.setTranslationY(lerp(startY, target[1], toPreview));
            float uniform = Math.min(target[2], target[3]);
            folder.setScaleX(lerp(scaleX, uniform, toPreview));
            folder.setScaleY(lerp(scaleY, uniform, toPreview));
            float blend = Math.clamp((toPreview - 0.35f) / 0.65f, 0f, 1f);
            folder.setAlpha(startAlpha * (1f - blend));
            if (opening) preview.setVisibility(blend > 0f ? View.VISIBLE : View.INVISIBLE);
            preview.setAlpha(blend);
        });
        AnimatorSet result = new AnimatorSet();
        result.play(progress);
        result.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationStart(Animator animation) {
                if (full != null) full.attachBackdrop(folder);
                updateLabels(labels, labelProperty, 0L, opening);
                if (items == null) {
                    folder.setPivotX(0f);
                    folder.setPivotY(0f);
                }
                if (opening) {
                    scrim.setBackgroundColor(Color.BLACK);
                    scrim.setAlpha(0f);
                    folder.setAlpha(0f);
                } else if (items == null) {
                    folder.setTranslationX(startX);
                    folder.setTranslationY(startY);
                    preview.setAlpha(0f);
                    preview.setVisibility(View.VISIBLE);
                }
                icon.setVisibility(View.VISIBLE);
                if (items != null) {
                    preview.setVisibility(View.INVISIBLE);
                    items.start();
                    items.update(opening ? 0f : 1f, iconInLayer, 1f, 0f);
                }
            }

            @Override public void onAnimationEnd(Animator animation) {
                // Launcher's own listeners handle cancellation, removing the folder and scrim cleanup.
                folder.setPivotX(pivotX);
                folder.setPivotY(pivotY);
                folder.setTranslationX(translationX);
                folder.setTranslationY(translationY);
                folder.setScaleX(scaleX);
                folder.setScaleY(scaleY);
                folder.setAlpha(startAlpha);
                if (items != null) items.finish();
                for (LabelAlpha label : labels) labelProperty.setValue(label.track(), label.original());
                preview.setVisibility(opening ? View.INVISIBLE : View.VISIBLE);
                preview.setAlpha(1f);
            }
        });
        return result;
    }

    private static void fillTarget(float[] target, Rect panel, Rect icon, float scale, int left, int top,
            int width, int height) {
        target[0] = icon.left + panel.left * scale - left;
        target[1] = icon.top + panel.top * scale - top;
        target[2] = panel.width() * scale / width;
        target[3] = panel.height() * scale / height;
    }

    private static void updateLabels(List<LabelAlpha> labels, FloatProperty<Object> property,
            long elapsedMs, boolean opening) {
        for (int index = 0; index < labels.size(); index++) {
            LabelAlpha label = labels.get(index);
            // Pixel starts its text track 100 ms after the corresponding icon, staggered by 5 ms.
            int order = opening ? index : labels.size() - index - 1;
            int delay = (opening ? 100 : 0) + Math.min(order * 5, 50);
            float progress = FolderItemMorph.phase(elapsedMs, delay, delay + (opening ? 120 : 100));
            float eased = progress * progress * (3f - 2f * progress);
            property.setValue(label.track(), label.original() * (opening ? eased : 1f - eased));
        }
    }

    private record LabelAlpha(Object track, float original) {}

    private static float settleBounce(float elapsed, boolean opening) {
        float tail = FolderItemMorph.phase(elapsed, 0.65f, 1f);
        if (tail <= 0f || tail >= 1f) return 0f;
        float settle = 1f - tail;
        return (opening ? 0.042f : -0.026f) * (float) Math.sin(Math.PI * tail) * settle * settle;
    }

    private static float lerp(float from, float to, float time) {
        return from + (to - from) * time;
    }
}
