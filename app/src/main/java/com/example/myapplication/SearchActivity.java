package com.example.myapplication;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.SearchAdapter.Hit;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 内容搜索：在指定目录及其子目录里，检索 txt / md / json 的正文。
 * 关键词末尾加 ？或 ? 时，改为列出包含关键词的每一行。
 */
public class SearchActivity extends AppCompatActivity {

    public static final String EXTRA_DIR = "extra_dir";
    public static final String EXTRA_QUERY = "extra_query";

    private static final String TAG = "SearchActivity";
    private static final int MAX_RESULTS = 300;
    /** 行内容里单独连续的六位数字，用作去重键 */
    private static final Pattern SIX_DIGITS = Pattern.compile("(?<!\\d)\\d{6}(?!\\d)");

    private EditText etQuery;
    private RecyclerView rvResults;
    private TextView tvStatus;
    private TextView tvEmpty;
    private TextView tvCopyAll;

    private final List<SearchAdapter.Hit> hits = new ArrayList<>();
    private SearchAdapter adapter;
    private ExecutorService executor;

    private File searchRoot;
    private boolean lineMode = false;
    private int taskSeq = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_search);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_search), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        Toolbar toolbar = findViewById(R.id.toolbar_search);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        etQuery = findViewById(R.id.et_query);
        rvResults = findViewById(R.id.rv_results);
        tvStatus = findViewById(R.id.tv_status);
        tvEmpty = findViewById(R.id.tv_empty);
        tvCopyAll = findViewById(R.id.tv_copy_all);

        adapter = new SearchAdapter(hits, lineMode, hit -> {
            if (lineMode) {
                copy(hit.text);
            } else {
                openEditor(hit.file);
            }
        });
        rvResults.setLayoutManager(new LinearLayoutManager(this));
        rvResults.setAdapter(adapter);

        String dirPath = getIntent().getStringExtra(EXTRA_DIR);
        String query = getIntent().getStringExtra(EXTRA_QUERY);
        if (dirPath == null) {
            finish();
            return;
        }
        searchRoot = new File(dirPath);
        if (!searchRoot.isDirectory()) {
            Toast.makeText(this, "目录不存在", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (getSupportActionBar() != null) {
            getSupportActionBar().setSubtitle(searchRoot.getName());
        }

        etQuery.setText(query == null ? "" : query);
        etQuery.setSelection(etQuery.getText().length());
        etQuery.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                startSearch();
                hideKeyboard();
                return true;
            }
            return false;
        });
        findViewById(R.id.btn_search).setOnClickListener(v -> {
            startSearch();
            hideKeyboard();
        });
        tvCopyAll.setOnClickListener(v -> copyAll());

        executor = Executors.newSingleThreadExecutor();

        if (query != null && !query.trim().isEmpty()) {
            startSearch();
        } else {
            tvStatus.setText("输入关键词开始搜索");
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (executor != null) executor.shutdownNow();
    }

    // ================= 搜索 =================

    private void startSearch() {
        String raw = etQuery.getText().toString().trim();
        if (raw.isEmpty()) {
            Toast.makeText(this, "请输入关键词", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean asLine = raw.endsWith("？") || raw.endsWith("?");
        String keyword = asLine ? raw.substring(0, raw.length() - 1).trim() : raw;
        if (keyword.isEmpty()) {
            Toast.makeText(this, "关键词不能只有问号", Toast.LENGTH_SHORT).show();
            return;
        }

        lineMode = asLine;
        adapter = new SearchAdapter(hits, lineMode, hit -> {
            if (lineMode) {
                copy(hit.text);
            } else {
                openEditor(hit.file);
            }
        });
        rvResults.setAdapter(adapter);
        hits.clear();
        adapter.notifyDataSetChanged();
        tvEmpty.setVisibility(View.GONE);
        tvCopyAll.setVisibility(View.GONE);
        tvStatus.setText(lineMode ? "正在按行搜索…" : "正在搜索…");

        final int mySeq = ++taskSeq;
        final String kw = keyword;
        final boolean lineSearch = asLine;
        final File root = searchRoot;

        executor.execute(() -> {
            List<SearchAdapter.Hit> found = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            walk(root, root, kw, lineSearch, found, seen);
            final boolean truncated = found.size() >= MAX_RESULTS;
            runOnUiThread(() -> {
                if (mySeq != taskSeq) return;
                hits.addAll(found);
                adapter.notifyDataSetChanged();
                if (hits.isEmpty()) {
                    tvStatus.setText("没有匹配结果");
                    tvEmpty.setVisibility(View.VISIBLE);
                } else {
                    tvStatus.setText(String.format(Locale.getDefault(), "找到 %d 条%s",
                            hits.size(), truncated ? "（已截断，仅显示前 " + MAX_RESULTS + " 条）" : ""));
                    if (lineMode) tvCopyAll.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private void walk(File dir, File root, String keyword, boolean lineSearch,
                      List<Hit> out, Set<String> seen) {
        if (out.size() >= MAX_RESULTS) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        Arrays.sort(children, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File child : children) {
            if (out.size() >= MAX_RESULTS) return;
            if (child.getName().startsWith(".")) continue;
            if (child.isDirectory()) {
                walk(child, root, keyword, lineSearch, out, seen);
            } else if (isTextFile(child.getName())) {
                searchFile(child, root, keyword, lineSearch, out, seen);
            }
        }
    }

    private void searchFile(File file, File root, String keyword, boolean lineSearch,
                            List<Hit> out, Set<String> seen) {
        String lowerKw = keyword.toLowerCase(Locale.getDefault());
        String relative = relativePath(root, file);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int lineNo = 0;
            int matched = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (line.toLowerCase(Locale.getDefault()).contains(lowerKw)) {
                    matched++;
                    if (lineSearch) {
                        // 按行去重：同一行里的六位数字相同就只留一条
                        if (seen.add(dedupeKey(line))) {
                            out.add(new Hit(file, relative, lineNo, line.trim(), matched));
                        }
                        if (out.size() >= MAX_RESULTS) return;
                    }
                }
            }
            if (!lineSearch && matched > 0) {
                out.add(new Hit(file, relative, 0, null, matched));
            }
        } catch (IOException e) {
            Log.w(TAG, "无法读取 " + file.getAbsolutePath(), e);
        }
    }

    /**
     * 去重键：优先取该行里单独连续的六位数字；没有六位数字时用整行文本。
     */
    private String dedupeKey(String line) {
        Matcher m = SIX_DIGITS.matcher(line);
        if (m.find()) {
            return "num:" + m.group();
        }
        return "txt:" + line.trim();
    }

    private String relativePath(File root, File file) {
        String rootPath = root.getAbsolutePath();
        String path = file.getAbsolutePath();
        if (path.startsWith(rootPath)) {
            String sub = path.substring(rootPath.length());
            if (sub.startsWith(File.separator)) sub = sub.substring(1);
            return root.getName() + File.separator + sub;
        }
        return path;
    }

    private boolean isTextFile(String name) {
        String n = name.toLowerCase(Locale.getDefault());
        return n.endsWith(".md") || n.endsWith(".markdown") || n.endsWith(".txt") || n.endsWith(".json");
    }

    // ================= 交互 =================

    private void openEditor(File file) {
        Intent i = new Intent(this, EditorActivity.class);
        i.putExtra(EditorActivity.EXTRA_PATH, file.getAbsolutePath());
        startActivity(i);
    }

    private void copyAll() {
        if (hits.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (SearchAdapter.Hit hit : hits) {
            if (hit.text == null || hit.text.isEmpty()) continue;
            sb.append(hit.text).append("\n");
        }
        copy(sb.toString().trim());
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText("搜索结果", text));
        Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(etQuery.getWindowToken(), 0);
        }
    }
}