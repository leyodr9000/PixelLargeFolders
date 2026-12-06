package dev.pixelmotion.a11.motion;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.Objects;

/** Resolves large-folder app return targets without changing Quickstep's gesture lifecycle. */
final class FolderAppReturn {
    private static final String LAUNCHER = "com.android.launcher3.";
    private static final String TAG = "PixelLauncherTools";
    private static final long SOURCE_MAX_AGE_MS = 10 * 60 * 1000L;
    private static LaunchSource lastSource;

    private FolderAppReturn() {}

    static void recordLaunch(FrameLayout host, Object shortcut) {
        lastSource = new LaunchSource(new WeakReference<>(host), shortcut, SystemClock.uptimeMillis());
    }

    static void install(ClassLoader loader) throws ReflectiveOperationException {
        var launcher = Motion.load(LAUNCHER + "Launcher", loader);
        var cookie = Motion.load(LAUNCHER + "util.StableViewInfo", loader);
        var item = Motion.load(LAUNCHER + "model.data.ItemInfo", loader);
        var folderIcon = Motion.load(LAUNCHER + "folder.FolderIcon", loader);
        var bubble = Motion.load(LAUNCHER + "BubbleTextView", loader);
        var folderId = Motion.field(cookie, "containerId");
        var cookieMatches = Motion.method(cookie, "matches", item);
        var itemId = Motion.field(item, "id");
        var itemContainer = Motion.field(item, "container");
        var user = Motion.field(item, "user");
        var packageName = Motion.method(item, "getTargetPackage");
        var glyph = Motion.field(bubble, "mIcon");
        var bitmapInfo = Motion.field(glyph.getType(), "bitmapInfo");
        var lowRes = Motion.method(bitmapInfo.getType(), "isLowRes");
        var findFolder = Motion.method(launcher, "findFolderIcon", int.class);
        var lookup = Motion.method(launcher, "getFirstHomeElementForAppClose", cookie, String.class, UserHandle.class);
        LauncherHooks.hook(lookup, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (call.hasThrowable()) return;
                Object nativeTarget = call.getResult();
                Object launchCookie = call.args[0];
                int container = launchCookie == null ? -1 : folderId.getInt(launchCookie);
                var source = lastSource;
                FrameLayout clickedHost = source == null ? null : source.host().get();
                boolean clicked = clickedHost != null && launchCookie == null
                        && clickedHost.getContext().getApplicationContext()
                        == ((Context) call.thisObject).getApplicationContext()
                        && SystemClock.uptimeMillis() - source.time() <= SOURCE_MAX_AGE_MS
                        && call.args[1] != null && call.args[1].equals(packageName.invoke(source.item()))
                        && Objects.equals(call.args[2], user.get(source.item()));
                if (nativeTarget != null && !folderIcon.isInstance(nativeTarget) && !clicked) return;

                FrameLayout host = folderIcon.isInstance(nativeTarget) ? (FrameLayout) nativeTarget : null;
                if (container >= 0) {
                    var owner = (FrameLayout) findFolder.invoke(call.thisObject, container);
                    if (owner != null && LargeFolders.preview(owner) != null) host = owner;
                } else if (clicked) {
                    host = clickedHost;
                }
                var preview = host == null ? null : LargeFolders.preview(host);
                if (preview == null) return;

                View match = null;
                if (host.getVisibility() == View.VISIBLE && preview.getVisibility() == View.VISIBLE) {
                    for (View icon : preview.directIcons()) {
                        Object shortcut = icon.getTag();
                        if (!bubble.isInstance(icon) || !item.isInstance(shortcut)
                                || !Objects.equals(call.args[2], user.get(shortcut))) continue;
                        if (container >= 0) {
                            if (!(boolean) cookieMatches.invoke(launchCookie, shortcut)) continue;
                        } else if (clicked) {
                            if (itemId.getInt(shortcut) != itemId.getInt(source.item())
                                    || itemContainer.getInt(shortcut) != itemContainer.getInt(source.item())) continue;
                        } else if (call.args[1] == null || !call.args[1].equals(packageName.invoke(shortcut))) {
                            continue;
                        }
                        if (match != null) {
                            match = null;
                            break;
                        }
                        match = icon;
                    }
                }
                if (match != null && hasOnScreenBounds(match)) {
                    Object icon = glyph.get(match);
                    Object bitmap = icon == null ? null : bitmapInfo.get(icon);
                    if (bitmap != null && !(boolean) lowRes.invoke(bitmap)) {
                        call.setResult(match);
                        Log.i(TAG, "Large folder return target: " + (clicked ? "recorded launch" : "native lookup"));
                        return;
                    }
                }
                if (nativeTarget == null || folderIcon.isInstance(nativeTarget)) call.setResult(null);
                Log.i(TAG, "Large folder return target unavailable: " + (match == null ? "no matching cell" : "cell not ready"));
            }
        });
    }

    static void installHandoff(ClassLoader loader) throws ReflectiveOperationException {
        var factory = Motion.load("com.android.quickstep.LauncherSwipeHandlerV2$3", loader);
        var target = Motion.field(factory, "val$workspaceView");
        var floatingIcon = Motion.field(factory, "val$floatingIconView");
        var windowAlpha = Motion.method(Motion.load("com.android.quickstep.SwipeUpAnimationLogic$HomeAnimationFactory",
                loader), "getWindowAlpha", float.class);
        var update = Motion.method(factory, "update", RectF.class, float.class, float.class, int.class);
        LauncherHooks.hook(windowAlpha, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (!call.hasThrowable() && factory.isInstance(call.thisObject)
                        && isPreviewTarget(target.get(call.thisObject))
                        && floatingIcon.get(call.thisObject) instanceof View floating && floating.isLaidOut()) {
                    call.setResult(1f - iconMix((float) call.args[0]));
                }
            }
        });
        LauncherHooks.hook(update, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (!call.hasThrowable() && isPreviewTarget(target.get(call.thisObject))
                        && floatingIcon.get(call.thisObject) instanceof View floating && floating.isLaidOut()) {
                    floating.setAlpha(iconMix((float) call.args[1]));
                }
            }
        });
    }

    private static boolean isPreviewTarget(Object candidate) {
        return candidate instanceof View view && view.getParent() instanceof LargeFolderPreview;
    }

    private static float iconMix(float progress) {
        float fraction = Math.clamp((progress - 0.35f) / 0.45f, 0f, 1f);
        return fraction * fraction * (3f - 2f * fraction);
    }

    private static boolean hasOnScreenBounds(View icon) {
        if (!icon.isAttachedToWindow() || !icon.isLaidOut() || icon.getWidth() <= 0 || icon.getHeight() <= 0
                || icon.getVisibility() != View.VISIBLE) return false;
        // Quickstep can resolve the target while the Launcher window is still hidden.
        int[] position = new int[2];
        int[] rootPosition = new int[2];
        icon.getLocationOnScreen(position);
        View root = icon.getRootView();
        root.getLocationOnScreen(rootPosition);
        var rootBounds = new RectF(rootPosition[0], rootPosition[1], rootPosition[0] + root.getWidth(),
                rootPosition[1] + root.getHeight());
        return rootBounds.contains(position[0] + icon.getWidth() / 2f, position[1] + icon.getHeight() / 2f);
    }

    private record LaunchSource(WeakReference<FrameLayout> host, Object item, long time) {}
}
