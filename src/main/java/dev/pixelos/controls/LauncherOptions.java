package dev.pixelos.controls;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;

/** Shared launcher compatibility and read-only provider contract. */
public class LauncherOptions extends ContentProvider {
    public static final String PIXEL_LAUNCHER = "com.google.android.apps.nexuslauncher";
    public static final int SUPPORTED_LAUNCHER_VERSION = 907;
    public static final int SUPPORTED_ANDROID_API = 37;
    public static final Uri URI = Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".folders");

    protected final void enforceLauncher() {
        if (!PIXEL_LAUNCHER.equals(getCallingPackage())) throw new SecurityException();
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { throw new UnsupportedOperationException(); }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
}
