package com.example.myapplication;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 回收站：删掉的文件/文件夹整体挪进 Android/data/<包名>/files/.回收站/时间戳/ 下，
 * 原始位置记在偏好里，恢复时原样搬回去。删除时把那会儿的颜色模板一起存进记录，
 * 恢复后模块仍是删掉时的样子。
 */
public final class TrashStore {

    /** 回收站目录名，以点开头，正常浏览不会显示 */
    public static final String TRASH_DIR_NAME = ".回收站";
    private static final String ITEMS_KEY = "trash_items";
    /** 回收站从 中转站 搬进 files 只搬一次 */
    private static final String MOVE_DONE_KEY = "trash_move_done";

    private TrashStore() {
    }

    /** 回收站放应用私有外部目录，外面清理工具碰不到 */
    public static File trashDir(Context c) {
        File ext = c.getExternalFilesDir(null);
        if (ext == null) ext = new File(c.getFilesDir(), "ext");
        return new File(ext, TRASH_DIR_NAME);
    }

    /** 老版本回收站在 中转站/.回收站，第一次启动时原样搬过来，记录里的时间戳不变 */
    public static void migrateIfNeeded(Context c) {
        if (c == null) return;
        SharedPreferences p = prefs(c);
        if (p.getBoolean(MOVE_DONE_KEY, false)) return;
        File old = new File(new File(android.os.Environment.getExternalStorageDirectory(),
                MirrorStore.ROOT_NAME), TRASH_DIR_NAME);
        File dest = trashDir(c);
        if (old.isDirectory()) {
            File[] kids = old.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    File target = new File(dest, k.getName());
                    if (target.exists()) continue;
                    if (!dest.exists()) dest.mkdirs();
                    if (!k.renameTo(target)) {
                        if (copyRecursively(k, target)) deleteRecursively(k);
                    }
                }
            }
            File[] left = old.listFiles();
            // 只有搬空了才删旧目录，没搬完的留在原处，绝不连数据一起删
            if (left == null || left.length == 0) old.delete();
        }
        p.edit().putBoolean(MOVE_DONE_KEY, true).apply();
    }

    /** 回收站里的一条记录 */
    public static class Item {
        public String stamp;      // 存放用的一级目录名
        public String name;       // 原始名称
        public String origin;     // 原始绝对路径
        public boolean dir;
        public long time;         // 删除时间
        /** 删除那一刻的颜色模板（-1 表示当时没有单独记录） */
        public int bornBg = -1;
        public int bornFg = -1;
        public int bornFont = -1;
        public int manualBg = -1;
        public int manualFg = -1;
        public int hideMark = -1;

        public File storedFile(Context c) {
            return new File(new File(trashDir(c), stamp), name);
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** 删除 → 移进回收站；颜色模板一并记下，成功返回 true */
    public static boolean moveToTrash(Context c, File target) {
        if (target == null || !target.exists()) return false;
        File base = trashDir(c);
        if (!base.exists() && !base.mkdirs()) return false;

        String stamp = String.valueOf(System.currentTimeMillis());
        File slot = new File(base, stamp);
        int n = 2;
        while (slot.exists()) {
            stamp = System.currentTimeMillis() + "_" + n;
            slot = new File(base, stamp);
            n++;
        }
        if (!slot.mkdirs()) return false;

        File dest = new File(slot, target.getName());
        if (!target.renameTo(dest)) {
            if (!copyRecursively(target, dest)) {
                slot.delete();
                return false;
            }
            deleteRecursively(target);
        }

        Item item = new Item();
        item.stamp = stamp;
        item.name = target.getName();
        item.origin = target.getAbsolutePath();
        item.dir = target.isDirectory();
        item.time = System.currentTimeMillis();
        captureStyle(c, item);
        addItem(prefs(c), item);
        return true;
    }

    /** 把模块此刻的颜色模板抄进回收站记录 */
    private static void captureStyle(Context c, Item item) {
        SharedPreferences p = prefs(c);
        String path = canonicalOf(new File(item.origin));
        item.bornBg = p.getInt(MainActivity.BORN_BG_PREFIX + path, -1);
        item.bornFg = p.getInt(MainActivity.BORN_FG_PREFIX + path, -1);
        item.bornFont = p.getInt(MainActivity.BORN_FONT_PREFIX + path, -1);
        item.manualBg = p.getInt(MainActivity.COLOR_PREFIX + path, -1);
        item.manualFg = p.getInt(MainActivity.TEXT_COLOR_PREFIX + path, -1);
        item.hideMark = p.getInt(MainActivity.HIDE_PREFIX + path, -1);
        // 文件夹里的子项也一起存，恢复整个目录时颜色不会缺
    }

    private static String canonicalOf(File f) {
        try {
            return f.getCanonicalPath();
        } catch (java.io.IOException e) {
            return f.getAbsolutePath();
        }
    }

    /** 全部记录，最新删除的排在最前 */
    public static List<Item> list(Context c) {
        List<Item> out = new ArrayList<>();
        String s = prefs(c).getString(ITEMS_KEY, null);
        if (s == null) return out;
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Item item = new Item();
                item.stamp = o.optString("stamp");
                item.name = o.optString("name");
                item.origin = o.optString("origin");
                item.dir = o.optBoolean("dir");
                item.time = o.optLong("time");
                item.bornBg = o.optInt("bornBg", -1);
                item.bornFg = o.optInt("bornFg", -1);
                item.bornFont = o.optInt("bornFont", -1);
                item.manualBg = o.optInt("manualBg", -1);
                item.manualFg = o.optInt("manualFg", -1);
                item.hideMark = o.optInt("hide", -1);
                if (item.stamp.isEmpty() || item.name.isEmpty()) continue;
                out.add(item);
            }
        } catch (Exception ignored) {
        }
        out.sort((a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    /** 恢复一条：搬回原位置，重名自动加序号；颜色模板按记录还原 */
    public static boolean restore(Context c, Item item) {
        File src = item.storedFile(c);
        if (!src.exists()) {
            removeItem(prefs(c), item.stamp);
            return false;
        }
        File origin = new File(item.origin);
        File parent = origin.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        File dest = uniqueTarget(origin);
        boolean ok;
        if (src.renameTo(dest)) {
            ok = true;
        } else {
            ok = copyRecursively(src, dest);
            if (ok) deleteRecursively(src);
        }
        if (!ok) return false;

        // 从回收站恢复等于文件重新出现在外面，镜像里补一份回去
        MirrorStore.sync(c, dest);
        restoreStyle(c, dest, item);

        File slot = src.getParentFile();
        if (slot != null) slot.delete();   // 空的存放目录一并清掉
        removeItem(prefs(c), item.stamp);
        return true;
    }

    /** 把删除时记下的颜色模板写回恢复后的路径（重名加了序号的也认） */
    private static void restoreStyle(Context c, File dest, Item item) {
        SharedPreferences p = prefs(c);
        String path = canonicalOf(dest);
        SharedPreferences.Editor e = p.edit();
        if (item.bornBg >= 0) e.putInt(MainActivity.BORN_BG_PREFIX + path, item.bornBg);
        if (item.bornFg >= 0) e.putInt(MainActivity.BORN_FG_PREFIX + path, item.bornFg);
        if (item.bornFont >= 0) e.putInt(MainActivity.BORN_FONT_PREFIX + path, item.bornFont);
        if (item.manualBg > 0) e.putInt(MainActivity.COLOR_PREFIX + path, item.manualBg);
        if (item.manualFg > 0) e.putInt(MainActivity.TEXT_COLOR_PREFIX + path, item.manualFg);
        if (item.hideMark >= 0) e.putInt(MainActivity.HIDE_PREFIX + path, item.hideMark);
        e.apply();
    }

    /** 清空回收站 */
    public static void clear(Context c) {
        File base = trashDir(c);
        File[] kids = base.listFiles();
        if (kids != null) {
            for (File f : kids) deleteRecursively(f);
        }
        prefs(c).edit().remove(ITEMS_KEY).apply();
    }

    // ================= 内部 =================

    private static File uniqueTarget(File origin) {
        if (!origin.exists()) return origin;
        String name = origin.getName();
        String baseName = name;
        String ext = "";
        if (origin.isFile()) {
            int dot = name.lastIndexOf('.');
            if (dot > 0) {
                baseName = name.substring(0, dot);
                ext = name.substring(dot);
            }
        }
        int n = 2;
        File f = origin;
        while (f.exists()) {
            f = new File(origin.getParentFile(), baseName + "(" + n + ")" + ext);
            n++;
        }
        return f;
    }

    private static void addItem(SharedPreferences prefs, Item item) {
        JSONArray arr = new JSONArray();
        String s = prefs.getString(ITEMS_KEY, null);
        if (s != null) {
            try {
                arr = new JSONArray(s);
            } catch (Exception ignored) {
            }
        }
        JSONObject o = new JSONObject();
        try {
            o.put("stamp", item.stamp);
            o.put("name", item.name);
            o.put("origin", item.origin);
            o.put("dir", item.dir);
            o.put("time", item.time);
            o.put("bornBg", item.bornBg);
            o.put("bornFg", item.bornFg);
            o.put("bornFont", item.bornFont);
            o.put("manualBg", item.manualBg);
            o.put("manualFg", item.manualFg);
            o.put("hide", item.hideMark);
            arr.put(o);
        } catch (Exception ignored) {
            return;
        }
        prefs.edit().putString(ITEMS_KEY, arr.toString()).apply();
    }

    private static void removeItem(SharedPreferences prefs, String stamp) {
        String s = prefs.getString(ITEMS_KEY, null);
        if (s == null) return;
        JSONArray out = new JSONArray();
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (stamp.equals(o.optString("stamp"))) continue;
                out.put(o);
            }
        } catch (Exception ignored) {
            return;
        }
        prefs.edit().putString(ITEMS_KEY, out.toString()).apply();
    }

    static boolean copyRecursively(File src, File dst) {
        if (src == null || dst == null) return false;
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) return false;
            File[] kids = src.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    if (!copyRecursively(k, new File(dst, k.getName()))) return false;
                }
            }
            return true;
        }
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) return false;
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static boolean deleteRecursively(File f) {
        if (f == null || !f.exists()) return true;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) deleteRecursively(k);
            }
        }
        return f.delete();
    }
}