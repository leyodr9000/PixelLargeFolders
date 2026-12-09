package dev.pixelos.controls;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;

/** Keeps standalone preferences and reload requests in the independent app's storage. */
public final class StandaloneLauncherOptions extends LauncherOptions {
    public static final Uri RELOAD_URI = URI.buildUpon().appendPath("reload").build();
    public static final Uri LARGE_FOLDER_URI = URI.buildUpon().appendPath("large_folder").build();
    private static final String REQUEST = "reload_generation";
    private static final String ACKNOWLEDGED = "reload_acknowledged";
    private static final String FOLDER_COLOR = "folder_color";
    private static final String FOLDER_OPACITY = "folder_opacity";
    private static final String FOLDER_ICON_SCALE = "folder_icon_scale";
    private static final String FOLDER_PREVIEW_BLUR = "folder_preview_blur";
    private static final String FOLDER_RADIUS = "folder_radius";
    private static final String FOLDER_OPEN_ICON_SCALE = "folder_open_icon_scale";
    private static final String FOLDER_BLUR = "folder_blur";
    private static final String LARGE_FOLDER_LAYOUT = "large_folder_layout";
    private static final String HIDE_DOCK_SEARCH = "hide_dock_search";

    public enum LargeFolderLayout {
        DEFAULT("default"),
        COLOROS("coloros"),
        HYPEROS("hyperos");

        private final String value;

        LargeFolderLayout(String value) {
            this.value = value;
        }

        private static LargeFolderLayout fromValue(String value) {
            if (COLOROS.value.equals(value)) return COLOROS;
            if (HYPEROS.value.equals(value)) return HYPEROS;
            return DEFAULT;
        }
    }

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

    public static boolean hideDockSearch(Context context) {
        return settings(context).getBoolean(HIDE_DOCK_SEARCH, false);
    }

    public static void saveHideDockSearch(Context context, boolean hidden) {
        settings(context).edit().putBoolean(HIDE_DOCK_SEARCH, hidden).apply();
    }

    public static boolean hideDockSearchForLauncher(Context context) {
        Bundle answer = context.getContentResolver().call(URI, "dock_search", null, null);
        return answer != null && answer.getBoolean(HIDE_DOCK_SEARCH);
    }

    public static LargeFolderAppearance largeFolderAppearance(Context context) {
        var prefs = settings(context);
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

    public record LargeFolderPreviewSettings(LargeFolderAppearance appearance, LargeFolderLayout layout) { }

    public static LargeFolderLayout largeFolderLayout(Context context) {
        return LargeFolderLayout.fromValue(settings(context).getString(
                LARGE_FOLDER_LAYOUT, LargeFolderLayout.DEFAULT.value));
    }

    public static void saveLargeFolderLayout(Context context, LargeFolderLayout layout) {
        settings(context).edit().putString(LARGE_FOLDER_LAYOUT, layout.value).apply();
        context.getContentResolver().notifyChange(LARGE_FOLDER_URI, null);
    }

    public static LargeFolderPreviewSettings largeFolderPreviewSettingsForLauncher(Context context) {
        Bundle answer = context.getContentResolver().call(LARGE_FOLDER_URI, "large_folder", null, null);
        var defaults = LargeFolderAppearance.DEFAULT;
        if (answer == null) return new LargeFolderPreviewSettings(defaults, LargeFolderLayout.DEFAULT);
        var appearance = new LargeFolderAppearance(answer.getInt(FOLDER_COLOR, defaults.color()),
                answer.getInt(FOLDER_OPACITY, defaults.opacity()),
                answer.getInt(FOLDER_ICON_SCALE, defaults.iconScale()),
                answer.getInt(FOLDER_PREVIEW_BLUR, defaults.blur()));
        return new LargeFolderPreviewSettings(appearance,
                LargeFolderLayout.fromValue(answer.getString(LARGE_FOLDER_LAYOUT)));
    }

    public static LargeFolderOpenStyle largeFolderOpenStyle(Context context) {
        var prefs = settings(context);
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

    private static Bundle folderBundle(Context context) {
        var appearance = largeFolderAppearance(context);
        var openStyle = largeFolderOpenStyle(context);
        var answer = new Bundle();
        answer.putInt(FOLDER_COLOR, appearance.color());
        answer.putInt(FOLDER_OPACITY, appearance.opacity());
        answer.putInt(FOLDER_ICON_SCALE, appearance.iconScale());
        answer.putInt(FOLDER_PREVIEW_BLUR, appearance.blur());
        answer.putString(LARGE_FOLDER_LAYOUT, largeFolderLayout(context).value);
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
        enforceLauncher();
        if ("large_folder".equals(method)) return folderBundle(getContext());
        if ("dock_search".equals(method)) {
            var answer = new Bundle();
            answer.putBoolean(HIDE_DOCK_SEARCH, hideDockSearch(getContext()));
            return answer;
        }

        var prefs = settings(getContext());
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
