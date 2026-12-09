package dev.pixelmotion.a11.motion;

import android.app.AlertDialog;
import android.app.Application;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.view.OneShotPreDrawListener;
import dev.pixelos.controls.StandaloneLauncherOptions;
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderAppearance;
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderLayout;
import dev.pixelos.controls.StandaloneLauncherOptions.LargeFolderPreviewSettings;
import dev.pixelos.controls.BuildConfig;
import dev.pixelos.controls.R;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Adapts Pixel Launcher 907's existing folders, drag controller and model writer. */
final class LargeFolders {
    private static final String LAUNCHER = "com.android.launcher3.";
    private static final int DESKTOP = -100;

    private final DockSearch dockSearch;
    private final Class<?> folderIconClass;
    private final Class<?> cellLayoutClass;
    private final Class<?> workspaceItemClass;
    private final Class<? extends View> bubbleClass;
    private final int folderApplicationLayout;
    private final Method verifyHighRes;
    private final Field spanX;
    private final Field spanY;
    private final Field container;
    private final Field screenId;
    private final Field folderActivity;
    private final Field folderName;
    private final Field drawNativePreview;
    private final Field countX;
    private final Field countY;
    private final Field cellWidth;
    private final Field cellHeight;
    private final Field cellBorder;
    private final Method getDragLayer;
    private final Method mapToDragLayer;
    private final Method invertCellLayout;
    private final Field occupied;
    private final Field cellX;
    private final Field cellY;
    private final Field tmpCellX;
    private final Field tmpCellY;
    private final Field cellHSpan;
    private final Field cellVSpan;
    private final Field bubbleIcon;
    private final Field bubbleIconSize;
    private final Field centerPreviewIconVertically;
    private final Method getContents;
    private final Method getModelWriter;
    private final Method writePosition;
    private final Method markOccupied;
    private final Method markUnoccupied;
    private final Method isRegionVacant;
    private final Method createAreaForResize;
    private final Method useTempCoords;
    private final Method applyWorkspaceItem;
    private final Method getDeviceProfile;
    private final Field hotseatProfile;
    private final Field dockSearchHeight;
    private final Field workspaceProfile;
    private final Field workspaceIconSize;
    private final Field workspaceIconDrawablePadding;
    private final Field workspaceIconCenterVertically;
    private final Field workspaceCellHeight;
    private final Field workspaceCellPaddingY;
    private final Field workspaceCellSize;
    private final Field workspaceBorderSpace;
    private final Method scaleRectAboutCenter;
    private final float visibleIconAreaFactor;
    private final Rect workspaceIconBounds = new Rect();
    private final View.OnClickListener itemClick;
    private final View.OnLongClickListener workspaceLongClick;
    private final Resources symbolResources;
    private final FolderDissolve dissolve;
    private final Set<LargeFolderPreview> previews = Collections.newSetFromMap(new WeakHashMap<>());

    private LargeFolderPreviewSettings previewSettings =
            new LargeFolderPreviewSettings(LargeFolderAppearance.DEFAULT, LargeFolderLayout.DEFAULT);
    private WeakReference<LargeFolderPreview> editor = new WeakReference<>(null);

    static void install(ClassLoader loader, Application app, DockSearch dockSearch) throws ReflectiveOperationException {
        var folders = new LargeFolders(loader, app, dockSearch);
        folders.hook(loader);
        folders.observeAppearance(app);
    }

    private LargeFolders(ClassLoader loader, Application app, DockSearch dockSearch) throws ReflectiveOperationException {
        this.dockSearch = dockSearch;
        var launcher = Motion.load(LAUNCHER + "Launcher", loader);
        var item = Motion.load(LAUNCHER + "model.data.ItemInfo", loader);
        var folder = Motion.load(LAUNCHER + "model.data.FolderInfo", loader);
        var writer = Motion.load(LAUNCHER + "model.ModelWriter", loader);
        var occupancy = Motion.load(LAUNCHER + "util.GridOccupancy", loader);
        var params = Motion.load(LAUNCHER + "celllayout.CellLayoutLayoutParams", loader);
        folderIconClass = Motion.load(LAUNCHER + "folder.FolderIcon", loader);
        cellLayoutClass = Motion.load(LAUNCHER + "CellLayout", loader);
        workspaceItemClass = Motion.load(LAUNCHER + "model.data.WorkspaceItemInfo", loader);
        bubbleClass = Motion.load(LAUNCHER + "BubbleTextView", loader).asSubclass(View.class);
        folderApplicationLayout = app.getResources().getIdentifier("folder_application", "layout", app.getPackageName());
        verifyHighRes = Motion.method(bubbleClass, "verifyHighRes");

        spanX = Motion.field(item, "spanX");
        spanY = Motion.field(item, "spanY");
        container = Motion.field(item, "container");
        screenId = Motion.field(item, "screenId");
        folderActivity = Motion.field(folderIconClass, "mActivity");
        folderName = Motion.field(folderIconClass, "mFolderName");
        drawNativePreview = Motion.field(folderIconClass, "mBackgroundIsVisible");
        countX = Motion.field(cellLayoutClass, "mCountX");
        countY = Motion.field(cellLayoutClass, "mCountY");
        cellWidth = Motion.field(cellLayoutClass, "mCellWidth");
        cellHeight = Motion.field(cellLayoutClass, "mCellHeight");
        cellBorder = Motion.field(cellLayoutClass, "mBorderSpace");
        var activityContext = Motion.load(LAUNCHER + "views.ActivityContext", loader);
        getDragLayer = Motion.method(activityContext, "getDragLayer");
        mapToDragLayer = Motion.method(getDragLayer.getReturnType(), "getDescendantRectRelativeToSelf",
                View.class, Rect.class);
        invertCellLayout = Motion.method(Motion.load(LAUNCHER + "ShortcutAndWidgetContainer", loader),
                "invertLayoutHorizontally");
        occupied = Motion.field(cellLayoutClass, "mOccupied");
        cellX = Motion.field(params, "mCellX");
        cellY = Motion.field(params, "mCellY");
        tmpCellX = Motion.field(params, "mTmpCellX");
        tmpCellY = Motion.field(params, "mTmpCellY");
        cellHSpan = Motion.field(params, "cellHSpan");
        cellVSpan = Motion.field(params, "cellVSpan");
        bubbleIcon = Motion.field(bubbleClass, "mIcon");
        bubbleIconSize = Motion.field(bubbleClass, "mIconSize");
        centerPreviewIconVertically = Motion.field(bubbleClass, "mCenterVertically");

        getContents = Motion.method(folder, "getContents");
        getModelWriter = Motion.method(launcher, "getModelWriter");
        writePosition = Motion.method(writer, "modifyItemInDatabase", item,
                int.class, int.class, int.class, int.class, int.class, int.class);
        markOccupied = Motion.method(cellLayoutClass, "markCellsAsOccupiedForView", View.class);
        markUnoccupied = Motion.method(cellLayoutClass, "markCellsAsUnoccupiedForView", View.class);
        isRegionVacant = Motion.method(occupancy, "isRegionVacant",
                int.class, int.class, int.class, int.class);
        createAreaForResize = Motion.method(cellLayoutClass, "createAreaForResize",
                int.class, int.class, int.class, int.class, View.class, int[].class, boolean.class);
        useTempCoords = Motion.method(cellLayoutClass, "setUseTempCoords", boolean.class);
        applyWorkspaceItem = Motion.method(bubbleClass, "applyFromWorkspaceItem", workspaceItemClass);
        getDeviceProfile = Motion.method(Motion.load(LAUNCHER + "views.ActivityContext", loader),
                "getDeviceProfile");
        hotseatProfile = Motion.field(getDeviceProfile.getReturnType(), "mHotseatProfile");
        dockSearchHeight = Motion.field(hotseatProfile.getType(), "qsbHeight");
        workspaceProfile = Motion.field(getDeviceProfile.getReturnType(), "mWorkspaceProfile");
        workspaceIconSize = Motion.field(workspaceProfile.getType(), "iconSizePx");
        workspaceIconDrawablePadding = Motion.field(workspaceProfile.getType(), "iconDrawablePaddingPx");
        workspaceIconCenterVertically = Motion.field(workspaceProfile.getType(), "iconCenterVertically");
        workspaceCellHeight = Motion.field(workspaceProfile.getType(), "cellHeightPx");
        workspaceCellPaddingY = Motion.field(workspaceProfile.getType(), "cellYPaddingPx");
        workspaceCellSize = Motion.field(workspaceProfile.getType(), "cellSize");
        workspaceBorderSpace = Motion.field(workspaceProfile.getType(), "cellLayoutBorderSpacePx");
        scaleRectAboutCenter = Motion.method(Motion.load(LAUNCHER + "Utilities", loader),
                "scaleRectAboutCenter", Rect.class, float.class);
        visibleIconAreaFactor = Motion.field(Motion.load(LAUNCHER + "icons.IconNormalizer", loader),
                "ICON_VISIBLE_AREA_FACTOR").getFloat(null);
        itemClick = (View.OnClickListener) Motion.field(
                Motion.load(LAUNCHER + "touch.ItemClickHandler", loader), "INSTANCE").get(null);
        workspaceLongClick = (View.OnLongClickListener) Motion.field(
                Motion.load(LAUNCHER + "touch.ItemLongClickListener", loader), "INSTANCE_WORKSPACE").get(null);
        Resources resources;
        try {
            resources = app.createPackageContext(BuildConfig.APPLICATION_ID, 0).getResources();
        } catch (PackageManager.NameNotFoundException error) {
            report(error);
            resources = null;
        }
        symbolResources = resources;
        dissolve = FolderDissolve.create(loader, launcher, writer, item, workspaceItemClass, folderIconClass,
                mapToDragLayer);
    }

    private void hook(ClassLoader loader) throws ReflectiveOperationException {
        var folder = getContents.getDeclaringClass();
        var inflate = Motion.method(folderIconClass, "inflateFolderAndIcon", int.class,
                android.content.Context.class, ViewGroup.class, folder);
        var changed = Motion.method(folderIconClass, "onItemsChanged", boolean.class);
        var draw = Motion.method(folderIconClass, "dispatchDraw", android.graphics.Canvas.class);
        var measure = Motion.method(folderIconClass, "onMeasure", int.class, int.class);
        var dragBounds = Motion.method(folderIconClass, "getWorkspaceVisualDragBounds", Rect.class);
        var setIconVisible = Motion.method(folderIconClass, "setIconVisible", boolean.class);
        var reapply = Motion.method(bubbleClass, "reapplyItemInfo",
                Motion.load(LAUNCHER + "model.data.ItemInfoWithIcon", loader));
        LauncherHooks.hook(reapply, new LauncherHooks.Callback() {
            @Override protected void after(Call call) {
                TextView bubble = (TextView) call.thisObject;
                if (!call.hasThrowable() && bubble.getParent() instanceof LargeFolderPreview) {
                    bubble.setText(null);
                }
            }
        });
        var nativeFolder = Motion.load(LAUNCHER + "folder.Folder", loader);
        var sourceIcon = Motion.field(nativeFolder, "mFolderIcon");
        LauncherHooks.hook(Motion.method(nativeFolder, "reapplyItemInfo"), new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (!call.hasThrowable() && sourceIcon.get(call.thisObject) instanceof FrameLayout icon
                        && preview(icon) != null) {
                    refreshSafely(icon);
                }
            }
        });
        var childrenField = Motion.field(cellLayoutClass, "mShortcutsAndWidgets");
        var childAtCell = Motion.method(childrenField.getType(), "getChildAt", int.class, int.class);
        LauncherHooks.hook(Motion.method(cellLayoutClass, "getDistanceFromWorkspaceCellVisualCenter",
                float.class, float.class, int[].class), new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (call.hasThrowable()) return;
                int[] cell = (int[]) call.args[2];
                if (cell == null || cell.length < 2 || cell[0] < 0 || cell[1] < 0) return;
                Object child = childAtCell.invoke(childrenField.get(call.thisObject), cell[0], cell[1]);
                if (!(child instanceof FrameLayout icon)) return;
                LargeFolderPreview preview = preview(icon);
                if (preview == null || !icon.isShown()) return;
                Rect panel = new Rect();
                if (!preview.copyPanelBounds(panel)) return;
                // The input point is local to CellLayout, including overview transforms.
                // Map the actual preview panel through its ancestors into the same space.
                ((ViewGroup) call.thisObject).offsetDescendantRectToMyCoords(icon, panel);
                float x = (float) call.args[0];
                float y = (float) call.args[1];
                if (x >= panel.left && x < panel.right && y >= panel.top && y < panel.bottom) {
                    call.setResult(0f);
                }
            }
        });
        var backgrounds = new WeakHashMap<Object, java.lang.ref.WeakReference<LargeFolderPreview>>();
        var nativeBackground = Motion.field(folderIconClass, "mBackground");
        var previewBackground = nativeBackground.getType();
        LauncherHooks.hook(Motion.method(folderIconClass, "dispatchDraw", android.graphics.Canvas.class),
                new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                var preview = preview((FrameLayout) call.thisObject);
                Object background = nativeBackground.get(call.thisObject);
                if (preview == null) backgrounds.remove(background);
                else backgrounds.put(background, new WeakReference<>(preview));
            }
        });
        var suppressCompact = new LauncherHooks.Callback() {
            @Override protected void before(Call call) {
                var ref = backgrounds.get(call.thisObject);
                var preview = ref == null ? null : ref.get();
                if (preview != null && preview.getParent() != null) call.setResult(null);
            }
        };
        LauncherHooks.hook(Motion.method(previewBackground, "drawBackground", android.graphics.Canvas.class), suppressCompact);
        LauncherHooks.hook(Motion.method(previewBackground, "drawLeaveBehind", android.graphics.Canvas.class, int.class), suppressCompact);
        LauncherHooks.hook(Motion.method(previewBackground, "animateToAccept", cellLayoutClass, int.class, int.class),
                new LauncherHooks.Callback() {
            @Override protected void after(Call call) {
                var ref = backgrounds.get(call.thisObject);
                if (ref != null && ref.get() != null) ref.get().setAcceptingDrop(true);
            }
        });
        LauncherHooks.hook(Motion.method(previewBackground, "animateToRest"), new LauncherHooks.Callback() {
            @Override protected void after(Call call) {
                var ref = backgrounds.get(call.thisObject);
                if (ref != null && ref.get() != null) ref.get().setAcceptingDrop(false);
            }
        });
        hookFolderLoad(loader, folder);
        hookPopup(loader);
        LauncherHooks.hook(inflate, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (!call.hasThrowable() && call.getResult() instanceof FrameLayout icon) refresh(icon);
            }
        });
        LauncherHooks.hook(changed, new LauncherHooks.Callback() {
            @Override protected void after(Call call) {
                FrameLayout icon = (FrameLayout) call.thisObject;
                icon.post(() -> refreshSafely(icon));
            }
        });
        LauncherHooks.hook(draw, new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                if (preview((FrameLayout) call.thisObject) == null) return;
                boolean wasVisible = drawNativePreview.getBoolean(call.thisObject);
                call.setObjectExtra("nativePreview", wasVisible);
                drawNativePreview.setBoolean(call.thisObject, false);
            }

            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (call.getObjectExtra("nativePreview") instanceof Boolean wasVisible) {
                    drawNativePreview.setBoolean(call.thisObject, wasVisible);
                }
            }
        });
        LauncherHooks.hook(setIconVisible, new LauncherHooks.Callback() {
            @Override protected void after(Call call) {
                var preview = preview((FrameLayout) call.thisObject);
                if (preview != null) preview.setVisibility((boolean) call.args[0] ? View.VISIBLE : View.INVISIBLE);
            }
        });
        LauncherHooks.hook(dragBounds, new LauncherHooks.Callback() {
            @Override protected void after(Call call) {
                var preview = preview((FrameLayout) call.thisObject);
                if (!call.hasThrowable() && preview != null) preview.copyPanelBounds((Rect) call.args[0]);
            }
        });
        LauncherHooks.hook(measure, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                FrameLayout icon = (FrameLayout) call.thisObject;
                var preview = attachedPreview(icon);
                if (call.hasThrowable() || preview == null) return;
                // The stock folder centers one icon vertically by padding its entire frame.
                var params = (FrameLayout.LayoutParams) preview.getLayoutParams();
                params.topMargin = -icon.getPaddingTop();
                int width = icon.getMeasuredWidth() - icon.getPaddingLeft() - icon.getPaddingRight();
                int height = icon.getMeasuredHeight() - icon.getPaddingBottom();
                preview.measure(View.MeasureSpec.makeMeasureSpec(Math.max(width, 0), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(Math.max(height, 0), View.MeasureSpec.EXACTLY));
                if (height > 0) {
                    Object profile = getDeviceProfile.invoke(folderActivity.get(icon));
                    boolean dockSearchVisible = dockSearchHeight.getInt(hotseatProfile.get(profile)) > 0;
                    Object page = pageOf(icon);
                    Object workspace = workspaceProfile.get(profile);
                    int iconSize = workspaceIconSize.getInt(workspace);
                    int labelGap = workspaceIconDrawablePadding.getInt(workspace);
                    int iconTop = workspaceIconTop(icon, height, workspace, page, iconSize + labelGap);
                    int iconBottomInset = 0;
                    LargeFolderPreview.LegacyGrid legacyGrid = null;
                    if (dockSearchVisible) {
                        // BubbleTextView uses these same normalized bounds to anchor notification dots.
                        workspaceIconBounds.set(0, 0, iconSize, iconSize);
                        scaleRectAboutCenter.invoke(null, workspaceIconBounds, visibleIconAreaFactor);
                        iconBottomInset = height - iconTop - workspaceIconBounds.bottom;
                        legacyGrid = hiddenGrid(icon, profile);
                    }
                    int columnPitch = 0;
                    int rowPitch = 0;
                    if (page != null && dockSearchVisible) {
                        var border = (Point) cellBorder.get(page);
                        columnPitch = cellWidth.getInt(page) + border.x;
                        rowPitch = cellHeight.getInt(page) + border.y;
                    }
                    preview.positionLabel(iconTop + iconSize + labelGap, height, dockSearchVisible, columnPitch,
                            rowPitch, labelGap, iconBottomInset, legacyGrid);
                }
            }
        });
        hookWorkspaceDragPreview(loader);
    }

    private void hookWorkspaceDragPreview(ClassLoader loader) throws ReflectiveOperationException {
        var controller = Motion.load(LAUNCHER + "dragndrop.DragController", loader);
        var launcherController = Motion.load(LAUNCHER + "dragndrop.LauncherDragController", loader);
        var draggable = Motion.load(LAUNCHER + "dragndrop.DraggableView", loader);
        var dragOptions = Motion.load(LAUNCHER + "dragndrop.DragOptions", loader);
        var dragSource = Motion.load(LAUNCHER + "DragSource", loader);
        var item = spanX.getDeclaringClass();
        var create = Motion.method(launcherController, "createDragView", Drawable.class, View.class,
                draggable, item, int.class, int.class, Rect.class, float.class, float.class);
        var allowSpringDrawable = Motion.field(create.getReturnType(), "mAllowSpringDrawable");
        LauncherHooks.hook(create, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (call.hasThrowable() || !(call.args[0] instanceof Drawable)
                        || !folderIconClass.isInstance(call.args[2])) return;
                var preview = preview((FrameLayout) call.args[2]);
                if (preview == null || !preview.copyPanelBounds(new Rect())) return;
                // The initial snapshot already contains the large folder. Keep it when the drag starts.
                allowSpringDrawable.setBoolean(call.getResult(), false);
            }
        });
        // startDrag reads this final flag immediately after createDragView returns.
        LauncherHooks.deoptimize(Motion.method(controller, "startDrag", Drawable.class, View.class, draggable,
                int.class, int.class, dragSource, item, Rect.class, float.class, float.class, dragOptions));
    }

    private int workspaceIconTop(FrameLayout icon, int height, Object profile, Object page, int iconAndGap)
            throws ReflectiveOperationException {
        int profileHeight = workspaceCellHeight.getInt(profile);
        int rowHeight = page == null ? profileHeight : cellHeight.getInt(page);
        rowHeight = Math.min(height, rowHeight > 0 ? rowHeight : profileHeight);
        int containerHeight = icon.getParent() instanceof View shortcuts ? shortcuts.getMeasuredHeight() : 0;
        int contentHeight = containerHeight > 0 ? Math.min(profileHeight, containerHeight) : profileHeight;
        return height - rowHeight + workspaceRowIconTop(icon, profile, rowHeight, contentHeight, iconAndGap);
    }

    private int workspaceRowIconTop(FrameLayout icon, Object profile, int rowHeight, int contentHeight, int iconAndGap)
            throws ReflectiveOperationException {
        if (workspaceIconCenterVertically.getBoolean(profile)) {
            var metrics = ((TextView) folderName.get(icon)).getPaint().getFontMetrics();
            int fontHeight = (int) Math.ceil(metrics.bottom - metrics.top);
            return (rowHeight - iconAndGap - fontHeight) / 2;
        }
        int topPadding = workspaceCellPaddingY.getInt(profile);
        return topPadding >= 0 ? topPadding : Math.max(0, (rowHeight - contentHeight) / 2);
    }

    private LargeFolderPreview.LegacyGrid hiddenGrid(FrameLayout icon, Object profile) {
        if (dockSearch == null) return null;
        try {
            Object reference = dockSearch.hiddenReference(profile);
            if (reference == null) return null;
            Object workspace = workspaceProfile.get(reference);
            var cell = (Point) workspaceCellSize.get(workspace);
            var border = (Point) workspaceBorderSpace.get(workspace);
            int iconSize = workspaceIconSize.getInt(workspace);
            int iconAndGap = iconSize + workspaceIconDrawablePadding.getInt(workspace);
            int iconTop = workspaceRowIconTop(icon, workspace, cell.y, workspaceCellHeight.getInt(workspace),
                    iconAndGap);
            return new LargeFolderPreview.LegacyGrid(cell.x, cell.y, cell.x + border.x, cell.y + border.y,
                    iconSize, cell.y - iconTop - iconAndGap);
        } catch (ReflectiveOperationException | RuntimeException error) {
            report(error);
            return null;
        }
    }

    private void hookFolderLoad(ClassLoader loader, Class<?> folder) throws ReflectiveOperationException {
        var cursorType = Motion.load(LAUNCHER + "model.LoaderCursor", loader);
        var profile = Motion.field(cursorType, "idp");
        var columns = Motion.field(profile.getType(), "numColumns");
        var rows = Motion.field(profile.getType(), "numRows");
        var addItem = Motion.method(cursorType, "checkAndAddItem", spanX.getDeclaringClass(),
                Motion.load(LAUNCHER + "util.IntSparseArrayMap", loader),
                Motion.load(LAUNCHER + "model.LoaderMemoryLogger", loader));

        LauncherHooks.hook(addItem, new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                Object item = call.args[0];
                if (!folder.isInstance(item) || container.getInt(item) != DESKTOP) return;
                Cursor cursor = (Cursor) call.thisObject;
                int spanXColumn = cursor.getColumnIndexOrThrow("spanX");
                int spanYColumn = cursor.getColumnIndexOrThrow("spanY");
                int width = cursor.getInt(spanXColumn);
                int height = cursor.getInt(spanYColumn);
                var saved = LargeFolderSize.forSpan(width, height);
                if (saved == null || saved == LargeFolderSize.COMPACT) return;

                Object grid = profile.get(cursor);
                int cellXColumn = cursor.getColumnIndexOrThrow("cellX");
                int cellYColumn = cursor.getColumnIndexOrThrow("cellY");
                int x = cursor.getInt(cellXColumn);
                int y = cursor.getInt(cellYColumn);
                Rect bounds = new Rect(x, y, x + width, y + height);
                if (grid == null || x < 0 || y < 0 || bounds.right > columns.getInt(grid)
                        || bounds.bottom > rows.getInt(grid)) return;

                if (storedCellsFree(cursor, bounds, cellXColumn, cellYColumn, spanXColumn, spanYColumn)) {
                    spanX.setInt(item, width);
                    spanY.setInt(item, height);
                }
            }
        });
    }

    private static boolean storedCellsFree(Cursor cursor, Rect bounds, int xColumn, int yColumn, int wColumn, int hColumn) {
        int position = cursor.getPosition();
        int pageColumn = cursor.getColumnIndexOrThrow("screen");
        int containerColumn = cursor.getColumnIndexOrThrow("container");
        int page = cursor.getInt(pageColumn);
        try {
            for (cursor.moveToPosition(-1); cursor.moveToNext();) {
                if (cursor.getPosition() == position || cursor.getInt(containerColumn) != DESKTOP
                        || cursor.getInt(pageColumn) != page) continue;
                int x = cursor.getInt(xColumn);
                int y = cursor.getInt(yColumn);
                int width = Math.max(1, cursor.getInt(wColumn));
                int height = Math.max(1, cursor.getInt(hColumn));
                if (bounds.intersects(x, y, x + width, y + height)) return false;
            }
            return true;
        } finally {
            cursor.moveToPosition(position);
        }
    }

    private void observeAppearance(Application app) {
        ContentObserver observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override public void onChange(boolean selfChange) {
                try {
                    var settings = StandaloneLauncherOptions.largeFolderPreviewSettingsForLauncher(app);
                    boolean layoutChanged = settings.layout() != previewLayout();
                    previewSettings = settings;
                    if (layoutChanged) {
                        var active = editor.get();
                        if (active != null) stopResize(active);
                    }
                    for (LargeFolderPreview preview : List.copyOf(previews)) {
                        if (layoutChanged) preview.refreshLayoutStyle();
                        preview.requestLayout();
                        preview.invalidate();
                    }
                } catch (RuntimeException error) {
                    report(error);
                }
            }
        };
        app.getContentResolver().registerContentObserver(StandaloneLauncherOptions.LARGE_FOLDER_URI, false, observer);
        observer.onChange(false);
    }

    LargeFolderAppearance appearance() {
        return previewSettings.appearance();
    }

    LargeFolderLayout previewLayout() {
        return previewSettings.layout();
    }

    private enum FolderAction {
        ENLARGE("放大", "Enlarge", R.drawable.symbol_open_in_full),
        SHRINK("缩小", "Shrink", R.drawable.symbol_close_fullscreen),
        RESIZE("调整大小", "Resize", R.drawable.symbol_aspect_ratio),
        OPEN("打开文件夹", "Open folder", R.drawable.symbol_folder_open),
        DISSOLVE("解散文件夹", "Dissolve folder", R.drawable.symbol_folder_dissolve);

        final String chinese;
        final String english;
        final int drawable;

        FolderAction(String chinese, String english, int drawable) {
            this.chinese = chinese;
            this.english = english;
            this.drawable = drawable;
        }
    }

    private void hookPopup(ClassLoader loader) throws ReflectiveOperationException {
        var popup = Motion.load(LAUNCHER + "popup.PopupContainer", loader);
        var popupData = Motion.load(LAUNCHER + "popup.PopupData", loader);
        var category = Motion.load(LAUNCHER + "popup.PopupCategory", loader);
        var actionClass = Motion.field(popupData, "popupAction").getType();
        var constructor = popupData.getConstructor(int.class, int.class, category, actionClass);
        Object systemShortcut = Motion.field(category, "SYSTEM_SHORTCUT").get(null);
        var popupRows = Motion.field(popup, "systemShortcutContainer");
        var rowType = Motion.load(LAUNCHER + "shortcuts.DeepShortcutView", loader);
        var rowLabel = Motion.field(rowType, "mBubbleText");
        var rowIcon = Motion.field(rowType, "mIconView");
        var close = Motion.method(Motion.load(LAUNCHER + "AbstractFloatingView", loader), "close", boolean.class);
        var activityContext = Motion.load(LAUNCHER + "views.ActivityContext", loader);
        var show = Motion.method(popup, "showForSystemShortcuts", List.class, activityContext, View.class);
        var originalView = Motion.field(popup, "originalView");
        var fixedPosition = Motion.field(popup, "fixedDragLayerPos");
        var getTargetLocation = Motion.method(popup, "getTargetObjectLocation", Rect.class);

        LauncherHooks.hook(show, new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                if (!folderIconClass.isInstance(call.args[2])) return;
                FrameLayout icon = (FrameLayout) call.args[2];
                var size = sizeOf(icon);
                if (size == null || pageOf(icon) == null) return;
                Object popupView = call.thisObject;
                var symbols = new IdentityHashMap<Object, FolderAction>();
                var items = new ArrayList<Object>((List<?>) call.args[0]);
                var actions = new ArrayList<>(size == LargeFolderSize.COMPACT
                        ? List.of(FolderAction.ENLARGE, FolderAction.RESIZE)
                        : List.of(FolderAction.SHRINK, FolderAction.RESIZE, FolderAction.OPEN));
                if (dissolve != null) actions.add(FolderAction.DISSOLVE);
                for (FolderAction action : actions) {
                    Object callback = Proxy.newProxyInstance(loader, new Class<?>[] {actionClass},
                            (proxy, method, args) -> {
                                if (method.getName().equals("invoke")) {
                                    try {
                                        close.invoke(popupView, true);
                                        performAction(icon, action);
                                    } catch (ReflectiveOperationException | RuntimeException error) {
                                        report(error);
                                    }
                                    return null;
                                }
                                return switch (method.getName()) {
                                    case "equals" -> proxy == args[0];
                                    case "hashCode" -> System.identityHashCode(proxy);
                                    case "toString" -> action.name();
                                    default -> throw new UnsupportedOperationException(method.getName());
                                };
                            });
                    // The popup inflates in Pixel Launcher's resources. Apply our vector to the row afterwards.
                    Object data = constructor.newInstance(0, android.R.string.ok, systemShortcut,
                            callback);
                    items.add(data);
                    symbols.put(data, action);
                }
                call.setObjectExtra("symbols", symbols);
                call.args[0] = items;
            }

            @Override protected void after(Call call) throws ReflectiveOperationException {
                if (call.hasThrowable() || !(call.getObjectExtra("symbols") instanceof Map<?, ?> symbols)) return;
                ViewGroup rows = (ViewGroup) popupRows.get(call.thisObject);
                for (int i = 0; i < rows.getChildCount(); i++) {
                    View row = rows.getChildAt(i);
                    if (symbols.get(row.getTag()) instanceof FolderAction action) {
                        var text = (TextView) rowLabel.get(row);
                        text.setText(label(row, action.chinese, action.english));
                        Drawable glyph = symbol(action.drawable, text.getCurrentTextColor());
                        if (glyph != null) ((View) rowIcon.get(row)).setBackground(glyph);
                    }
                }
            }
        });
        LauncherHooks.hook(getTargetLocation, new LauncherHooks.Callback() {
            @Override protected void before(Call call) throws ReflectiveOperationException {
                if (fixedPosition.get(call.thisObject) != null
                        || !folderIconClass.isInstance(originalView.get(call.thisObject))) return;
                FrameLayout icon = (FrameLayout) originalView.get(call.thisObject);
                var preview = preview(icon);
                Rect panel = new Rect();
                if (preview == null || !preview.copyPanelBounds(panel)) return;
                Object dragLayer = getDragLayer.invoke(folderActivity.get(icon));
                Rect inLayer = new Rect();
                float scale = (float) mapToDragLayer.invoke(dragLayer, icon, inLayer);
                Rect result = (Rect) call.args[0];
                result.set(inLayer.left + Math.round(panel.left * scale),
                        inLayer.top + Math.round(panel.top * scale),
                        inLayer.left + Math.round(panel.right * scale),
                        inLayer.top + Math.round(panel.bottom * scale));
                call.setResult(null);
            }
        });
    }

    Drawable symbol(int id, int tint) {
        if (symbolResources == null) return null;
        Drawable glyph = symbolResources.getDrawable(id, null).mutate();
        glyph.setTint(tint);
        return glyph;
    }

    private void performAction(FrameLayout icon, FolderAction action) throws ReflectiveOperationException {
        switch (action) {
            case ENLARGE -> resize(icon, LargeFolderSize.SQUARE, true);
            case SHRINK -> resize(icon, LargeFolderSize.COMPACT, false);
            case RESIZE -> startResize(icon);
            case OPEN -> icon.performClick();
            case DISSOLVE -> dissolveFolder(icon);
        }
    }

    private void dissolveFolder(FrameLayout icon) throws ReflectiveOperationException {
        var preview = preview(icon);
        var size = sizeOf(icon);
        Object page = pageOf(icon);
        if (dissolve == null || size == null || page == null || !icon.isAttachedToWindow()) return;
        if (preview != null) stopResize(preview);
        var params = icon.getLayoutParams();
        int left = cellX.getInt(params);
        int top = cellY.getInt(params);
        var footprint = new Rect(left, top, left + size.width(), top + size.height());
        var available = new ArrayList<Point>();
        Object grid = occupied.get(page);
        for (int y = 0; y < countY.getInt(page); y++) {
            for (int x = 0; x < countX.getInt(page); x++) {
                if (footprint.contains(x, y) || (boolean) isRegionVacant.invoke(grid, x, y, 1, 1)) {
                    available.add(new Point(x, y));
                }
            }
        }
        Object activity = folderActivity.get(icon);
        dissolve.run(icon, preview, (ViewGroup) page, (View) getDragLayer.invoke(activity), activity,
                getModelWriter.invoke(activity), footprint, available, List.copyOf((List<?>) getContents.invoke(icon.getTag())));
    }

    private void startResize(FrameLayout icon) throws ReflectiveOperationException {
        var preview = attachedPreview(icon);
        if (preview == null) {
            if (pageOf(icon) == null || sizeOf(icon) != LargeFolderSize.COMPACT) return;
            preview = createPreview(icon);
            preview.bindCompactEditor();
            attachPreview(icon, preview);
        }
        var previous = editor.get();
        if (previous != null && previous != preview) stopResize(previous);
        editor = new WeakReference<>(preview);
        preview.setResizing(true);
        Toast.makeText(icon.getContext(),
                label(icon, "拖动圆点调整对应边，点按可选尺寸", "Drag a corner to resize or tap to pick a size"),
                Toast.LENGTH_SHORT).show();
    }

    void stopResize(LargeFolderPreview preview) {
        endResize(preview);
        if (preview.isCompactEditor() && preview.getParent() instanceof FrameLayout icon) {
            icon.removeView(preview);
        }
    }

    void endResize(LargeFolderPreview preview) {
        if (editor.get() == preview) editor.clear();
        preview.setResizing(false);
    }

    void showSizes(FrameLayout icon, LargeFolderPreview preview) {
        if (editor.get() != preview || !icon.isAttachedToWindow()) return;
        try {
            Object page = pageOf(icon);
            if (page == null) return;
            var sizes = new ArrayList<>(List.of(LargeFolderSize.COMPACT, LargeFolderSize.WIDE,
                    LargeFolderSize.TALL, LargeFolderSize.SQUARE));
            var extra = LargeFolderSize.SUPER_WIDE;
            if (fitsAt(page, extra, 0, 0)) sizes.add(extra);
            var names = sizes.stream().map(LargeFolderSize::previewLabel).toArray(CharSequence[]::new);
            int selection = sizes.indexOf(sizeOf(icon));
            new AlertDialog.Builder(icon.getContext())
                    .setTitle(label(icon, "文件夹尺寸", "Folder size"))
                    .setSingleChoiceItems(names, selection, (dialog, which) -> {
                        dialog.dismiss();
                        try {
                            if (which != selection && resize(icon, sizes.get(which), true)) stopResize(preview);
                        } catch (ReflectiveOperationException | RuntimeException error) {
                            report(error);
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        } catch (ReflectiveOperationException | RuntimeException error) {
            report(error);
        }
    }

    static LargeFolderPreview preview(FrameLayout icon) {
        var preview = attachedPreview(icon);
        return preview == null || preview.isCompactEditor() ? null : preview;
    }

    private static LargeFolderPreview attachedPreview(FrameLayout icon) {
        for (int i = 0; i < icon.getChildCount(); i++) {
            if (icon.getChildAt(i) instanceof LargeFolderPreview preview) return preview;
        }
        return null;
    }

    void refreshSafely(FrameLayout icon) {
        try {
            refresh(icon);
        } catch (ReflectiveOperationException | RuntimeException error) {
            report(error);
        }
    }

    private void refresh(FrameLayout icon) throws ReflectiveOperationException {
        var size = sizeOf(icon);
        var preview = attachedPreview(icon);
        if (size == null || size == LargeFolderSize.COMPACT) {
            if (preview != null && !preview.isCompactEditor()) {
                stopResize(preview);
                preview.restoreLabel();
                icon.removeView(preview);
                previews.remove(preview);
            }
            return;
        }
        if (preview == null) {
            preview = createPreview(icon);
            preview.bind(size, (List<?>) getContents.invoke(icon.getTag()));
            preview.prepareLabel();
            attachPreview(icon, preview);
        } else {
            boolean wasCompact = preview.isCompactEditor();
            preview.bind(size, (List<?>) getContents.invoke(icon.getTag()));
            if (wasCompact) preview.prepareLabel();
        }
        icon.requestLayout();
        icon.invalidate();
    }

    private LargeFolderPreview createPreview(FrameLayout icon) throws ReflectiveOperationException {
        int homeIcon = workspaceIconSize.getInt(workspaceProfile.get(
                getDeviceProfile.invoke(folderActivity.get(icon))));
        Object page = pageOf(icon);
        return new LargeFolderPreview(this, icon, (TextView) folderName.get(icon), homeIcon,
                page == null ? 4 : countX.getInt(page));
    }

    private void attachPreview(FrameLayout icon, LargeFolderPreview preview) {
        icon.addView(preview, 0, new FrameLayout.LayoutParams(-1, -1, android.view.Gravity.TOP));
        previews.add(preview);
    }

    boolean setLabelCentering(TextView label, boolean centered) throws ReflectiveOperationException {
        boolean previous = centerPreviewIconVertically.getBoolean(label);
        centerPreviewIconVertically.setBoolean(label, centered);
        return previous;
    }

    View makeIcon(FrameLayout folder, Object item, boolean direct) throws ReflectiveOperationException {
        if (!workspaceItemClass.isInstance(item)) return null;
        View bubble = folderApplicationLayout == 0
                ? bubbleClass.getConstructor(android.content.Context.class).newInstance(folder.getContext())
                : LayoutInflater.from(folder.getContext()).inflate(folderApplicationLayout, null);
        applyWorkspaceItem.invoke(bubble, item);
        var text = (android.widget.TextView) bubble;
        // Native folder cells reserve room for a label. Preview cells are exactly one glyph high.
        centerPreviewIconVertically.setBoolean(bubble, false);
        text.setText(null);
        text.setPadding(0, 0, 0, 0);
        text.setGravity(android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        if (direct) {
            bubble.setOnClickListener(view -> {
                FolderAppReturn.recordLaunch(folder, view.getTag());
                itemClick.onClick(view);
            });
            bubble.setOnLongClickListener(view -> workspaceLongClick.onLongClick(folder));
        } else {
            bubble.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            bubble.setFocusable(false);
        }
        return bubble;
    }

    void refreshPreviewTheme(LargeFolderPreview preview) {
        try {
            for (View icon : preview.animationIcons()) {
                if (workspaceItemClass.isInstance(icon.getTag())) {
                    applyWorkspaceItem.invoke(icon, icon.getTag());
                    ((TextView) icon).setText(null);
                    verifyHighRes.invoke(icon);
                }
            }
            preview.requestLayout();
            preview.invalidate();
        } catch (ReflectiveOperationException | RuntimeException error) {
            report(error);
        }
    }

    void verifyPreviewIcon(View icon) throws ReflectiveOperationException {
        verifyHighRes.invoke(icon);
    }

    boolean longPress(FrameLayout icon) {
        return workspaceLongClick.onLongClick(icon);
    }

    void setIconSize(View icon, int size) {
        try {
            var drawable = (android.graphics.drawable.Drawable) bubbleIcon.get(icon);
            if (drawable != null) {
                bubbleIconSize.setInt(icon, size);
                drawable.setBounds(0, 0, size, size);
                ((android.widget.TextView) icon).setCompoundDrawables(null, drawable, null, null);
            }
        } catch (ReflectiveOperationException error) {
            report(error);
        }
    }

    boolean isWorkspaceMirrored(FrameLayout icon) {
        try {
            return pageOf(icon) != null && (boolean) invertCellLayout.invoke(icon.getParent());
        } catch (ReflectiveOperationException error) {
            report(error);
            return false;
        }
    }

    private boolean fitsAt(Object page, LargeFolderSize size, int x, int y) throws IllegalAccessException {
        return x >= 0 && y >= 0 && x + size.width() <= countX.getInt(page)
                && y + size.height() <= countY.getInt(page);
    }

    FolderResizePreview beginDrag(FrameLayout icon, LargeFolderPreview preview, LargeFolderSize from,
            boolean gripLeft, boolean gripTop) {
        try {
            Object page = pageOf(icon);
            if (page == null || editor.get() != preview || sizeOf(icon) != from) return null;
            View layer = (View) getDragLayer.invoke(folderActivity.get(icon));
            Rect position = new Rect();
            float scale = (float) mapToDragLayer.invoke(layer, preview, position);
            int width = cellWidth.getInt(page);
            int height = cellHeight.getInt(page);
            if (scale <= 0f || width <= 0 || height <= 0) return null;
            Point border = (Point) cellBorder.get(page);
            boolean mirrored = isWorkspaceMirrored(icon);
            var params = icon.getLayoutParams();
            int x = cellX.getInt(params);
            int y = cellY.getInt(params);
            Rect room = new Rect(x, y, countX.getInt(page) - x - from.width(),
                    countY.getInt(page) - y - from.height());
            var extra = LargeFolderSize.SUPER_WIDE;
            boolean canExpandToSuperWide = from == LargeFolderSize.SQUARE
                    && (gripLeft != mirrored ? room.left : room.right) >= extra.width() - from.width();
            int capacity = from == extra || canExpandToSuperWide ? extra.capacity() : LargeFolderSize.SQUARE.capacity();
            int glyphLimit = capacity - 1 + LargeFolderPreview.OVERFLOW_CAPACITY;
            var glyphs = new ArrayList<Drawable>();
            var items = (List<?>) getContents.invoke(icon.getTag());
            for (int i = 0; i < Math.min(glyphLimit, items.size()); i++) {
                View bubble = makeIcon(icon, items.get(i), false);
                Drawable glyph = bubble == null ? null : (Drawable) bubbleIcon.get(bubble);
                if (glyph != null) glyph.setBounds(0, 0, 100, 100);
                glyphs.add(glyph);
            }
            return new FolderResizePreview(preview, layer, position, scale, from, glyphs,
                    width, height, border, mirrored, gripLeft, gripTop, canExpandToSuperWide, room);
        } catch (ReflectiveOperationException | RuntimeException error) {
            report(error);
            return null;
        }
    }

    void commitDrag(FrameLayout icon, LargeFolderPreview preview, LargeFolderSize from,
            FolderResizePreview.Target target) {
        if (editor.get() != preview) return;
        if (from == target.size() || !icon.isAttachedToWindow()) {
            stopResize(preview);
            return;
        }
        var session = editor;
        preview.holdResizePreview();
        // Commit after touch dispatch. Keep the overlay visible until the resized view has been laid out.
        icon.post(() -> {
            if (editor != session || session.get() != preview) return;
            try {
                if (icon.isAttachedToWindow() && sizeOf(icon) == from
                        && resize(icon, target.size(), false, target.offsetX(), target.offsetY())) {
                    if (editor == session) {
                        OneShotPreDrawListener.add(icon, () -> {
                            if (editor == session) stopResize(preview);
                        });
                    }
                    return;
                }
            } catch (ReflectiveOperationException | RuntimeException error) {
                report(error);
            }
            stopResize(preview);
        });
    }

    private Object pageOf(View icon) {
        if (!(icon.getParent() instanceof ViewGroup shortcuts)) return null;
        return cellLayoutClass.isInstance(shortcuts.getParent()) ? shortcuts.getParent() : null;
    }

    private LargeFolderSize sizeOf(View icon) throws ReflectiveOperationException {
        Object info = icon.getTag();
        if (info == null || container.getInt(info) != DESKTOP) return null;
        return LargeFolderSize.forSpan(spanX.getInt(info), spanY.getInt(info));
    }

    private boolean resize(FrameLayout icon, LargeFolderSize size, boolean findAnotherCell)
            throws ReflectiveOperationException {
        return resize(icon, size, findAnotherCell, 0, 0);
    }

    private boolean resize(FrameLayout icon, LargeFolderSize size, boolean findAnotherCell,
            int offsetX, int offsetY) throws ReflectiveOperationException {
        Object page = pageOf(icon);
        Object info = icon.getTag();
        if (page == null || size == null || sizeOf(icon) == null) return false;
        Object params = icon.getLayoutParams();
        int originalX = cellX.getInt(params);
        int originalY = cellY.getInt(params);
        int maxX = countX.getInt(page) - size.width();
        int maxY = countY.getInt(page) - size.height();
        if (maxX < 0 || maxY < 0) return noRoom(icon);
        int startX = findAnotherCell ? Math.min(originalX, maxX) : originalX + offsetX;
        int startY = findAnotherCell ? Math.min(originalY, maxY) : originalY + offsetY;
        if (!fitsAt(page, size, startX, startY)) return noRoom(icon);
        Object model = getModelWriter.invoke(folderActivity.get(icon));
        int screen = screenId.getInt(info);
        markUnoccupied.invoke(page, icon);
        try {
            Object grid = occupied.get(page);
            Point target = new Point(startX, startY);
            if (!vacant(grid, target, size)) {
                Point adjacent = findAnotherCell
                        ? nearestVacant(grid, startX, startY, maxX, maxY, size, 2) : null;
                if (adjacent != null) {
                    target = adjacent;
                } else {
                    int[] direction = {offsetX < 0 ? -1 : 1, offsetY < 0 ? -1 : 1};
                    boolean madeRoom;
                    try {
                        madeRoom = (boolean) createAreaForResize.invoke(page, target.x, target.y,
                                size.width(), size.height(), icon, direction, true);
                    } finally {
                        useTempCoords.invoke(page, false);
                    }
                    if (!madeRoom) {
                        target = findAnotherCell ? nearestVacant(
                                grid, startX, startY, maxX, maxY, size, Integer.MAX_VALUE) : null;
                        if (target == null) return noRoom(icon);
                    }
                }
            }
            writePosition.invoke(model, info, DESKTOP, screen, target.x, target.y, size.width(), size.height());
            cellX.setInt(params, target.x);
            cellY.setInt(params, target.y);
            tmpCellX.setInt(params, target.x);
            tmpCellY.setInt(params, target.y);
            cellHSpan.setInt(params, size.width());
            cellVSpan.setInt(params, size.height());
        } finally {
            markOccupied.invoke(page, icon);
        }
        refresh(icon);
        ((View) page).requestLayout();
        return true;
    }

    private Point nearestVacant(Object grid, int x, int y, int maxX, int maxY, LargeFolderSize size, int limit)
            throws ReflectiveOperationException {
        Point result = null;
        int best = limit;
        for (int row = 0; row <= maxY; row++) {
            for (int column = 0; column <= maxX; column++) {
                int distance = Math.abs(row - y) + Math.abs(column - x);
                Point test = new Point(column, row);
                if (distance < best && vacant(grid, test, size)) {
                    result = test;
                    best = distance;
                }
            }
        }
        return result;
    }

    private boolean vacant(Object grid, Point cell, LargeFolderSize size) throws ReflectiveOperationException {
        return (boolean) isRegionVacant.invoke(grid, cell.x, cell.y, size.width(), size.height());
    }

    private static boolean noRoom(View icon) {
        Toast.makeText(icon.getContext(), label(icon, "这一页没有足够空间", "Not enough space on this page"),
                Toast.LENGTH_SHORT).show();
        return false;
    }

    static String label(View view, String chinese, String english) {
        return "zh".equals(view.getResources().getConfiguration().getLocales().get(0).getLanguage())
                ? chinese : english;
    }

    static void report(Throwable error) {
        android.util.Log.w("PixelLauncherTools", "Large folder action unavailable", error);
    }
}
