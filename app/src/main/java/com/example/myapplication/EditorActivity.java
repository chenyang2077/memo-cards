package com.example.myapplication;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class EditorActivity extends AppCompatActivity {

    public static final String EXTRA_PATH = "extra_path";
    public static final String EXTRA_DIR = "extra_dir";

    private EditText etFileName;
    private EditText contentView;
    /** 判定点击还是滑动的阈值与起点 */
    private int slop;
    private float downX;
    private float downY;
    private boolean moved;
    /** 正文是否处于编辑态：编辑态下触摸全部交还给系统，长按拖选文字才正常 */
    private boolean editing = false;

    private File file;      // 已有文件；新建时为 null
    private File dir;       // 新建文件落在哪个目录
    private String savedText = "";
    private String originalName = "";

    private final ActivityResultLauncher<Intent> linkPicker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    String selected = result.getData().getStringExtra(LinkPickerActivity.EXTRA_SELECTED);
                    if (selected != null) insertLink(new File(selected));
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashGuard.install(this);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_editor);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_editor), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            // EdgeToEdge 下 adjustResize 不生效，键盘高度得自己吃进底部内边距，
            // 正文区域才会跟着缩上去，光标不会躲在键盘后面
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        etFileName = findViewById(R.id.et_file_name);
        contentView = findViewById(R.id.et_content);
        // 全 app 统一宋体加粗
        InputFont.apply(this, etFileName);
        InputFont.apply(this, contentView);
        applyEditorColors();
        setupTapBelowToEnd();

        findViewById(R.id.btn_link).setOnClickListener(v -> pickLinkTarget());
        findViewById(R.id.btn_cards).setOnClickListener(v -> openCards());

        String path = getIntent().getStringExtra(EXTRA_PATH);
        String dirPath = getIntent().getStringExtra(EXTRA_DIR);

        if (path != null) {
            file = new File(path);
            if (!file.exists()) {
                Toast.makeText(this, "文件不存在", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            dir = file.getParentFile();
            originalName = stripExtension(file.getName());
            etFileName.setText(originalName);
            savedText = readText(file);
            contentView.setText(savedText);
            contentView.setSelection(savedText.length());
        } else if (dirPath != null) {
            dir = new File(dirPath);
            if (!dir.isDirectory()) {
                Toast.makeText(this, "目录不存在", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            // 新建：直接进正文编辑，弹出键盘
            setEditable(true);
            contentView.requestFocus();
            contentView.post(() -> {
                contentView.setSelection(contentView.getText().length());
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(contentView, InputMethodManager.SHOW_IMPLICIT);
            });
        } else {
            finish();
            return;
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                save(false);
                finish();
            }
        });
    }

    // ================= 配色 =================

    /** 编辑页的背景色、字体色、文字底板色走 设置 → 颜色设置 */
    private void applyEditorColors() {
        SharedPreferences prefs = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE);
        int bg = prefs.getInt(MainActivity.EDITOR_BG_KEY, MainActivity.DEFAULT_EDITOR_BG);
        int fg = prefs.getInt(MainActivity.EDITOR_TEXT_KEY, MainActivity.DEFAULT_EDITOR_TEXT);
        int panel = prefs.getInt(MainActivity.EDITOR_PANEL_KEY, MainActivity.DEFAULT_EDITOR_PANEL);

        View root = findViewById(R.id.main_editor);
        if (root != null) root.setBackgroundColor(bg);

        // 文件名输入框和正文用同一块底板色，观感统一
        View titleBar = findViewById(R.id.title_bar);
        if (titleBar != null) titleBar.setBackground(panelDrawable(panel, 0xFF9E9E9E));

        if (etFileName != null) etFileName.setTextColor(fg);
        if (contentView != null) {
            contentView.setTextColor(fg);
            contentView.setBackground(panelDrawable(panel, 0xFFBDBDBD));
        }
    }

    /** 圆角 + 1dp 描边的底板 */
    private GradientDrawable panelDrawable(int color, int strokeColor) {
        GradientDrawable box = new GradientDrawable();
        box.setShape(GradientDrawable.RECTANGLE);
        box.setCornerRadius(dp(8));
        box.setStroke(dp(1), strokeColor);
        box.setColor(color);
        return box;
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    // ================= 关联 / 记忆卡 =================

    private void pickLinkTarget() {
        // 新建时哪怕还没填名字也能去挑关联：不落盘，选择器里也就不会出现这个半成品
        if (file != null) save(false);
        File startDir = file != null ? file.getParentFile() : dir;
        if (startDir == null) return;

        Intent i = new Intent(this, LinkPickerActivity.class);
        i.putExtra(LinkPickerActivity.EXTRA_START_DIR, startDir.getAbsolutePath());
        linkPicker.launch(i);
    }

    /** 在光标处写入 [文件名](以 记忆卡 为根目录的路径)；新建还没保存也照样插进去 */
    private void insertLink(File target) {
        if (contentView == null || target == null) return;

        File base = baseDir();
        if (!isInside(target, base)) {
            Toast.makeText(this, "只能关联 记忆卡 文件夹里的内容", Toast.LENGTH_SHORT).show();
            return;
        }

        String label = target.getName();
        if (target.isFile()) {
            int dot = label.lastIndexOf('.');
            if (dot > 0) label = label.substring(0, dot);
        }

        String rel = RenameHelper.encodePath(pathFromBase(base, target));
        String snippet = "[" + label + "](" + rel + ")";

        int start = Math.max(contentView.getSelectionStart(), 0);
        int end = Math.max(contentView.getSelectionEnd(), 0);
        if (start > end) {
            int t = start;
            start = end;
            end = t;
        }
        contentView.getText().replace(start, end, snippet);
        contentView.setSelection(start + snippet.length());
        contentView.requestFocus();
        // 新建的还没落盘就先留在编辑页，等名字或正文自己触发保存
        if (file != null) save(false);
        Toast.makeText(this, "已插入关联：" + label, Toast.LENGTH_SHORT).show();
    }

    /** 进记忆卡模式看这个文件关联了哪些文件 */
    private void openCards() {
        ensureFile();
        if (file == null) {
            Toast.makeText(this, "先填个文件名，再进记忆卡", Toast.LENGTH_SHORT).show();
            return;
        }
        save(false);
        // 转到记忆卡页就不是「停在编辑页」了，下次打开不该再回到这里
        SessionStore.setEditor(this, "");
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra(MainActivity.EXTRA_CARD_FILE, file.getAbsolutePath());
        startActivity(i);
    }

    // ================= 保存 =================

    /**
     * 新建：正文有内容才建文件，没内容就什么都不做（等于取消）；
     * 没填文件名就用正文首行，遇到换行、中文句号、英文句点截止。
     */
    private boolean save(boolean showToast) {
        if (contentView == null || dir == null) return false;
        String text = contentView.getText().toString();

        if (file == null) {
            String typed = etFileName.getText().toString().trim();
            // 文件名有字就能建：正文空着也算一篇文章，不用取消
            if (typed.isEmpty() && text.trim().isEmpty()) return false;
            String name = typed.isEmpty() ? nameFromText(text) : typed;
            name = sanitizeName(name);
            if (name.isEmpty()) name = "未命名";
            if (!name.toLowerCase(Locale.US).endsWith(".md")) name += ".md";

            File target = uniqueFile(dir, name);
            if (!writeText(target, text)) return false;
            // 新建的文件默认就是显现状态，样式抄当前默认（即所应用的模板）
            MainActivity.markVisible(this, target);
            MainActivity.rememberStyle(this, target);
            file = target;
            originalName = stripExtension(target.getName());
            etFileName.setText(originalName);
            savedText = text;
            if (showToast) Toast.makeText(this, "已保存 " + target.getName(), Toast.LENGTH_SHORT).show();
            return true;
        }

        // 已有文件：文件名改了就重命名，主体名重复自动加 (2)(3)
        String wanted = sanitizeName(etFileName.getText().toString().trim());
        String oldBase = originalName;
        if (!wanted.isEmpty() && !wanted.equals(originalName)) {
            try {
                String base = wanted.toLowerCase(Locale.US).endsWith(".md")
                        ? wanted.substring(0, wanted.length() - 3).trim() : wanted;
                if (!base.isEmpty()) {
                    File root = baseDir();
                    String newFull = RenameHelper.uniqueName(root, base, ".md", file);
                    File dest = new File(dir, newFull);
                    if (!dest.getAbsolutePath().equals(file.getAbsolutePath())) {
                        int guard = 2;
                        while (dest.exists() && guard < 1000) {
                            dest = new File(dir, base + "(" + guard + ").md");
                            guard++;
                        }
                        File before = file;
                        if (!dest.exists() && file.renameTo(dest)) {
                            file = dest;
                            // 隐藏/显现标记、颜色键跟着搬到新路径
                            MainActivity.migrateItemPrefs(this, before, dest);
                            // 镜像跟着改名：旧名字那份删掉，新名字这份补进去
                            MirrorStore.drop(this, before);
                            MirrorStore.sync(this, dest);
                            originalName = stripExtension(newFull);
                            etFileName.setText(originalName);
                            etFileName.setSelection(originalName.length());
                            // 其他文件里指向旧名字的关联在后台一个一个改，改完提示
                            RenameHelper.rewriteLinksAsync(this, root, dest, oldBase, originalName);
                        } else if (!dest.exists()) {
                            Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            } catch (Throwable t) {
                CrashGuard.log(t, "编辑页重命名");
                Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
            }
        }

        if (text.equals(savedText)) {
            if (showToast) Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
            return true;
        }
        if (writeText(file, text)) {
            savedText = text;
            if (showToast) Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
            return true;
        }
        return false;
    }

    /** 需要文件实体时（关联、跳转）先把当前内容落盘 */
    private void ensureFile() {
        if (file == null) save(false);
    }

    /**
     * 正文只在「单击定位光标」时才进入编辑状态。
     * 平时正文不拿焦点、不显示光标，上下滑动只是浏览，不会把光标拽到最后再弹键盘。
     */
    private void setupTapBelowToEnd() {
        slop = ViewConfiguration.get(this).getScaledTouchSlop();
        setEditable(false);

        // 正文控件本身：只有「还没进编辑态」时才由这里判断点击还是滑动；
        // 已经在编辑时一律返回 false，交给 EditText 自己处理，
        // 这样长按选中、左右拖动选择手柄都跟普通输入框一样
        contentView.setOnTouchListener((v, event) -> {
            if (editing) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    moved = false;
                    return true;   // 不让 EditText 在按下时就抢焦点
                case MotionEvent.ACTION_MOVE:
                    if (!moved && beyondSlop(event.getX(), event.getY())) {
                        moved = true;
                        leaveEditing();   // 开始滑动浏览：撤焦点、收键盘
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved) placeCursorAt(event.getX(), event.getY());
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return false;
            }
        });

        // 正文之外的空白区（内容比屏幕短时下面那一大片）：同样只有点击才算
        View scroll = findViewById(R.id.scroll_editor);
        if (scroll != null) {
            scroll.setOnTouchListener((v, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        moved = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (!moved && beyondSlop(event.getX(), event.getY())) moved = true;
                        break;
                    case MotionEvent.ACTION_UP:
                        if (!moved) moveCursorToEnd();
                        break;
                    default:
                        break;
                }
                return false;   // 交给 ScrollView 正常滚动
            });
        }
    }

    private boolean beyondSlop(float x, float y) {
        return Math.abs(x - downX) > slop || Math.abs(y - downY) > slop;
    }

    /** 只有进入编辑态才允许拿焦点、显示光标 */
    private void setEditable(boolean on) {
        editing = on;
        contentView.setFocusable(on);
        contentView.setFocusableInTouchMode(on);
        contentView.setCursorVisible(on);
        if (!on) contentView.clearFocus();
    }

    /** 滑动浏览时退出编辑：光标藏起来，键盘收回去 */
    private void leaveEditing() {
        setEditable(false);
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(contentView.getWindowToken(), 0);
    }

    /** 单击正文：光标落到点的那一处，然后才弹键盘 */
    private void placeCursorAt(float x, float y) {
        int len = contentView.getText().length();
        int offset = len;
        android.text.Layout layout = contentView.getLayout();
        if (layout != null && len > 0) {
            int vy = (int) y - contentView.getTotalPaddingTop() + contentView.getScrollY();
            int lastLine = layout.getLineCount() - 1;
            if (lastLine >= 0 && vy > layout.getLineBottom(lastLine)) {
                offset = len;   // 点在正文下方空白：落到全文最后
            } else {
                int line = layout.getLineForVertical(Math.max(0, vy));
                int vx = (int) x - contentView.getTotalPaddingLeft() + contentView.getScrollX();
                offset = layout.getOffsetForHorizontal(line, Math.max(0, vx));
            }
        }
        commitCursor(offset);
    }

    private void moveCursorToEnd() {
        commitCursor(contentView.getText().length());
    }

    private void commitCursor(int offset) {
        int len = contentView.getText().length();
        offset = Math.max(0, Math.min(offset, len));
        setEditable(true);
        contentView.requestFocus();
        contentView.setSelection(offset);
        contentView.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(contentView, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    /** 没填文件名就用正文：只截到第一个换行，句号、英文句点这些符号原样保留 */
    private String nameFromText(String text) {
        String s = text.trim();
        int cut = s.indexOf('\n');
        if (cut < 0) cut = s.indexOf('\r');
        return (cut < 0 ? s : s.substring(0, cut)).trim();
    }

    private String sanitizeName(String name) {
        return RenameHelper.cleanName(name);
    }

    private File uniqueFile(File parent, String name) {
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        // 记忆卡 里所有主体名不能重复
        File root = isInside(parent, baseDir()) ? baseDir() : parent;
        String full = RenameHelper.uniqueName(root, base, ext, null);
        return new File(parent, full);
    }

    private String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private boolean writeText(File target, String text) {
        try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
            // 落盘之后同步一份进镜像：新建、改内容都走这里
            MirrorStore.sync(this, target);
            return true;
        } catch (IOException e) {
            Toast.makeText(this, "保存失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private String readText(File f) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            char[] buffer = new char[4096];
            int n;
            while ((n = reader.read(buffer)) != -1) {
                sb.append(buffer, 0, n);
            }
        } catch (IOException e) {
            Toast.makeText(this, "读取失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        return sb.toString();
    }

    /** 计算 target 相对 fromDir 的路径，写入链接前统一走 RenameHelper.encodePath */
    private String relativePath(File fromDir, File target) {
        String[] from = fromDir.getAbsolutePath().split("/");
        String[] to = target.getAbsolutePath().split("/");
        int same = 0;
        while (same < from.length && same < to.length && from[same].equals(to[same])) {
            same++;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = same; i < from.length; i++) {
            sb.append("../");
        }
        for (int i = same; i < to.length; i++) {
            sb.append(to[i]);
            if (i < to.length - 1) sb.append('/');
        }
        return sb.toString();
    }

    /** 记忆卡 根目录：所有关联路径都从这里算，不再往外跑 */
    private File baseDir() {
        return MirrorStore.base(this);
    }

    private boolean isInside(File f, File dir) {
        if (f == null || dir == null) return false;
        String d = dir.getAbsolutePath();
        String p = f.getAbsolutePath();
        return p.equals(d) || p.startsWith(d + File.separator);
    }

    /** 以 记忆卡 为根的路径，如 子目录/文件.md，空格转 %20 */
    private String pathFromBase(File base, File target) {
        String b = base.getAbsolutePath();
        String t = target.getAbsolutePath();
        String rel = t.startsWith(b + File.separator) ? t.substring(b.length() + 1) : target.getName();
        return rel.replace(File.separatorChar, '/');
    }

    @Override
    protected void onPause() {
        super.onPause();
        save(false);
        // 记下此刻停在这个文件：被系统杀掉、下次开软件能接着打开
        if (file != null) SessionStore.setEditor(this, file.getAbsolutePath());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 正常退出编辑页就把这条记录清掉，别再自动打开
        if (isFinishing() && file != null) {
            SessionStore.setEditor(this, "");
            SessionStore.record(this, SessionStore.KIND_EDITOR_EXIT, file.getAbsolutePath(), 0);
        }
    }
}