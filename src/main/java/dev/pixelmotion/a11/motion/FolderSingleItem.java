package dev.pixelmotion.a11.motion;

import android.view.View;
import java.util.List;

/** Keeps the last app in a large folder a normal single-cell workspace icon. */
final class FolderSingleItem {
    private static final ThreadLocal<Replacement> REPLACEMENT = new ThreadLocal<>();

    private FolderSingleItem() {}

    static void install(ClassLoader loader) throws ReflectiveOperationException {
        var folder = Motion.load("com.android.launcher3.folder.Folder", loader);
        var completion = Motion.load("com.android.launcher3.folder.LauncherDelegate$1", loader);
        var item = Motion.load("com.android.launcher3.model.data.ItemInfo", loader);
        var workspaceItem = Motion.load("com.android.launcher3.model.data.WorkspaceItemInfo", loader);
        var info = Motion.field(folder, "mInfo");
        var contents = Motion.field(info.getType(), "contents");
        var callbackFolder = Motion.field(completion, "val$folder");
        var spanX = Motion.field(item, "spanX");
        var spanY = Motion.field(item, "spanY");
        var container = Motion.field(item, "container");
        var layoutManager = Motion.load("com.android.launcher3.WorkspaceLayoutManager", loader);
        var bind = Motion.method(layoutManager, "addInScreenFromBind", View.class, item);
        var params = Motion.load("com.android.launcher3.celllayout.CellLayoutLayoutParams", loader);
        var horizontalSpan = Motion.field(params, "cellHSpan");
        var verticalSpan = Motion.field(params, "cellVSpan");
        var temporary = Motion.field(params, "useTmpCoords");
        var locked = Motion.field(params, "isLockedToGrid");

        // This callback runs after the optional preview animation. Hooking only the
        // delegate entry would leave a gap before the actual model/view replacement.
        LauncherHooks.hook(Motion.method(completion, "run"), new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                Object owner = callbackFolder.get(call.thisObject);
                Object folderInfo = info.get(owner);
                if (container.getInt(folderInfo) != -100
                        || (spanX.getInt(folderInfo) <= 1 && spanY.getInt(folderInfo) <= 1)) return;
                Object entries = contents.get(folderInfo);
                if (!(entries instanceof List<?> items) || items.size() != 1
                        || !workspaceItem.isInstance(items.get(0))) return;
                Object finalItem = items.get(0);
                Replacement previous = REPLACEMENT.get();
                call.setObjectExtra("singleItemScope", new Scope(previous));
                spanX.setInt(finalItem, 1);
                spanY.setInt(finalItem, 1);
                REPLACEMENT.set(new Replacement(folderInfo, finalItem));
                // Leave the folder dimensions intact until native removeItem has
                // cleared every cell occupied by the original large folder.
            }

            @Override protected void after(Call call) {
                if (!(call.getObjectExtra("singleItemScope") instanceof Scope scope)) return;
                if (scope.previous() == null) REPLACEMENT.remove();
                else REPLACEMENT.set(scope.previous());
            }
        });

        LauncherHooks.hook(bind, new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                Replacement current = REPLACEMENT.get();
                if (current == null || call.args[1] != current.folderInfo()
                        || !(call.args[0] instanceof View view) || view.getTag() != current.finalItem()) return;
                // Pixel 907 passes FolderInfo, not finalItem, to addInScreenFromBind.
                // Its spans therefore control the new view even though its tag is the app.
                int oldX = spanX.getInt(current.folderInfo());
                int oldY = spanY.getInt(current.folderInfo());
                Object layout = view.getLayoutParams();
                if (params.isInstance(layout)) {
                    horizontalSpan.setInt(layout, 1);
                    verticalSpan.setInt(layout, 1);
                    temporary.setBoolean(layout, false);
                    locked.setBoolean(layout, true);
                }
                call.setObjectExtra("folderSpan", new int[]{oldX, oldY});
                spanX.setInt(current.folderInfo(), 1);
                spanY.setInt(current.folderInfo(), 1);
            }

            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (!(call.getObjectExtra("folderSpan") instanceof int[] original)) return;
                // FolderInfo is already removed, but keep its old identity for native
                // listeners/stats. Only the placed app and its layout remain 1x1.
                spanX.setInt(call.args[1], original[0]);
                spanY.setInt(call.args[1], original[1]);
            }
        });
    }

    private record Replacement(Object folderInfo, Object finalItem) {}
    private record Scope(Replacement previous) {}
}
