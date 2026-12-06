package com.example.myapplication;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.function.IntConsumer;

/**
 * 长按模块弹出的选项框。
 * 每一项都是一块带边框的按钮（白底、浅灰描边、圆角、按下有水波），
 * 主界面、记忆卡、搜索结果、模板库共用这一套，看起来是同一个东西。
 */
final class MenuDialog {

    private MenuDialog() {
    }

    static void show(Context ctx, String title, String[] items, IntConsumer onPick) {
        if (ctx == null || items == null || items.length == 0) return;
        float density = ctx.getResources().getDisplayMetrics().density;

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (14 * density);
        box.setPadding(pad, (int) (8 * density), pad, (int) (10 * density));

        final AlertDialog[] holder = new AlertDialog[1];

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            TextView tv = new TextView(ctx);
            tv.setText(items[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
            tv.setTextColor(0xFF222222);
            tv.setGravity(Gravity.CENTER_VERTICAL);
            tv.setPadding((int) (16 * density), (int) (13 * density),
                    (int) (16 * density), (int) (13 * density));
            InputFont.apply(ctx, tv);
            tv.setBackground(bordered(ctx, density));
            tv.setOnClickListener(v -> {
                AlertDialog d = holder[0];
                if (d != null) d.dismiss();
                onPick.accept(index);
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (int) (8 * density);
            box.addView(tv, lp);
        }

        // 项多的时候能滚，不会把屏幕撑出去
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(box);

        holder[0] = new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(scroll)
                .create();
        holder[0].show();
    }

    /** 白底 + 浅灰边框 + 圆角，外面套一层水波反馈 */
    private static RippleDrawable bordered(Context ctx, float density) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setCornerRadius(10 * density);
        shape.setColor(0xFFFFFFFF);
        shape.setStroke(Math.max(1, (int) density), 0xFFBDBDBD);
        return new RippleDrawable(ColorStateList.valueOf(0x22000000), shape, null);
    }
}