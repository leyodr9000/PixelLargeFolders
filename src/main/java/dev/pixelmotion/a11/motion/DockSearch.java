package dev.pixelmotion.a11.motion;

import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Rect;
import android.util.Log;
import android.view.View;
import dev.pixelos.controls.StandaloneLauncherOptions;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Hides the bottom search bar for Pixel Launcher 907 portrait phone profiles. */
final class DockSearch {
    private static final String L = "com.android.launcher3.";
    private final Class<?> dp, hp, props;
    private final Field hotseat, properties, phone, landscape, inline, bar, height;
    private final Method toBuilder, build;
    private final ThreadLocal<Boolean> buildingReference = new ThreadLocal<>();
    private final Map<Object, Object> references = new WeakHashMap<>();

    private DockSearch(ClassLoader loader) throws ReflectiveOperationException {
        dp = Motion.load(L + "DeviceProfile", loader);
        hotseat = Motion.field(dp, "mHotseatProfile");
        hp = hotseat.getType();
        properties = Motion.field(dp, "mDeviceProperties");
        props = properties.getType();
        phone = Motion.field(props, "isPhone");
        landscape = Motion.field(props, "isLandscape");
        inline = Motion.field(hp, "isQsbInline");
        bar = Motion.field(hp, "barSizePx");
        height = Motion.field(hp, "qsbHeight");
        toBuilder = Motion.method(dp, "toBuilder");
        build = Motion.method(toBuilder.getReturnType(), "build");
    }

    static DockSearch install(XposedInterface api, ClassLoader loader, Application app)
            throws ReflectiveOperationException {
        boolean hidden = StandaloneLauncherOptions.hideDockSearchForLauncher(app);
        var dockSearch = new DockSearch(loader);
        dockSearch.installHooks(api, loader, app, hidden);
        if (hidden) api.log(Log.INFO, "PixelLargeFolders", "Bottom search bar hidden for portrait phone profiles");
        return dockSearch;
    }

    private boolean portraitPhone(Object p) throws IllegalAccessException {
        return phone.getBoolean(p) && !landscape.getBoolean(p);
    }

    Object hiddenReference(Object profile) throws ReflectiveOperationException {
        if (!portraitPhone(properties.get(profile)) || inline.getBoolean(hotseat.get(profile))) return null;
        if (!references.containsKey(profile)) {
            buildingReference.set(true);
            try {
                Object reference = build.invoke(toBuilder.invoke(profile));
                references.put(profile, height.getInt(hotseat.get(reference)) == 0 ? reference : null);
            } finally {
                buildingReference.remove();
            }
        }
        return references.get(profile);
    }

    private void installHooks(XposedInterface api, ClassLoader loader, Context app, boolean hideSearch)
            throws ReflectiveOperationException {
        var factory = Motion.load(hp.getName() + "$Factory", loader);
        var workspace = Motion.field(dp, "mWorkspaceProfile").getType();
        var create = factory.getDeclaredMethod("createHotseatProfile",
                Motion.load(L + "deviceprofile.HotseatProfileInitialValues", loader), workspace, boolean.class,
                Motion.load(L + "InvariantDeviceProfile", loader), Motion.load(L + "InvariantDeviceProfile$DisplayOptionSpec", loader),
                props, int.class, boolean.class);
        var visualHeight = Motion.field(hp, "qsbVisualHeight");
        var space = Motion.field(hp, "qsbSpace");
        // Workspace chooses its row and icon sizes *before* createHotseatProfile. Match
        // PLE's zero qsb_widget_height input at that earlier stage, not by translating views.
        ThreadLocal<Boolean> building = hookProfileSearchHeight(api, loader, app, hideSearch);
        // The final dock also drops the remaining search-to-icon spacing. Do not change its
        // width or bottom margin, or deduct the original resource height for a second time.
        LauncherHooks.hook(create, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws Throwable {
                Object h = call.getResult();
                if (h == null || !Boolean.TRUE.equals(building.get()) || !portraitPhone(call.args[5])
                        || Boolean.TRUE.equals(call.args[2]) || inline.getBoolean(h)) return;
                bar.setInt(h, Math.max(0, bar.getInt(h) - visualHeight.getInt(h) - space.getInt(h)));
                visualHeight.setInt(h, 0);
                space.setInt(h, 0);
                height.setInt(h, 0);
            }
        });
        if (!hideSearch) return;
        var seat = Motion.load(L + "Hotseat", loader);
        var qsb = Motion.field(seat, "mQsb");
        var activity = Motion.field(Motion.load(L + "CellLayout", loader), "mActivity");
        var getDp = activity.getType().getMethod("getDeviceProfile");
        var insets = seat.getDeclaredMethod("setInsets", Rect.class);
        var alpha = seat.getDeclaredMethod("setQsbAlpha", float.class, int.class);
        Set<Object> hidden = Collections.newSetFromMap(new WeakHashMap<>());
        LauncherHooks.hook(insets, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws Throwable {
                if (call.hasThrowable()) return;
                Object profile = getDp.invoke(activity.get(call.thisObject));
                Object h = hotseat.get(profile);
                if (portraitPhone(properties.get(profile)) && !inline.getBoolean(h) && height.getInt(h) == 0) {
                    hidden.add(call.thisObject);
                    ((View) qsb.get(call.thisObject)).setVisibility(View.GONE);
                } else hidden.remove(call.thisObject);
            }
        });
        LauncherHooks.hook(alpha, new LauncherHooks.Callback() {
            @Override protected void after(Call call) throws Throwable {
                if (!call.hasThrowable() && hidden.contains(call.thisObject)) {
                    View v = (View) qsb.get(call.thisObject);
                    if (v.getVisibility() != View.GONE) v.setVisibility(View.GONE);
                }
            }
        });
    }

    @SuppressWarnings("DiscouragedApi")
    private ThreadLocal<Boolean> hookProfileSearchHeight(XposedInterface api, ClassLoader loader, Context app,
            boolean hideSearch) throws ReflectiveOperationException {
        String launcherPackage = app.getPackageName();
        int id = app.getResources().getIdentifier("qsb_widget_height", "dimen", launcherPackage);
        if (id == 0) throw new IllegalStateException("Missing launcher qsb_widget_height");
        var builder = Motion.load(L + "DeviceProfile$Builder", loader);
        var bounds = Motion.field(builder, "mWindowBounds");
        var info = Motion.field(builder, "mInfo");
        var external = Motion.field(builder, "mIsExternalDisplay");
        var inv = Motion.field(builder, "mInv");
        var fixedLandscape = Motion.field(inv.getType(), "isFixedLandscape");
        var isLandscape = bounds.getType().getMethod("isLandscape");
        var large = info.getType().getMethod("isLargeScreen", bounds.getType());
        var size = Resources.class.getMethod("getDimensionPixelSize", int.class);
        ThreadLocal<Boolean> building = new ThreadLocal<>();
        // Other profiles can be built on this same thread (including nested calls). Do not
        // base eligibility on the current screen orientation or globally override drawer resources.
        api.hook(build).intercept(chain -> {
            Boolean previous = building.get();
            try {
                Object b = chain.getThisObject(), w = bounds.get(b);
                boolean eligible = (hideSearch || Boolean.TRUE.equals(buildingReference.get()))
                        && w != null && !external.getBoolean(b) && !fixedLandscape.getBoolean(inv.get(b))
                        && Boolean.FALSE.equals(isLandscape.invoke(w)) && Boolean.FALSE.equals(large.invoke(info.get(b), w));
                building.set(eligible);
                return chain.proceed();
            } finally {
                if (previous == null) building.remove();
                else building.set(previous);
            }
        });
        api.hook(size).intercept(chain -> {
            if ((int) chain.getArg(0) == id && Boolean.TRUE.equals(building.get())
                    && launcherPackage.equals(((Resources) chain.getThisObject()).getResourcePackageName(id))) return 0;
            return chain.proceed();
        });
        // ART may have inlined Resources.getDimensionPixelSize into the profile builder.
        api.deoptimize(build);
        return building;
    }

}
