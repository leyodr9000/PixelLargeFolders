package dev.pixelmotion.a11.motion;

import android.app.Application;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import dev.pixelos.controls.StandaloneLauncherOptions;
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderOpenStyle;
import java.util.List;
import java.util.WeakHashMap;

/** Full-screen presentation for Pixel's existing folder, pages and workspace items. */
final class LargeFolderFullscreen {
    private static final String LAUNCHER = "com.android.launcher3.";
    private static final WeakHashMap<View, Session> OPEN = new WeakHashMap<>();

    private LargeFolderFullscreen() {}

    static Session forFolder(View folder) {
        return OPEN.get(folder);
    }

    static void install(ClassLoader loader, Application app) throws ReflectiveOperationException {
        var folderType = Motion.load(LAUNCHER + "folder.Folder", loader);
        var icon = Motion.field(folderType, "mFolderIcon");
        var activity = Motion.field(folderType, "mActivityContext");
        var dragLayer = Motion.method(activity.getType(), "getDragLayer");
        var activeDrag = Motion.field(folderType, "mIsDragInProgress");
        var background = Motion.field(folderType, "mBackground");
        var footer = Motion.field(folderType, "mFooter");
        var name = Motion.field(folderType, "mFolderName");
        var getFolderHeight = Motion.method(folderType, "getFolderHeight");
        var footerHeight = Motion.method(folderType, "getFooterHeight");
        var getDeviceProfile = Motion.method(activity.getType(), "getDeviceProfile");
        var folderProfile = Motion.field(getDeviceProfile.getReturnType(), "mFolderProfile");
        var cellWidth = Motion.field(folderProfile.getType(), "cellWidthPx");
        var mapToLayer = Motion.method(dragLayer.getReturnType(), "getDescendantRectRelativeToSelf",
                View.class, Rect.class);
        var launcher = Motion.load(LAUNCHER + "Launcher", loader);
        var workspace = Motion.field(launcher, "mWorkspace");
        var hotseat = Motion.field(launcher, "mHotseat");
        var placing = new ThreadLocal<Session>();
        var opening = Motion.method(folderType, "animateOpen", int.class, List.class);
        var close = Motion.method(folderType, "closeComplete", boolean.class);
        var detach = Motion.method(folderType, "onDetachedFromWindow");
        var openWidth = Motion.method(folderType, "getFolderWidth");
        var contentWidth = Motion.method(folderType, "getContentAreaWidth");
        var contentHeight = Motion.method(folderType, "getContentAreaHeight");
        var bbox = Motion.method(launcher, "getFolderBoundingBox");
        var position = Motion.method(launcher, "updateOpenFolderPosition", int[].class, Rect.class, int.class,
                int.class);

        var nameTask = Motion.load(LAUNCHER + "folder.Folder$$ExternalSyntheticLambda19", loader);
        var nameTaskKind = Motion.field(nameTask, "c");
        var nameTaskFolder = Motion.field(nameTask, "e");
        LauncherHooks.hook(Motion.method(nameTask, "run"), new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                // Pixel posts case 4 to hide a footer title measured too narrow.
                // Our title lives at the top and must remain editable.
                if (nameTaskKind.getInt(call.thisObject) == 4
                        && OPEN.containsKey(nameTaskFolder.get(call.thisObject))) call.setResult(null);
            }
        });
        var labels = new FolderLabels(loader);
        var readingOrder = Motion.method(folderType, "getIconsInReadingOrder");
        hookItemScale(loader, labels);
        hookEmptySpaceTap(loader, folderType, activeDrag);
        LauncherHooks.hook(opening, new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                View folder = (View) call.thisObject;
                var folderIcon = (FrameLayout) icon.get(folder);
                if (folderIcon == null || LargeFolders.preview(folderIcon) == null
                        || OPEN.containsKey(folder)) return;
                var style = StandaloneLauncherOptions.largeFolderOpenStyleForLauncher(app);
                Object controller = activity.get(folder);
                if (!launcher.isInstance(controller)) return;
                View layer = (View) dragLayer.invoke(controller);
                Rect bounds = safeBounds(layer);
                if (bounds.width() < dp(folder, 240) || bounds.height() < dp(folder, 320)) return;
                Rect anchor = new Rect();
                mapToLayer.invoke(layer, folderIcon, anchor);
                int nativeCell = cellWidth.getInt(folderProfile.get(getDeviceProfile.invoke(controller)));
                var session = new Session(bounds, style, folder, anchor.centerY(), nativeCell,
                        (View) footer.get(folder),
                        (GradientDrawable) background.get(folder), (View) workspace.get(controller),
                        (View) hotseat.get(controller));
                OPEN.put(folder, session);
                placing.set(session);
                call.setObjectExtra("session", session);
                session.placeTitleFirst((ViewGroup) folder);
                session.styleTitle((TextView) name.get(folder));
            }

            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (!(call.getObjectExtra("session") instanceof Session session)) return;
                placing.remove();
                View folder = (View) call.thisObject;
                if (call.hasThrowable() || !folder.isAttachedToWindow()) {
                    finish(folder, session);
                    return;
                }
                session.styleTitle((TextView) name.get(folder));
                for (Object child : (List<?>) readingOrder.invoke(folder)) labels.apply(child, session);
            }
        });
        LauncherHooks.hook(openWidth, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                Session session = OPEN.get(call.thisObject);
                if (session == null || call.hasThrowable()) return;
                View folder = (View) call.thisObject;
                if (!session.positioned) {
                    int width = Math.min(session.safe.width(), Math.max((int) call.getResult(),
                            session.cellWidth * 3 + folder.getPaddingLeft() + folder.getPaddingRight()));
                    int height = Math.min(session.safe.height(), (int) getFolderHeight.invoke(folder));
                    int left = session.safe.centerX() - width / 2;
                    int top = Math.clamp(session.anchorY - height / 2, session.safe.top,
                            session.safe.bottom - height);
                    session.bounds.set(left, top, left + width, top + height);
                    session.positioned = true;
                }
                call.setResult(session.bounds.width());
            }
        });
        LauncherHooks.hook(contentWidth, new LauncherHooks.Callback() {
            @Override protected void after(Call call) {
                Session session = OPEN.get(call.thisObject);
                if (session == null || call.hasThrowable()) return;
                View folder = (View) call.thisObject;
                call.setResult(Math.max(1, session.bounds.width() - folder.getPaddingLeft() - folder.getPaddingRight()));
            }
        });
        LauncherHooks.hook(contentHeight, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                Session session = OPEN.get(call.thisObject);
                if (session == null || call.hasThrowable()) return;
                View folder = (View) call.thisObject;
                int height = session.safe.height() - folder.getPaddingTop() - folder.getPaddingBottom()
                        - (int) footerHeight.invoke(folder);
                call.setResult(Math.max(1, Math.min(height, (int) call.getResult())));
            }
        });
        LauncherHooks.hook(bbox, new LauncherHooks.Callback() {
            @Override protected void before(Call call) {
                var session = placing.get();
                if (session != null) call.setResult(new Rect(session.safe));
            }
        });
        LauncherHooks.hook(position, new LauncherHooks.Callback() {
            @Override protected void before(Call call) {
                var session = placing.get();
                if (session == null) return;
                int[] topLeft = (int[]) call.args[0];
                topLeft[0] = session.bounds.left;
                topLeft[1] = session.bounds.top;
                call.setResult(null);
            }
        });
        var cleanup = new LauncherHooks.Callback() {
            @Override protected void after(Call call) {
                View folder = (View) call.thisObject;
                Session session = OPEN.get(folder);
                if (session != null) finish(folder, session);
            }
        };
        LauncherHooks.hook(close, cleanup);
        LauncherHooks.hook(detach, cleanup);
    }

    private static void hookEmptySpaceTap(ClassLoader loader, Class<?> folderType, java.lang.reflect.Field activeDrag)
            throws ReflectiveOperationException {
        var paged = Motion.load(LAUNCHER + "folder.FolderPagedView", loader);
        var pageFolder = Motion.field(paged, "mFolder");
        var folderState = Motion.field(folderType, "mState");
        var close = Motion.method(Motion.load(LAUNCHER + "AbstractFloatingView", loader), "close", boolean.class);
        var handler = new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (call.hasThrowable()) return;
                var receiver = call.thisObject;
                if (!folderType.isInstance(receiver) && !paged.isInstance(receiver)) return;
                View folder = (View) (paged.isInstance(receiver) ? pageFolder.get(receiver) : receiver);
                Session session = OPEN.get(folder);
                if (session == null || folderState.getInt(folder) != 2 || activeDrag.getBoolean(folder)) return;
                MotionEvent event = (MotionEvent) call.args[0];
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN -> {
                        session.tap = new EmptyTap(event.getRawX(), event.getRawY(), event.getDownTime());
                        call.setResult(true);
                    }
                    case MotionEvent.ACTION_MOVE -> {
                        if (session.tap != null && !session.tap.inSlop(folder, event)) session.tap = null;
                    }
                    case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> session.tap = null;
                    case MotionEvent.ACTION_UP -> {
                        var tap = session.tap;
                        session.tap = null;
                        if (tap == null || !tap.inSlop(folder, event)
                                || event.getEventTime() - tap.time() >= ViewConfiguration.getLongPressTimeout()) return;
                        folder.post(() -> {
                            try {
                                if (OPEN.get(folder) == session && folderState.getInt(folder) == 2) {
                                    close.invoke(folder, true);
                                }
                            } catch (ReflectiveOperationException error) {
                                LargeFolders.report(error);
                            }
                        });
                        call.setResult(true);
                    }
                }
            }
        };
        LauncherHooks.hook(Motion.method(folderType, "onTouchEvent", MotionEvent.class), handler);
        LauncherHooks.hook(Motion.method(paged.getSuperclass(), "onTouchEvent", MotionEvent.class), handler);
    }

    private record EmptyTap(float x, float y, long time) {
        boolean inSlop(View folder, MotionEvent event) {
            int slop = ViewConfiguration.get(folder.getContext()).getScaledTouchSlop();
            return event.getDownTime() == time && Math.hypot(event.getRawX() - x, event.getRawY() - y) <= slop;
        }
    }

    private static void hookItemScale(ClassLoader loader, FolderLabels labels) throws ReflectiveOperationException {
        var paged = Motion.load(LAUNCHER + "folder.FolderPagedView", loader);
        var folder = Motion.field(paged, "mFolder");
        var bubble = Motion.load(LAUNCHER + "BubbleTextView", loader);
        var iconSize = Motion.field(bubble, "mIconSize");
        var drawable = Motion.field(bubble, "mIcon");
        var setIcon = Motion.method(bubble, "setIcon", drawable.getType());
        var viewSizes = new WeakHashMap<View, Integer>();
        var create = Motion.method(paged, "createNewView", Motion.load(LAUNCHER + "model.data.ItemInfo", loader));
        LauncherHooks.hook(create, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (call.hasThrowable() || !bubble.isInstance(call.getResult())) return;
                View icon = (View) call.getResult();
                int stock = viewSizes.computeIfAbsent(icon, v -> {
                    try {
                        return iconSize.getInt(v);
                    } catch (IllegalAccessException error) {
                        throw new IllegalStateException(error);
                    }
                });
                var session = OPEN.get(folder.get(call.thisObject));
                if (session != null) labels.apply(icon, session);
                int next = session == null ? stock : Math.round(stock * session.style.iconScale() / 100f);
                if (next == iconSize.getInt(icon)) return;
                Object iconDrawable = drawable.get(icon);
                if (!(iconDrawable instanceof Drawable)) return;
                iconSize.setInt(icon, next);
                setIcon.invoke(icon, iconDrawable);
            }
        });
    }

    private static Rect safeBounds(View layer) {
        var insets = layer.getRootWindowInsets();
        var system = insets == null ? android.graphics.Insets.NONE
                : insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        int margin = dp(layer, 8);
        return new Rect(system.left + margin, system.top + margin, layer.getWidth() - system.right - margin,
                layer.getHeight() - system.bottom - margin);
    }

    private static void finish(View folder, Session session) {
        OPEN.remove(folder);
        session.background.setColor(session.originalColor);
        session.background.setCornerRadius(session.originalRadius);
        session.restoreDesktopAlpha();
        session.restoreTitle((ViewGroup) folder);
        session.restoreAppearance(folder);
    }

    private static int dp(View view, int value) {
        return Math.round(value * view.getResources().getDisplayMetrics().density);
    }

    private static final class FolderLabels {
        private final Class<?> bubble;
        private final Field title;
        private final Field textAlpha;
        private final Field baseColor;
        private final Field baseColors;
        private final Field alphaValue;
        private final Method updateAlpha;
        private final Method target;

        FolderLabels(ClassLoader loader) throws ReflectiveOperationException {
            bubble = Motion.load(LAUNCHER + "BubbleTextView", loader);
            var item = Motion.load(LAUNCHER + "model.data.ItemInfo", loader);
            title = Motion.field(item, "title");
            target = Motion.method(item, "getTargetComponent");
            textAlpha = Motion.field(bubble, "mTextAlpha");
            baseColor = Motion.field(bubble, "mTextColor");
            baseColors = Motion.field(bubble, "mTextColorStateList");
            alphaValue = Motion.field(textAlpha.getType(), "value");
            updateAlpha = Motion.method(textAlpha.getType(), "updateValue", float.class);
        }

        void apply(Object view, Session session) throws ReflectiveOperationException {
            if (!bubble.isInstance(view)) return;
            TextView text = (TextView) view;
            Object alpha = textAlpha.get(text);
            if (alpha != null && !session.labels.containsKey(text)) {
                float original = 1f;
                var colors = (ColorStateList) baseColors.get(text);
                if (colors == null) colors = ColorStateList.valueOf(baseColor.getInt(text));
                session.labels.put(text, new LabelStyle(colors, text.getCompoundDrawablePadding(), () -> {
                    try {
                        updateAlpha.invoke(alpha, original);
                    } catch (ReflectiveOperationException error) {
                        LargeFolders.report(error);
                    }
                }));
                updateAlpha.invoke(alpha, 1f);
            }
            text.setTextColor(session.textColor);
            text.setCompoundDrawablePadding(dp(text, 5));
            if (TextUtils.getTrimmedLength(text.getText()) != 0 || !title.getDeclaringClass().isInstance(text.getTag())) return;
            CharSequence name = (CharSequence) title.get(text.getTag());
            if (TextUtils.isEmpty(name) || TextUtils.getTrimmedLength(name) == 0) {
                if (target.invoke(text.getTag()) instanceof ComponentName component) {
                    var pm = text.getContext().getPackageManager();
                    try {
                        name = pm.getActivityInfo(component, 0).loadLabel(pm);
                    } catch (PackageManager.NameNotFoundException ignored) {
                        name = text.getContentDescription();
                    }
                } else {
                    name = text.getContentDescription();
                }
            }
            if (!TextUtils.isEmpty(name)) text.setText(name);
        }
    }

    private record LabelStyle(ColorStateList colors, int iconPadding, Runnable restoreAlpha) {
        void restore(TextView label) {
            label.setTextColor(colors);
            label.setCompoundDrawablePadding(iconPadding);
            restoreAlpha.run();
        }
    }

    static final class Session {
        final Rect bounds;
        final Rect safe;
        final LargeFolderOpenStyle style;
        final int anchorY;
        final int cellWidth;
        final View footer;
        final GradientDrawable background;
        final float originalRadius;
        final ColorStateList originalColor;
        final View workspace;
        final View hotseat;
        final float workspaceAlpha;
        final float hotseatAlpha;
        final int textColor;
        final int paddingBottom;
        final boolean relativePadding;
        final WeakHashMap<TextView, LabelStyle> labels = new WeakHashMap<>();
        EmptyTap tap;
        int footerIndex = -1;
        boolean positioned;

        Session(Rect safe, LargeFolderOpenStyle style, View folder, int anchorY, int cellWidth, View footer,
                GradientDrawable background, View workspace, View hotseat) {
            this.safe = safe;
            bounds = new Rect(safe);
            this.anchorY = anchorY;
            this.cellWidth = cellWidth;
            this.footer = footer;
            this.style = style;
            this.background = background;
            this.workspace = workspace;
            this.hotseat = hotseat;
            workspaceAlpha = workspace.getAlpha();
            hotseatAlpha = hotseat.getAlpha();
            originalRadius = background.getCornerRadius();
            originalColor = background.getColor();
            boolean dark = (folder.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            textColor = dark ? 0xFFF5F6FA : 0xFF191D23;
            background.setColor(dark ? 0xD221242C : 0xD2F1F3F8);
            background.setCornerRadius(dp(folder, style.cornerDp()));
            paddingBottom = folder.getPaddingBottom();
            relativePadding = folder.isPaddingRelative();
            setBottomPadding(folder, Math.max(paddingBottom, dp(folder, 18)));
        }

        void setBottomPadding(View folder, int bottom) {
            if (relativePadding) {
                folder.setPaddingRelative(folder.getPaddingStart(), folder.getPaddingTop(), folder.getPaddingEnd(), bottom);
            } else {
                folder.setPadding(folder.getPaddingLeft(), folder.getPaddingTop(), folder.getPaddingRight(), bottom);
            }
        }

        void restoreAppearance(View folder) {
            setBottomPadding(folder, paddingBottom);
            labels.forEach((label, style) -> style.restore(label));
            labels.clear();
        }

        void revealLabels(View folder) {
            // Pixel's footer offset assumes the footer is below the folder grid.
            footer.setTranslationY(0f);
            footer.setAlpha(1f);
            restoreTextAlpha(folder);
        }

        private void restoreTextAlpha(View view) {
            if (view instanceof TextView text) {
                text.setAlpha(1f);
                try {
                    Class<?> bubble = Motion.load(LAUNCHER + "BubbleTextView", view.getClass().getClassLoader());
                    if (bubble.isInstance(view)) {
                        Object alpha = Motion.field(bubble, "mTextAlpha").get(view);
                        Motion.method(alpha.getClass(), "updateValue", float.class).invoke(alpha, 1f);
                        Object track = Motion.method(bubble, "getFloatingViewTextAlpha").invoke(view);
                        @SuppressWarnings("unchecked")
                        var property = (android.util.FloatProperty<Object>) Motion.field(
                                Motion.load(LAUNCHER + "util.MultiPropertyFactory", view.getClass().getClassLoader()),
                                "MULTI_PROPERTY_VALUE").get(null);
                        property.setValue(track, 1f);
                        if (android.text.TextUtils.isEmpty(text.getText()) && text.getTag() != null) {
                            var item = Motion.load(LAUNCHER + "model.data.ItemInfo", view.getClass().getClassLoader());
                            if (item.isInstance(text.getTag())) text.setText((CharSequence) Motion.field(item, "title").get(text.getTag()));
                        }
                    }
                } catch (ReflectiveOperationException error) { LargeFolders.report(error); }
            }
            if (view instanceof ViewGroup group) {
                for (int i = 0; i < group.getChildCount(); i++) restoreTextAlpha(group.getChildAt(i));
            }
        }

        void styleTitle(TextView title) {
            footer.setTranslationY(0f);
            footer.setAlpha(1f);
            footer.setVisibility(View.VISIBLE);
            title.setAlpha(1f);
            title.setVisibility(View.VISIBLE);
            title.setHint(LargeFolders.label(title, "未命名文件夹", "Unnamed folder"));
            title.setHintTextColor((textColor & 0x00FFFFFF) | 0x99000000);
            var titleLayout = title.getLayoutParams();
            titleLayout.width = ViewGroup.LayoutParams.MATCH_PARENT;
            title.setLayoutParams(titleLayout);
            labels.putIfAbsent(title, new LabelStyle(title.getTextColors(), title.getCompoundDrawablePadding(), () -> {}));
            title.setTextColor(textColor);
        }

        void placeTitleFirst(ViewGroup folder) {
            footerIndex = folder.indexOfChild(footer);
            if (footerIndex <= 0) return;
            folder.removeView(footer);
            folder.addView(footer, 0);
        }

        void restoreTitle(ViewGroup folder) {
            if (footerIndex <= 0 || footer.getParent() != folder) return;
            folder.removeView(footer);
            folder.addView(footer, Math.min(footerIndex, folder.getChildCount()));
        }

        void desktopAlpha(float fraction) {
            workspace.setAlpha(workspaceAlpha * fraction);
            hotseat.setAlpha(hotseatAlpha * fraction);
        }

        void restoreDesktopAlpha() {
            desktopAlpha(1f);

        }
    }
}
