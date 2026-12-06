package com.example.myapplication;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.TextView;

/**
 * 全局统一字体：全部用系统默认字体。
 * 原先的「选择字体」「输入文字风格」已经取消，宋体加粗显示异常，也不再使用。
 */
final class InputFont {

    /** 系统默认字体 */
    static final Typeface FACE = Typeface.DEFAULT;

    private InputFont() {
    }

    static void apply(Context ctx, TextView tv) {
        if (tv == null) return;
        tv.setTypeface(FACE);
    }
}