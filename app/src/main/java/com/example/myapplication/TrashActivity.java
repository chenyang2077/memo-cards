package com.example.myapplication;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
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

/** 回收站：显示删掉的文件和文件夹，长按恢复，右上角清空 */
public class TrashActivity extends AppCompatActivity {

    private static final String ROOT_NAME = "中转站";
    private static final int COLUMNS = 2;
    private static final int ITEMS_PER_PAGE = 8;
    private static final int CELL_HEIGHT_DP = 104;
    private static final int CELL_MARGIN_DP = 6;

    private final List<File> items = new ArrayList<>();
    private final List<TrashStore.Item> records = new ArrayList<>();
    /** 回收站里的存放路径 → 原始路径，颜色记录按原始路径取，删掉时什么样就什么样 */
    private final java.util.Map<String, String> originOfStored = new java.util.HashMap<>();
    private FileAdapter adapter;
    private RecyclerView recyclerView;
    private TextView emptyView;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_trash);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_trash), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        Toolbar toolbar = findViewById(R.id.toolbar_trash);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        recyclerView = findViewById(R.id.rv_trash);
        emptyView = findViewById(R.id.tv_trash_empty);
        prefs = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE);
        TrashStore.migrateIfNeeded(this);

        adapter = new FileAdapter(items, f -> Toast.makeText(this,
                "回收站里的内容不可打开，长按可恢复", Toast.LENGTH_SHORT).show(),
                this::onItemLongClick,
                f -> prefs.getInt(MainActivity.COLOR_PREFIX + originKeyOf(f), 0),
                f -> prefs.getInt(MainActivity.TEXT_COLOR_PREFIX + originKeyOf(f), 0),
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
                        return prefs.getInt(MainActivity.BORN_BG_PREFIX + originKeyOf(file), 0);
                    }

                    @Override
                    public int bornFg(File file) {
                        return prefs.getInt(MainActivity.BORN_FG_PREFIX + originKeyOf(file), 0);
                    }
                });
        recyclerView.setLayoutManager(new GridLayoutManager(this, COLUMNS));
        recyclerView.setAdapter(adapter);

        View root = findViewById(R.id.main_trash);
        root.setBackgroundColor(prefs.getInt(MainActivity.BG_COLOR_KEY, MainActivity.DEFAULT_BG));

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });

        loadTrash();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadTrash();
    }

    /** 最新删除的排最前，文件夹仍按文件夹显示 */
    private void loadTrash() {
        records.clear();
        records.addAll(TrashStore.list(this));
        originOfStored.clear();

        items.clear();
        for (TrashStore.Item item : records) {
            File stored = item.storedFile(this);
            if (stored.exists()) {
                items.add(stored);
                originOfStored.put(stored.getAbsolutePath(), item.origin);
            }
        }
        adapter.notifyDataSetChanged();
        applyGridHeight(items.size());

        emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setSubtitle(items.isEmpty() ? null : items.size() + " 项");
        }
    }

    private TrashStore.Item recordOf(File stored) {
        for (TrashStore.Item item : records) {
            if (item.storedFile(this).getAbsolutePath().equals(stored.getAbsolutePath())) return item;
        }
        return null;
    }

    private void onItemLongClick(File stored) {
        TrashStore.Item item = recordOf(stored);
        if (item == null) return;
        new AlertDialog.Builder(this)
                .setTitle(FileAdapter.displayName(stored))
                .setItems(new String[]{"恢复"}, (d, which) -> {
                    if (TrashStore.restore(this, item)) {
                        Toast.makeText(this, "已恢复到原位置", Toast.LENGTH_SHORT).show();
                        loadTrash();
                    } else {
                        Toast.makeText(this, "恢复失败", Toast.LENGTH_SHORT).show();
                        loadTrash();
                    }
                })
                .show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_trash, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        if (item.getItemId() == R.id.action_empty_trash) {
            confirmEmpty();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void confirmEmpty() {
        if (items.isEmpty()) {
            Toast.makeText(this, "回收站已经是空的", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("清空回收站")
                .setMessage("将彻底删除回收站里的 " + items.size() + " 项内容，不可恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空", (d, w) -> {
                    TrashStore.clear(this);
                    Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show();
                    loadTrash();
                })
                .show();
    }

    /** 和主界面同一套排布：不满一屏居中，只有一个模块时放大成 2×2 并居中 */
    private void applyGridHeight(int count) {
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
            recyclerView.setPadding(pad, pad, pad, pad);
        });
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private String keyOf(File f) {
        if (f == null) return "";
        try {
            return f.getCanonicalPath();
        } catch (java.io.IOException e) {
            return f.getAbsolutePath();
        }
    }

    /** 存放路径对应的原始路径键：颜色模板都挂在原路径上 */
    private String originKeyOf(File stored) {
        if (stored == null) return "";
        String origin = originOfStored.get(stored.getAbsolutePath());
        if (origin == null || origin.isEmpty()) return keyOf(stored);
        return keyOf(new File(origin));
    }
}