package de.wischbgr.headstart.model;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The dashboard layout, kept in memory and saved as one JSON file (written atomically). */
public final class DashboardStore {

    private static final String TAG = "DashboardStore";

    private final AtomicFile file;
    private final List<DashboardItem> items = new ArrayList<>();
    private int cols;
    private int rows;
    private long nextId = 1;

    public DashboardStore(Context context) {
        file = new AtomicFile(new File(context.getFilesDir(), "dashboard.json"));
    }

    public int getCols() {
        return cols;
    }

    public int getRows() {
        return rows;
    }

    /** Live list. Change it only through this class or DashboardView, then call {@link #save()}. */
    public List<DashboardItem> getItems() {
        return items;
    }

    public void load(int prefCols, int prefRows) {
        items.clear();
        cols = prefCols;
        rows = prefRows;
        try {
            JSONObject json = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
            cols = json.optInt("cols", prefCols);
            rows = json.optInt("rows", prefRows);
            nextId = json.optLong("nextId", 1);
            JSONArray arr = json.optJSONArray("items");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    DashboardItem item = DashboardItem.fromJson(arr.getJSONObject(i));
                    items.add(item);
                    nextId = Math.max(nextId, item.id + 1);
                }
            }
        } catch (FileNotFoundException e) {
            // First start: empty dashboard.
        } catch (Exception e) {
            Log.w(TAG, "Could not read dashboard, starting empty", e);
        }
        if (cols != prefCols || rows != prefRows) setGrid(prefCols, prefRows);
    }

    /** Replaces the layout with another one (a restored backup) and saves it. */
    public void replace(JSONObject json, int prefCols, int prefRows) throws java.io.IOException {
        FileOutputStream out = file.startWrite();
        try {
            out.write(json.toString(1).getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (Exception e) {
            file.failWrite(out);
            throw e instanceof java.io.IOException ? (java.io.IOException) e : new java.io.IOException(e);
        }
        load(prefCols, prefRows);
    }

    public void save() {
        FileOutputStream out = null;
        try {
            JSONObject json = new JSONObject();
            json.put("cols", cols);
            json.put("rows", rows);
            json.put("nextId", nextId);
            JSONArray arr = new JSONArray();
            for (DashboardItem item : items) arr.put(item.toJson());
            json.put("items", arr);
            out = file.startWrite();
            out.write(json.toString(1).getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (Exception e) {
            Log.e(TAG, "Saving dashboard failed", e);
            if (out != null) file.failWrite(out);
        }
    }

    public long newId() {
        return nextId++;
    }

    public void add(DashboardItem item) {
        items.add(item);
        save();
    }

    public void remove(DashboardItem item) {
        items.remove(item);
        save();
    }

    /** The list order is the stacking order: last = on top. */
    public void moveToFront(DashboardItem item) {
        if (items.remove(item)) {
            items.add(item);
            save();
        }
    }

    public void moveToBack(DashboardItem item) {
        if (items.remove(item)) {
            items.add(0, item);
            save();
        }
    }

    /** Changes the grid size and scales every item's position and span to the new grid. */
    public void setGrid(int newCols, int newRows) {
        if (newCols == cols && newRows == rows) return;
        float sx = newCols / (float) cols;
        float sy = newRows / (float) rows;
        for (DashboardItem it : items) {
            int w = Math.min(newCols, Math.max(1, Math.round(it.w * sx)));
            int h = Math.min(newRows, Math.max(1, Math.round(it.h * sy)));
            it.x = clamp(Math.round(it.x * sx), 0, newCols - w);
            it.y = clamp(Math.round(it.y * sy), 0, newRows - h);
            it.w = w;
            it.h = h;
        }
        cols = newCols;
        rows = newRows;
        save();
    }

    public boolean isFree(int x, int y, int w, int h, DashboardItem exclude) {
        if (x < 0 || y < 0 || x + w > cols || y + h > rows) return false;
        for (DashboardItem it : items) {
            if (it != exclude && it.overlaps(x, y, w, h)) return false;
        }
        return true;
    }

    /** First free top-left cell for a w×h item (row by row), or null if there is none. */
    public int[] findFree(int w, int h) {
        for (int y = 0; y + h <= rows; y++) {
            for (int x = 0; x + w <= cols; x++) {
                if (isFree(x, y, w, h, null)) return new int[]{x, y};
            }
        }
        return null;
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
