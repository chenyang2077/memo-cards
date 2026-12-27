package com.example.myapplication;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.List;

public class FileAdapter extends RecyclerView.Adapter<FileAdapter.VH> {

    /** 行高 ≈ 字号 × 1.22 */
    private static final float LINE_FACTOR = 1.22f;
    /** 单个汉字宽 ≈ 字号 × 1.02 */
    private static final float CHAR_FACTOR = 1.02f;
    private static final float MIN_SP = 9f;
    /** 与 item_file.xml 的固定高度保持一致 */
    private static final int CELL_HEIGHT_DP = 104;
    private static final int FOLDER_STROKE = 0xFFFFD000;
    /** 文件模块默认黑色底 */
    static final int DEFAULT_FILE_BG = 0xFF000000;
    /** 文件夹模块默认橙色底 */
    static final int DEFAULT_FOLDER_BG = 0xFFFF8000;
    /** 默认字体色：文件夹黑字，文件白字 */
    static final int DEFAULT_FOLDER_FG = 0xFF000000;
    static final int DEFAULT_FILE_FG = 0xFFFFFFFF;

    public interface OnItemClick {
        void onClick(File file);
    }

    public interface OnItemLongClick {
        void onLongClick(File file);
    }

    public interface ColorProvider {
        int colorOf(File file);
    }

    public interface TextColorProvider {
        int textColorOf(File file);
    }

    /** 模块显示名称的字体，按模块各自记录；编号 0 表示默认 */
    public interface FontProvider {
        int fontOf(File file);
    }

    /** 名称后面要不要补个标记：记忆卡里用来区分「跳转显示」与「跳转打开」 */
    public interface LabelProvider {
        String labelOf(File file);
    }

    /** 各类默认色，取不到时用内置值 */
    public interface DefaultsProvider {
        int folderBg();

        int fileBg();

        int folderFg();

        int fileFg();

        /** 出生色，保留接口以兼容旧数据 */
        int bornBg(File file);

        int bornFg(File file);
    }

    private final List<File> data;
    private final OnItemClick listener;
    private final OnItemLongClick longClickListener;
    private final ColorProvider colorProvider;
    private final TextColorProvider textColorProvider;
    private final DefaultsProvider defaultsProvider;
    private FontProvider fontProvider;
    /** 名称后面的标记，不设就没有 */
    private LabelProvider labelProvider;
    /** 关闭后长按不再弹菜单，把长按让给拖动排序 */
    private boolean longPressEnabled = true;
    /** 只有一个模块时放大成 2×2 大小；0 表示按网格铺满 */
    private int singleCellWidth = 0;
    private int singleCellHeight = 0;

    public FileAdapter(List<File> data, OnItemClick listener) {
        this(data, listener, null, null, null, null);
    }

    public FileAdapter(List<File> data, OnItemClick listener,
                       OnItemLongClick longClickListener, ColorProvider colorProvider,
                       TextColorProvider textColorProvider) {
        this(data, listener, longClickListener, colorProvider, textColorProvider, null);
    }

    public FileAdapter(List<File> data, OnItemClick listener,
                       OnItemLongClick longClickListener, ColorProvider colorProvider,
                       TextColorProvider textColorProvider, DefaultsProvider defaultsProvider) {
        this.data = data;
        this.listener = listener;
        this.longClickListener = longClickListener;
        this.colorProvider = colorProvider;
        this.textColorProvider = textColorProvider;
        this.defaultsProvider = defaultsProvider;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_file, parent, false);
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (singleCellWidth > 0) {
            lp.width = singleCellWidth;
            lp.height = singleCellHeight;
        } else {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        }
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        File f = data.get(position);
        boolean dir = f.isDirectory();

        ViewGroup.LayoutParams lp = holder.itemView.getLayoutParams();
        if (lp != null) {
            if (singleCellWidth > 0) {
                lp.width = singleCellWidth;
                lp.height = singleCellHeight;
            } else {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                lp.height = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                        CELL_HEIGHT_DP, holder.itemView.getResources().getDisplayMetrics());
            }
        }
        int bg = colorProvider == null ? 0 : colorProvider.colorOf(f);
        if (bg == 0) bg = defBornBg(f);
        if (bg == 0) bg = dir ? DEFAULT_FOLDER_BG : DEFAULT_FILE_BG;
        holder.itemView.setBackground(buildBackground(holder.itemView.getContext(), bg, dir));

        int fg = textColorProvider == null ? 0 : textColorProvider.textColorOf(f);
        if (fg == 0) fg = defBornFg(f);
        if (fg == 0) fg = dir ? DEFAULT_FOLDER_FG : DEFAULT_FILE_FG;
        if (fg == 0) fg = contrastText(bg);
        holder.name.setTextColor(fg);

        String text = displayName(f);
        String label = labelProvider == null ? null : labelProvider.labelOf(f);
        if (label != null && !label.isEmpty()) text = text + " " + label;
        final String name = text;
        holder.name.setText(name);
        holder.name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        // 字体在这里定，fitText 只算字号、不再碰 typeface，否则会把这里的设置冲掉
        final int font = fontProvider == null ? 0 : fontProvider.fontOf(f);
        holder.name.setTypeface(NameFont.typefaceOf(font));
        // 手写体没有真粗体，靠伪粗补一层
        holder.name.getPaint().setFakeBoldText(NameFont.fakeBoldOf(font));
        // 排版回调要确认这块格子还是同一段文字，否则会把旧字号刷到新内容上
        holder.name.post(() -> {
            if (!name.equals(String.valueOf(holder.name.getText()))) return;
            if (holder.getBindingAdapterPosition() == RecyclerView.NO_POSITION) return;
            fitText(holder.name, name);
        });

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onClick(f);
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (longPressEnabled && longClickListener != null) {
                longClickListener.onLongClick(f);
                return true;
            }
            return false;
        });
    }

    /** 模块只显示名称主体，文件去掉后缀 */
    static String displayName(File f) {
        String n = f.getName();
        if (f.isDirectory()) return n;
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    /** 深色底配白字，浅色底配黑字，保证任何正色号都看得清 */
    private int contrastText(int bg) {
        double lum = 0.2126 * Color.red(bg) + 0.7152 * Color.green(bg) + 0.0722 * Color.blue(bg);
        return lum > 140 ? Color.BLACK : Color.WHITE;
    }

    private int defFolderBg() {
        return defaultsProvider == null ? DEFAULT_FOLDER_BG : defaultsProvider.folderBg();
    }

    private int defFileBg() {
        return defaultsProvider == null ? DEFAULT_FILE_BG : defaultsProvider.fileBg();
    }

    private int defFolderFg() {
        return defaultsProvider == null ? DEFAULT_FOLDER_FG : defaultsProvider.folderFg();
    }

    private int defFileFg() {
        return defaultsProvider == null ? DEFAULT_FILE_FG : defaultsProvider.fileFg();
    }

    private int defBornBg(File f) {
        return defaultsProvider == null ? 0 : defaultsProvider.bornBg(f);
    }

    private int defBornFg(File f) {
        return defaultsProvider == null ? 0 : defaultsProvider.bornFg(f);
    }

    public void setLongPressEnabled(boolean enabled) {
        if (this.longPressEnabled == enabled) return;
        this.longPressEnabled = enabled;
        notifyDataSetChanged();
    }

    /** 字体按模块各记各的，换 provider 后整表重画 */
    public void setFontProvider(FontProvider provider) {
        this.fontProvider = provider;
        notifyDataSetChanged();
    }

    /** 名称后面的标记（记忆卡里标跳转显示 / 跳转打开），null 表示不标 */
    public void setLabelProvider(LabelProvider provider) {
        this.labelProvider = provider;
        notifyDataSetChanged();
    }

    public void setSingleCellSize(int widthPx, int heightPx) {
        if (this.singleCellWidth == widthPx && this.singleCellHeight == heightPx) return;
        this.singleCellWidth = widthPx;
        this.singleCellHeight = heightPx;
        notifyDataSetChanged();
    }

    private Drawable buildBackground(Context context, int color, boolean isDirectory) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(context, 12));
        shape.setColor(color);
        if (isDirectory) {
            shape.setStroke((int) dp(context, 1.5f), FOLDER_STROKE);
        }
        return new RippleDrawable(ColorStateList.valueOf(0x22888888), shape, null);
    }

    private float dp(Context context, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics());
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    /**
     * 按模块的宽高反推字号：名称必须完整显示，不截断、不加省略号；
     * 字号取“真实排版正好放得下”的最大值，行数由排版自己决定（超出三行也照显示）。
     */
    private void fitText(TextView tv, String name) {
        int availW = tv.getWidth() - tv.getPaddingLeft() - tv.getPaddingRight();
        int availH = tv.getHeight() - tv.getPaddingTop() - tv.getPaddingBottom();
        if (availW <= 0 || availH <= 0) return;
        String text = name == null ? "" : name.trim();
        if (text.isEmpty()) return;

        float minPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, MIN_SP,
                tv.getResources().getDisplayMetrics());
        android.text.TextPaint paint = tv.getPaint();

        // 一行就能排下时的字号是上界
        float hi = Math.min(availW / CHAR_FACTOR, availH / LINE_FACTOR);
        float lo = minPx;
        float best = -1f;
        // 字号越大越容易排不下，二分取“排得下”的最大值
        for (int i = 0; i < 20 && hi - lo > 0.5f; i++) {
            float mid = (lo + hi) / 2f;
            if (fits(text, mid, availW, availH, paint)) {
                best = mid;
                lo = mid;
            } else {
                hi = mid;
            }
        }
        if (best <= 0f) best = Math.min(minPx, Math.max(hi, minPx));

        tv.setEllipsize(null);
        tv.setMaxLines(Integer.MAX_VALUE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, best);
        tv.setText(text);
    }

    /** 用真实排版判断这个字号能不能完整放下：标点宽度、回退字体都按实际算 */
    private boolean fits(String text, float fs, int availW, int availH,
                         android.text.TextPaint paint) {
        paint.setTextSize(fs);
        android.text.StaticLayout layout = buildLayout(text, paint, availW);
        return layout != null && layout.getHeight() <= availH - 2;
    }

    private android.text.StaticLayout buildLayout(String text, android.text.TextPaint paint, int width) {
        try {
            return android.text.StaticLayout.Builder
                    .obtain(text, 0, text.length(), paint, Math.max(1, width))
                    .setLineSpacing(0f, 1f)
                    .setIncludePad(false)
                    .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE)
                    .setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE)
                    .build();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 给定每行字数时，宽高允许的最大字号（像素） */
    private float textPxFor(int len, int cpl, int availW, int availH, float charFactor) {
        int lines = (int) Math.ceil(len / (double) cpl);
        float byHeight = availH / (lines * LINE_FACTOR);
        float byWidth = availW / (cpl * charFactor);
        return Math.min(byHeight, byWidth);
    }

    /** 估算平均字宽相对字号的倍数 */
    private float averageCharFactor(String text) {
        int total = 0;
        float sum = 0f;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (cp >= 0x4E00 && cp <= 0x9FFF) {
                sum += 1.0f;
            } else if (cp >= 0x3000 && cp <= 0x303F) {
                sum += 1.0f;
            } else if (cp < 0x80) {
                sum += 0.56f;
            } else {
                sum += 0.9f;
            }
            total++;
            i += Character.charCount(cp);
        }
        if (total == 0) return CHAR_FACTOR;
        return Math.max(0.4f, sum / total);
    }

    /** 中文名按每行固定字数硬换行，保证行数可控 */
    private String breakEvery(String text, int cpl) {
        int[] cps = text.codePoints().toArray();
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (int i = 0; i < cps.length; i++) {
            // 标点不落到行首，宁可让上一行多占一个字
            if (count >= cpl && canStartLine(cps[i])) {
                sb.append('\n');
                count = 0;
            }
            sb.appendCodePoint(cps[i]);
            count++;
        }
        return sb.toString();
    }

    /** 这些标点排在行首会很难看，也容易让排版多折一行 */
    private static boolean canStartLine(int cp) {
        switch (cp) {
            case '，': case '。': case '、': case '；': case '：': case '！': case '？':
            case '）': case '】': case '」': case '』': case '》': case '”': case '’':
            case '…': case '—': case '·': case '～':
            case ',': case '.': case ';': case ':': case '!': case '?': case ')': case ']':
                return false;
            default:
                return true;
        }
    }

    private boolean isMostlyCjk(String text) {
        int total = text.codePointCount(0, text.length());
        if (total == 0) return false;
        int cjk = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (cp >= 0x4E00 && cp <= 0x9FFF) cjk++;
            i += Character.charCount(cp);
        }
        return cjk * 2 >= total;
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView name;

        VH(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.tv_name);
        }
    }
}