package dev.pixelmotion.a11.motion;

import android.util.Log;
import android.view.View;
import java.util.List;

/** Keeps the last app in a large folder a normal single-cell workspace icon. */
final class FolderSingleItem {
    private static final ThreadLocal<Object> REPLACEMENT = new ThreadLocal<>();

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
        var cellLayout = Motion.load("com.android.launcher3.CellLayout", loader);
        var params = Motion.load("com.android.launcher3.celllayout.CellLayoutLayoutParams", loader);
        var add = Motion.method(cellLayout, "addViewToCellLayout", View.class, int.class, params, boolean.class);
        var cellX = Motion.field(params, "mCellX");
        var cellY = Motion.field(params, "mCellY");
        var tmpX = Motion.field(params, "mTmpCellX");
        var tmpY = Motion.field(params, "mTmpCellY");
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
                Object previous = REPLACEMENT.get();
                call.setObjectExtra("singleItemScope", new Scope(previous));
                spanX.setInt(finalItem, 1);
                spanY.setInt(finalItem, 1);
                REPLACEMENT.set(finalItem);
                // Leave the folder dimensions intact until native removeItem has
                // cleared every cell occupied by the original large folder.
            }

            @Override protected void after(Call call) {
                if (!(call.getObjectExtra("singleItemScope") instanceof Scope scope)) return;
                if (scope.previous() == null) REPLACEMENT.remove();
                else REPLACEMENT.set(scope.previous());
            }
        });

        LauncherHooks.hook(add, new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                Object finalItem = REPLACEMENT.get();
                View view = (View) call.args[0];
                if (finalItem == null || view.getTag() != finalItem) return;
                Object layout = call.args[2];
                // The bind helper has already mapped the original folder anchor to this
                // page. Normalize the actual params before CellLayout marks occupancy.
                horizontalSpan.setInt(layout, 1);
                verticalSpan.setInt(layout, 1);
                temporary.setBoolean(layout, false);
                locked.setBoolean(layout, true);
                int x = cellX.getInt(layout);
                int y = cellY.getInt(layout);
                tmpX.setInt(layout, x);
                tmpY.setInt(layout, y);
                call.setObjectExtra("finalAppCell", "(" + x + ", " + y + ")");
            }

            @Override protected void after(Call call) {
                if (call.getObjectExtra("finalAppCell") instanceof String cell) {
                    Log.i("PixelLauncherTools", "Final folder app 1x1 at " + cell
                            + (Boolean.TRUE.equals(call.getResult()) ? " added" : " rejected"));
                }
            }
        });
    }

    private record Scope(Object previous) {}
}
