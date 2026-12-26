package com.example.myapplication;

import android.content.SharedPreferences;
import android.graphics.Rect;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 模块大小与位置的统一算法。
 * 主界面、记忆卡、跳转链接选择页都走这一份，看到的排布才一致。
 */
final class ModuleGrid {

    static final int COLUMNS = 2;
    /** 画布至少留 6 行 = 12 个空位，进出拖动模式、内容多少都不变 */
    static final int MIN_ROWS = 6;
    /** 默认从第 3 行（第 5 个小格）开始摆，上下各留两行空位可以拖 */
    static final int DEFAULT_START_ROW = 2;

    private ModuleGrid() {
    }

    /** 0 或没有 = 一个标准格子，1 纵向两个，2 横向两个，3 四个，4 六个 */
    static int sizeCode(SharedPreferences prefs, File f) {
        if (prefs == null || f == null) return 0;
        int v = prefs.getInt(MainActivity.SIZE_PREFIX + key(f), 0);
        return (v < 0 || v > 4) ? 0 : v;
    }

    /** 占几列几行 */
    static int[] span(int code) {
        switch (code) {
            case 1:
                return new int[]{1, 2};
            case 2:
                return new int[]{2, 1};
            case 3:
                return new int[]{2, 2};
            case 4:
                return new int[]{2, 3};
            default:
                return new int[]{1, 1};
        }
    }

    static void setSize(SharedPreferences prefs, File f, int code) {
        if (prefs == null || f == null) return;
        String k = MainActivity.SIZE_PREFIX + key(f);
        if (code <= 0) {
            prefs.edit().remove(k).apply();
        } else {
            prefs.edit().putInt(k, code).apply();
        }
    }

    /** 记过的格子锚点，没有就 null */
    static int[] pos(SharedPreferences prefs, File f) {
        if (prefs == null || f == null) return null;
        String s = prefs.getString(MainActivity.POS_PREFIX + key(f), null);
        if (s == null) return null;
        try {
            int comma = s.indexOf(',');
            if (comma <= 0) return null;
            return new int[]{Integer.parseInt(s.substring(0, comma).trim()),
                    Integer.parseInt(s.substring(comma + 1).trim())};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static void setPos(SharedPreferences prefs, File f, int col, int row) {
        if (prefs == null || f == null) return;
        prefs.edit().putString(MainActivity.POS_PREFIX + key(f), col + "," + row).apply();
    }

    static void clearPos(SharedPreferences prefs, File f) {
        if (prefs == null || f == null) return;
        prefs.edit().remove(MainActivity.POS_PREFIX + key(f)).apply();
    }

    /**
     * 把 items 排进 2 列的格子，结果写进 cells（与 items 一一对应），返回一共用了几行。
     * 有位置记忆的按记忆落位（行号多大都照记，不设上限），没有的按顺序找第一个空位。
     */
    static int compute(SharedPreferences prefs, List<File> items, List<Rect> cells) {
        cells.clear();
        int n = items.size();
        if (n == 0) return 0;

        Rect[] out = new Rect[n];
        Set<Integer> used = new HashSet<>();

        // 只有一个模块、又没手动设过大小：放大成 2×2，落在第 5~8 格
        if (n == 1 && sizeCode(prefs, items.get(0)) == 0) {
            cells.add(new Rect(0, DEFAULT_START_ROW, COLUMNS, DEFAULT_START_ROW + 2));
            return Math.max(MIN_ROWS, DEFAULT_START_ROW + 2) + 1;
        }

        for (int i = 0; i < n; i++) {
            int[] p = pos(prefs, items.get(i));
            if (p == null) continue;
            int[] s = span(sizeCode(prefs, items.get(i)));
            int col = p[0];
            int row = p[1];
            if (col < 0 || row < 0 || col + s[0] > COLUMNS) continue;
            if (blocked(used, col, row, s[0], s[1])) continue;
            occupy(used, col, row, s[0], s[1]);
            out[i] = new Rect(col, row, col + s[0], row + s[1]);
        }

        for (int i = 0; i < n; i++) {
            if (out[i] != null) continue;
            int[] s = span(sizeCode(prefs, items.get(i)));
            Rect slot = firstFit(used, s[0], s[1], DEFAULT_START_ROW, DEFAULT_START_ROW + n * 4 + 8);
            if (slot == null) slot = new Rect(0, DEFAULT_START_ROW, s[0], DEFAULT_START_ROW + s[1]);
            occupy(used, slot.left, slot.top, s[0], s[1]);
            out[i] = slot;
        }

        int rows = MIN_ROWS;
        for (int i = 0; i < n; i++) {
            cells.add(out[i]);
            rows = Math.max(rows, out[i].bottom);
        }
        // 底下永远多留一排空格：拖到下面还有地方落，落满之后下一次又会长出一排
        return rows + 1;
    }

    /**
     * 按列表顺序一个接一个往下填，空位补掉、顺序不乱，大小各按各的占格。
     * 拖动排序用它：模块上下互换位置时，后面的整体顺移，不会互相压在一起。
     */
    static int pack(SharedPreferences prefs, List<File> items, List<Rect> cells, int startRow) {
        cells.clear();
        int n = items.size();
        if (n == 0) return 0;
        if (n == 1 && sizeCode(prefs, items.get(0)) == 0) {
            cells.add(new Rect(0, DEFAULT_START_ROW, COLUMNS, DEFAULT_START_ROW + 2));
            return Math.max(MIN_ROWS, DEFAULT_START_ROW + 2);
        }
        Set<Integer> used = new HashSet<>();
        int rows = MIN_ROWS;
        for (int i = 0; i < n; i++) {
            int[] s = span(sizeCode(prefs, items.get(i)));
            Rect slot = firstFit(used, s[0], s[1], startRow, startRow + n * 4 + 12);
            if (slot == null) slot = new Rect(0, startRow, s[0], startRow + s[1]);
            occupy(used, slot.left, slot.top, s[0], s[1]);
            cells.add(slot);
            rows = Math.max(rows, slot.bottom);
        }
        return rows;
    }

    /** 把排好的格子写成每个模块的位置记忆，下次打开还是这套摆法 */
    static void commit(SharedPreferences prefs, List<File> items, List<Rect> cells) {
        if (prefs == null) return;
        SharedPreferences.Editor e = prefs.edit();
        for (int i = 0; i < items.size() && i < cells.size(); i++) {
            Rect r = cells.get(i);
            if (r == null) continue;
            e.putString(MainActivity.POS_PREFIX + key(items.get(i)), r.left + "," + r.top);
        }
        e.apply();
    }

    /** 从 fromRow 行往下找第一块能放 w×h 的空位 */
    private static Rect firstFit(Set<Integer> used, int w, int h, int fromRow, int maxRow) {
        for (int row = Math.max(0, fromRow); row <= maxRow; row++) {
            for (int col = 0; col + w <= COLUMNS; col++) {
                if (!blocked(used, col, row, w, h)) return new Rect(col, row, col + w, row + h);
            }
        }
        return null;
    }

    private static boolean blocked(Set<Integer> used, int col, int row, int w, int h) {
        for (int r = row; r < row + h; r++) {
            for (int c = col; c < col + w; c++) {
                if (used.contains(r * COLUMNS + c)) return true;
            }
        }
        return false;
    }

    private static void occupy(Set<Integer> used, int col, int row, int w, int h) {
        for (int r = row; r < row + h; r++) {
            for (int c = col; c < col + w; c++) used.add(r * COLUMNS + c);
        }
    }

    /** 颜色、大小、位置一律用规范路径做键 */
    static String key(File f) {
        if (f == null) return "";
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }
}