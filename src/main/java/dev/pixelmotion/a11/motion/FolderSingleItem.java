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
                        || !(call.args[0] instanceof View view)) return;
                // The database move has already assigned the final app's workspace
                // position. Bind that actual app, never the removed folder's geometry.
                call.setObjectExtra("finalAppBind", Boolean.TRUE);
                call.args[1] = current.finalItem();
                Object layout = view.getLayoutParams();
                if (params.isInstance(layout)) {
                    horizontalSpan.setInt(layout, 1);
                    verticalSpan.setInt(layout, 1);
                    temporary.setBoolean(layout, false);
                    locked.setBoolean(layout, true);
                }
                view.setTranslationX(0f);
                view.setTranslationY(0f);
                view.requestLayout();
            }

            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (call.getObjectExtra("finalAppBind") != Boolean.TRUE) return;
                View view = (View) call.args[0];
                Object layout = view.getLayoutParams();
                if (!call.hasThrowable() && params.isInstance(layout) && workspaceItem.isInstance(call.args[1])) {
                    horizontalSpan.setInt(layout, 1);
                    verticalSpan.setInt(layout, 1);
                    temporary.setBoolean(layout, false);
                    locked.setBoolean(layout, true);
                    Motion.field(params, "mTmpCellX").setInt(layout, Motion.field(params, "mCellX").getInt(layout));
                    Motion.field(params, "mTmpCellY").setInt(layout, Motion.field(params, "mCellY").getInt(layout));
                    view.requestLayout();
                    if (view.getParent() instanceof android.view.ViewGroup parent) parent.requestLayout();
                }
            }
        });
    }

    private record Replacement(Object folderInfo, Object finalItem) {}
    private record Scope(Replacement previous) {}
}
