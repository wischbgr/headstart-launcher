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

    /** Every item: the dashboard's, and those on the pages of its stacks (after their stack). */
    public List<DashboardItem> allItems() {
        List<DashboardItem> all = new ArrayList<>();
        for (DashboardItem it : items) {
            all.add(it);
            if (it.pages != null) for (List<DashboardItem> p : it.pages) all.addAll(p);
        }
        return all;
    }

    /** The item with this id, on the dashboard or in a stack; null if there is none. */
    public DashboardItem find(long id) {
        for (DashboardItem it : allItems()) if (it.id == id) return it;
        return null;
    }

    /** The stack an item is on, or null if it is on the dashboard itself (or unknown). */
    public DashboardItem stackOf(DashboardItem item) {
        for (DashboardItem it : items) {
            if (it.pages == null) continue;
            for (List<DashboardItem> p : it.pages) if (p.contains(item)) return it;
        }
        return null;
    }

    /** The list an item is in: the dashboard's or a stack page's; null if it is in none. */
    private List<DashboardItem> listOf(DashboardItem item) {
        if (items.contains(item)) return items;
        for (DashboardItem it : items) {
            if (it.pages == null) continue;
            for (List<DashboardItem> p : it.pages) if (p.contains(item)) return p;
        }
        return null;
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
                }
            }
            for (DashboardItem item : allItems()) nextId = Math.max(nextId, item.id + 1);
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

    /** Removes the item from the dashboard or from the stack page it is on. */
    public void remove(DashboardItem item) {
        List<DashboardItem> list = listOf(item);
        if (list != null) list.remove(item);
        save();
    }

    /** The list order is the stacking order: last = on top (within the dashboard or a stack page). */
    public void moveToFront(DashboardItem item) {
        List<DashboardItem> list = listOf(item);
        if (list != null && list.remove(item)) {
            list.add(item);
            save();
        }
    }

    public void moveToBack(DashboardItem item) {
        List<DashboardItem> list = listOf(item);
        if (list != null && list.remove(item)) {
            list.add(0, item);
            save();
        }
    }

    /**
     * After a stack got a new size: what no longer fits on its pages is moved in, and shrunk where
     * it is larger than the stack. Returns true if anything changed (not saved).
     */
    public static boolean fitStack(DashboardItem stack) {
        if (stack.pages == null) return false;
        boolean changed = false;
        for (List<DashboardItem> p : stack.pages) {
            for (DashboardItem it : p) {
                int w = Math.min(it.w, stack.w);
                int h = Math.min(it.h, stack.h);
                int x = clamp(it.x, 0, stack.w - w);
                int y = clamp(it.y, 0, stack.h - h);
                if (w != it.w || h != it.h || x != it.x || y != it.y) {
                    it.x = x;
                    it.y = y;
                    it.w = w;
                    it.h = h;
                    changed = true;
                }
            }
        }
        return changed;
    }

    /** Changes the grid size and scales every item's position and span to the new grid. */
    public void setGrid(int newCols, int newRows) {
        if (newCols == cols && newRows == rows) return;
        float sx = newCols / (float) cols;
        float sy = newRows / (float) rows;
        for (DashboardItem it : items) {
            scale(it, sx, sy, newCols, newRows);
            if (it.pages == null) continue;
            // A stack's pages are grids of the stack's size: their items scale the same way.
            for (List<DashboardItem> p : it.pages) for (DashboardItem c : p) scale(c, sx, sy, it.w, it.h);
        }
        cols = newCols;
        rows = newRows;
        save();
    }

    private static void scale(DashboardItem it, float sx, float sy, int cols, int rows) {
        int w = Math.min(cols, Math.max(1, Math.round(it.w * sx)));
        int h = Math.min(rows, Math.max(1, Math.round(it.h * sy)));
        it.x = clamp(Math.round(it.x * sx), 0, cols - w);
        it.y = clamp(Math.round(it.y * sy), 0, rows - h);
        it.w = w;
        it.h = h;
    }

    /** First free top-left cell for a w×h item on the dashboard (row by row), or null if there is none. */
    public int[] findFree(int w, int h) {
        return findFree(items, cols, rows, w, h);
    }

    /** First free top-left cell for a w×h item among these items on a cols × rows grid, or null. */
    public static int[] findFree(List<DashboardItem> list, int cols, int rows, int w, int h) {
        for (int y = 0; y + h <= rows; y++) {
            for (int x = 0; x + w <= cols; x++) {
                boolean free = true;
                for (DashboardItem it : list) {
                    if (it.overlaps(x, y, w, h)) {
                        free = false;
                        break;
                    }
                }
                if (free) return new int[]{x, y};
            }
        }
        return null;
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
