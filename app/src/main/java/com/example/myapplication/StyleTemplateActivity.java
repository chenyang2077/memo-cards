package com.example.myapplication;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 风格模板库：文件夹模板与文件模板各一个目录，都存在 app 内部存储里。
 * 模板本身就是普通模块，可以新建、改色、改名、删除；长按最后一个选项「应用模板」，
 * 把它的配色变成之后新建模块的默认配色。
 */
public class StyleTemplateActivity extends AppCompatActivity {

    public static final String EXTRA_TYPE = "extra_type";
    /** 从长按某个模块进来时带上它的路径：应用模板就套到这个模块身上，不改全局默认 */
    public static final String EXTRA_TARGET = "extra_target";
    /** 进来之前那一页的目录：全部应用就套给这一页里同类的所有模块 */
    public static final String EXTRA_DIR = "extra_dir";
    public static final String TYPE_FOLDER = "folder";
    public static final String TYPE_FILE = "file";

    private static final int COLUMNS = 2;
    private static final int ITEMS_PER_PAGE = 8;
    private static final int CELL_HEIGHT_DP = 104;
    private static final int CELL_MARGIN_DP = 6;

    /** 模板库自己一套位置数据，和外面浏览态/全显态/记忆卡三套互不相干 */
    private static final String ORDER_PREFIX = "tplorder:";

    private boolean isFolder;
    private File dir;
    private SharedPreferences prefs;
    /** 非空表示从长按模块进来，应用模板只套给这个模块 */
    private File targetModule;
    /** 进来之前那一页的目录，全部应用按它算 */
    private File applyDir;

    private final List<File> items = new ArrayList<>();
    private FileAdapter adapter;
    private RecyclerView recyclerView;
    private TextView emptyView;

    private boolean dragMode = false;
    private int dragFromPos = -1;
    private int dragTargetPos = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_style);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_style), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        isFolder = !TYPE_FILE.equals(getIntent().getStringExtra(EXTRA_TYPE));
        String targetPath = getIntent().getStringExtra(EXTRA_TARGET);
        if (targetPath != null && !targetPath.isEmpty()) {
            File t = new File(targetPath);
            if (t.exists()) targetModule = t;
        }
        String pageDir = getIntent().getStringExtra(EXTRA_DIR);
        if (pageDir != null && !pageDir.isEmpty()) {
            File d = new File(pageDir);
            if (d.isDirectory()) applyDir = d;
        } else if (targetModule != null) {
            applyDir = targetModule.getParentFile();   // 没单独传就按模块所在目录算
        }
        prefs = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE);

        Toolbar toolbar = findViewById(R.id.toolbar_style);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(targetModule != null
                    ? "选模板：" + FileAdapter.displayName(targetModule)
                    : (isFolder ? "文件夹风格" : "文件风格"));
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeAsUpIndicator(R.drawable.ic_home);
        }
        toolbar.inflateMenu(R.menu.menu_style);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_style_settings) {
                showSettingsDialog();
                return true;
            }
            return false;
        });
        invalidateOptionsMenu();

        File root = new File(getFilesDir(), "模板");
        dir = new File(root, isFolder ? "文件夹" : "文件");
        if (!dir.exists()) dir.mkdirs();

        recyclerView = findViewById(R.id.rv_style);
        emptyView = findViewById(R.id.tv_style_empty);
        adapter = new FileAdapter(items, this::onEntryClick, this::onEntryLongClick,
                f -> prefs.getInt(MainActivity.COLOR_PREFIX + keyOf(f), 0),
                f -> prefs.getInt(MainActivity.TEXT_COLOR_PREFIX + keyOf(f), 0),
                new FileAdapter.DefaultsProvider() {
                    @Override
                    public int folderBg() {
                        return prefs.getInt(MainActivity.DEF_FOLDER_BG_KEY, MainActivity.DEFAULT_FOLDER_BG);
                    }

                    @Override
                    public int fileBg() {
                        return prefs.getInt(MainActivity.DEF_FILE_BG_KEY, MainActivity.DEFAULT_FILE_BG);
                    }

                    @Override
                    public int folderFg() {
                        return prefs.getInt(MainActivity.DEF_FOLDER_FG_KEY, MainActivity.DEFAULT_FOLDER_FG);
                    }

                    @Override
                    public int fileFg() {
                        return prefs.getInt(MainActivity.DEF_FILE_FG_KEY, MainActivity.DEFAULT_FILE_FG);
                    }

                    @Override
                    public int bornBg(File file) {
                        return prefs.getInt(MainActivity.BORN_BG_PREFIX + keyOf(file), 0);
                    }

                    @Override
                    public int bornFg(File file) {
                        return prefs.getInt(MainActivity.BORN_FG_PREFIX + keyOf(file), 0);
                    }
                });
        recyclerView.setLayoutManager(new GridLayoutManager(this, COLUMNS));
        recyclerView.setAdapter(adapter);
        // 模板自己的名称字体，跟主界面同一套编号
        adapter.setFontProvider(f -> prefs.getInt(MainActivity.NAME_FONT_PREFIX + keyOf(f), 0));
        attachDragHelper();

        // 新建按钮跟外面同一套：透明底 + 白色简笔画，文件夹库用文件夹图标，文件库用折角纸
        android.widget.ImageView addBtn = findViewById(R.id.fab_style_add);
        addBtn.setImageResource(isFolder ? R.drawable.ic_folder_line : R.drawable.ic_file_line);
        addBtn.setOnClickListener(v -> promptCreate());
        applyBackgroundColor();
        ensureDefaultTemplate();
        reload();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    /** 拖动模式只是临时的：从别的页面回来就退回正常态 */
    @Override
    protected void onResume() {
        super.onResume();
        if (dragMode) {
            dragMode = false;
            if (adapter != null) adapter.setLongPressEnabled(true);
            updateTitle();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_style, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_style_settings) {
            showSettingsDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** 右上角设置：和外面那套对齐，能改背景、切另一个模板库、进回收站、开拖动模式 */
    private void showSettingsDialog() {
        String[] items = {
                "背景颜色",
                "文件夹风格",
                "文件风格",
                "回收站",
                dragMode ? "退出拖动模式" : "进入拖动模式"
        };
        new AlertDialog.Builder(this)
                .setTitle("设置")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        PaletteKit.show(this, "背景颜色", true,
                                prefs.getInt(MainActivity.BG_COLOR_KEY, 0), value -> {
                                    if (value == -1) {
                                        prefs.edit().remove(MainActivity.BG_COLOR_KEY).apply();
                                    } else {
                                        prefs.edit().putInt(MainActivity.BG_COLOR_KEY, value).apply();
                                    }
                                    applyBackgroundColor();
                                });
                    } else if (which == 1) {
                        switchType(true);
                    } else if (which == 2) {
                        switchType(false);
                    } else if (which == 3) {
                        startActivity(new android.content.Intent(this, TrashActivity.class));
                    } else {
                        setDragMode(!dragMode);
                    }
                })
                .show();
    }

    /** 在两个模板库之间切换：已经在目标库里就不重复开页 */
    private void switchType(boolean folder) {
        if (folder == isFolder) {
            Toast.makeText(this, folder ? "现在就是文件夹风格的模板库" : "现在就是文件风格的模板库",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        android.content.Intent i = new android.content.Intent(this, StyleTemplateActivity.class);
        i.putExtra(EXTRA_TYPE, folder ? TYPE_FOLDER : TYPE_FILE);
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
        finish();
    }

    private void setDragMode(boolean on) {
        dragMode = on;
        adapter.setLongPressEnabled(!dragMode);
        updateTitle();
        Toast.makeText(this, on ? "已进入拖动模式：长按拖动排序" : "已退出拖动模式：长按弹出菜单",
                Toast.LENGTH_SHORT).show();
    }

    private void updateTitle() {
        if (getSupportActionBar() != null) {
            getSupportActionBar().setSubtitle(dragMode ? "拖动模式" : null);
        }
    }

    // ================= 拖动排序（与主界面同一套规则） =================

    private void attachDragHelper() {
        ItemTouchHelper.Callback callback = new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN
                        | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0) {

            @Override
            public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = vh.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false;
                if (from == to) return false;
                // 扫过谁谁就让位，不必精确覆盖
                if (from < to) {
                    for (int i = from; i < to; i++) Collections.swap(items, i, i + 1);
                } else {
                    for (int i = from; i > to; i--) Collections.swap(items, i, i - 1);
                }
                adapter.notifyItemMoved(from, to);
                dragTargetPos = to;
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return dragMode;
            }

            @Override
            public void onSelectedChanged(RecyclerView.ViewHolder vh, int actionState) {
                super.onSelectedChanged(vh, actionState);
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && vh != null) {
                    dragFromPos = vh.getBindingAdapterPosition();
                    dragTargetPos = dragFromPos;
                    vh.itemView.setAlpha(0.6f);
                    vh.itemView.setScaleX(1.02f);
                    vh.itemView.setScaleY(1.02f);
                }
            }

            @Override
            public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(rv, vh);
                vh.itemView.setAlpha(1f);
                vh.itemView.setScaleX(1f);
                vh.itemView.setScaleY(1f);
                // 松手就停在当前落点：拖动过程中已经逐格让过位，这里不再补一次交换
                dragFromPos = -1;
                dragTargetPos = -1;
                saveOrder();
            }
        };
        new ItemTouchHelper(callback).attachToRecyclerView(recyclerView);
    }

    private List<String> readOrder() {
        List<String> list = new ArrayList<>();
        String s = prefs.getString(ORDER_PREFIX + keyOf(dir), null);
        if (s == null) return list;
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                String n = arr.optString(i);
                if (n != null && !n.isEmpty()) list.add(n);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private void writeOrder(List<String> order) {
        JSONArray arr = new JSONArray();
        for (String n : order) arr.put(n);
        prefs.edit().putString(ORDER_PREFIX + keyOf(dir), arr.toString()).apply();
    }

    /** 把当前显示顺序落盘；目录里没显示出来的也记个位，免得删了又建顺序全乱 */
    private void saveOrder() {
        if (dir == null) return;
        List<String> order = new ArrayList<>();
        for (File f : items) order.add(f.getName());
        File[] all = dir.listFiles();
        if (all != null) {
            for (File f : all) {
                if (f.getName().startsWith(".")) continue;
                if (!order.contains(f.getName())) order.add(f.getName());
            }
        }
        writeOrder(order);
    }

    private void applyBackgroundColor() {
        View root = findViewById(R.id.main_style);
        if (root != null) {
            root.setBackgroundColor(prefs.getInt(MainActivity.BG_COLOR_KEY, MainActivity.DEFAULT_BG));
        }
    }

    /** 第一次进来放一个默认样式，免得空页无从下手 */
    private void ensureDefaultTemplate() {
        File[] all = dir.listFiles();
        if (all != null && all.length > 0) return;
        File f = new File(dir, isFolder ? "默认样式" : "默认样式.md");
        try {
            if (isFolder) {
                f.mkdirs();
            } else if (!f.exists()) {
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(new byte[0]);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void reload() {
        items.clear();
        File[] all = dir.listFiles();
        List<File> found = new ArrayList<>();
        if (all != null) {
            for (File f : all) {
                if (f.getName().startsWith(".")) continue;
                found.add(f);
            }
        }
        // 先按记下的位置排，没记录的按名字补在后面
        List<File> ordered = new ArrayList<>();
        for (String name : readOrder()) {
            for (File f : found) {
                if (!ordered.contains(f) && f.getName().equals(name)) {
                    ordered.add(f);
                    break;
                }
            }
        }
        List<File> rest = new ArrayList<>();
        for (File f : found) if (!ordered.contains(f)) rest.add(f);
        rest.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        ordered.addAll(rest);
        items.addAll(ordered);

        adapter.notifyDataSetChanged();
        applyGridHeight(items.size());
        emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        saveOrder();
        updateTitle();
    }

    private void applyGridHeight(int count) {
        if (recyclerView == null) return;
        ViewGroup.LayoutParams lp = recyclerView.getLayoutParams();
        boolean compact = count <= ITEMS_PER_PAGE;
        lp.height = compact ? ViewGroup.LayoutParams.WRAP_CONTENT
                : ViewGroup.LayoutParams.MATCH_PARENT;
        if (lp instanceof FrameLayout.LayoutParams) {
            ((FrameLayout.LayoutParams) lp).gravity = compact ? Gravity.CENTER_VERTICAL : Gravity.TOP;
        }
        recyclerView.setLayoutParams(lp);

        final int pad = dp(10);
        final boolean single = count == 1;
        recyclerView.post(() -> {
            int w = recyclerView.getWidth();
            if (w <= 0) return;
            if (single) {
                if (!(recyclerView.getLayoutManager() instanceof LinearLayoutManager)) {
                    recyclerView.setLayoutManager(new LinearLayoutManager(this));
                }
                int bigW = w - pad * 2 - dp(12);
                int bigH = dp(CELL_HEIGHT_DP * 2 + CELL_MARGIN_DP * 2);
                adapter.setSingleCellSize(bigW, bigH);
            } else {
                if (!(recyclerView.getLayoutManager() instanceof GridLayoutManager)) {
                    recyclerView.setLayoutManager(new GridLayoutManager(this, COLUMNS));
                }
                adapter.setSingleCellSize(0, 0);
            }
        });
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void onEntryClick(File f) {
        // 单击即应用，不再二次确认
        applyTemplate(f);
    }

    private void onEntryLongClick(File f) {
        String[] options = {"模块颜色", "字体颜色", "字体", "重命名", "删除", "全部应用", "应用模板"};
        MenuDialog.show(this, FileAdapter.displayName(f), options, which -> {
                    if (which == 0) {
                        pickColor("模块颜色", prefs.getInt(MainActivity.COLOR_PREFIX + keyOf(f), 0),
                                value -> {
                                    prefs.edit().putInt(MainActivity.COLOR_PREFIX + keyOf(f), value).apply();
                                    adapter.notifyDataSetChanged();
                                });
                    } else if (which == 1) {
                        pickColor("字体颜色", prefs.getInt(MainActivity.TEXT_COLOR_PREFIX + keyOf(f), 0),
                                value -> {
                                    prefs.edit().putInt(MainActivity.TEXT_COLOR_PREFIX + keyOf(f), value).apply();
                                    adapter.notifyDataSetChanged();
                                });
                    } else if (which == 2) {
                        pickFont(f);
                    } else if (which == 3) {
                        promptRename(f);
                    } else if (which == 4) {
                        confirmDelete(f);
                    } else if (which == 5) {
                        confirmApplyAll(f);
                    } else {
                        applyTemplate(f);
                    }
                });
    }

    /** 全部应用：先问一句，确定就把进来之前那一页里的同类模块全换成这套配色 */
    private void confirmApplyAll(File template) {
        if (applyDir == null || !applyDir.isDirectory()) {
            Toast.makeText(this, "不知道要套到哪一页，请从那一页进来再试", Toast.LENGTH_SHORT).show();
            return;
        }
        String what = isFolder ? "文件夹" : "文件";
        new AlertDialog.Builder(this)
                .setTitle("全部应用")
                .setMessage("是否将当前页面的" + what + "全部应用此模板？\n\n"
                        + "页面：" + applyDir.getName())
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", (d, w) -> applyAll(template))
                .show();
    }

    private void applyAll(File template) {
        int[] style = styleOf(template);
        File[] kids = applyDir.listFiles();
        if (kids == null) {
            Toast.makeText(this, "这一页读不出来", Toast.LENGTH_SHORT).show();
            return;
        }
        SharedPreferences.Editor e = prefs.edit();
        int n = 0;
        for (File k : kids) {
            if (k.getName().startsWith(".")) continue;
            if (k.isDirectory() != isFolder) continue;   // 文件夹库只套文件夹，文件库只套文件
            String path = keyOf(k);
            e.putInt(MainActivity.COLOR_PREFIX + path, style[0]);
            e.putInt(MainActivity.TEXT_COLOR_PREFIX + path, style[1]);
            if (style[2] == 0) {
                e.remove(MainActivity.NAME_FONT_PREFIX + path);
            } else {
                e.putInt(MainActivity.NAME_FONT_PREFIX + path, style[2]);
            }
            n++;
        }
        e.apply();
        Toast.makeText(this, "已应用 " + n + " 个" + (isFolder ? "文件夹" : "文件"),
                Toast.LENGTH_SHORT).show();
        finish();
    }

    /** 模板这套样式的三个值：底色、字色、字体 */
    private int[] styleOf(File f) {
        int bg = prefs.getInt(MainActivity.COLOR_PREFIX + keyOf(f), 0);
        int fg = prefs.getInt(MainActivity.TEXT_COLOR_PREFIX + keyOf(f), 0);
        if (bg == 0) bg = prefs.getInt(MainActivity.BORN_BG_PREFIX + keyOf(f), 0);
        if (fg == 0) fg = prefs.getInt(MainActivity.BORN_FG_PREFIX + keyOf(f), 0);
        if (bg == 0) bg = isFolder ? MainActivity.DEFAULT_FOLDER_BG : MainActivity.DEFAULT_FILE_BG;
        if (fg == 0) fg = isFolder ? MainActivity.DEFAULT_FOLDER_FG : MainActivity.DEFAULT_FILE_FG;
        int font = NameFont.clamp(prefs.getInt(MainActivity.NAME_FONT_PREFIX + keyOf(f), 0));
        return new int[]{bg, fg, font};
    }

    private void pickColor(String title, int current, java.util.function.IntConsumer onPick) {
        // 用全局那套可增删改的色板，和主界面完全一致
        PaletteKit.show(this, title, false, current, onPick);
    }

    /** 模板自己的名称字体，存法跟主界面一样按路径记 */
    private void pickFont(File f) {
        int current = prefs.getInt(MainActivity.NAME_FONT_PREFIX + keyOf(f), 0);
        int curPos = NameFont.positionOf(current);
        String[] items = new String[NameFont.ORDER.length];
        for (int pos = 0; pos < items.length; pos++) {
            items[pos] = (pos == curPos ? "· " : "　") + NameFont.LABELS[NameFont.indexAt(pos)];
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("字体")
                .setItems(items, (d, position) -> {
                    int which = NameFont.indexAt(position);
                    String key = MainActivity.NAME_FONT_PREFIX + keyOf(f);
                    if (which == 0) {
                        prefs.edit().remove(key).apply();
                    } else {
                        prefs.edit().putInt(key, which).apply();
                    }
                    adapter.notifyDataSetChanged();
                })
                .create();
        dialog.show();
        if (dialog.getListView() != null) {
            dialog.getListView().setOnHierarchyChangeListener(new android.view.ViewGroup.OnHierarchyChangeListener() {
                @Override
                public void onChildViewAdded(android.view.View parent, android.view.View child) {
                    if (child instanceof android.widget.TextView) {
                        android.widget.TextView tv = (android.widget.TextView) child;
                        int idx = NameFont.indexAt(dialog.getListView().indexOfChild(child));
                        tv.setTypeface(NameFont.typefaceOf(idx));
                        tv.getPaint().setFakeBoldText(NameFont.fakeBoldOf(idx));
                        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17f);
                    }
                }

                @Override
                public void onChildViewRemoved(android.view.View parent, android.view.View child) {
                }
            });
        }
    }

    /** 应用模板：从长按模块进来就套给那个模块，否则写成「新建模块的默认样式」 */
    private void applyTemplate(File f) {
        int bg = prefs.getInt(MainActivity.COLOR_PREFIX + keyOf(f), 0);
        int fg = prefs.getInt(MainActivity.TEXT_COLOR_PREFIX + keyOf(f), 0);
        if (bg == 0) bg = prefs.getInt(MainActivity.BORN_BG_PREFIX + keyOf(f), 0);
        if (fg == 0) fg = prefs.getInt(MainActivity.BORN_FG_PREFIX + keyOf(f), 0);
        if (bg == 0) bg = isFolder ? MainActivity.DEFAULT_FOLDER_BG : MainActivity.DEFAULT_FILE_BG;
        if (fg == 0) fg = isFolder ? MainActivity.DEFAULT_FOLDER_FG : MainActivity.DEFAULT_FILE_FG;
        // 模板的字体：没单独设过就是默认（0）
        int font = NameFont.clamp(prefs.getInt(MainActivity.NAME_FONT_PREFIX + keyOf(f), 0));

        // 长按模块进来的：只把这个模块改成模板的样子，不动全局默认
        if (targetModule != null) {
            String path = keyOf(targetModule);
            SharedPreferences.Editor e = prefs.edit();
            e.putInt(MainActivity.COLOR_PREFIX + path, bg);
            e.putInt(MainActivity.TEXT_COLOR_PREFIX + path, fg);
            if (font == 0) {
                e.remove(MainActivity.NAME_FONT_PREFIX + path);
            } else {
                e.putInt(MainActivity.NAME_FONT_PREFIX + path, font);
            }
            e.apply();
            // 不提示，直接退回原来的页面
            finish();
            return;
        }

        SharedPreferences.Editor e = prefs.edit();
        if (isFolder) {
            e.putInt(MainActivity.DEF_FOLDER_BG_KEY, bg);
            e.putInt(MainActivity.DEF_FOLDER_FG_KEY, fg);
            e.putInt(MainActivity.DEF_FOLDER_FONT_KEY, font);
        } else {
            e.putInt(MainActivity.DEF_FILE_BG_KEY, bg);
            e.putInt(MainActivity.DEF_FILE_FG_KEY, fg);
            e.putInt(MainActivity.DEF_FILE_FONT_KEY, font);
        }
        e.apply();
        // 不提示，直接退回原来的正常页面
        finish();
    }

    private void promptCreate() {
        EditText et = new EditText(this);
        et.setSingleLine(true);
        InputFont.apply(this, et);
        et.setHint(isFolder ? "模板名称" : "模板名称（不用写后缀）");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(isFolder ? "新建文件夹模板" : "新建文件模板")
                .setView(et)
                .setPositiveButton("确定", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(d -> {
            et.requestFocus();
            android.view.Window w = dialog.getWindow();
            if (w != null) {
                w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
            // 有些机型 dialog 刚弹出时抢不到输入焦点，延后再补一次
            et.postDelayed(() -> {
                et.requestFocus();
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager)
                                getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }, 150);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = et.getText().toString().replace("\n", "").trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "请输入名称", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String full = unique(name);
                    File f = new File(dir, full);
                    boolean ok;
                    if (isFolder) {
                        ok = f.mkdirs();
                    } else {
                        try (FileOutputStream out = new FileOutputStream(f)) {
                            out.write(new byte[0]);
                            ok = true;
                        } catch (Exception ex) {
                            ok = false;
                        }
                    }
                    if (ok) {
                        // 出生色记成当前默认，模板默认就长这样
                        prefs.edit()
                                .putInt(MainActivity.BORN_BG_PREFIX + keyOf(f),
                                        isFolder ? prefs.getInt(MainActivity.DEF_FOLDER_BG_KEY, MainActivity.DEFAULT_FOLDER_BG)
                                                : prefs.getInt(MainActivity.DEF_FILE_BG_KEY, MainActivity.DEFAULT_FILE_BG))
                                .putInt(MainActivity.BORN_FG_PREFIX + keyOf(f),
                                        isFolder ? prefs.getInt(MainActivity.DEF_FOLDER_FG_KEY, MainActivity.DEFAULT_FOLDER_FG)
                                                : prefs.getInt(MainActivity.DEF_FILE_FG_KEY, MainActivity.DEFAULT_FILE_FG))
                                .apply();
                        dialog.dismiss();
                        reload();
                    } else {
                        Toast.makeText(this, "创建失败", Toast.LENGTH_SHORT).show();
                    }
                });
        });
        dialog.show();
    }

    private void promptRename(File f) {
        String base = f.getName();
        String ext = "";
        if (!f.isDirectory()) {
            int dot = base.lastIndexOf('.');
            if (dot > 0) {
                ext = base.substring(dot);
                base = base.substring(0, dot);
            }
        }
        EditText et = new EditText(this);
        et.setSingleLine(true);
        InputFont.apply(this, et);
        et.setText(base);
        et.setSelection(base.length());
        final String extFinal = ext;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("重命名模板")
                .setView(et)
                .setPositiveButton("确定", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = et.getText().toString().replace("\n", "").trim();
                    if (name.isEmpty()) return;
                    String want = name + extFinal;
                    if (want.equals(f.getName())) {
                        dialog.dismiss();
                        return;
                    }
                    String full = unique(want);
                    File dest = new File(dir, full);
                    if (!dest.exists() && f.renameTo(dest)) {
                        migrate(f, dest);
                        if (items.contains(f)) {
                            items.set(items.indexOf(f), dest);
                        }
                        dialog.dismiss();
                        reload();
                    } else {
                        Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                    }
                }));
        dialog.show();
    }

    private void confirmDelete(File f) {
        new AlertDialog.Builder(this)
                .setMessage("删除模板「" + f.getName() + "」？")
                .setPositiveButton("删除", (d, w) -> {
                    deleteRecursive(f);
                    String[] prefixes = {MainActivity.COLOR_PREFIX, MainActivity.TEXT_COLOR_PREFIX,
                            MainActivity.NAME_FONT_PREFIX,
                            MainActivity.BORN_BG_PREFIX, MainActivity.BORN_FG_PREFIX,
                            MainActivity.FONT_PREFIX};
                    SharedPreferences.Editor e = prefs.edit();
                    for (String p : prefixes) e.remove(p + keyOf(f));
                    e.apply();
                    reload();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void deleteRecursive(File f) {
        if (f == null) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRecursive(k);
        }
        f.delete();
    }

    /** 模板库内不重名，重了自动加 (2)(3) */
    private String unique(String name) {
        String base = name;
        String ext = "";
        if (!isFolder) {
            int dot = base.lastIndexOf('.');
            if (dot > 0) {
                ext = base.substring(dot);
                base = base.substring(0, dot);
            }
        }
        String candidate = base + ext;
        int i = 2;
        while (new File(dir, candidate).exists()) {
            candidate = base + "(" + i + ")" + ext;
            i++;
        }
        return candidate;
    }

    private void migrate(File from, File to) {
        SharedPreferences.Editor e = prefs.edit();
        String[] prefixes = {MainActivity.COLOR_PREFIX, MainActivity.TEXT_COLOR_PREFIX,
                MainActivity.NAME_FONT_PREFIX,
                MainActivity.BORN_BG_PREFIX, MainActivity.BORN_FG_PREFIX, MainActivity.FONT_PREFIX};
        for (String p : prefixes) {
            String oldKey = p + keyOf(from);
            if (prefs.contains(oldKey)) {
                e.putInt(p + keyOf(to), prefs.getInt(oldKey, 0));
                e.remove(oldKey);
            }
        }
        e.apply();
        // 位置记录跟着改名走，别让模板掉到队尾
        List<String> order = readOrder();
        int idx = order.indexOf(from.getName());
        if (idx >= 0) {
            order.set(idx, to.getName());
            writeOrder(order);
        }
    }

    private String keyOf(File f) {
        if (f == null) return "";
        try {
            return f.getCanonicalPath();
        } catch (Exception e) {
            return f.getAbsolutePath();
        }
    }
}