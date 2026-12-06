package com.example.myapplication;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * 全局共用的色板：数据存在 diary_order 里（键 palette），
 * 主界面和风格模板页读的是同一份，增删改都会同步。
 * 对话框里颜色按两列排，底色就是色号，支持拖动调换顺序并记录。
 */
final class PaletteKit {

    private static final String PALETTE_KEY = "palette";

    private static final String[][] DEFAULT_PALETTE = {
            {"黑", "000000"}, {"白", "FFFFFF"}, {"红", "FF0000"}, {"橙", "FF8000"}, {"黄", "FFFF00"},
            {"绿", "00FF00"}, {"青", "00FFFF"}, {"蓝", "0000FF"}, {"紫", "8000FF"}, {"灰", "808080"}
    };

    static class PaletteColor {
        String name;
        int value;

        PaletteColor(String name, int value) {
            this.name = name;
            this.value = value;
        }
    }

    /** 网格里的一格：kind 0 颜色、1 添加、2 恢复原色 */
    private static class Row {
        String label;
        int color;
        int kind;

        Row(String label, int color, int kind) {
            this.label = label;
            this.color = color;
            this.kind = kind;
        }
    }

    private PaletteKit() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE);
    }

    static List<PaletteColor> load(Context ctx) {
        List<PaletteColor> list = new ArrayList<>();
        String s = prefs(ctx).getString(PALETTE_KEY, null);
        if (s != null) {
            try {
                JSONArray arr = new JSONArray(s);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    int v = parseColor(o.optString("v"));
                    if (v != 0) list.add(new PaletteColor(o.optString("n"), v));
                }
            } catch (JSONException ignored) {
            }
        }
        if (list.isEmpty()) {
            for (String[] p : DEFAULT_PALETTE) {
                list.add(new PaletteColor(p[0], parseColor(p[1])));
            }
        }
        return list;
    }

    static void save(Context ctx, List<PaletteColor> list) {
        JSONArray arr = new JSONArray();
        try {
            for (PaletteColor c : list) {
                JSONObject o = new JSONObject();
                o.put("n", c.name);
                o.put("v", String.format(Locale.US, "%08X", c.value));
                arr.put(o);
            }
        } catch (JSONException ignored) {
        }
        prefs(ctx).edit().putString(PALETTE_KEY, arr.toString()).apply();
    }

    /** 支持 FF0000 / #FF0000 / 80FF0000，非法返回 0 */
    static int parseColor(String text) {
        if (text == null) return 0;
        String s = text.trim().replace("#", "").toUpperCase(Locale.US);
        if (s.length() == 6) s = "FF" + s;
        if (s.length() != 8) return 0;
        try {
            return (int) Long.parseLong(s, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static void show(Context ctx, String title, boolean allowReset, IntConsumer onPick) {
        show(ctx, title, allowReset, 0, onPick);
    }

    /**
     * 色板选择：两列网格，单击选色，长按改色号/删色号/取消；
     * 底部「取消」关闭，「拖动模式」里可上下拖色号并记录顺序。
     */
    static void show(final Context ctx, final String title, final boolean allowReset,
                     final int current, final IntConsumer onPick) {
        final List<PaletteColor> palette = load(ctx);
        final List<Row> rows = new ArrayList<>();
        for (PaletteColor c : palette) {
            boolean isCurrent = current != 0 && c.value == current;
            rows.add(new Row(isCurrent ? c.name + "（当前）" : c.name, c.value, 0));
        }
        rows.add(new Row("＋ 添加色号", 0, 1));
        if (allowReset) rows.add(new Row("恢复原色", 0, 2));

        View content = LayoutInflater.from(ctx).inflate(R.layout.dialog_palette, null);
        final RecyclerView rv = content.findViewById(R.id.rv_palette);
        // 高度跟着行数走，最多 360dp，再多就滚动
        int rowsCount = (rows.size() + 1) / 2;
        int maxH = dip(ctx, 360);
        int wantH = rowsCount * dip(ctx, 60);
        rv.getLayoutParams().height = Math.min(wantH, maxH);

        final GridAdapter adapter = new GridAdapter(ctx, rows);
        rv.setLayoutManager(new GridLayoutManager(ctx, 2));
        rv.setAdapter(adapter);

        final AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(content)
                .create();

        final boolean[] dragMode = {false};
        adapter.onClick = position -> {
            Row r = rows.get(position);
            if (r.kind == 1) {
                dialog.dismiss();
                showAdd(ctx, title, allowReset, onPick);
            } else if (r.kind == 2) {
                dialog.dismiss();
                onPick.accept(-1);
            } else {
                dialog.dismiss();
                onPick.accept(r.color);
            }
        };
        adapter.onLongClick = position -> {
            Row r = rows.get(position);
            if (r.kind != 0) return;
            dialog.dismiss();
            int index = position;   // 颜色行与 palette 下标一一对应
            showManage(ctx, palette.get(index), index, title, allowReset, onPick);
        };

        final android.widget.Button btnDrag = content.findViewById(R.id.btn_palette_drag);
        btnDrag.setOnClickListener(v -> {
            dragMode[0] = !dragMode[0];
            adapter.dragMode = dragMode[0];
            adapter.notifyDataSetChanged();
            btnDrag.setText(dragMode[0] ? "退出拖动" : "拖动模式");
        });
        content.findViewById(R.id.btn_palette_cancel).setOnClickListener(v -> dialog.dismiss());

        ItemTouchHelper.Callback cb = new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN
                        | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0) {

            @Override
            public boolean onMove(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder vh,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = vh.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false;
                if (from == to) return false;
                // 只允许在颜色格里拖，别把「添加色号」拖进色号堆
                if (rows.get(from).kind != 0 || rows.get(to).kind != 0) return false;
                if (from < to) {
                    for (int i = from; i < to; i++) Collections.swap(rows, i, i + 1);
                } else {
                    for (int i = from; i > to; i--) Collections.swap(rows, i, i - 1);
                }
                adapter.notifyItemMoved(from, to);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return dragMode[0];
            }

            @Override
            public void clearView(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(r, vh);
                // 拖完把颜色格的新顺序写回色板
                List<PaletteColor> now = new ArrayList<>();
                for (Row row : rows) {
                    if (row.kind != 0) continue;
                    now.add(new PaletteColor(row.label.replace("（当前）", ""), row.color));
                }
                save(ctx, now);
            }
        };
        new ItemTouchHelper(cb).attachToRecyclerView(rv);

        dialog.show();
    }

    private static int dip(Context ctx, int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density);
    }

    /** 两列网格：底色即色号，字色按亮度自动黑白 */
    private static class GridAdapter extends RecyclerView.Adapter<GridAdapter.Holder> {

        interface PositionListener {
            void onClick(int position);
        }

        private final Context ctx;
        private final List<Row> rows;
        PositionListener onClick;
        PositionListener onLongClick;
        /** 拖动模式下长按只用来拖，不弹菜单 */
        boolean dragMode;

        GridAdapter(Context ctx, List<Row> rows) {
            this.ctx = ctx;
            this.rows = rows;
        }

        static class Holder extends RecyclerView.ViewHolder {
            final TextView tv;

            Holder(View v) {
                super(v);
                tv = v.findViewById(android.R.id.text1);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(ctx).inflate(R.layout.item_palette, parent, false);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Row r = rows.get(position);
            h.tv.setText(r.label);
            if (r.kind == 0) {
                h.tv.setBackground(roundRect(ctx, r.color));
                h.tv.setTextColor(isLight(r.color) ? 0xFF000000 : 0xFFFFFFFF);
            } else {
                h.tv.setBackground(roundRect(ctx, 0xFFFFFFFF));
                h.tv.setTextColor(0xFF222222);
            }
            h.tv.setOnClickListener(v -> {
                int pos = h.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && onClick != null) onClick.onClick(pos);
            });
            h.tv.setOnLongClickListener(v -> {
                if (dragMode) {
                    // 交给 ItemTouchHelper 去拖，别拦下来
                    return false;
                }
                int pos = h.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && onLongClick != null) {
                    onLongClick.onClick(pos);
                    return true;
                }
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    private static GradientDrawable roundRect(Context ctx, int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dip(ctx, 10));
        bg.setColor(color);
        bg.setStroke(Math.max(1, dip(ctx, 2)), 0xFFBDBDBD);
        return bg;
    }

    /** 底色偏亮配黑字，偏暗配白字 */
    private static boolean isLight(int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 150;
    }

    /** 长按一个色号：改色、删色，或者取消退回色板 */
    private static void showManage(Context ctx, PaletteColor color, int index, String title,
                                   boolean allowReset, IntConsumer onPick) {
        String[] items = {"修改色号", "删除色号", "取消"};
        new AlertDialog.Builder(ctx)
                .setTitle(color.name + "  " + String.format(Locale.US, "#%06X", color.value & 0xFFFFFF))
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        showEdit(ctx, index, color, title, allowReset, onPick);
                    } else if (which == 1) {
                        List<PaletteColor> palette = load(ctx);
                        if (index >= 0 && index < palette.size()) {
                            palette.remove(index);
                            save(ctx, palette);
                            Toast.makeText(ctx, "已删除色号", Toast.LENGTH_SHORT).show();
                        }
                        show(ctx, title, allowReset, onPick);
                    } else {
                        show(ctx, title, allowReset, onPick);
                    }
                })
                .setOnCancelListener(d -> show(ctx, title, allowReset, onPick))
                .show();
    }

    private static void showEdit(Context ctx, int index, PaletteColor color, String title,
                                 boolean allowReset, IntConsumer onPick) {
        // 和新建共用同一个调色板窗口，只是把原名称、色号带进去，色卡自动停在原来的颜色上
        showEditor(ctx, title, allowReset, onPick, index, color);
    }

    /** 新建色号 */
    private static void showAdd(Context ctx, String title, boolean allowReset, IntConsumer onPick) {
        showEditor(ctx, title, allowReset, onPick, -1, null);
    }

    /**
     * 新建和修改共用的调色板窗口。
     * initial 为空是新建；否则带进原名称与色号，色卡和上方大色块直接停在那颜色上。
     * index 是该色号在色板里的位置，-1 表示新建。
     */
    private static void showEditor(Context ctx, String title, boolean allowReset, IntConsumer onPick,
                                   int index, PaletteColor initial) {
        boolean editing = initial != null;

        EditText etName = new EditText(ctx);
        etName.setSingleLine(true);
        InputFont.apply(ctx, etName);
        etName.setHint("颜色名称，留空就用色号");
        if (editing) etName.setText(initial.name);

        EditText etHex = new EditText(ctx);
        etHex.setSingleLine(true);
        InputFont.apply(ctx, etHex);
        etHex.setHint("色号，如 006400");
        etHex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);

        // 改色号时从原来的颜色起步；新建从纯红起步
        int startRgb = editing ? (initial.value & 0xFFFFFF) : 0xFF0000;
        ColorPickerView picker = new ColorPickerView(ctx);
        picker.setColor(0xFF000000 | startRgb);
        etHex.setText(String.format(Locale.US, "%06X", startRgb));
        etHex.setSelection(etHex.getText().length());

        // 对话框上方一整块：实时显示现在抓到的 / 输入的颜色
        final TextView preview = new TextView(ctx);
        preview.setGravity(Gravity.CENTER);
        preview.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20f);
        preview.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        float density = ctx.getResources().getDisplayMetrics().density;
        showPreview(preview, picker.getColor());

        final boolean[] fromPicker = {false};
        picker.setOnColorChanged(color -> {
            fromPicker[0] = true;
            etHex.setText(String.format(Locale.US, "%06X", color & 0xFFFFFF));
            etHex.setSelection(etHex.getText().length());
            showPreview(preview, color);
            fromPicker[0] = false;
        });
        // 手打色号也同步到上方大色块和色卡，两边不会打架
        etHex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {
            }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (fromPicker[0]) return;
                int parsed = parseColor(s.toString());
                if (parsed == 0) return;
                showPreview(preview, parsed);
                picker.setColor(parsed);
            }
        });

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * density);
        int top = (int) (10 * density);
        box.setPadding(pad, top, pad, 0);

        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (78 * density));
        previewLp.bottomMargin = (int) (12 * density);
        box.addView(preview, previewLp);

        box.addView(picker, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (158 * density)));
        box.addView(etName);
        box.addView(etHex);

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle(editing ? "修改色号" : "添加色号")
                .setView(box)
                .setPositiveButton(editing ? "保存" : "添加", null)
                .setNegativeButton("取消", (d, w) -> show(ctx, title, allowReset, onPick))
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    int parsed = parseColor(etHex.getText().toString());
                    if (parsed == 0) {
                        Toast.makeText(ctx, "色号格式错误，示例：006400", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String name = etName.getText().toString().trim();
                    if (TextUtils.isEmpty(name)) name = String.format(Locale.US, "#%06X", parsed & 0xFFFFFF);
                    List<PaletteColor> palette = load(ctx);
                    if (editing && index >= 0 && index < palette.size()) {
                        // 位置不动，只换名字和色号
                        palette.set(index, new PaletteColor(name, parsed));
                    } else {
                        palette.add(new PaletteColor(name, parsed));
                    }
                    save(ctx, palette);
                    dialog.dismiss();
                    show(ctx, title, allowReset, onPick);
                }));
        dialog.show();
    }

    /** 上方大色块：底色就是当前色号，文字色按底色明暗自动取黑或白 */
    private static void showPreview(TextView view, int color) {
        if (view == null) return;
        int rgb = color & 0xFFFFFF;
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(10 * view.getResources().getDisplayMetrics().density);
        gd.setColor(0xFF000000 | rgb);
        view.setBackground(gd);
        view.setText(String.format(Locale.US, "#%06X", rgb));
        double lum = 0.2126 * Color.red(rgb) + 0.7152 * Color.green(rgb) + 0.0722 * Color.blue(rgb);
        view.setTextColor(lum > 140 ? Color.BLACK : Color.WHITE);
    }

    }