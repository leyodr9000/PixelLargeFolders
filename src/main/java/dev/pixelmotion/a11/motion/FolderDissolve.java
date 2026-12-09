package dev.pixelmotion.a11.motion;

import android.graphics.Point;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Replaces a desktop folder with its shortcuts through Launcher 907's model transaction. */
final class FolderDissolve {
    private static final int DESKTOP = -100;
    private static final String REASON = "Dissolve desktop folder";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Class<?> workspaceItem;
    private final Field itemId, container, spanX, spanY, workspace, inflater, model, suspended;
    private final Method contents, screenId, inflate, add, remove, map, iconBounds;
    private final FolderScatterAnimation.LabelAlpha labelAlpha;
    private final CompactFolderScatterSource compactSource;
    private final Method transaction, updateItemModel, updateItem, deleteFolder, reload;
    private final Class<?> completionType, transactionType;
    private final Object unit;
    private boolean pending;

    static FolderDissolve create(ClassLoader loader, Class<?> launcher, Class<?> writer, Class<?> item,
            Class<?> workspaceItem, Class<?> folderIcon, Method map) {
        try {
            return new FolderDissolve(loader, launcher, writer, item, workspaceItem, folderIcon, map);
        } catch (ReflectiveOperationException | RuntimeException error) {
            LargeFolders.report(error);
            return null;
        }
    }

    private FolderDissolve(ClassLoader loader, Class<?> launcher, Class<?> writer, Class<?> item,
            Class<?> workspaceItem, Class<?> folderIcon, Method map) throws ReflectiveOperationException {
        String prefix = "com.android.launcher3.";
        this.workspaceItem = workspaceItem;
        this.map = map;
        itemId = Motion.field(item, "id");
        container = Motion.field(item, "container");
        spanX = Motion.field(item, "spanX");
        spanY = Motion.field(item, "spanY");
        contents = Motion.method(Motion.load(prefix + "model.data.FolderInfo", loader), "getContents");
        workspace = Motion.field(launcher, "mWorkspace");
        inflater = Motion.field(launcher, "mItemInflater");
        model = Motion.field(writer, "model");
        suspended = Motion.field(writer, "isSuspended");
        screenId = Motion.method(workspace.getType(), "getScreenIdForPageIndex", int.class);
        remove = Motion.method(workspace.getType(), "removeWorkspaceItem", View.class);
        add = Motion.method(Motion.load(prefix + "WorkspaceLayoutManager", loader), "addInScreen",
                View.class, int.class, int.class, int.class, int.class, int.class, int.class);
        inflate = Motion.method(inflater.getType(), "inflateItem", item, ViewGroup.class, int.class);
        iconBounds = Motion.method(Motion.load(prefix + "BubbleTextView", loader), "getIconBounds", Rect.class);
        labelAlpha = new FolderScatterAnimation.LabelAlpha(iconBounds.getDeclaringClass());
        compactSource = new CompactFolderScatterSource(folderIcon, itemId);
        completionType = Motion.load("ta.e", loader);
        transactionType = Motion.load("ta.c", loader);
        unit = Motion.field(Motion.load("fa.i", loader), "a").get(null);
        transaction = Motion.method(writer, "scheduleTransaction", completionType, transactionType);
        updateItemModel = Motion.method(writer, "updateItemModel", item, int.class, int.class, int.class, int.class);
        var context = Motion.load(prefix + "model.TransactionContext", loader);
        updateItem = Motion.method(context, "updateItemInDatabase", item);
        deleteFolder = Motion.method(context, "deleteItemFromDatabase", item, String.class);
        reload = Motion.method(model.getType(), "forceReload", String.class);
    }

    void run(FrameLayout icon, LargeFolderPreview preview, ViewGroup page, View layer, Object launcher,
            Object writer, Rect footprint, List<Point> available, List<?> items) throws ReflectiveOperationException {
        if (pending) return;
        if (items.size() > available.size()) {
            message(icon, "此页空位不足，无法解散文件夹", "Not enough empty spaces on this page");
            return;
        }
        var desk = (ViewGroup) workspace.get(launcher);
        int index = desk.indexOfChild(page);
        if (items.isEmpty() || index < 0 || suspended.getBoolean(writer)) return;
        int screen = (int) screenId.invoke(desk, index);
        Object folder = icon.getTag();
        int folderId = itemId.getInt(folder);
        if (screen < 0 || !stillInFolder(items, folderId)) return;

        var location = new Rect();
        float scale = (float) map.invoke(layer, icon, location);
        if (scale <= 0f) return;
        Source source = preview == null ? compactSource.capture(icon, location, scale)
                : captureLargeSource(preview, layer, location, scale);
        if (source == null) return;
        available.sort(Comparator.comparingInt((Point p) -> distanceToFootprint(p, footprint))
                .thenComparingDouble(p -> Math.hypot(p.x + 0.5 - footprint.exactCenterX(),
                        p.y + 0.5 - footprint.exactCenterY())));
        var moves = new ArrayList<Move>(items.size());
        var flights = new ArrayList<FolderScatterAnimation.App>(items.size());
        Object itemInflater = inflater.get(launcher);
        for (int i = 0; i < items.size(); i++) {
            Object item = items.get(i);
            var view = (View) inflate.invoke(itemInflater, item, page, DESKTOP);
            if (view == null || view.getTag() != item) return;
            view.setVisibility(View.INVISIBLE);
            moves.add(new Move(item, available.get(i), view));
            flights.add(new FolderScatterAnimation.App(view, source.glyphs().get(itemId.getInt(item))));
        }
        var animation = new FolderScatterAnimation(layer, source, flights, map, iconBounds, labelAlpha);

        // Reserve the chosen cells using real workspace views while the model transaction runs.
        pending = true;
        try {
            animation.attach();
            remove.invoke(desk, icon);
            for (Move move : moves) {
                add.invoke(desk, move.view(), DESKTOP, screen, move.cell().x, move.cell().y, 1, 1);
                if (move.view().getParent() == null) throw new IllegalStateException("Workspace rejected folder shortcut");
            }
            var onComplete = callback(completionType, (proxy, method, args) -> {
                boolean committed = Boolean.TRUE.equals(args[0]);
                main.post(() -> {
                    pending = false;
                    if (committed) {
                        animation.start();
                        android.util.Log.i("PixelLauncherTools", "Dissolved folder into " + moves.size()
                                + " workspace cells on screen " + screen);
                    } else {
                        rollback(desk, icon, screen, footprint, moves, animation, writer, true);
                        message(icon, "解散失败，已保留文件夹", "Could not dissolve the folder");
                    }
                });
                return unit;
            });
            var block = callback(transactionType, (proxy, method, args) -> {
                Object context = args[0];
                if (!items.equals(contents.invoke(folder)) || !stillInFolder(items, folderId)) {
                    throw new IllegalStateException("Folder contents changed before dissolve");
                }
                for (Move move : moves) {
                    updateItemModel.invoke(writer, move.item(), DESKTOP, screen, move.cell().x, move.cell().y);
                    updateItem.invoke(context, move.item());
                }
                deleteFolder.invoke(context, folder, REASON);
                return unit;
            });
            transaction.invoke(writer, onComplete, block);
        } catch (ReflectiveOperationException | RuntimeException error) {
            pending = false;
            rollback(desk, icon, screen, footprint, moves, animation, writer, false);
            throw error;
        }
    }

    private Source captureLargeSource(LargeFolderPreview preview, View layer, Rect location, float scale)
            throws ReflectiveOperationException {
        var panel = new Rect();
        if (!preview.copyPanelBounds(panel)) return null;
        var glyphs = new HashMap<Integer, RectF>();
        for (View icon : preview.animationIcons()) {
            if (icon.isShown() && icon.getTag() != null) {
                var bounds = FolderItemMorph.drawableBounds(layer, icon, map, iconBounds);
                if (!bounds.isEmpty()) glyphs.put(itemId.getInt(icon.getTag()), bounds);
            }
        }
        return new Source(inLayer(location, scale, panel.left, panel.top, panel.right, panel.bottom),
                preview.backgroundColor(), preview.panelRadius() * scale, null, glyphs);
    }

    static RectF inLayer(Rect location, float scale, float left, float top, float right, float bottom) {
        return new RectF(location.left + left * scale, location.top + top * scale,
                location.left + right * scale, location.top + bottom * scale);
    }

    private boolean stillInFolder(List<?> items, int id) throws IllegalAccessException {
        for (Object item : items) {
            if (!workspaceItem.isInstance(item) || container.getInt(item) != id
                    || spanX.getInt(item) != 1 || spanY.getInt(item) != 1) return false;
        }
        return true;
    }

    private Object callback(Class<?> type, InvocationHandler action) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) ->
                switch (method.getName()) {
                    case "invoke" -> action.invoke(proxy, method, args);
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> REASON;
                });
    }

    private void rollback(ViewGroup desk, View folder, int screen, Rect footprint, List<Move> moves,
            FolderScatterAnimation animation, Object writer, boolean reloadModel) {
        try {
            for (Move move : moves) {
                if (move.view().getParent() != null) remove.invoke(desk, move.view());
            }
            if (folder.getParent() == null && desk.isAttachedToWindow()) {
                add.invoke(desk, folder, DESKTOP, screen, footprint.left, footprint.top,
                        footprint.width(), footprint.height());
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            LargeFolders.report(error);
            reloadModel = true;
        } finally {
            animation.finish();
        }
        if (reloadModel) {
            try {
                reload.invoke(model.get(writer), REASON + " failed");
            } catch (ReflectiveOperationException | RuntimeException error) {
                LargeFolders.report(error);
            }
        }
    }

    private static int distanceToFootprint(Point p, Rect footprint) {
        int dx = p.x - Math.clamp(p.x, footprint.left, footprint.right - 1);
        int dy = p.y - Math.clamp(p.y, footprint.top, footprint.bottom - 1);
        return dx * dx + dy * dy;
    }

    private static void message(View view, String chinese, String english) {
        Toast.makeText(view.getContext(), LargeFolders.label(view, chinese, english), Toast.LENGTH_SHORT).show();
    }

    private record Move(Object item, Point cell, View view) {}

    record Source(RectF panel, int color, float radius, Bitmap background, Map<Integer, RectF> glyphs) {}
}
