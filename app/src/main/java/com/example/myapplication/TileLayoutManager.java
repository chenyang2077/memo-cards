package com.example.myapplication;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/**
 * 按「格子坐标」摆模块的布局器。
 * 每个模块占哪几列哪几行由外面算好（cellOf），这里只负责把它的视图量到对应的大小、放到对应的位置，
 * 所以同一屏里可以有 1×1、1×2、2×1、2×2、2×3 混排，也可以留空。
 */
public class TileLayoutManager extends RecyclerView.LayoutManager {

    public interface Slots {
        /** 第 position 个模块占的格子：left/top 是列/行起点，right/bottom 是终点（不含） */
        Rect cellOf(int position);

        /** 现在一共用了多少行，决定内容总高 */
        int rowCount();
    }

    private final Slots slots;
    private final int columns;
    private final int cellHeightPx;
    private final int marginPx;
    private int scrollY = 0;

    public TileLayoutManager(Slots slots, int columns, int cellHeightPx, int marginPx) {
        this.slots = slots;
        this.columns = Math.max(1, columns);
        this.cellHeightPx = Math.max(1, cellHeightPx);
        this.marginPx = Math.max(0, marginPx);
    }

    @Override
    public RecyclerView.LayoutParams generateDefaultLayoutParams() {
        return new RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.WRAP_CONTENT, RecyclerView.LayoutParams.WRAP_CONTENT);
    }

    @Override
    public void onLayoutChildren(@NonNull RecyclerView.Recycler recycler, @NonNull RecyclerView.State state) {
        detachAndScrapAttachedViews(recycler);
        int count = getItemCount();
        if (count == 0) {
            scrollY = 0;
            return;
        }
        int width = getWidth() - getPaddingLeft() - getPaddingRight();
        if (width <= 0) return;
        // 量高阶段 getHeight() 可能还是 0，这里不能因此退出，否则自适应高度会量出 0
        int height = Math.max(0, getHeight() - getPaddingTop() - getPaddingBottom());
        int colW = width / columns;

        int viewport = Math.max(1, height);
        int max = Math.max(0, contentHeight() - viewport);
        if (scrollY > max) scrollY = max;
        if (scrollY < 0) scrollY = 0;
        int shift = contentTopShift();

        for (int i = 0; i < count; i++) {
            Rect cell = slots.cellOf(i);
            if (cell == null) continue;
            View child = recycler.getViewForPosition(i);
            addView(child);
            int left = getPaddingLeft() + cell.left * colW + marginPx;
            int top = getPaddingTop() + shift + cell.top * cellHeightPx + marginPx - scrollY;
            int right = getPaddingLeft() + cell.right * colW - marginPx;
            int bottom = getPaddingTop() + shift + cell.bottom * cellHeightPx - marginPx - scrollY;
            int w = Math.max(0, right - left);
            int h = Math.max(0, bottom - top);
            child.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            layoutDecorated(child, left, top, left + w, top + h);
        }
    }

    /**
     * 内容比可视区短时整体往下压一半，让模块垂直居中；内容更长就不压，直接从上往下排。
     * 空出来的上方照样是格子的范围，可以往里拖。
     */
    public int contentTopShift() {
        int viewport = getHeight() - getPaddingTop() - getPaddingBottom();
        int content = slots.rowCount() * cellHeightPx;
        if (viewport <= 0 || content >= viewport) return 0;
        return (viewport - content) / 2;
    }

    /** 当前已经滚上去了多少像素，算格子位置时要用 */
    public int scrollOffset() {
        return scrollY;
    }

    private int contentHeight() {
        return getPaddingTop() + getPaddingBottom()
                + slots.rowCount() * cellHeightPx + marginPx * 2;
    }

    @Override
    public boolean canScrollVertically() {
        return true;
    }

    @Override
    public int scrollVerticallyBy(int dy, @NonNull RecyclerView.Recycler recycler,
                                  @NonNull RecyclerView.State state) {
        int viewport = getHeight() - getPaddingTop() - getPaddingBottom();
        int range = Math.max(0, contentHeight() - viewport);
        int target = scrollY + dy;
        if (target < 0) target = 0;
        if (target > range) target = range;
        int real = target - scrollY;
        if (real != 0) {
            scrollY = target;
            offsetChildrenVertical(-real);
        }
        return real;
    }

    /** 换目录、换列表时直接回到顶部 */
    @Override
    public void scrollToPosition(int position) {
        if (scrollY != 0) {
            scrollY = 0;
            requestLayout();
        }
    }

    /** 滚动条用的三个指标 */
    @Override
    public int computeVerticalScrollOffset(@NonNull RecyclerView.State state) {
        return scrollY;
    }

    @Override
    public int computeVerticalScrollExtent(@NonNull RecyclerView.State state) {
        return Math.max(1, getHeight());
    }

    @Override
    public int computeVerticalScrollRange(@NonNull RecyclerView.State state) {
        return Math.max(1, contentHeight());
    }
}