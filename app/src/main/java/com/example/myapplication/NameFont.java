package com.example.myapplication;

import android.graphics.Typeface;

/**
 * 模块显示名称的字体。
 * 保留 Android 上一定存在的几个字族（黑体 / 宋体 / 等宽 / 手写），各自再分常规与加粗。
 * 不含字号档位——格子里的字号本来就会按格子大小自适应。
 * casual / cursive / sans-serif-condensed 这类族没有中文字形，中文名会回退系统字体，
 * 所以只留了 casual 一项作为手写，其余不列。
 * 手写体只有常规字重，加粗靠伪粗（描边加粗）合成，所以单独标记。
 * 编号 0 表示默认，存进 prefs 时 0 就是没设置。
 */
final class NameFont {

    static final String[] LABELS = {
            "系统默认", "加粗", "黑体", "黑体加粗", "宋体", "宋体加粗",
            "等宽", "等宽加粗", "手写", "手写加粗",
    };

    /**
     * 列表里的显示顺序：默认打头，接着把所有加粗档排在一起，最后才是常规档。
     * 只改显示顺序，不动 LABELS 的下标，已经存过的字体编号不会错位。
     * 宋体两档（4、5）不再提供：这个字族在本机中文上显示异常，已从顺序里摘掉。
     */
    static final int[] ORDER = {0, 1, 3, 7, 9, 2, 6, 8};

    /** 与 FAMILY_INDEX 对应的字族名；空串表示系统默认 */
    private static final String[] FAMILIES = {
            "", "sans-serif", "serif", "monospace", "casual",
    };

    /** 与 LABELS 一一对应的字族下标 */
    private static final int[] FAMILY_INDEX = {0, 0, 1, 1, 2, 2, 3, 3, 4, 4};

    /** 与 LABELS 一一对应的加粗开关 */
    private static final boolean[] BOLD = {
            false, true, false, true, false, true, false, true, false, true,
    };

    /** 手写体没有粗体字形，只能靠伪粗补，标记出来交给调用方 */
    private static final boolean[] FAKE_BOLD = {
            false, false, false, false, false, false, false, false, false, true,
    };

    private static final Typeface[] CACHE = new Typeface[LABELS.length];

    private NameFont() {
    }

    /** 编号越界或字族异常时一律退回默认，不会崩 */
    static Typeface typefaceOf(int index) {
        if (index <= 0 || index >= LABELS.length) return Typeface.DEFAULT;
        Typeface cached = CACHE[index];
        if (cached != null) return cached;

        Typeface tf;
        try {
            String family = FAMILIES[FAMILY_INDEX[index]];
            int style = BOLD[index] ? Typeface.BOLD : Typeface.NORMAL;
            tf = family.isEmpty()
                    ? Typeface.create(Typeface.DEFAULT, style)
                    : Typeface.create(family, style);
        } catch (Throwable t) {
            tf = Typeface.DEFAULT;
        }
        if (tf == null) tf = Typeface.DEFAULT;
        CACHE[index] = tf;
        return tf;
    }

    /** 这一档要不要再叠一层伪粗（手写体只有常规字重） */
    static boolean fakeBoldOf(int index) {
        return index > 0 && index < FAKE_BOLD.length && FAKE_BOLD[index];
    }

    /** 显示位置换回真实编号 */
    static int indexAt(int position) {
        if (position < 0 || position >= ORDER.length) return 0;
        return ORDER[position];
    }

    /** 真实编号换回显示位置 */
    static int positionOf(int index) {
        for (int i = 0; i < ORDER.length; i++) {
            if (ORDER[i] == index) return i;
        }
        return 0;
    }

    static String labelOf(int index) {
        if (index < 0 || index >= LABELS.length) return LABELS[0];
        return LABELS[index];
    }

    /** 编号收敛到合法范围；已下架的宋体两档（4、5）退回默认 */
    static int clamp(int index) {
        if (index == 4 || index == 5) return 0;
        return (index < 0 || index >= LABELS.length) ? 0 : index;
    }
}