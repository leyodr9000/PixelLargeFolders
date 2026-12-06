package dev.pixelos.controls;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;

/** Keeps standalone preferences and reload requests in the independent app's storage. */
public final class StandaloneLauncherOptions extends LauncherOptions {
    public static final Uri RELOAD_URI = URI.buildUpon().appendPath("reload").build();
    public static final Uri LARGE_FOLDER_URI = URI.buildUpon().appendPath("large_folder").build();
    private static final String ENABLED = "taskbar_enabled";
    private static final String REQUEST = "reload_generation";
    private static final String ACKNOWLEDGED = "reload_acknowledged";
    private static final String FOLDER_COLOR = "folder_color";
    private static final String FOLDER_OPACITY = "folder_opacity";
    private static final String FOLDER_ICON_SCALE = "folder_icon_scale";
    private static final String FOLDER_PREVIEW_BLUR = "folder_preview_blur";
    private static final String IMPORTED = "folder_preferences_imported";
    private static final String OLD_PACKAGE = "dev.pixelos.launchertools";
    private static final String NEW_PACKAGE = "dev.pixelos.largefolders";
    private static final Uri LEGACY_URI = Uri.parse("content://" + OLD_PACKAGE + ".docksearch");
    private static final String FOLDER_RADIUS = "folder_radius";
    private static final String FOLDER_OPEN_ICON_SCALE = "folder_open_icon_scale";
    private static final String FOLDER_BLUR = "folder_blur";

    public record LargeFolderAppearance(int color, int opacity, int iconScale, int blur) {
        public static final int THEME_COLOR = 0;
        public static final int MIN_ICON_SCALE = 50;
        public static final int MAX_ICON_SCALE = 125;
        public static final LargeFolderAppearance DEFAULT = new LargeFolderAppearance(THEME_COLOR, 91, 100, 0);

        public LargeFolderAppearance {
            color = color == THEME_COLOR ? THEME_COLOR : color | 0xff000000;
            opacity = Math.clamp(opacity, 0, 100);
            iconScale = Math.clamp(iconScale, MIN_ICON_SCALE, MAX_ICON_SCALE);
            blur = Math.clamp(blur, 0, 100);
        }
    }

    public record LargeFolderOpenStyle(int cornerDp, int iconScale, int blur) {
        public static final LargeFolderOpenStyle DEFAULT = new LargeFolderOpenStyle(24, 100, 65);

        public LargeFolderOpenStyle {
            cornerDp = Math.clamp(cornerDp, 0, 40);
            iconScale = Math.clamp(iconScale, 60, 125);
            blur = Math.clamp(blur, 0, 100);
        }
    }

    private static SharedPreferences settings(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("launcher_tools", Context.MODE_PRIVATE);
    }

    public static boolean taskbarEnabled(Context context) {
        return settings(context).getBoolean(ENABLED, true);
    }

    public static void setTaskbarEnabled(Context context, boolean enabled) {
        settings(context).edit().putBoolean(ENABLED, enabled).apply();
    }

    public static LargeFolderAppearance largeFolderAppearance(Context context) {
        var prefs = folderSettings(context);
        var defaults = LargeFolderAppearance.DEFAULT;
        return new LargeFolderAppearance(prefs.getInt(FOLDER_COLOR, defaults.color()),
                prefs.getInt(FOLDER_OPACITY, defaults.opacity()),
                prefs.getInt(FOLDER_ICON_SCALE, defaults.iconScale()),
                prefs.getInt(FOLDER_PREVIEW_BLUR, defaults.blur()));
    }

    public static void saveLargeFolderAppearance(Context context, LargeFolderAppearance appearance) {
        settings(context).edit()
                .putInt(FOLDER_COLOR, appearance.color())
                .putInt(FOLDER_OPACITY, appearance.opacity())
                .putInt(FOLDER_ICON_SCALE, appearance.iconScale())
                .putInt(FOLDER_PREVIEW_BLUR, appearance.blur())
                .apply();
        context.getContentResolver().notifyChange(LARGE_FOLDER_URI, null);
    }

    public static LargeFolderAppearance largeFolderAppearanceForLauncher(Context context) {
        Bundle answer = context.getContentResolver().call(LARGE_FOLDER_URI, "large_folder", null, null);
        var defaults = LargeFolderAppearance.DEFAULT;
        return answer == null ? defaults
                : new LargeFolderAppearance(answer.getInt(FOLDER_COLOR, defaults.color()),
                        answer.getInt(FOLDER_OPACITY, defaults.opacity()),
                        answer.getInt(FOLDER_ICON_SCALE, defaults.iconScale()),
                        answer.getInt(FOLDER_PREVIEW_BLUR, defaults.blur()));
    }

    public static LargeFolderOpenStyle largeFolderOpenStyle(Context context) {
        var prefs = folderSettings(context);
        var defaults = LargeFolderOpenStyle.DEFAULT;
        return new LargeFolderOpenStyle(prefs.getInt(FOLDER_RADIUS, defaults.cornerDp()),
                prefs.getInt(FOLDER_OPEN_ICON_SCALE, defaults.iconScale()),
                prefs.getInt(FOLDER_BLUR, defaults.blur()));
    }

    public static void saveLargeFolderOpenStyle(Context context, LargeFolderOpenStyle style) {
        settings(context).edit()
                .putInt(FOLDER_RADIUS, style.cornerDp())
                .putInt(FOLDER_OPEN_ICON_SCALE, style.iconScale())
                .putInt(FOLDER_BLUR, style.blur())
                .apply();
        context.getContentResolver().notifyChange(LARGE_FOLDER_URI, null);
    }

    public static LargeFolderOpenStyle largeFolderOpenStyleForLauncher(Context context) {
        Bundle answer = context.getContentResolver().call(LARGE_FOLDER_URI, "large_folder", null, null);
        var defaults = LargeFolderOpenStyle.DEFAULT;
        return answer == null ? defaults
                : new LargeFolderOpenStyle(answer.getInt(FOLDER_RADIUS, defaults.cornerDp()),
                        answer.getInt(FOLDER_OPEN_ICON_SCALE, defaults.iconScale()),
                        answer.getInt(FOLDER_BLUR, defaults.blur()));
    }

    private static synchronized SharedPreferences folderSettings(Context context) {
        var prefs = settings(context);
        if (!NEW_PACKAGE.equals(context.getPackageName()) || prefs.getBoolean(IMPORTED, false)) return prefs;
        Bundle snapshot;
        try {
            snapshot = context.getContentResolver().call(LEGACY_URI, "export_folder_settings", null, null);
        } catch (IllegalArgumentException | UnsupportedOperationException | SecurityException error) {
            return prefs;
        }
        if (snapshot == null) return prefs;
        var edit = prefs.edit();
        for (String key : new String[]{FOLDER_COLOR, FOLDER_OPACITY, FOLDER_ICON_SCALE,
                FOLDER_RADIUS, FOLDER_OPEN_ICON_SCALE, FOLDER_BLUR}) {
            if (!prefs.contains(key) && snapshot.containsKey(key)) edit.putInt(key, snapshot.getInt(key));
        }
        edit.putBoolean(IMPORTED, true).commit();
        return prefs;
    }

    private static Bundle folderBundle(Context context) {
        var appearance = largeFolderAppearance(context);
        var openStyle = largeFolderOpenStyle(context);
        var answer = new Bundle();
        answer.putInt(FOLDER_COLOR, appearance.color());
        answer.putInt(FOLDER_OPACITY, appearance.opacity());
        answer.putInt(FOLDER_ICON_SCALE, appearance.iconScale());
        answer.putInt(FOLDER_PREVIEW_BLUR, appearance.blur());
        answer.putInt(FOLDER_RADIUS, openStyle.cornerDp());
        answer.putInt(FOLDER_OPEN_ICON_SCALE, openStyle.iconScale());
        answer.putInt(FOLDER_BLUR, openStyle.blur());
        return answer;
    }

    public static synchronized long requestReload(Context context) {
        var prefs = settings(context);
        long generation = prefs.getLong(REQUEST, 0) + 1;
        if (!prefs.edit().putLong(REQUEST, generation).commit()) {
            throw new IllegalStateException("Could not save the reload request");
        }
        context.getContentResolver().notifyChange(RELOAD_URI, null);
        return generation;
    }

    public static boolean acknowledged(Context context, long generation) {
        return settings(context).getLong(ACKNOWLEDGED, 0) == generation;
    }

    public static boolean taskbarEnabledForLauncher(Context context) {
        Bundle options = context.getContentResolver().call(URI, "read", null, null);
        return options != null && options.getBoolean(ENABLED);
    }

    public static long reloadGenerationForLauncher(Context context) {
        Bundle result = context.getContentResolver().call(URI, "reload_state", null, null);
        return result == null ? 0 : result.getLong(REQUEST);
    }

    public static boolean acknowledgeFromLauncher(Context context, long generation) {
        Bundle request = new Bundle();
        request.putLong(REQUEST, generation);
        Bundle result = context.getContentResolver().call(URI, "acknowledge_reload", null, request);
        return result != null && result.getBoolean(ACKNOWLEDGED);
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        if ("export_folder_settings".equals(method)) {
            Context context = getContext();
            if (!OLD_PACKAGE.equals(context.getPackageName()) || !NEW_PACKAGE.equals(getCallingPackage())
                    || context.getPackageManager().checkSignatures(OLD_PACKAGE, NEW_PACKAGE)
                    != PackageManager.SIGNATURE_MATCH) {
                throw new SecurityException();
            }
            return folderBundle(context);
        }
        enforceLauncher();
        if ("large_folder".equals(method)) return folderBundle(getContext());

        var prefs = settings(getContext());
        if ("read".equals(method)) {
            Bundle answer = super.call(method, arg, extras);
            answer.putBoolean(ENABLED, prefs.getBoolean(ENABLED, true));
            return answer;
        }
        Bundle answer = new Bundle();
        synchronized (StandaloneLauncherOptions.class) {
            if ("reload_state".equals(method)) {
                answer.putLong(REQUEST, prefs.getLong(REQUEST, 0));
            } else if ("acknowledge_reload".equals(method)) {
                long generation = extras == null ? 0 : extras.getLong(REQUEST);
                boolean current = generation > 0 && generation == prefs.getLong(REQUEST, 0)
                        && generation > prefs.getLong(ACKNOWLEDGED, 0);
                answer.putBoolean(ACKNOWLEDGED,
                        current && prefs.edit().putLong(ACKNOWLEDGED, generation).commit());
            } else {
                throw new UnsupportedOperationException(method);
            }
        }
        return answer;
    }
}
