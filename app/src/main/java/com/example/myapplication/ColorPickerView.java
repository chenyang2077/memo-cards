package com.example.myapplication;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * 造色号用的小色卡：
 * 上面一块是色相（横）＋饱和度（纵，越靠上越白），下面一条是明暗（黑 → 当前纯色）。
 * 拖动即出颜色，回调直接给 ARGB。
 */
public class ColorPickerView extends View {

    public interface OnColorChanged {
        void onChanged(int color);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF card = new RectF();
    private final RectF bar = new RectF();

    private float hue = 0f;
    private float sat = 1f;
    private float val = 1f;

    /** 0 无、1 色卡、2 明暗条 */
    private int touchMode = 0;
    private OnColorChanged listener;

    public ColorPickerView(Context context) {
        super(context);
    }

    public ColorPickerView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setOnColorChanged(OnColorChanged l) {
        listener = l;
    }

    public int getColor() {
        return Color.HSVToColor(new float[]{hue, sat, val});
    }

    public void setColor(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hue = hsv[0];
        sat = hsv[1];
        val = hsv[2];
        invalidate();
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = (int) dp(158);
        int mode = MeasureSpec.getMode(heightMeasureSpec);
        if (mode == MeasureSpec.EXACTLY) h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float pad = dp(4);
        float barH = dp(28);
        card.set(pad, pad, w - pad, h - pad * 2 - barH);
        bar.set(pad, h - pad - barH, w - pad, h - pad);
    }

    @Override
    protected void onDraw(Canvas c) {
        int[] hues = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF,
                0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
        // 色相：横着排
        paint.setShader(new LinearGradient(card.left, 0, card.right, 0,
                hues, null, Shader.TileMode.CLAMP));
        c.drawRect(card, paint);
        // 饱和度：上白下纯
        paint.setShader(new LinearGradient(0, card.top, 0, card.bottom,
                0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(card, paint);

        // 明暗条：黑 → 当前纯色
        int pure = Color.HSVToColor(new float[]{hue, sat, 1f});
        paint.setShader(new LinearGradient(bar.left, 0, bar.right, 0,
                0xFF000000, pure, Shader.TileMode.CLAMP));
        c.drawRect(bar, paint);
        paint.setShader(null);

        // 边框
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(0xFFBDBDBD);
        c.drawRoundRect(card, dp(6), dp(6), paint);
        c.drawRoundRect(bar, dp(6), dp(6), paint);

        // 色卡上的指示圈
        float cx = card.left + (hue / 360f) * card.width();
        float cy = card.top + sat * card.height();
        paint.setStrokeWidth(dp(2));
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, dp(8), paint);
        paint.setColor(0xFF000000);
        paint.setStrokeWidth(dp(1));
        c.drawCircle(cx, cy, dp(10), paint);

        // 明暗条上的指示点
        float bx = bar.left + val * bar.width();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(bx, bar.centerY(), dp(7), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xFF000000);
        paint.setStrokeWidth(dp(2));
        c.drawCircle(bx, bar.centerY(), dp(7), paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (bar.contains(x, y)) {
                    touchMode = 2;
                } else if (card.contains(x, y)) {
                    touchMode = 1;
                } else {
                    touchMode = 0;
                }
                apply(x, y);
                return touchMode != 0;
            case MotionEvent.ACTION_MOVE:
                if (touchMode != 0) {
                    apply(x, y);
                    return true;
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                touchMode = 0;
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void apply(float x, float y) {
        if (touchMode == 2) {
            float f = (x - bar.left) / Math.max(1f, bar.width());
            val = clamp(f, 0f, 1f);
        } else if (touchMode == 1) {
            float h = (x - card.left) / Math.max(1f, card.width());
            hue = clamp(h, 0f, 0.9999f) * 360f;
            float s = (y - card.top) / Math.max(1f, card.height());
            sat = clamp(s, 0f, 1f);
        }
        invalidate();
        if (listener != null) listener.onChanged(getColor());
    }

    private float clamp(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }
}