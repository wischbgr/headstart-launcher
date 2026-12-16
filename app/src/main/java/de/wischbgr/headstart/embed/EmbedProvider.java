package de.wischbgr.headstart.embed;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Process;

/**
 * Not exported: only the system can reach it. The App window root helper (running as the system
 * user, see Helper) calls "register" here to hand Headstart its binder.
 */
public final class EmbedProvider extends ContentProvider {

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!"register".equals(method) || extras == null) return null;
        if (Binder.getCallingUid() != Process.SYSTEM_UID) return null;
        IBinder helper = extras.getBinder("helper");
        if (helper != null) HelperClient.onRegistered(helper);
        return new Bundle();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
