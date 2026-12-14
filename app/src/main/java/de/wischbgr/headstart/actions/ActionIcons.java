package de.wischbgr.headstart.actions;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Icons of action tiles, rendered once when the action is added and saved as PNG
 * ({@code files/actions/<id>.png} and {@code <id>_badge.png}). Tiles then only decode two small
 * files, whatever kind of action they are.
 */
public final class ActionIcons {

    private static final String TAG = "ActionIcons";
    private static final int SIZE_DP = 128;

    private ActionIcons() {
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "actions");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    private static File iconFile(Context c, long id) {
        return new File(dir(c), id + ".png");
    }

    private static File badgeFile(Context c, long id) {
        return new File(dir(c), id + "_badge.png");
    }

    /** @param badge may be null (no badge, e.g. when the icon already is the app icon) */
    public static void save(Context c, long id, Drawable icon, Drawable badge) {
        int size = Math.round(SIZE_DP * c.getResources().getDisplayMetrics().density);
        write(render(icon, size), iconFile(c, id));
        if (badge != null) write(render(badge, size / 2), badgeFile(c, id));
    }

    public static void save(Context c, long id, Bitmap icon, Drawable badge) {
        write(icon, iconFile(c, id));
        if (badge != null) {
            int size = Math.round(SIZE_DP * c.getResources().getDisplayMetrics().density);
            write(render(badge, size / 2), badgeFile(c, id));
        }
    }

    /** @return {icon, badge}; either may be null */
    public static Bitmap[] load(Context c, long id) {
        return new Bitmap[]{decode(iconFile(c, id)), decode(badgeFile(c, id))};
    }

    public static void delete(Context c, long id) {
        //noinspection ResultOfMethodCallIgnored
        iconFile(c, id).delete();
        //noinspection ResultOfMethodCallIgnored
        badgeFile(c, id).delete();
    }

    private static Bitmap render(Drawable d, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, size, size);
        d.draw(new Canvas(b));
        return b;
    }

    private static void write(Bitmap b, File f) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException e) {
            Log.w(TAG, "Saving " + f + " failed", e);
        }
    }

    private static Bitmap decode(File f) {
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.HARDWARE;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
    }
}
