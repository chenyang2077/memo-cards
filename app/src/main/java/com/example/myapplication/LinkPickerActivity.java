package com.example.myapplication;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 关联文件选择器：从 md 文件所在目录开始，允许在中转站内逐级浏览，选中文件后回传绝对路径。
 */
public class LinkPickerActivity extends AppCompatActivity {

    public static final String EXTRA_START_DIR = "extra_start_dir";
    public static final String EXTRA_SELECTED = "extra_selected";
    /** 挑的是哪种链接：跳转显示（普通关联）还是跳转打开（{jump} 快捷方式） */
    public static final String EXTRA_LABEL = "extra_label";

    private static final String ROOT_NAME = "中转站";
    private static final String BASE_NAME = "记忆卡";
    private static final int COLUMNS = 2;
    private static final int ITEMS_PER_PAGE = 8;
    private static final int CELL_HEIGHT_DP = 104;
    private static final int CELL_MARGIN_DP = 6;

    private File rootDir;
    private File currentDir;
    private SharedPreferences prefs;
    /** 搜索结果态：显示的 items 是搜索命中，不是某个目录 */
    private boolean searching = false;
    private File searchBaseDir;
    /** 标题下面标一行：跳转显示 / 跳转打开 */
    private String pickLabel;

    private final List<File> items = new ArrayList<>();
    /** 与 items 一一对应：每个模块占的格子，和主界面用同一套算法 */
    private final List<android.graphics.Rect> placedCells = new ArrayList<>();
    private int placedRows = 0;
    private boolean heightFixPending = false;
    private FileAdapter adapter;
    private RecyclerView recyclerView;
    private TextView emptyView;
    private Toolbar toolbar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_picker);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_picker), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        toolbar = findViewById(R.id.toolbar_picker);
        setSupportActionBar(toolbar);
        pickLabel = getIntent().getStringExtra(EXTRA_LABEL);
        RecyclerView rv = findViewById(R.id.rv_picker);
        recyclerView = rv;
        emptyView = findViewById(R.id.tv_picker_empty);

        prefs = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE);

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
        rv.setLayoutManager(new TileLayoutManager(new TileLayoutManager.Slots() {
            @Override
            public android.graphics.Rect cellOf(int position) {
                if (position < 0 || position >= placedCells.size()) return null;
                return placedCells.get(position);
            }

            @Override
            public int rowCount() {
                return placedRows;
            }
        }, COLUMNS, dp(CELL_HEIGHT_DP), dp(CELL_MARGIN_DP)));
        rv.setAdapter(adapter);
        // 字体和主界面同一套，新建链接时看到的模块跟正常状态一样
        adapter.setFontProvider(f -> MainActivity.nameFontOf(prefs, f));
        applyBackgroundColor();

        // 关联的目标只能在 记忆卡 以内
        rootDir = MirrorStore.base(this);
        if (!rootDir.exists()) rootDir.mkdirs();

        String startPath = getIntent().getStringExtra(EXTRA_START_DIR);
        File start = startPath == null ? rootDir : new File(startPath);
        if (!start.isDirectory() || !isInsideRoot(start)) {
            start = rootDir;
        }
        loadDir(start);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (searching) {
                    // 从搜索结果退回原目录
                    loadDir(searchBaseDir == null ? rootDir : searchBaseDir);
                    return;
                }
                if (currentDir != null && !currentDir.equals(rootDir)) {
                    goUp();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    @Override
    public boolean onSupportNavigateUp() {
        // 左上角是房子：随时一下回到 记忆卡 根，再点就退出选择器
        if (currentDir != null && !currentDir.equals(rootDir)) {
            loadDir(rootDir);
        } else {
            finish();
        }
        return true;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_picker, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_search) {
            showSearchDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** 搜索范围：当前显示的目录及其子文件夹；结果同样可以长按设关联 */
    private void showSearchDialog() {
        View view = getLayoutInflater().inflate(R.layout.dialog_search, null);
        EditText et = view.findViewById(R.id.et_search);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("搜索 " + relativeTitle(currentDir))
                .setView(view)
                // 按钮栏从左到右是 neutral / negative / positive，凑成 取消 | 搜索+ | 搜索
                .setPositiveButton("搜索", null)
                .setNegativeButton("搜索+", null)
                .setNeutralButton("取消", null)
                .create();

        dialog.setOnShowListener(d -> {
            et.requestFocus();
            Window w = dialog.getWindow();
            if (w != null) {
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String q = et.getText().toString().trim();
                if (q.isEmpty()) {
                    Toast.makeText(this, "请输入关键词", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                runSearch(q, false);
            });
            // 「搜索+」：连文件内容一起搜
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
                String q = et.getText().toString().trim();
                if (q.isEmpty()) {
                    Toast.makeText(this, "请输入关键词", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                runSearch(q, true);
            });
        });
        dialog.show();
    }

    private void runSearch(String keyword, boolean withContent) {
        File from = currentDir == null ? rootDir : currentDir;
        if (from == null) return;
        searchBaseDir = from;
        String key = keyword.toLowerCase(Locale.getDefault());

        List<File> hits = new ArrayList<>();
        collectHits(from, key, withContent, hits, 0);

        searching = true;
        currentDir = from;
        items.clear();
        items.addAll(hits);
        placedRows = ModuleGrid.compute(prefs, items, placedCells);
        adapter.notifyDataSetChanged();
        applyGridHeight();

        emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle((withContent ? "搜索+：" : "搜索：") + keyword);
            getSupportActionBar().setSubtitle(items.size() + " 个结果");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeAsUpIndicator(R.drawable.ic_home);
        }
    }

    /** 名称命中即算；搜索+ 连文本文件内容一起比。先文件夹后文件，最多 200 条 */
    private void collectHits(File dir, String key, boolean withContent, List<File> out, int depth) {
        if (dir == null || depth > RenameHelper.MAX_DEPTH) return;
        if (out.size() >= 200) return;
        File[] all = dir.listFiles();
        if (all == null) return;
        List<File> dirs = new ArrayList<>();
        for (File f : all) {
            if (f.getName().startsWith(".")) continue;
            String n = f.getName().toLowerCase(Locale.getDefault());
            int dot = n.lastIndexOf('.');
            String base = (dot > 0) ? n.substring(0, dot) : n;
            boolean hit = n.contains(key) || base.contains(key);
            // 文件夹不读内容，只有文本文件才进去找
            if (!hit && withContent && !f.isDirectory() && isTextFile(f.getName())) {
                String text = readAllText(f);
                hit = text != null && text.toLowerCase(Locale.getDefault()).contains(key);
            }
            if (hit) {
                out.add(f);
                if (out.size() >= 200) return;
            }
            if (f.isDirectory()) dirs.add(f);
        }
        for (File d : dirs) {
            collectHits(d, key, withContent, out, depth + 1);
            if (out.size() >= 200) return;
        }
    }

    /** 读整个文本文件，超过 2MB 的不读，读失败返回 null */
    private String readAllText(File f) {
        if (f == null || !f.isFile() || f.length() > 2L * 1024 * 1024) return null;
        StringBuilder sb = new StringBuilder();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(new java.io.FileInputStream(f),
                        java.nio.charset.StandardCharsets.UTF_8))) {
            char[] buf = new char[2048];
            int n;
            while ((n = reader.read(buf)) != -1) sb.append(buf, 0, n);
        } catch (Exception e) {
            return null;
        }
        return sb.toString();
    }

    private void loadDir(File dir) {
        if (dir == null) return;
        searching = false;
        currentDir = dir;

        items.clear();
        File[] all = dir.listFiles();
        if (all != null) {
            List<File> folders = new ArrayList<>();
            List<File> files = new ArrayList<>();
            for (File f : all) {
                if (f.getName().startsWith(".")) continue;
                if (f.isDirectory()) folders.add(f);
                else files.add(f);
            }
            // 顺序用「全部显现」那一套，和书本展开时看到的位置一致
            List<String> order = readAllVisibleOrder(dir);
            java.util.Comparator<File> cmp = (a, b) -> {
                int ia = order.indexOf(a.getName());
                int ib = order.indexOf(b.getName());
                if (ia >= 0 && ib >= 0) return Integer.compare(ia, ib);
                if (ia >= 0) return -1;
                if (ib >= 0) return 1;
                return a.getName().compareToIgnoreCase(b.getName());
            };
            folders.sort(cmp);
            files.sort(cmp);
            items.addAll(folders);
            items.addAll(files);
        }
        placedRows = ModuleGrid.compute(prefs, items, placedCells);
        adapter.notifyDataSetChanged();
        applyGridHeight();

        emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(relativeTitle(dir));
            getSupportActionBar().setSubtitle(pickLabel);
            // 左上角固定是房子图标
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeAsUpIndicator(R.drawable.ic_home);
        }
        invalidateOptionsMenu();
    }

    /** 只显示记忆卡以内的后续路径 */
    private String relativeTitle(File dir) {
        if (dir == null || rootDir == null) return "";
        String root = rootDir.getAbsolutePath();
        String path = dir.getAbsolutePath();
        if (path.equals(root)) return "";
        if (path.startsWith(root + File.separator)) {
            return path.substring(root.length() + 1).replace(File.separator, " / ");
        }
        return dir.getName();
    }

    private boolean isInsideRoot(File f) {
        if (rootDir == null || f == null) return false;
        String root = rootDir.getAbsolutePath();
        String path = f.getAbsolutePath();
        return path.equals(root) || path.startsWith(root + File.separator);
    }

    private void onEntryClick(File f) {
        if (f.isDirectory()) {
            loadDir(f);   // 从搜索结果点文件夹：直接进这个目录
        }
        // 文件单击不做处理，关联走长按
    }

    /** 长按模块：问是否关联这个文件 / 文件夹 */
    private void onEntryLongClick(File f) {
        boolean dir = f.isDirectory();
        if (!dir && !isTextFile(f.getName())) {
            Toast.makeText(this, "只能关联 md / txt / json 文件，或文件夹", Toast.LENGTH_SHORT).show();
            return;
        }
        confirmLink(f, dir ? "是否关联此文件夹？" : "是否关联此文件？");
    }

    private void confirmLink(File f, String message) {
        new AlertDialog.Builder(this)
                .setMessage(message + "\n\n" + f.getName())
                .setPositiveButton("确定", (d, w) -> {
                    Intent data = new Intent();
                    data.putExtra(EXTRA_SELECTED, f.getAbsolutePath());
                    setResult(RESULT_OK, data);
                    finish();
                })
                .setNegativeButton("取消", (d, w) -> d.dismiss())
                .setNeutralButton("退出", (d, w) -> {
                    // 退出关联模式，回到编辑页继续写，不插入任何东西
                    setResult(RESULT_CANCELED);
                    finish();
                })
                .show();
    }

    private boolean isTextFile(String name) {
        String n = name.toLowerCase(Locale.getDefault());
        return n.endsWith(".md") || n.endsWith(".markdown") || n.endsWith(".txt") || n.endsWith(".json");
    }

    /**
     * 和主界面同一套：列表固定占满中间区域，内容短时由布局器往下压一半做居中。
     */
    private void applyGridHeight() {
        if (recyclerView == null) return;
        ViewGroup.LayoutParams lp = recyclerView.getLayoutParams();
        boolean changed = false;
        if (lp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            changed = true;
        }
        if (lp instanceof FrameLayout.LayoutParams
                && ((FrameLayout.LayoutParams) lp).gravity != Gravity.TOP) {
            ((FrameLayout.LayoutParams) lp).gravity = Gravity.TOP;
            changed = true;
        }
        int pad = dp(10);
        if (recyclerView.getPaddingLeft() != pad || recyclerView.getPaddingTop() != pad) {
            recyclerView.setPadding(pad, pad, pad, pad);
            changed = true;
        }
        if (changed) {
            recyclerView.setLayoutParams(lp);
            recyclerView.requestLayout();
        }
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    /** 颜色记录的键要和主界面一致，用规范路径 */
    private String keyOf(File f) {
        if (f == null) return "";
        try {
            return f.getCanonicalPath();
        } catch (java.io.IOException e) {
            return f.getAbsolutePath();
        }
    }

    /** 书本展开（全部显现）那一套顺序 */
    private List<String> readAllVisibleOrder(File dir) {
        List<String> list = new ArrayList<>();
        if (dir == null) return list;
        String s = prefs.getString(MainActivity.ORDER_ALL_PREFIX + keyOf(dir), null);
        if (s == null) return list;
        try {
            org.json.JSONArray arr = new org.json.JSONArray(s);
            for (int i = 0; i < arr.length(); i++) list.add(arr.optString(i));
        } catch (org.json.JSONException ignored) {
        }
        return list;
    }

    /** 页面背景跟随主界面的背景色，模块看起来才是一套 */
    private void applyBackgroundColor() {
        View root = findViewById(R.id.main_picker);
        if (root != null) {
            root.setBackgroundColor(prefs.getInt(MainActivity.BG_COLOR_KEY, MainActivity.DEFAULT_BG));
        }
    }

    private void goUp() {
        if (currentDir == null) return;
        File parent = currentDir.getParentFile();
        if (parent != null && isInsideRoot(parent)) {
            loadDir(parent);
        }
    }
}