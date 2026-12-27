package com.example.myapplication;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 只读写 内部存储/中转站 这一层目录，默认落在 中转站/日记本。
 */
public class MainActivity extends AppCompatActivity {

    /** 中转站文件夹名，同时是本 app 的访问边界 */
    private static final String ROOT_NAME = "中转站";
    /** 默认打开的目录名 */
    private static final String BASE_NAME = "记忆卡";

    static final String PREFS_NAME = "diary_order";
    static final String ORDER_PREFIX = "order:";
    /** 书本展开（全部显现）时的顺序，单独一套 */
    public static final String ORDER_ALL_PREFIX = "orderall:";
    /** 记忆卡跳转模式的顺序，单独一套 */
    private static final String CARD_ORDER_PREFIX = "cardorder:";
    static final String COLOR_PREFIX = "color:";
    static final String TEXT_COLOR_PREFIX = "textcolor:";
    /** 模块字体风格，0 默认、1 大号、2 特大、3 加粗、4 大号加粗、5 特大加粗 */
    static final String FONT_PREFIX = "font:";
    /** 模块显示名称的字体，编号见 NameFont.FAMILIES；跟颜色一样按模块路径记 */
    static final String NAME_FONT_PREFIX = "namefont:";
    /** 新建模块默认用的名称字体，模板页「应用模板」写这里 */
    static final String DEF_FOLDER_FONT_KEY = "def_folder_font";
    static final String DEF_FILE_FONT_KEY = "def_file_font";
    private static final String DRAG_MODE_KEY = "drag_mode";
    static final String BG_COLOR_KEY = "bg_color";
    private static final String PALETTE_KEY = "palette";
    static final String DEF_FOLDER_BG_KEY = "def_folder_bg";
    static final String DEF_FILE_BG_KEY = "def_file_bg";
    static final String DEF_FOLDER_FG_KEY = "def_folder_fg";
    static final String DEF_FILE_FG_KEY = "def_file_fg";
    static final String FAB_FOLDER_COLOR_KEY = "fab_folder_color";
    static final String FAB_FILE_COLOR_KEY = "fab_file_color";
    /** 编辑页背景色 / 字体色 / 文字底板色 */
    static final String EDITOR_BG_KEY = "editor_bg";
    static final String EDITOR_TEXT_KEY = "editor_text";
    static final String EDITOR_PANEL_KEY = "editor_panel";
    /** 新建时定下的颜色快照，默认色只作用于此后新建的模块 */
    static final String BORN_BG_PREFIX = "bornbg:";
    static final String BORN_FG_PREFIX = "bornfg:";
    /** 新建时定下的名称字体快照，和颜色一样：模板换了不影响已经建好的模块 */
    static final String BORN_FONT_PREFIX = "bornfont:";
    /** 隐藏标记：1 = 标记隐藏，0 = 标记显现（文件和文件夹都记） */
    static final String HIDE_PREFIX = "hide:";
    /** 模块大小：0 或没有记录 = 一个标准格子，1 纵向两个，2 横向两个，3 四个，4 六个 */
    static final String SIZE_PREFIX = "size:";
    /** 模块所在的格子锚点，存成 "列,行"；没有记录就跟排下来的顺序走 */
    static final String POS_PREFIX = "pos:";
    private static final String BORN_BACKFILL_KEY = "born_backfill_done";
    /** 数据根从公共存储换到私有目录后的迁移只做一次 */
    private static final String MIRROR_SWAP_KEY = "mirror_swap_done";

    private static final String EMPTY_TEXT = "这里还没有内容\n点右下角新建";

    /** 每屏 2 列 × 4 行 */
    private static final int COLUMNS = 2;
    private static final int ROWS_PER_PAGE = 4;
    private static final int ITEMS_PER_PAGE = COLUMNS * ROWS_PER_PAGE;
    /** 单个格子的高度与外边距，和 item_file.xml 保持一致 */
    private static final int CELL_HEIGHT_DP = 104;
    private static final int CELL_MARGIN_DP = 6;

    /** 浏览文件 与 记忆卡 两种状态 */
    private static final int MODE_BROWSE = 0;
    private static final int MODE_CARD = 1;
    /** 搜索结果列表 */
    private static final int MODE_SEARCH = 2;
    /** 上一次搜索词，删掉结果后重新搜一遍 */
    private String lastQuery = "";
    /** 上一次搜索是不是「搜索+」（连文件内容一起查），删除后重搜时沿用 */
    private boolean lastSearchWithContent = false;

    /** 页面背景默认标准灰 */
    static final int DEFAULT_BG = 0xFF808080;
    /** 各类默认色（可在 设置 → 颜色设置 里改） */
    static final int DEFAULT_FOLDER_BG = 0xFFFFFF00;
    static final int DEFAULT_FILE_BG = 0xFFC0C0C0;
    static final int DEFAULT_FOLDER_FG = 0xFF000000;
    static final int DEFAULT_FILE_FG = 0xFF000000;

    /** 编辑页默认色 */
    static final int DEFAULT_EDITOR_BG = 0xFFF3F3F3;
    static final int DEFAULT_EDITOR_TEXT = 0xFF222222;
    static final int DEFAULT_EDITOR_PANEL = 0xFFC0C0C0;

    /** 默认色板：名称 + 色号（正色号，不透明） */
    private static final String[][] DEFAULT_PALETTE = {
            {"黑", "000000"}, {"白", "FFFFFF"}, {"红", "FF0000"}, {"橙", "FF8000"}, {"黄", "FFFF00"},
            {"绿", "00FF00"}, {"青", "00FFFF"}, {"蓝", "0000FF"}, {"紫", "8000FF"}, {"灰", "808080"}
    };

    private File rootDir;       // 中转站，访问边界
    private File baseDir;       // 记忆卡（私有目录），启动时的默认目录
    private File currentDir;
    /** 正在浏览镜像目录：返回键先退回 中转站，再退就回原本的根目录 */
    private boolean mirrorMode = false;
    /** 进镜像前是否在展开状态，退出时还原 */
    private boolean showFilesBeforeMirror = false;

    /** 从搜索结果点文件进编辑后，回来要落到的文件夹 */
    private File backToDirAfterEdit;

    private final List<File> items = new ArrayList<>();
    /** 与 items 一一对应：每个模块占的格子（left/right 是列，top/bottom 是行） */
    private final List<android.graphics.Rect> placedCells = new ArrayList<>();
    /** 当前排布一共用了几行，决定列表高度和要不要滚动 */
    private int placedRows = 0;
    /** 容器高度还没量出来时，等一帧再算一次列表高度 */
    private boolean heightFixPending = false;
    private FileAdapter adapter;
    private RecyclerView recyclerView;
    private Toolbar toolbar;
    private TextView emptyView;
    private SharedPreferences prefs;

    private boolean initialized = false;
    private boolean permissionAsked = false;

    private int mode = MODE_BROWSE;
    /** 连点防抖：同一条目 400ms 内的第二次点击不算数 */
    private long lastClickAt = 0;
    private String lastClickPath = "";
    /** 当前列表是不是记忆卡的关联列表（决定点卡片是编辑还是继续跳） */
    private boolean cardListMode = false;
    private final ArrayDeque<File> cardStack = new ArrayDeque<>();
    private ImageView fab;
    private ImageView fabFolder;
    /** 展开/收起文件：左下角大图标（无按钮底） */
    private android.widget.ImageView fabToggle;
    /** 拖动中：浮起来的那个模块视图与它在列表里的下标 */
    private View dragChild;
    private int dragPos = -1;
    private boolean dragging = false;
    /** 长按计时中 */
    private boolean dragPending = false;
    private Runnable dragRunnable;
    /** 拖动中的目标顺序与对应格子：手指移到哪一格，别的模块就顺势让位 */
    private final List<File> dragPreviewOrder = new ArrayList<>();
    private final List<Rect> dragPreviewCells = new ArrayList<>();
    /** 被拖这个模块在目标顺序里的位置 */
    private int dragTargetIndex = -1;
    /** 这次拖动有没有真的改过位置：没改就什么都不写盘 */
    private boolean dragPreviewChanged = false;
    /** 被拖模块当前认定的落点格子，做滞回用 */
    private int dragAnchorCol = -1;
    private int dragAnchorRow = -1;
    /** 拖动开始时它自己那一格：落点全靠这一格加手指位移推算，不读视图坐标 */
    private int dragStartCol = -1;
    private int dragStartRow = -1;
    /** 手指按下点与当前位置（原始坐标，跨视图不变形） */
    private float downRawX = 0f;
    private float downRawY = 0f;
    private float lastRawX = 0f;
    private float lastRawY = 0f;
    /** 拖动开始那一刻的手指位置，位移都以它为基准 */
    private float dragDownRawX = 0f;
    private float dragDownRawY = 0f;
    /** 拖动过程中列表自己滚了多少像素：滚多少，模块的位移就补多少，指哪停哪 */
    private int dragScrollY = 0;
    /** 拖动模式：开启时长按拖动排序，关闭时长按弹菜单 */
    private boolean dragMode = false;
    /** 当前目录是否显示文件；默认只在没有子文件夹时显示 */
    private boolean showFiles = false;
    /** 当前目录是否还有被收起的文件（决定书本图标是否出现） */
    private boolean hasHiddenFiles = false;
    /** 当前目录是否有文件（决定书本图标是否出现） */
    private boolean hasFiles = false;
    /** 当前目录还有没有标记隐藏的项（有就是实心书本，没有就转挖空） */
    private boolean hasHiddenItems = false;
    /** 从编辑页进来时要直接打开的记忆卡 */
    private String pendingCardPath;
    /** 记忆卡是从编辑页进入的，返回直接回编辑页 */
    private boolean cardFromEditor = false;

    public static final String EXTRA_CARD_FILE = "extra_card_file";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashGuard.install(this);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String cardPath = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_CARD_FILE);
        if (cardPath != null) {
            pendingCardPath = cardPath;
            cardFromEditor = true;
        }
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        recyclerView = findViewById(R.id.rv_files);
        emptyView = findViewById(R.id.tv_empty);

        adapter = new FileAdapter(items, this::onEntryClick, this::onEntryLongClick,
                this::colorOf, this::textColorOf, new FileAdapter.DefaultsProvider() {
                    @Override
                    public int folderBg() {
                        return defFolderBg();
                    }

                    @Override
                    public int fileBg() {
                        return defFileBg();
                    }

                    @Override
                    public int folderFg() {
                        return defFolderFg();
                    }

                    @Override
                    public int fileFg() {
                        return defFileFg();
                    }

                    @Override
                    public int bornBg(File file) {
                        return prefs.getInt(BORN_BG_PREFIX + displayKeyOf(file), 0);
                    }

                    @Override
                    public int bornFg(File file) {
                        return prefs.getInt(BORN_FG_PREFIX + displayKeyOf(file), 0);
                    }
                });
        recyclerView.setLayoutManager(new TileLayoutManager(new TileLayoutManager.Slots() {
            @Override
            public Rect cellOf(int position) {
                return cellAt(position);
            }

            @Override
            public int rowCount() {
                return placedRows;
            }
        }, COLUMNS, dp(CELL_HEIGHT_DP), dp(CELL_MARGIN_DP)));
        recyclerView.setAdapter(adapter);
        recyclerView.setItemAnimator(null);
        // 名称字体跟颜色一样按模块各记各的
        adapter.setFontProvider(this::nameFontOf);
        setupDrag();

        // 拖动模式不跨启动保留，每次打开都是正常状态
        dragMode = false;
        prefs.edit().remove(DRAG_MODE_KEY).apply();
        adapter.setLongPressEnabled(true);
        applyBackgroundColor();

        fab = findViewById(R.id.fab_add);
        fab.setOnClickListener(v -> promptCreateMarkdown());
        // 长按：弹出「文件风格」模板选择页
        fab.setOnLongClickListener(v -> {
            openStyleTemplates(StyleTemplateActivity.TYPE_FILE);
            return true;
        });
        fabFolder = findViewById(R.id.fab_folder);
        fabFolder.setOnClickListener(v -> promptCreateFolder());
        // 长按：弹出「文件夹风格」模板选择页
        fabFolder.setOnLongClickListener(v -> {
            openStyleTemplates(StyleTemplateActivity.TYPE_FOLDER);
            return true;
        });
        fabToggle = findViewById(R.id.fab_toggle);
        if (fabToggle != null) {
            fabToggle.setOnClickListener(v -> {
                if (mode != MODE_BROWSE) return;
                showFiles = !showFiles;
                loadBrowse(currentDir, false);
            });
            // 长按：在按钮正上方弹「全部显现 / 全部隐藏」
            fabToggle.setOnLongClickListener(v -> {
                if (mode != MODE_BROWSE || mirrorMode || currentDir == null) return true;
                showBulkMarkPopup();
                return true;
            });
        }
        applyFabColor();

        // 粘贴入口统一移到 设置 → 粘贴，空白处不再长按粘贴
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (handleInternalBack()) return;
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });

        tryInit();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (initialized) {
            // 从搜索结果点进编辑页回来：落到那个文件所在的文件夹，不回搜索结果
            if (backToDirAfterEdit != null) {
                File back = backToDirAfterEdit;
                backToDirAfterEdit = null;
                cardListMode = false;
                mode = MODE_BROWSE;
                loadDir(back);
                return;
            }
            if (mode == MODE_CARD) {
                showCards();
            } else {
                refreshCurrent();
            }
        } else {
            tryInit();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 退出前再落一次顺序，防止拖动结束事件没走完就切后台
        persistCurrentOrder();
        saveSessionPosition();
    }

    /** 把「现在停在哪」写进轨迹库，下次打开照着回到这一页 */
    private void saveSessionPosition() {
        if (currentDir == null) return;
        File card = cardStack.isEmpty() ? null : cardStack.peek();
        SessionStore.savePosition(this, currentDir, showFiles, mode, card, mirrorMode);
    }

    // ================= 目录初始化 =================

    private void tryInit() {
        if (!hasStoragePermission()) {
            emptyView.setText("需要「所有文件访问权限」才能读写中转站目录\n点这里去设置");
            emptyView.setVisibility(View.VISIBLE);
            emptyView.setOnClickListener(v -> requestStoragePermission());
            if (!permissionAsked) {
                permissionAsked = true;
                requestStoragePermission();
            }
            return;
        }
        if (initialized) return;

        rootDir = new File(Environment.getExternalStorageDirectory(), ROOT_NAME);
        if (!rootDir.exists()) {
            rootDir.mkdirs();
        }
        // 数据放私有目录，外面删不到；镜像在 中转站/记忆卡，看得见
        baseDir = MirrorStore.base(this);
        if (!baseDir.exists()) {
            baseDir.mkdirs();
        }
        if (!baseDir.exists()) {
            emptyView.setText("无法创建目录：" + baseDir.getAbsolutePath() + "\n请检查存储权限");
            emptyView.setVisibility(View.VISIBLE);
            return;
        }
        initialized = true;
        migrateMirrorSwap();   // 第一次换位置：把原来 中转站/记忆卡 里的东西补进私有目录
        MirrorStore.migrateRename();   // 镜像文件夹改名成 记忆卡镜像
        TrashStore.migrateIfNeeded(this);   // 回收站从 中转站 搬进 files
        migrateBornColors();
        StyleBackup.seedFactoryDefaults(this);   // 第一次运行照内置那份铺默认风格
        emptyView.setText(EMPTY_TEXT);
        emptyView.setOnClickListener(null);
        restoreLastSession();
        if (pendingCardPath != null) {
            File card = new File(pendingCardPath);
            pendingCardPath = null;
            if (card.exists()) {
                currentDir = card.getParentFile();
                enterCard(card);
            }
        }
    }

    /**
     * 打开就回到上次关掉时那一页：最后浏览的文件夹、文件是展开还是收起、
     * 停在记忆卡就还原记忆卡，停在编辑页就接着把那个文件打开。
     */
    private void restoreLastSession() {
        SessionStore.Snapshot s = SessionStore.restore(this);
        File start = baseDir;
        if (s.dirPath != null && !s.dirPath.isEmpty()) {
            File d = new File(s.dirPath);
            if (d.isDirectory()) start = d;
        }
        File mroot = MirrorStore.root(this);
        boolean inMirror = s.mirror && start.getAbsolutePath().startsWith(mroot.getAbsolutePath());
        if (inMirror) {
            showFilesBeforeMirror = false;
            mirrorMode = true;
            showFiles = true;
            loadDir(start);
        } else {
            if (!isInsideBase(start)) start = baseDir;
            showFiles = s.showFiles;
            loadDir(start);
        }

        // 上次停在记忆卡：把那一层还原出来
        if (s.mode == MODE_CARD && s.cardPath != null && !s.cardPath.isEmpty()) {
            File card = new File(s.cardPath);
            if (card.isFile()) {
                currentDir = card.getParentFile();
                enterCard(card);
            }
            return;
        }
        // 上次停在编辑页：接着打开那个文件（从编辑页跳进来的不算）
        if (pendingCardPath == null && s.editorPath != null && !s.editorPath.isEmpty()) {
            File ef = new File(s.editorPath);
            if (ef.isFile()) openFileEditor(ef);
        }
    }

    private boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, 1001);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 1001) {
            tryInit();
        }
    }

    // ================= 列表 =================

    /** 切换目录：重新判断该目录下文件是否默认展开 */
    private void loadDir(File dir) {
        resetDragMode();   // 进出文件夹都回到正常状态
        loadBrowse(dir, true);
        // 每次进文件夹都在轨迹库里记一行，顺便当作「上次停在这」
        if (dir != null) {
            SessionStore.record(this, SessionStore.KIND_FOLDER, dir.getAbsolutePath(), showFiles ? 1 : 0);
        }
    }

    /** 原地刷新：保持当前文件展开状态 */
    private void refreshCurrent() {
        if (mode == MODE_CARD) {
            showCards();
        } else if (currentDir != null) {
            loadBrowse(currentDir, false);
        }
    }

    /**
     * 原始状态只显示文件夹：目录里有子文件夹时文件默认收起，
     * 没有子文件夹时直接把文件铺出来；右上角书本图标可随时切换。
     */
    private void loadBrowse(File dir, boolean resetFileVisibility) {
        if (dir == null || rootDir == null) return;
        resetDragMode();   // 页面切换就退出拖动模式
        cardListMode = false;   // 回到普通浏览列表
        if (adapter != null) adapter.setLabelProvider(null);   // 浏览态名称后面不标标记
        if (mode == MODE_CARD) mode = MODE_BROWSE;
        if (!isInsideRoot(dir)) dir = rootDir;
        currentDir = dir;

        // 切换目录前先藏起来，排好版再显示，避免旧模块的字残影
        hideListForRefresh();

        File[] all = dir.listFiles();
        List<File> folders = new ArrayList<>();
        List<File> files = new ArrayList<>();
        List<File> pinnedFiles = new ArrayList<>();   // 标记显现的文件：不收进书本，始终和文件夹一起显示
        boolean anyFileInDir = false;                 // 目录里到底有没有文件，决定书本图标出不出
        boolean anyHiddenItem = false;                 // 还有没有标记隐藏的项，决定书本是实心还是挖空
        if (all != null) {
            for (File f : all) {
                if (f.getName().startsWith(".")) continue;
                if (isMarkedHidden(f)) anyHiddenItem = true;
                if (f.isDirectory()) {
                    if (isMarkedHidden(f) && !showFiles) continue;   // 书本展开时全部显示，包括标记隐藏的
                    folders.add(f);
                } else {
                    anyFileInDir = true;
                }
            }
            for (File f : all) {
                if (f.getName().startsWith(".") || f.isDirectory()) continue;
                if (isMarkedHidden(f) && !showFiles) continue;
                if (isMarkedVisible(f)) {
                    pinnedFiles.add(f);
                } else {
                    files.add(f);
                }
            }
        }

        // 显示状态不再按目录自动重置：默认隐藏，点开后一直保持显现，直到再点一次或重开软件

        // 顺序分两套：默认态（隐藏/显现混合）与全展开态各读各的
        List<String> order = readOrder(dir, showFiles);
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
        pinnedFiles.sort(cmp);
        // 新出现的文件（比如刚在编辑页建出来的）补上当前默认色；
        // 镜像里浏览时不写记录，免得给镜像路径造出一堆没用的颜色键
        if (!mirrorMode) {
            for (File f : files) {
                if (!prefs.contains(BORN_BG_PREFIX + keyOf(f))) {
                    rememberBirthColors(f);
                }
            }
            for (File f : pinnedFiles) {
                if (!prefs.contains(BORN_BG_PREFIX + keyOf(f))) {
                    rememberBirthColors(f);
                }
            }
            for (File f : folders) {
                if (!prefs.contains(BORN_BG_PREFIX + keyOf(f))) {
                    rememberBirthColors(f);
                }
            }
        }
        hasHiddenFiles = anyFileInDir && !showFiles;
        hasFiles = anyFileInDir;
        // 只要这个目录里还有被标记隐藏的项，无论展开与否都是实心书本；
        // 全部标记为显现了才转挖空
        hasHiddenItems = anyHiddenItem;

        items.clear();
        items.addAll(folders);
        items.addAll(pinnedFiles);
        if (showFiles) items.addAll(files);
        // 统一按顺序表混排：文件夹和文件可以互相拖到任意位置，不再被分组顺序拽回去
        items.sort(cmp);
        // 目录里的模块增了或减了（新建、粘贴、删除、恢复），顺序表跟着改一次
        syncOrderWithDir(dir, all, order, showFiles);
        computePlacement();
        adapter.notifyDataSetChanged();
        applyGridHeight();

        // 全部被标记隐藏时不能再提示“还没有内容”，那是两回事；书本按钮也要留着
        if (items.isEmpty()) {
            emptyView.setText(hasHiddenItems ? "当前所有内容已隐藏" : EMPTY_TEXT);
        } else if (folders.isEmpty() && files.isEmpty() && pinnedFiles.isEmpty()) {
            emptyView.setText(EMPTY_TEXT);
        } else {
            emptyView.setText("点左下角书本图标可展开文件");
        }
        emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        if (fab != null) fab.setVisibility(View.VISIBLE);
        if (fabFolder != null) fabFolder.setVisibility(View.VISIBLE);
        mode = MODE_BROWSE;
        applyLongPressState();
        updateTitle();
        invalidateOptionsMenu();
        recyclerView.scrollToPosition(0);
        showListAfterRefresh();
    }

    /**
     * 目录里的模块数量和顺序表对不上时（新建、粘贴、删除、恢复），把顺序表重写一次：
     * 已有项保持原有先后，新出现的按当前显示顺序补在后面。
     */
    private void syncOrderWithDir(File dir, File[] all, List<String> order, boolean allVisible) {
        if (dir == null) return;
        java.util.Set<String> actual = new java.util.HashSet<>();
        if (all != null) {
            for (File f : all) {
                if (f.getName().startsWith(".")) continue;
                actual.add(f.getName());
            }
        }
        if (actual.isEmpty() && order.isEmpty()) return;
        if (actual.equals(new java.util.HashSet<>(order))) return;   // 没有增减，不动
        saveOrder(dir, allVisible);
    }

    /** 刷新前隐藏列表，避免旧模块残留 */
    private void hideListForRefresh() {
        if (recyclerView != null) recyclerView.setAlpha(0f);
    }

    /** 新内容排好两帧后再显示 */
    private void showListAfterRefresh() {
        if (recyclerView == null) return;
        recyclerView.post(() -> recyclerView.post(() -> recyclerView.setAlpha(1f)));
    }

    /**
     * 排布交给 ModuleGrid：记过位置的按记忆落位（行号多大都照记），没记过的按顺序找空位。
     * 没有大小也没有位置数据时，结果和原来一屏 2×4 完全一样。
     */
    private void computePlacement() {
        placedRows = ModuleGrid.compute(prefs, items, placedCells);
    }

    /** 布局器来问第 position 个模块占哪块格子 */
    private Rect cellAt(int position) {
        if (position < 0 || position >= placedCells.size()) return null;
        return placedCells.get(position);
    }

    private int sizeCodeOf(File f) {
        return ModuleGrid.sizeCode(prefs, f);
    }

    private void setSizeCode(File f, int code) {
        ModuleGrid.setSize(prefs, f, code);
    }

    /** 记过的格子锚点，没有就 null */
    private int[] posOf(File f) {
        return ModuleGrid.pos(prefs, f);
    }

    private void setPos(File f, int col, int row) {
        ModuleGrid.setPos(prefs, f, col, row);
    }

    /**
     * 列表固定占满中间那块区域，高度不再随内容变：
     * 这样进出拖动模式、增删模块都不会让整体上下跳。
     * 内容短时由布局器自己往下压一半做垂直居中，空出来的地方照样能拖模块进去。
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

    private void updateTitle() {
        if (baseDir == null || currentDir == null) return;
        String title = relativeTitle(currentDir);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(title);
            getSupportActionBar().setSubtitle(dragMode ? "拖动模式" : null);
            // 左上角固定是房子按钮，点一下回到 记忆卡
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeAsUpIndicator(R.drawable.ic_home);
        }
    }

    /** 标题只显示当前文件夹自己的名字，不带上级路径 */
    private String relativeTitle(File dir) {
        if (dir == null) return "";
        String name = dir.getName();
        return name == null || name.isEmpty() ? "" : name;
    }

    private boolean isInsideRoot(File f) {
        if (f == null) return false;
        // 数据在私有目录、回收站在 中转站，两处都要算在范围内
        if (isInsideBase(f)) return true;
        if (rootDir == null) return false;
        String root = rootDir.getAbsolutePath();
        String path = f.getAbsolutePath();
        return path.equals(root) || path.startsWith(root + File.separator);
    }

    /** 是否在 中转站/记忆卡 以内，只有这里的文件才允许删除 */
    private boolean isInsideBase(File f) {
        if (baseDir == null || f == null) return false;
        String base = baseDir.getAbsolutePath();
        String path = f.getAbsolutePath();
        return path.equals(base) || path.startsWith(base + File.separator);
    }

    /** 颜色、顺序一律用规范路径做键，避免 ../ 之类写法指向同一文件却对不上记录 */
    private String keyOf(File f) {
        if (f == null) return "";
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    /**
     * 镜像里浏览时，把镜像路径换回外面那份的路径。
     * 颜色、字体、隐藏标记都挂在原路径上，这样镜像里看到的就是软件里设置过的样子。
     */
    private File originOf(File f) {
        if (f == null || !mirrorMode || baseDir == null) return f;
        String mroot = mirrorRoot().getAbsolutePath();
        String path = f.getAbsolutePath();
        if (!path.startsWith(mroot + File.separator)) return f;
        return new File(baseDir, path.substring(mroot.length() + 1));
    }

    /** 取样式记录用的键：镜像里按原路径取，外面就按自己 */
    private String displayKeyOf(File f) {
        return keyOf(originOf(f));
    }

    /** 1 = 标记隐藏，0 = 标记显现，没有记录 = 跟随默认规则 */
    private int hideMarkOf(File f) {
        if (f == null || prefs == null) return -1;
        return prefs.getInt(HIDE_PREFIX + displayKeyOf(f), -1);
    }

    private boolean isMarkedHidden(File f) {
        return hideMarkOf(f) == 1;
    }

    private boolean isMarkedVisible(File f) {
        return hideMarkOf(f) == 0;
    }

    private void setHideMark(File f, int mark) {
        if (f == null || prefs == null) return;
        prefs.edit().putInt(HIDE_PREFIX + keyOf(f), mark).apply();
        SessionStore.record(this, SessionStore.KIND_MARK, f.getAbsolutePath(), mark);
    }

    private void openFileEditor(File f) {
        if (f.isDirectory()) {
            Toast.makeText(this, "文件夹无法编辑", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isTextFile(f.getName())) {
            Intent i = new Intent(this, EditorActivity.class);
            i.putExtra(EditorActivity.EXTRA_PATH, f.getAbsolutePath());
            SessionStore.record(this, SessionStore.KIND_EDITOR, f.getAbsolutePath(), 0);
            startActivity(i);
        } else {
            Toast.makeText(this, "暂不支持编辑该类型文件", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isTextFile(String name) {
        String n = name.toLowerCase(Locale.getDefault());
        return n.endsWith(".md") || n.endsWith(".markdown") || n.endsWith(".txt") || n.endsWith(".json");
    }

    // ================= 单击 / 长按 =================

    private void onEntryClick(File f) {
        if (f == null) return;
        // 手抖连点两下时，第二下别把已经跳过去的页面又改成编辑页
        long now = System.currentTimeMillis();
        String clickKey = keyOf(f);
        if (clickKey.equals(lastClickPath) && now - lastClickAt < 400) return;

        // 快捷方式 [文字](路径){jump}：点它等于点目标那一项，目标本身也是快捷方式就继续往下走。
        // 这里是一根循环跟到底，不进点击回调里递归，避免链子绕住把界面卡死。
        // 搜索结果里不比这一套：点文件就是进编辑，也不跟链。
        if (mode == MODE_SEARCH && !f.isDirectory()) {
            lastClickPath = keyOf(f);
            lastClickAt = now;
            if (!isTextFile(f.getName())) {
                Toast.makeText(this, "暂不支持编辑该类型文件", Toast.LENGTH_SHORT).show();
                return;
            }
            // 回来时落到这个文件所在的文件夹，而不是搜索结果
            backToDirAfterEdit = f.getParentFile();
            openFileEditor(f);
            return;
        }
        File target = followJumps(f);
        lastClickPath = keyOf(target);
        lastClickAt = now;

        // 走完还停在带 {jump} 的文件上：说明目标全失效或绕成环，按约定直接进编辑
        if (!target.isDirectory() && LinkResolver.hasJumpLinks(target)) {
            openFileEditor(target);
            return;
        }

        if (target.isDirectory()) {
            if (cardListMode || mode == MODE_SEARCH) {
                // 记忆卡 / 搜索结果里点文件夹：退出当前模式，直接进这个文件夹浏览
                exitCardTo(target);
            } else {
                loadDir(target);
            }
            return;
        }
        // 记忆卡里点卡片：还有关联就继续往里钻，实在没有了才去编辑
        if (cardListMode) {
            List<File> links = LinkResolver.resolve(target, baseDir);
            if (!links.isEmpty() || LinkResolver.hasLinks(target)) {
                cardStack.push(target);
                showCards();
            } else {
                openFileEditor(target);
            }
        } else {
            enterCard(target);
        }
    }

    /**
     * 顺着 {jump} 走到头：碰到不是快捷方式的文件、文件夹、成环、或走满 16 步就停，
     * 返回最终该当成被点击的那一项。
     */
    private File followJumps(File start) {
        if (start == null || start.isDirectory()) return start;
        File cur = start;
        Set<String> seen = new HashSet<>();
        seen.add(keyOf(cur));
        for (int i = 0; i < 16; i++) {
            File next = LinkResolver.firstJumpTarget(cur, baseDir);
            if (next == null) return cur;
            if (next.isDirectory()) return next;
            if (!seen.add(keyOf(next))) return next;   // 成环：停在重复出现的那一项
            cur = next;
        }
        return cur;
    }

    /** 退出记忆卡模式并进入指定目录 */
    private void exitCardTo(File dir) {
        cardFromEditor = false;
        cardStack.clear();
        cardListMode = false;
        mode = MODE_BROWSE;
        if (fab != null) fab.setVisibility(View.VISIBLE);
        loadDir(dir);
    }

    private void onEntryLongClick(File f) {
        List<String> options = new ArrayList<>();
        // 备份文件：名字里带这两个字段的，长按多一项「导入」
        final String backupKind = backupKindOf(f);
        if (!backupKind.isEmpty()) options.add("导入风格数据");
        if (f.isDirectory()) options.add("展开");
        else options.add("打开文件编辑");
        options.add("复制");
        options.add("剪切");
        // 只有 中转站/记忆卡 里面的内容才允许删除
        boolean canDelete = isInsideBase(f);
        if (canDelete) options.add("删除");
        // 文件夹：删除下面再给一项，把这个文件夹里的模块风格备份下来
        if (f.isDirectory() && canDelete) options.add("备份模块风格");
        // 靠后的四项固定是 模块大小、选择模板、重命名、标记隐藏/显现
        options.add("模块大小");
        options.add("选择模板");
        options.add("重命名");
        // 镜像里只是看备份，不给改显现/隐藏标记
        if (!mirrorMode) {
            options.add(isMarkedVisible(f) ? "标记隐藏" : "标记显现");
        }

        String[] arr = options.toArray(new String[0]);
        MenuDialog.show(this, FileAdapter.displayName(f), arr, which -> {
            String pick = arr[which];
            if ("导入风格数据".equals(pick)) {
                if ("module".equals(backupKind)) importModuleStyle(f);
                else importSoftwareStyle(f);
            } else if ("展开".equals(pick)) {
                loadDir(f);
            } else if ("标记隐藏".equals(pick)) {
                // 先按当前显示顺序记一遍，隐藏项的位置不丢，再刷新
                persistCurrentOrder();
                setHideMark(f, 1);
                Toast.makeText(this, "已标记隐藏", Toast.LENGTH_SHORT).show();
                refreshCurrent();
                persistCurrentOrder();
            } else if ("标记显现".equals(pick)) {
                persistCurrentOrder();
                setHideMark(f, 0);
                Toast.makeText(this, "已标记显现", Toast.LENGTH_SHORT).show();
                refreshCurrent();
                persistCurrentOrder();
            } else if ("打开文件编辑".equals(pick)) {
                openFileEditor(f);
            } else if ("备份模块风格".equals(pick)) {
                exportModuleStyle(f);
            } else if ("删除".equals(pick)) {
                confirmDelete(f);
            } else if ("重命名".equals(pick)) {
                renameEntry(f);
            } else if ("复制".equals(pick)) {
                setClipboard(f, false);
            } else if ("剪切".equals(pick)) {
                setClipboard(f, true);
            } else if ("选择模板".equals(pick)) {
                openTemplatePicker(f);
            } else if ("模块大小".equals(pick)) {
                showSizeDialog(f);
            }
        });
    }

    /**
     * 模块大小：只改占几列几行，跟模板（颜色/字体）完全无关，应用模板也不会动它。
     */
    private void showSizeDialog(File f) {
        String[] labels = {"默认", "纵向两个", "横向两个", "四个", "六个"};
        int cur = sizeCodeOf(f);
        String[] shown = new String[labels.length];
        for (int i = 0; i < labels.length; i++) {
            shown[i] = (i == cur ? "· " : "　") + labels[i];
        }
        MenuDialog.show(this, "模块大小", shown, which -> {
            setSizeCode(f, which);
            // 大小变了，位置按新尺寸重排一次
            computePlacement();
            adapter.notifyDataSetChanged();
            applyGridHeight();
            applyLongPressState();
            persistCurrentOrder();
        });
    }

    private void confirmDelete(File f) {
        if (f == null) return;
        if (!isInsideBase(f)) {
            Toast.makeText(this, "只能删除 记忆卡 文件夹里的内容", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean dir = f.isDirectory();
        String msg = dir
                ? "「" + f.getName() + "」会连同里面的内容一起移入回收站，之后可以恢复。"
                : "「" + f.getName() + "」会移入回收站，之后可以恢复。";
        new AlertDialog.Builder(this)
                .setTitle("删除")
                .setMessage(msg)
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    if (TrashStore.moveToTrash(this, f)) {
                        mirrorDrop(f);
                        Toast.makeText(this, "已移入回收站", Toast.LENGTH_SHORT).show();
                        if (mode == MODE_CARD) {
                            showCards();
                        } else if (mode == MODE_SEARCH) {
                            runSearch(lastQuery, lastSearchWithContent);
                        } else {
                            refreshCurrent();
                        }
                    } else {
                        Toast.makeText(this, "删除失败", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private boolean deleteRecursively(File f) {
        if (f == null || !isInsideRoot(f)) return false;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    deleteRecursively(k);
                }
            }
        }
        return f.delete();
    }

    // ================= 重命名 / 复制 / 剪切 / 粘贴 =================

    private File clipFile;
    private boolean clipCut;

    private void setClipboard(File f, boolean cut) {
        clipFile = f;
        clipCut = cut;
        Toast.makeText(this, (cut ? "已剪切 " : "已复制 ") + FileAdapter.displayName(f)
                + "\n粘贴在 设置 的第一栏", Toast.LENGTH_SHORT).show();
    }

    private void renameEntry(File f) {
        promptInput("重命名", "新名称", RenameHelper.baseName(f), input -> {
            try {
                String desired = input.replaceAll("[\\\\/:*?\"<>|\\r\\n]", " ").trim();
                if (desired.isEmpty()) return;
                String oldBase = RenameHelper.baseName(f);
                String ext = RenameHelper.extensionOf(f);
                // 用户顺手带上后缀就剥掉，统一用原后缀
                if (!ext.isEmpty() && desired.toLowerCase(Locale.getDefault()).endsWith(ext.toLowerCase(Locale.getDefault()))) {
                    desired = desired.substring(0, desired.length() - ext.length()).trim();
                }
                if (desired.isEmpty()) return;
                if (desired.equals(oldBase)) return;

                // 整个 记忆卡 里主体名不能重复，重了就自动加 (2)(3)
                String newFull = RenameHelper.uniqueName(baseDir, desired, ext, f);
                File dest = new File(f.getParentFile(), newFull);
                int guard = 2;
                while (dest.exists() && guard < 1000) {
                    dest = new File(f.getParentFile(), desired + "(" + guard + ")" + ext);
                    guard++;
                }
                if (dest.exists()) return;
                if (f.renameTo(dest)) {
                    migrateColorKeys(f, dest);
                    // 镜像跟着改名：旧名字那份删掉，新名字这份补进去
                    MirrorStore.drop(this, f);
                    MirrorStore.sync(this, dest);
                    RenameHelper.rewriteLinksAsync(this, baseDir, dest,
                            oldBase, RenameHelper.baseName(dest));
                    if (clipFile != null && clipFile.getAbsolutePath().equals(f.getAbsolutePath())) {
                        clipFile = dest;
                    }
                    if (mode == MODE_CARD) {
                        showCards();
                    } else {
                        refreshCurrent();
                    }
                } else {
                    Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable t) {
                CrashGuard.log(t, "重命名");
                Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** 改名后把颜色/出生色/隐藏标记跟着迁到新路径（文件夹连整个子树一起迁） */
    private void migrateColorKeys(File from, File to) {
        migrateItemPrefs(this, from, to);
    }

    /**
     * 路径键整体搬迁：颜色、字体色、出生色、隐藏标记都在内；
     * 改名的是文件夹时，子项以旧路径开头的键一起改，显现/隐藏状态才不会丢。
     */
    static void migrateItemPrefs(android.content.Context ctx, File from, File to) {
        if (ctx == null || from == null || to == null) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE);
        String fromPath = canonicalOf(from);
        String toPath = canonicalOf(to);
        if (fromPath.equals(toPath)) return;
        String fromPrefix = fromPath + File.separator;
        java.util.Map<String, ?> all = sp.getAll();
        SharedPreferences.Editor e = sp.edit();
        String[] prefixes = {COLOR_PREFIX, TEXT_COLOR_PREFIX, NAME_FONT_PREFIX, BORN_BG_PREFIX, BORN_FG_PREFIX,
                BORN_FONT_PREFIX, HIDE_PREFIX, FONT_PREFIX, SIZE_PREFIX};
        String[] textPrefixes = {POS_PREFIX};
        for (String key : all.keySet()) {
            for (String prefix : prefixes) {
                if (!key.startsWith(prefix)) continue;
                String path = key.substring(prefix.length());
                String newPath = null;
                if (path.equals(fromPath)) {
                    newPath = toPath;
                } else if (path.startsWith(fromPrefix)) {
                    newPath = toPath + path.substring(fromPath.length());
                }
                if (newPath != null) {
                    Object v = all.get(key);
                    if (v instanceof Integer) e.putInt(prefix + newPath, (Integer) v);
                    e.remove(key);
                }
            }
            // 位置记忆存的是字符串，单独搬一遍
            for (String prefix : textPrefixes) {
                if (!key.startsWith(prefix)) continue;
                String path = key.substring(prefix.length());
                String newPath = null;
                if (path.equals(fromPath)) {
                    newPath = toPath;
                } else if (path.startsWith(fromPrefix)) {
                    newPath = toPath + path.substring(fromPath.length());
                }
                if (newPath != null && all.get(key) instanceof String) {
                    e.putString(prefix + newPath, (String) all.get(key));
                    e.remove(key);
                }
            }
        }
        e.apply();
    }

    /** 新建出来的模块直接落成「显现」，不用再手动切状态 */
    public static void markVisible(android.content.Context ctx, File f) {
        if (ctx == null || f == null) return;
        ctx.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .edit().putInt(HIDE_PREFIX + canonicalOf(f), 0).apply();
    }

    static String canonicalOf(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException ex) {
            return f.getAbsolutePath();
        }
    }

    private void showPasteMenu() {
        // 不用确认，直接粘贴到当前目录
        if (mode != MODE_BROWSE || currentDir == null) return;
        if (clipFile == null) return;
        pasteInto();
    }

    private void pasteInto() {
        if (clipFile == null || currentDir == null) return;
        if (!clipFile.exists()) {
            Toast.makeText(this, "源文件已不存在", Toast.LENGTH_SHORT).show();
            clipFile = null;
            return;
        }
        // 剪切是移动：直接用原名，不查重也不改名；复制才需要避免同名
        File dest = clipCut ? new File(currentDir, clipFile.getName())
                : uniqueDest(currentDir, clipFile.getName());
        if (clipCut && dest.exists() && !dest.getAbsolutePath().equals(clipFile.getAbsolutePath())) {
            Toast.makeText(this, "目标已有同名项，粘贴取消", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean ok;
        if (clipCut) {
            ok = clipFile.renameTo(dest);
            if (!ok) {
                ok = copyRecursive(clipFile, dest) && deleteRecursively(clipFile);
            }
            if (ok) {
                migrateColorKeys(clipFile, dest);
                MirrorStore.drop(this, clipFile);   // 剪切走的旧位置从镜像里清掉
                clipFile = null;
            }
        } else {
            ok = copyTreeDedup(clipFile, dest);
            if (ok) copyColorKeys(clipFile, dest);
        }
        if (ok) markVisible(this, dest);   // 粘贴进来的也直接是显现
        if (ok) MirrorStore.sync(this, dest);   // 粘贴进来的补进镜像
        Toast.makeText(this, ok ? "已粘贴" : "粘贴失败", Toast.LENGTH_SHORT).show();
        if (mode == MODE_CARD) {
            showCards();
        } else {
            refreshCurrent();
        }
    }

    /** 查重范围：在 记忆卡 里就按整个 记忆卡 查，否则按当前目录查 */
    private File scopeRoot(File dir) {
        if (dir != null && isInsideBase(dir)) return baseDir;
        return dir;
    }

    /** 目标目录里的落地名：全域查重，文件与文件夹分开，重名就加 1、2、3 */
    private File uniqueDest(File dir, String name) {
        boolean isDir = clipFile != null && clipFile.isDirectory();
        String base = name;
        String ext = "";
        if (!isDir) {
            int dot = name.lastIndexOf('.');
            if (dot > 0) {
                base = name.substring(0, dot);
                ext = name.substring(dot);
            }
        }
        String full = RenameHelper.uniqueName(scopeRoot(dir), base, ext, null, isDir);
        return new File(dir, full);
    }

    /**
     * 复制整棵树：每一层都查一次重名 —— 文件夹只和文件夹比，文件只和文件比，
     * 重名加 1、2、3；复制进来的子树内部自己重名也一样编号。
     */
    private boolean copyTreeDedup(File src, File dst) {
        File scope = scopeRoot(currentDir != null ? currentDir : dst.getParentFile());
        Set<String> dirPool = RenameHelper.collectBaseNames(scope, null, true);
        Set<String> filePool = RenameHelper.collectBaseNames(scope, null, false);
        return copyTreeDedup(src, dst, dirPool, filePool);
    }

    private boolean copyTreeDedup(File src, File dst, Set<String> dirPool, Set<String> filePool) {
        if (!src.isDirectory()) {
            // 落地名由上一层算好，这里只写内容
            return copyRecursive(src, dst);
        }
        if (!dst.exists() && !dst.mkdirs()) return false;
        dirPool.add(RenameHelper.baseName(dst).toLowerCase(java.util.Locale.getDefault()));
        File[] kids = src.listFiles();
        if (kids == null) return true;
        for (File k : kids) {
            boolean folder = k.isDirectory();
            String ext = folder ? "" : RenameHelper.extensionOf(k);
            String newBase = RenameHelper.uniqueIn(folder ? dirPool : filePool,
                    RenameHelper.baseName(k));
            (folder ? dirPool : filePool).add(newBase.toLowerCase(java.util.Locale.getDefault()));
            File child = new File(dst, newBase + ext);
            if (folder) {
                if (!copyTreeDedup(k, child, dirPool, filePool)) return false;
            } else if (!copyRecursive(k, child)) {
                return false;
            }
        }
        return true;
    }

    private boolean copyRecursive(File src, File dst) {
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) return false;
            File[] kids = src.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    if (!copyRecursive(k, new File(dst, k.getName()))) return false;
                }
            }
            return true;
        }
        try (java.io.InputStream in = new java.io.FileInputStream(src);
             java.io.OutputStream out = new java.io.FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    // ================= 色板 =================
    /** 色板选择统一走 PaletteKit：主界面与模板页是同一套界面 */
    private void showPaletteDialog(String title, boolean allowReset, int current,
                                   java.util.function.IntConsumer onPick) {
        PaletteKit.show(this, title, allowReset, current, onPick);
    }

    /** 给这个模块挑模板：进对应的模板库，单击哪个就套哪个，然后退回这里 */
    private void openTemplatePicker(File f) {
        Intent i = new Intent(this, StyleTemplateActivity.class);
        i.putExtra(StyleTemplateActivity.EXTRA_TYPE,
                f.isDirectory() ? StyleTemplateActivity.TYPE_FOLDER : StyleTemplateActivity.TYPE_FILE);
        i.putExtra(StyleTemplateActivity.EXTRA_TARGET, f.getAbsolutePath());
        // 「全部应用」的范围就是这一页
        File pageDir = f.getParentFile();
        if (pageDir != null) i.putExtra(StyleTemplateActivity.EXTRA_DIR, pageDir.getAbsolutePath());
        startActivity(i);
    }

    // ================= 名称字体 =================

    /**
     * 选这个模块名称用哪种字体。
     * 选项一律用系统内置字体族，界面上直接按各自字形显示，选之前就能看出差别。
     */
    private void showNameFontDialog(File f) {
        int current = prefs.getInt(NAME_FONT_PREFIX + keyOf(f), 0);
        int curPos = NameFont.positionOf(current);
        String[] items = new String[NameFont.ORDER.length];
        for (int pos = 0; pos < items.length; pos++) {
            String mark = pos == curPos ? "· " : "　";
            items[pos] = mark + NameFont.LABELS[NameFont.indexAt(pos)];
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("字体")
                .setItems(items, (d, position) -> {
                    int which = NameFont.indexAt(position);
                    String key = NAME_FONT_PREFIX + keyOf(f);
                    if (which == 0) {
                        prefs.edit().remove(key).apply();   // 选“默认”等于清掉手动设置
                    } else {
                        prefs.edit().putInt(key, which).apply();
                    }
                    adapter.notifyDataSetChanged();
                })
                .create();
        dialog.show();
        // 列表项按各自档位渲染，加粗和字族选之前就能看出来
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

    // ================= 设置 =================

    private void showSettingsDialog() {
        // 每次打开设置先对照一遍外面临时目录和镜像，不同步就在按钮上标出来
        final MirrorDiff diff = diffMirror();
        final boolean dirty = diff.count() > 0;
        final String[] items = {
                "粘贴",
                "软件风格设置",
                "文件夹风格",
                "文件风格",
                "回收站",
                dirty ? "镜像同步  " + diff.count() + " 项数据不同步" : "镜像同步",
                "镜像目录",
                dragMode ? "退出拖动模式" : "进入拖动模式"
        };
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                R.layout.item_palette, android.R.id.text1, items) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                TextView tv = v.findViewById(android.R.id.text1);
                if (tv != null) {
                    boolean warn = dirty && items[position].startsWith("镜像同步");
                    tv.setTextColor(warn ? 0xFFE8730C : 0xFF222222);
                }
                return v;
            }
        };
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("设置")
                .setAdapter(adapter,
                        (d, which) -> {
                            if (which == 0) {
                                if (clipFile == null) {
                                    Toast.makeText(this, "剪贴板是空的，先长按模块复制或剪切",
                                            Toast.LENGTH_SHORT).show();
                                } else {
                                    showPasteMenu();
                                }
                            } else if (which == 1) {
                                showStyleSettingsDialog();
                            } else if (which == 2) {
                                openStyleTemplates(StyleTemplateActivity.TYPE_FOLDER);
                            } else if (which == 3) {
                                openStyleTemplates(StyleTemplateActivity.TYPE_FILE);
                            } else if (which == 4) {
                                startActivity(new Intent(this, TrashActivity.class));
                            } else if (which == 5) {
                                showMirrorDialog();
                            } else if (which == 6) {
                                openMirrorBrowse();
                            } else {
                                setDragMode(!dragMode);
                            }
                        })
                .setNegativeButton("取消", null)
                .create();
        dialog.show();
    }

// ================= 镜像同步 =================

    /**
     * 镜像目录：Android/data/<包名>/files/记忆卡。
     * 别的应用读不到这里，系统清理也不会碰，正好当外面的备份。
     */
    private File mirrorRoot() {
        return MirrorStore.root(this);
    }

    /** 递归收集相对路径，目录统一以 / 结尾 */
    private void collectRelative(File root, String prefix, java.util.Set<String> out) {
        File[] kids = root.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.getName().startsWith(".")) continue;
            String rel = prefix + f.getName();
            boolean dir = f.isDirectory();
            out.add(dir ? rel + "/" : rel);
            if (dir) collectRelative(f, rel + "/", out);
        }
    }

    /** 一次对照的结果 */
    private static class MirrorDiff {
        /** 外面有、镜像没有 */
        final java.util.List<String> missing = new java.util.ArrayList<>();
        /** 镜像有、外面没有 */
        final java.util.List<String> orphan = new java.util.ArrayList<>();
        /** 两边都在、内容不一样 */
        final java.util.List<String> changed = new java.util.ArrayList<>();

        int count() {
            return missing.size() + orphan.size() + changed.size();
        }
    }

    private MirrorDiff diffMirror() {
        MirrorDiff diff = new MirrorDiff();
        if (baseDir == null) return diff;
        java.util.Set<String> outside = new java.util.LinkedHashSet<>();
        java.util.Set<String> inside = new java.util.LinkedHashSet<>();
        collectRelative(baseDir, "", outside);
        collectRelative(mirrorRoot(), "", inside);
        for (String p : outside) {
            if (!inside.contains(p)) {
                diff.missing.add(p);
            }
        }
        for (String p : inside) {
            if (!outside.contains(p)) diff.orphan.add(p);
        }
        // 两边都有的文件再比一次内容，目录跳过
        for (String p : outside) {
            if (p.endsWith("/") || !inside.contains(p)) continue;
            if (contentDiffers(new File(baseDir, p), new File(mirrorRoot(), p))) {
                diff.changed.add(p);
            }
        }
        return diff;
    }

    /** 先比大小，大小一样再逐字节比；超过 8MB 的不逐字节比，避免打开设置卡住 */
    private boolean contentDiffers(File a, File b) {
        if (a == null || b == null || !a.isFile() || !b.isFile()) return false;
        long la = a.length();
        long lb = b.length();
        if (la != lb) return true;
        if (la > 8L * 1024 * 1024) return false;
        java.io.InputStream ia = null;
        java.io.InputStream ib = null;
        try {
            ia = new java.io.BufferedInputStream(new java.io.FileInputStream(a));
            ib = new java.io.BufferedInputStream(new java.io.FileInputStream(b));
            byte[] ba = new byte[8192];
            byte[] bb = new byte[8192];
            while (true) {
                int na = ia.read(ba);
                int nb = ib.read(bb);
                if (na != nb) return true;
                if (na <= 0) return false;
                for (int i = 0; i < na; i++) {
                    if (ba[i] != bb[i]) return true;
                }
            }
        } catch (Exception e) {
            return false;
        } finally {
            try {
                if (ia != null) ia.close();
            } catch (IOException ignored) {
            }
            try {
                if (ib != null) ib.close();
            } catch (IOException ignored) {
            }
        }
    }

    /** 父目录已经在列表里的子项不再重复列出 */
    private java.util.List<String> topMost(java.util.List<String> paths) {
        java.util.List<String> out = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String p : paths) {
            String body = p.endsWith("/") ? p.substring(0, p.length() - 1) : p;
            String[] segs = body.split("/");
            String acc = "";
            boolean covered = false;
            for (int i = 0; i < segs.length - 1; i++) {
                acc = acc + segs[i] + "/";
                if (seen.contains(acc)) {
                    covered = true;
                    break;
                }
            }
            if (!covered) out.add(p);
            seen.add(p);
        }
        return out;
    }

    private boolean copyTree(File src, File dst) {
        if (src == null || !src.exists()) return false;
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) return false;
            File[] kids = src.listFiles();
            boolean ok = true;
            if (kids != null) {
                for (File k : kids) {
                    if (!copyTree(k, new File(dst, k.getName()))) ok = false;
                }
            }
            return ok;
        }
        java.io.InputStream in = null;
        java.io.OutputStream out = null;
        try {
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            in = new java.io.FileInputStream(src);
            out = new java.io.FileOutputStream(dst);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            try {
                if (in != null) in.close();
            } catch (IOException ignored) {
            }
            try {
                if (out != null) out.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void deleteTree(File f) {
        MirrorStore.deleteTree(f);
    }

    /** 模块被删进回收站时，镜像里对应的一份跟着清掉，别越用越大 */
    private void mirrorDrop(File f) {
        MirrorStore.drop(this, f);
    }

    /**
     * 数据根从 中转站/记忆卡 换成私有目录后的第一次启动：
     * 把旧目录里有的、新目录里还没有的补过来。只复制不删除，
     * 已有的不动；内容不一致的留给「镜像同步」标出来，由你决定留哪份。
     */
    private void migrateMirrorSwap() {
        if (prefs.getBoolean(MIRROR_SWAP_KEY, false)) return;
        File legacy = MirrorStore.legacyMirror(this);
        File[] kids = legacy.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (k.getName().startsWith(".")) continue;
                File dest = new File(baseDir, k.getName());
                if (dest.exists()) continue;
                copyTree(k, dest);
            }
        }
        prefs.edit().putBoolean(MIRROR_SWAP_KEY, true).apply();
    }

    private void doMirrorBackup(java.util.List<String> rels, java.util.List<String> changed) {
        if (rels.isEmpty() && changed.isEmpty()) {
            Toast.makeText(this, "没有需要备份的", Toast.LENGTH_SHORT).show();
            return;
        }
        handleContentConflicts(changed, () -> doMirrorMissing(rels));
    }

    /**
     * 内容不同不弹确认，直接按「两份都保留」处理：两个按钮都先走这里，
     * 同一个文件两种内容一律留双份，不覆盖、不丢版本。
     */
    private void handleContentConflicts(java.util.List<String> changed, Runnable next) {
        if (changed != null && !changed.isEmpty()) {
            resolveContentConflicts(changed);
        }
        next.run();
    }

    /** 把镜像里的旧版本另存到外面（序列号避重名），删掉镜像原文件，再把两份都备份进镜像 */
    private void resolveContentConflicts(java.util.List<String> changed) {
        File mroot = mirrorRoot();
        if (!mroot.exists() && !mroot.mkdirs()) {
            Toast.makeText(this, "镜像目录建不出来", Toast.LENGTH_SHORT).show();
            return;
        }
        String mark = new java.text.SimpleDateFormat("MMdd HHmm", java.util.Locale.US)
                .format(new java.util.Date());
        int kept = 0;
        int failed = 0;
        for (String rel : changed) {
            File out = new File(baseDir, rel);
            File mir = new File(mroot, rel);
            if (!out.isFile() || !mir.isFile()) continue;

            File keep = serialTarget(out, mark);
            if (keep == null || !MirrorStore.copy(mir, keep)) {
                failed++;
                continue;
            }
            // 镜像里原来那份带原名的旧版本删掉，避免两边一直对不上
            MirrorStore.drop(this, out);
            MirrorStore.sync(this, out);    // 外面这份（改过的）进镜像
            MirrorStore.sync(this, keep);   // 另存出来的旧版本也进镜像
            kept++;
        }
        String msg = "旧版本另存 " + kept + " 份";
        if (failed > 0) msg += "，" + failed + " 份没存成";
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        if (mode == MODE_CARD) {
            showCards();
        } else if (mode == MODE_SEARCH) {
            runSearch(lastQuery, lastSearchWithContent);
        } else {
            refreshCurrent();
        }
    }

    /** 原文件旁边找一个不重名的位置：名称(镜像版 时间)，重了就加 2、3… */
    private File serialTarget(File out, String mark) {
        String name = out.getName();
        String baseName = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            baseName = name.substring(0, dot);
            ext = name.substring(dot);
        }
        String stem = baseName + "(镜像版 " + mark + ")";
        File parent = out.getParentFile();
        File t = new File(parent, stem + ext);
        int n = 2;
        while (t.exists() && n < 1000) {
            t = new File(parent, stem + n + ext);
            n++;
        }
        return t.exists() ? null : t;
    }

    /** 把外面多出来的项补进镜像，只增不删 */
    private void doMirrorMissing(java.util.List<String> rels) {
        if (rels.isEmpty()) {
            Toast.makeText(this, "没有需要备份的", Toast.LENGTH_SHORT).show();
            return;
        }
        File mroot = mirrorRoot();
        if (!mroot.exists() && !mroot.mkdirs()) {
            Toast.makeText(this, "镜像目录建不出来", Toast.LENGTH_SHORT).show();
            return;
        }
        int ok = 0;
        for (String rel : rels) {
            String body = rel.endsWith("/") ? rel.substring(0, rel.length() - 1) : rel;
            File src = new File(baseDir, body);
            if (src.exists() && copyTree(src, new File(mroot, body))) ok++;
        }
        Toast.makeText(this, "已备份 " + ok + " 项", Toast.LENGTH_SHORT).show();
    }

    private void doMirrorRestore(java.util.List<String> rels, java.util.List<String> changed) {
        if (rels.isEmpty() && changed.isEmpty()) {
            Toast.makeText(this, "没有需要恢复的", Toast.LENGTH_SHORT).show();
            return;
        }
        handleContentConflicts(changed, () -> doMirrorRestoreOnly(rels));
    }

    /** 把镜像里有、外面没有的项补回外面；只写不删 */
    private void doMirrorRestoreOnly(java.util.List<String> rels) {
        if (rels.isEmpty()) return;
        int ok = 0;
        File mroot = mirrorRoot();
        for (String rel : rels) {
            String body = rel.endsWith("/") ? rel.substring(0, rel.length() - 1) : rel;
            File src = new File(mroot, body);
            if (src.exists() && copyTree(src, new File(baseDir, body))) ok++;
        }
        Toast.makeText(this, "已恢复 " + ok + " 项", Toast.LENGTH_SHORT).show();
        if (mode == MODE_CARD) {
            showCards();
        } else if (mode == MODE_SEARCH) {
            runSearch(lastQuery, lastSearchWithContent);
        } else {
            refreshCurrent();
        }
    }

    private void showMirrorDialog() {
        if (baseDir == null) {
            Toast.makeText(this, "记忆卡还没准备好", Toast.LENGTH_SHORT).show();
            return;
        }
        MirrorDiff diff = diffMirror();
        // 执行时按顶层走：父文件夹已经整个拷过去，子项再拷一遍是白做功
        java.util.List<String> missTop = topMost(diff.missing);
        java.util.List<String> orphTop = topMost(diff.orphan);
        java.util.List<String> chgTop = topMost(diff.changed);

        StringBuilder sb = new StringBuilder();
        if (diff.count() == 0) {
            sb.append("外面和镜像完全一致。\n");
        } else {
            // 列出来的是每一项，父文件夹的子文件按层级缩进一并显示，不再被折叠掉
            sb.append("外面有、镜像没有：").append(diff.missing.size()).append(" 项\n");
            appendTree(sb, diff.missing);
            sb.append("\n镜像有、外面没有：").append(diff.orphan.size()).append(" 项\n");
            appendTree(sb, diff.orphan);
            sb.append("\n内容不同：").append(diff.changed.size()).append(" 项\n");
            appendTree(sb, diff.changed);
        }
        sb.append("\n镜像位置：\n").append(mirrorRoot().getAbsolutePath());
        sb.append("\n两个按钮都只增不删：备份只往镜像里补，不删镜像里的东西；")
                .append("恢复只往外面补，不删外面的东西。");
        sb.append("\n内容不同不会覆盖：点下面任一按钮会自动把镜像里的旧版本另存到原文件旁边")
                .append("（名字带序列号，重名就接着加），删掉镜像里原来那份，再把两份一起备份。")
                .append("不用确认，直接执行；对照完你自己删掉不要的那份。");

        TextView tv = new TextView(this);
        tv.setText(sb.toString());
        tv.setTextSize(13f);
        tv.setTextIsSelectable(true);
        int pad = dp(18);
        tv.setPadding(pad, dp(10), pad, 0);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(tv);

        new AlertDialog.Builder(this)
                .setTitle("镜像同步")
                .setView(sv)
                .setPositiveButton("备份到镜像", (d, w) -> doMirrorBackup(missTop, chgTop))
                .setNeutralButton("从镜像恢复", (d, w) -> doMirrorRestore(orphTop, chgTop))
                .setNegativeButton("关闭", null)
                .show();
    }

    /** 按层级列出每一项：父文件夹在前，里面的子项缩进跟在后面 */
    private void appendTree(StringBuilder sb, java.util.List<String> paths) {
        if (paths.isEmpty()) {
            sb.append("  无\n");
            return;
        }
        java.util.List<String> sorted = new java.util.ArrayList<>(paths);
        java.util.Collections.sort(sorted);
        int limit = 400;
        for (int i = 0; i < sorted.size() && i < limit; i++) {
            String p = sorted.get(i);
            boolean dir = p.endsWith("/");
            String body = dir ? p.substring(0, p.length() - 1) : p;
            int cut = body.lastIndexOf('/');
            int depth = 0;
            for (int k = 0; k < body.length(); k++) {
                if (body.charAt(k) == '/') depth++;
            }
            String shown = cut >= 0 ? body.substring(cut + 1) : body;
            sb.append("  ");
            for (int d = 0; d < depth; d++) sb.append("    ");
            sb.append(depth > 0 ? "└ " : "").append(shown).append(dir ? "/" : "").append("\n");
        }
        if (sorted.size() > limit) sb.append("  ...（还有 ").append(sorted.size() - limit).append(" 项）\n");
    }

    private void openStyleTemplates(String type) {
        Intent i = new Intent(this, StyleTemplateActivity.class);
        i.putExtra(StyleTemplateActivity.EXTRA_TYPE, type);
        // 从设置进来时，正在看的那一页就是「全部应用」的范围；镜像里不给套模板
        if (currentDir != null && isInsideBase(currentDir)) {
            i.putExtra(StyleTemplateActivity.EXTRA_DIR, currentDir.getAbsolutePath());
        }
        startActivity(i);
    }

    /** 软件风格设置：原来那几处颜色，外加数据导出 / 导入 */
    private void showStyleSettingsDialog() {
        String[] items = {
                "背景颜色",
                "编辑页背景颜色",
                "编辑页文字底板颜色",
                "文字颜色",
                "导出数据",
                "导入数据"
        };
        new AlertDialog.Builder(this)
                .setTitle("软件风格设置（颜色仅对新建生效）")
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0:
                            showPaletteDialog("背景颜色", true, prefs.getInt(BG_COLOR_KEY, 0), value -> {
                                putOrRemove(BG_COLOR_KEY, value);
                                applyBackgroundColor();
                            });
                            break;
                        case 1:
                            showPaletteDialog("编辑页背景颜色", true, prefs.getInt(EDITOR_BG_KEY, 0), value ->
                                    putOrRemove(EDITOR_BG_KEY, value));
                            break;
                        case 2:
                            showPaletteDialog("编辑页文字底板颜色", true, prefs.getInt(EDITOR_PANEL_KEY, 0), value ->
                                    putOrRemove(EDITOR_PANEL_KEY, value));
                            break;
                        case 3:
                            showPaletteDialog("文字颜色", true, prefs.getInt(EDITOR_TEXT_KEY, 0), value ->
                                    putOrRemove(EDITOR_TEXT_KEY, value));
                            break;
                        case 4:
                            exportStyleData();
                            break;
                        default:
                            importStyleData();
                            break;
                    }
                })
                .show();
    }

    /** 导出：写进 记忆卡 根目录那份 md，色号与模板只增不减，写完自动备份到镜像 */
    private void exportStyleData() {
        try {
            File f = StyleBackup.export(this);
            boolean mirrored = StyleBackup.mirrored(this, f);
            Toast.makeText(this, "已导出到 " + f.getName()
                    + (mirrored ? "，镜像里也留了一份"
                    : "，只存在本地（镜像没写进去，镜像目录可能已经不在了）"), Toast.LENGTH_LONG).show();
            refreshCurrent();
        } catch (Throwable t) {
            CrashGuard.log(t, "导出软件风格");
            Toast.makeText(this, "导出失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** 名字里带这两个字段的备份文件：长按可以导入 */
    private String backupKindOf(File f) {
        if (f == null || !f.isFile()) return "";
        String n = f.getName();
        if (n.contains(StyleBackup.MODULE_STEM)) return "module";
        if (n.contains("软件风格备份")) return "style";
        return "";
    }

    /** 备份这个文件夹里各模块的风格、大小、位置，文件写在它自己里面；已有就先问覆盖还是中止 */
    private void exportModuleStyle(File dir) {
        if (StyleBackup.hasModuleBackup(dir)) {
            File old = StyleBackup.moduleFile(dir);
            new AlertDialog.Builder(this)
                    .setTitle("已经有备份")
                    .setMessage("这个文件夹里已经有 " + old.getName() + "。\n\n"
                            + "覆盖：用现在的风格重写这份备份\n中止：什么都不动")
                    .setNegativeButton("中止", null)
                    .setPositiveButton("覆盖", (d, w) -> writeModuleBackup(dir, true))
                    .show();
            return;
        }
        writeModuleBackup(dir, false);
    }

    private void writeModuleBackup(File dir, boolean overwrite) {
        File out = StyleBackup.moduleFile(dir);
        try {
            boolean mirrored = StyleBackup.exportFolder(this, dir);
            String head = overwrite ? "已覆盖 " : "已生成新备份 ";
            String tail = mirrored ? "，镜像里也留了一份"
                    : "，只存在本地（镜像没写进去，镜像目录可能已经不在了）";
            Toast.makeText(this, head + out.getName() + tail, Toast.LENGTH_LONG).show();
            refreshCurrent();
        } catch (Throwable t) {
            CrashGuard.log(t, "备份模块风格");
            Toast.makeText(this, "备份失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** 把文件夹里的 模块风格备份 套回这一层，不找别的路径 */
    private void importModuleStyle(File backup) {
        File dir = backup.getParentFile();
        try {
            String msg = StyleBackup.importFolder(this, backup, dir);
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            refreshCurrent();
        } catch (Throwable t) {
            CrashGuard.log(t, "导入模块风格");
            Toast.makeText(this, "导入失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** 长按 软件风格备份 直接导入 */
    private void importSoftwareStyle(File backup) {
        try {
            String msg = StyleBackup.importFrom(this, backup);
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            applyBackgroundColor();
            refreshCurrent();
        } catch (Throwable t) {
            CrashGuard.log(t, "导入软件风格");
            Toast.makeText(this, "导入失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** 导入：颜色设置与默认模板直接覆盖，色号与模板只加不减 */
    private void importStyleData() {
        File f = StyleBackup.backupFile(this);
        if (!f.isFile()) {
            Toast.makeText(this, "根目录没有 " + StyleBackup.FILE_NAME, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("导入数据")
                .setMessage("颜色设置和默认模板会直接覆盖当前的值；\n色号与两套风格模板只增不减，现有的不会被删掉。")
                .setNegativeButton("取消", null)
                .setPositiveButton("导入", (d, w) -> {
                    try {
                        String msg = StyleBackup.importFrom(this);
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        applyBackgroundColor();
                        refreshCurrent();
                    } catch (Throwable t) {
                        CrashGuard.log(t, "导入软件风格");
                        Toast.makeText(this, "导入失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }

    /** -1 表示恢复默认，直接删掉偏好 */
    private void putOrRemove(String key, int value) {
        if (value == -1) {
            prefs.edit().remove(key).apply();
        } else {
            prefs.edit().putInt(key, value).apply();
        }
    }

    /** 新建的模块把当前默认样式抄成自己的出生样式，之后换模板不会再影响它 */
    private void rememberBirthColors(File f) {
        rememberStyle(this, f);
    }

    /**
     * 把模块此刻的默认样式（底色、字色、名称字体）写进它的出生记录。
     * 新建文件夹和新建文件都走这里，保证「新建出来的跟所应用的模板一样」。
     */
    static void rememberStyle(android.content.Context ctx, File f) {
        if (ctx == null || f == null) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE);
        boolean d = f.isDirectory();
        int bg = sp.getInt(d ? DEF_FOLDER_BG_KEY : DEF_FILE_BG_KEY,
                d ? DEFAULT_FOLDER_BG : DEFAULT_FILE_BG);
        int fg = sp.getInt(d ? DEF_FOLDER_FG_KEY : DEF_FILE_FG_KEY,
                d ? DEFAULT_FOLDER_FG : DEFAULT_FILE_FG);
        int font = NameFont.clamp(sp.getInt(d ? DEF_FOLDER_FONT_KEY : DEF_FILE_FONT_KEY, 0));
        String path = canonicalOf(f);
        sp.edit()
                .putInt(BORN_BG_PREFIX + path, bg)
                .putInt(BORN_FG_PREFIX + path, fg)
                .putInt(BORN_FONT_PREFIX + path, font)
                .apply();
    }

    /**
     * 一次性把已有的每个文件/文件夹当前的颜色写进本地记录库，
     * 之后改默认色只影响新建的，已有模块全部按登记的颜色显示。
     */
    private void migrateBornColors() {
        if (prefs.getBoolean(BORN_BACKFILL_KEY, false)) return;
        if (rootDir == null || !rootDir.exists()) return;
        SharedPreferences.Editor e = prefs.edit();
        backfillBornColors(rootDir, e);
        e.putBoolean(BORN_BACKFILL_KEY, true);
        e.apply();
    }

    private void backfillBornColors(File dir, SharedPreferences.Editor e) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.getName().startsWith(".")) continue;
            boolean d = f.isDirectory();
            String path = f.getAbsolutePath();

            if (!prefs.contains(BORN_BG_PREFIX + path)) {
                int manual = prefs.getInt(COLOR_PREFIX + path, 0);
                int bg = manual != 0 ? manual : (d ? DEFAULT_FOLDER_BG : DEFAULT_FILE_BG);
                e.putInt(BORN_BG_PREFIX + path, bg);
            }
            if (!prefs.contains(BORN_FG_PREFIX + path)) {
                int manual = prefs.getInt(TEXT_COLOR_PREFIX + path, 0);
                int fg = manual != 0 ? manual : (d ? DEFAULT_FOLDER_FG : DEFAULT_FILE_FG);
                e.putInt(BORN_FG_PREFIX + path, fg);
            }
            if (!prefs.contains(BORN_FONT_PREFIX + path)) {
                e.putInt(BORN_FONT_PREFIX + path, NameFont.clamp(prefs.getInt(
                        d ? DEF_FOLDER_FONT_KEY : DEF_FILE_FONT_KEY, 0)));
            }
            if (d) backfillBornColors(f, e);
        }
    }

    /** 复制出来的副本沿用源文件的颜色记录 */
    private void copyColorKeys(File src, File dst) {
        SharedPreferences.Editor e = prefs.edit();
        String[][] pairs = {
                {COLOR_PREFIX, COLOR_PREFIX},
                {TEXT_COLOR_PREFIX, TEXT_COLOR_PREFIX},
                {BORN_BG_PREFIX, BORN_BG_PREFIX},
                {BORN_FG_PREFIX, BORN_FG_PREFIX}
        };
        for (String[] p : pairs) {
            String from = p[0] + keyOf(src);
            if (prefs.contains(from)) {
                e.putInt(p[1] + keyOf(dst), prefs.getInt(from, 0));
            }
        }
        e.apply();
        if (!prefs.contains(BORN_BG_PREFIX + keyOf(dst))) {
            rememberBirthColors(dst);
        }
    }

    // 右下角两个按钮是无底色图标，不再有底色可设
    private void applyFabColor() {
    }

    private int defFolderBg() {
        return prefs.getInt(DEF_FOLDER_BG_KEY, DEFAULT_FOLDER_BG);
    }

    private int defFileBg() {
        return prefs.getInt(DEF_FILE_BG_KEY, DEFAULT_FILE_BG);
    }

    private int defFolderFg() {
        return prefs.getInt(DEF_FOLDER_FG_KEY, DEFAULT_FOLDER_FG);
    }

    private int defFileFg() {
        return prefs.getInt(DEF_FILE_FG_KEY, DEFAULT_FILE_FG);
    }

    private void setDragMode(boolean on) {
        dragMode = on;
        // 不落盘：每次开程序、进出文件夹都回到正常状态（长按弹菜单）
        applyLongPressState();
        updateTitle();
        applyGridHeight();   // 拖动模式下多留出 10 个小格的空白，空位才有地方放
        Toast.makeText(this, on ? "已进入拖动模式：长按拖动排序" : "已退出拖动模式：长按弹出菜单",
                Toast.LENGTH_SHORT).show();
    }

    /** 拖动模式只是临时状态：任何页面切换都退回正常（长按弹菜单） */
    private void resetDragMode() {
        if (!dragMode) return;
        dragMode = false;
        applyLongPressState();
        updateTitle();
        applyGridHeight();
    }

    /** 长按左下角书本：贴着按钮上方弹出两个按钮，容器透明，点了就消失 */
    private void showBulkMarkPopup() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(android.graphics.Color.TRANSPARENT);

        TextView btnShow = bulkMarkButton("全部显现");
        TextView btnHide = bulkMarkButton("全部隐藏");
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(dp(118), dp(44));
        first.bottomMargin = dp(10);
        box.addView(btnShow, first);
        box.addView(btnHide, new LinearLayout.LayoutParams(dp(118), dp(44)));

        final android.widget.PopupWindow popup = new android.widget.PopupWindow(box,
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);

        btnShow.setOnClickListener(v -> {
            popup.dismiss();
            bulkMarkAll(true);
        });
        btnHide.setOnClickListener(v -> {
            popup.dismiss();
            bulkMarkAll(false);
        });

        // 先量出弹窗高度，再把它摆到按钮正上方
        box.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int[] loc = new int[2];
        fabToggle.getLocationOnScreen(loc);
        int x = loc[0];
        int y = loc[1] - box.getMeasuredHeight() - dp(4);
        popup.showAtLocation(findViewById(R.id.main), Gravity.NO_GRAVITY, Math.max(0, x), Math.max(0, y));
    }

    /** 弹窗里的按钮：只有一圈黑边框，底色透明 */
    private TextView bulkMarkButton(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(16f);
        tv.setTextColor(0xFF000000);
        tv.setGravity(Gravity.CENTER);
        tv.setBackgroundResource(R.drawable.bg_dialog_button);
        return tv;
    }

    /** 把当前文件夹里的每一项统一标成显现或隐藏 */
    private void bulkMarkAll(boolean visible) {
        if (currentDir == null) return;
        File[] all = currentDir.listFiles();
        if (all == null) return;
        SharedPreferences.Editor e = prefs.edit();
        int n = 0;
        for (File f : all) {
            if (f.getName().startsWith(".")) continue;
            e.putInt(HIDE_PREFIX + keyOf(f), visible ? 0 : 1);
            n++;
        }
        e.apply();
        showFiles = visible;   // 全部显现时文件也一起铺出来
        refreshCurrent();
        Toast.makeText(this, (visible ? "已全部显现 " : "已全部隐藏 ") + n + " 项",
                Toast.LENGTH_SHORT).show();
    }

    /** 拖动模式下长按留给排序；记忆卡里本来就不能拖，长按仍弹菜单 */
    private void applyLongPressState() {
        if (adapter == null) return;
        adapter.setLongPressEnabled(!dragMode);
    }

    private void showBackgroundDialog() {
        showPaletteDialog("背景颜色", true, prefs.getInt(BG_COLOR_KEY, 0), value -> {
            if (value == -1) {
                prefs.edit().remove(BG_COLOR_KEY).apply();
            } else {
                prefs.edit().putInt(BG_COLOR_KEY, value).apply();
            }
            applyBackgroundColor();
        });
    }

    private void applyBackgroundColor() {
        int color = prefs == null ? DEFAULT_BG : prefs.getInt(BG_COLOR_KEY, DEFAULT_BG);
        findViewById(R.id.main).setBackgroundColor(color);
        if (emptyView != null) {
            double lum = 0.2126 * android.graphics.Color.red(color)
                    + 0.7152 * android.graphics.Color.green(color)
                    + 0.0722 * android.graphics.Color.blue(color);
            emptyView.setTextColor(lum > 140 ? 0xFF555555 : 0xFFDDDDDD);
        }
    }

    private int colorOf(File f) {
        if (f == null || prefs == null) return 0;
        return prefs.getInt(COLOR_PREFIX + displayKeyOf(f), 0);
    }

    private int textColorOf(File f) {
        if (f == null || prefs == null) return 0;
        return prefs.getInt(TEXT_COLOR_PREFIX + displayKeyOf(f), 0);
    }

    /** 手动设过就用手的，没设过就用出生字体，最后才退回新建默认字体 */
    private int nameFontOf(File f) {
        // 镜像里浏览时沿用外面那份的字体记录
        return nameFontOf(prefs, originOf(f));
    }

    /** 跳转链接选择页也要用同一套字体，抽成静态方法共用 */
    static int nameFontOf(SharedPreferences prefs, File f) {
        if (f == null || prefs == null) return 0;
        int manual = prefs.getInt(NAME_FONT_PREFIX + ModuleGrid.key(f), 0);
        if (manual > 0) return NameFont.clamp(manual);
        int born = prefs.getInt(BORN_FONT_PREFIX + ModuleGrid.key(f), -1);
        if (born >= 0) return NameFont.clamp(born);
        int def = prefs.getInt(f.isDirectory() ? DEF_FOLDER_FONT_KEY : DEF_FILE_FONT_KEY, 0);
        return NameFont.clamp(def);
    }

    // ================= 记忆卡 =================

    /** 点开一个文件：有联动写法就进记忆卡，一个字都没有才去编辑 */
    private void enterCard(File file) {
        if (file == null || file.isDirectory()) return;
        SessionStore.record(this, SessionStore.KIND_CARD, file.getAbsolutePath(), 0);
        if (!isTextFile(file.getName())) {
            openFileEditor(file);
            return;
        }
        List<File> links = LinkResolver.resolve(file, baseDir);
        if (links.isEmpty()) {
            // 有链接写法但这次一个都没对上（文件被挪走等），照样进记忆卡，别莫名其妙跳去编辑
            if (LinkResolver.hasLinks(file)) {
                mode = MODE_CARD;
                cardStack.clear();
                cardStack.push(file);
                showCards();
                Toast.makeText(this, "有关联项，但目标文件没找到", Toast.LENGTH_SHORT).show();
                return;
            }
            // 确实没有关联，直接编辑
            openFileEditor(file);
            return;
        }
        mode = MODE_CARD;
        cardStack.clear();
        cardStack.push(file);
        showCards();
    }

    private void openNextCard(File file) {
        openFileEditor(file);
    }

    private void showCards() {
        resetDragMode();   // 进入记忆卡跳转页同样退出拖动模式
        cardListMode = true;
        File source = cardStack.peek();
        if (source == null) {
            exitCard();
            return;
        }
        hideListForRefresh();
        List<File> links = LinkResolver.resolve(source, baseDir);
        // 记忆卡按上次拖动保存的顺序排，没记录过的排在后面按名称
        List<String> cardOrder = readCardOrder(source);
        links.sort((a, b) -> {
            int ia = cardOrder.indexOf(a.getName());
            int ib = cardOrder.indexOf(b.getName());
            if (ia >= 0 && ib >= 0) return Integer.compare(ia, ib);
            if (ia >= 0) return -1;
            if (ib >= 0) return 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });

        items.clear();
        for (File link : links) {
            // 关联里可能带 ../ 写法，统一成规范路径，颜色记录才能和普通浏览对上
            File real = new File(keyOf(link));
            // 记忆卡跳转模式不认隐藏标记：链接指向的东西一律照常显示
            items.add(real);
        }
        // 记忆卡里的链接增删了，顺序表跟着写一次
        saveCardOrder();
        // 名称后面标上这一条是哪种链接：带 {jump} 的标「跳转打开」，普通关联标「跳转显示」
        final Set<String> jumpTargets = LinkResolver.jumpTargetPaths(source, baseDir);
        adapter.setLabelProvider(f -> jumpTargets.contains(keyOf(f)) ? "跳转打开" : "跳转显示");
        computePlacement();
        adapter.notifyDataSetChanged();
        applyGridHeight();

        emptyView.setText("到底");
        emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        applyLongPressState();
        // 加号不隐藏，记忆卡里也能新建
        if (fab != null) fab.setVisibility(View.VISIBLE);
        if (fabFolder != null) fabFolder.setVisibility(View.VISIBLE);
        updateToggleFab();

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(stripExtension(source.getName()));
            getSupportActionBar().setSubtitle(dragMode ? "拖动模式" : null);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeAsUpIndicator(R.drawable.ic_home);
        }
        invalidateOptionsMenu();
        recyclerView.scrollToPosition(0);
        showListAfterRefresh();
    }

    private void exitCard() {
        cardListMode = false;
        if (cardFromEditor) {
            cardFromEditor = false;
            finish();
            return;
        }
        // 一层层往回退，而不是一下跳回目录
        if (cardStack.size() > 1) {
            cardStack.pop();
            showCards();
            return;
        }
        mode = MODE_BROWSE;
        cardStack.clear();
        if (fab != null) fab.setVisibility(View.VISIBLE);
        if (fabFolder != null) fabFolder.setVisibility(View.VISIBLE);
        refreshCurrent();
    }

    /** 退出搜索结果，回到原来的目录 */
    private void exitSearch() {
        cardListMode = false;
        mode = MODE_BROWSE;
        if (fab != null) fab.setVisibility(View.VISIBLE);
        if (fabFolder != null) fabFolder.setVisibility(View.VISIBLE);
        refreshCurrent();
    }

    private String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** 处理返回：记忆卡退出，浏览态回上级目录。返回 true 表示已消费 */
    private boolean handleInternalBack() {
        if (mode == MODE_CARD) {
            exitCard();
            return true;
        }
        if (mode == MODE_SEARCH) {
            exitSearch();
            return true;
        }
        // 镜像里：逐级往上，到 中转站 再退回正式根目录
        if (mirrorMode) {
            if (currentDir != null && rootDir != null && !currentDir.equals(rootDir)) {
                goUp();
                return true;
            }
            exitMirror();
            return true;
        }
        if (currentDir != null && rootDir != null && !currentDir.equals(rootDir)) {
            goUp();
            return true;
        }
        return false;
    }

    /** 从设置进镜像目录：和平时一样浏览，只是上界是 中转站 */
    private void openMirrorBrowse() {
        if (baseDir == null) {
            Toast.makeText(this, "记忆卡还没准备好", Toast.LENGTH_SHORT).show();
            return;
        }
        File mirror = MirrorStore.root(this);
        if (!mirror.exists()) {
            Toast.makeText(this, "镜像目录还是空的，先在「镜像同步」里备份一次", Toast.LENGTH_SHORT).show();
            return;
        }
        showFilesBeforeMirror = showFiles;
        showFiles = true;      // 镜像里直接把文件也铺出来，方便核对
        mirrorMode = true;
        loadDir(mirror);
    }

    /** 退出镜像浏览，回到正式根目录 */
    private void exitMirror() {
        mirrorMode = false;
        showFiles = showFilesBeforeMirror;
        loadDir(baseDir);
    }

    // ================= 拖动排序 =================

    /**
     * 拖动自己接管：长按模块让它浮起来跟着手指走，松手后从当前位置直接滑到最近的格子。
     * 不再用 ItemTouchHelper，是因为它松手时总会先把视图拉回原来那一格，
     * 那一下就是“先退回原位、再跑到目标位置”的来源，我们没法拦。
     */
    private void setupDrag() {
        recyclerView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: {
                        if (!dragMode) return false;
                        lastRawX = e.getRawX();
                        lastRawY = e.getRawY();
                        downRawX = lastRawX;
                        downRawY = lastRawY;
                        View child = rv.findChildViewUnder(e.getX(), e.getY());
                        if (child == null) return false;
                        scheduleDragStart(child);
                        return false;
                    }
                    case MotionEvent.ACTION_MOVE:
                        lastRawX = e.getRawX();
                        lastRawY = e.getRawY();
                        if (dragging) return true;   // 接管后续事件，模块跟着手指走
                        if (dragPending && movedBeyondSlop()) cancelPendingDrag();
                        return false;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging) return true;
                        cancelPendingDrag();
                        return false;
                    default:
                        return false;
                }
            }

            @Override
            public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                if (!dragging) return;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_MOVE:
                        moveDragged(e.getRawX(), e.getRawY());
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        dropDragged();
                        break;
                    default:
                        break;
                }
            }
        });
    }

    /** 长按 320ms 才浮起来，之前移开手指就当作普通点击 */
    private void scheduleDragStart(View child) {
        cancelPendingDrag();
        final View v = child;
        dragPending = true;
        dragRunnable = () -> {
            dragRunnable = null;
            dragPending = false;
            int pos = recyclerView.getChildAdapterPosition(v);
            if (pos == RecyclerView.NO_POSITION || pos >= items.size()) return;
            dragging = true;
            dragChild = v;
            dragPos = pos;
            // 以此刻手指位置为基准，浮起来的一瞬间不会跳
            dragDownRawX = lastRawX;
            dragDownRawY = lastRawY;
            beginDragPreview();
            v.animate().cancel();
            v.setAlpha(0.92f);
            v.setScaleX(1.03f);
            v.setScaleY(1.03f);
            v.setElevation(dp(10));
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        };
        recyclerView.postDelayed(dragRunnable, 320);
    }

    private void cancelPendingDrag() {
        if (dragRunnable != null) {
            recyclerView.removeCallbacks(dragRunnable);
            dragRunnable = null;
        }
        dragPending = false;
    }

    private boolean movedBeyondSlop() {
        int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        return Math.abs(lastRawX - downRawX) > slop || Math.abs(lastRawY - downRawY) > slop;
    }

    private void moveDragged(float rawX, float rawY) {
        if (dragChild == null) return;
        lastRawX = rawX;
        lastRawY = rawY;
        // 手指贴到上下边缘，列表自己接着滚，滚了多少就补多少位移，下面那排空格一直够得着
        autoScrollY(rawY);
        dragChild.setTranslationX(rawX - dragDownRawX);
        dragChild.setTranslationY(rawY - dragDownRawY + dragScrollY);
        // 被拖模块整块的落点：按它自己的宽高分别算，且带滞回，不会在两格之间来回跳
        int[] cell = dragAnchorCell();
        if (cell != null) updateDragPreview(cell[0], cell[1]);
    }

    /** 手指进入上下边缘带就滚动列表；只有真的滚动了才计入位移补偿 */
    private void autoScrollY(float rawY) {
        if (recyclerView == null) return;
        int[] loc = new int[2];
        recyclerView.getLocationOnScreen(loc);
        int localY = (int) (rawY - loc[1]);
        int h = recyclerView.getHeight();
        if (h <= 0) return;
        int edge = dp(CELL_HEIGHT_DP);
        int step = dp(14);
        int dy = 0;
        if (localY > h - edge) dy = step;
        else if (localY < edge) dy = -step;
        if (dy == 0) return;
        int before = recyclerView.computeVerticalScrollOffset();
        recyclerView.scrollBy(0, dy);
        int after = recyclerView.computeVerticalScrollOffset();
        dragScrollY += after - before;
    }

    /** 落点最多到最后一排空格：这一排填进模块之后，下一次排布会再长出一排 */
    private int dragRowLimit() {
        int max = 0;
        for (int i = 0; i < placedCells.size(); i++) {
            Rect r = placedCells.get(i);
            if (r == null) continue;
            max = Math.max(max, r.bottom);
        }
        // 被拖的要是正好是最下面那一块，也得留出至少一行的余地，能继续往下拖一格
        Rect own = (dragPos >= 0 && dragPos < placedCells.size()) ? placedCells.get(dragPos) : null;
        if (own != null) max = Math.max(max, own.top + 1);
        return max;
    }

    /**
     * 被拖模块整块左上角落在哪一格：以它原来那一格为基准，看手指走了几格来推算，
     * 纯数据推算，不读视图坐标 —— 所以列表滚了多远、上方盖住多少模块，都不会让落点偏移。
     * 再加滞回：手指没挪出当前锚点七成的范围就不换目标，大模块混排时才不会抖。
     */
    private int[] dragAnchorCell() {
        if (recyclerView == null) return null;
        if (dragPos < 0 || dragPos >= items.size()) return null;
        if (dragStartCol < 0 || dragStartRow < 0) return null;
        int width = recyclerView.getWidth()
                - recyclerView.getPaddingLeft() - recyclerView.getPaddingRight();
        if (width <= 0) return null;
        int colW = Math.max(1, width / COLUMNS);
        int cellH = Math.max(1, dp(CELL_HEIGHT_DP));

        int[] span = ModuleGrid.span(ModuleGrid.sizeCode(prefs, items.get(dragPos)));
        int maxCol = Math.max(0, COLUMNS - span[0]);
        float stick = dragBigModule(span) ? 0.72f : 0.5f;

        float stepsX = (lastRawX - dragDownRawX) / colW;
        float stepsY = (lastRawY - dragDownRawY + dragScrollY) / cellH;

        int col = dragStartCol + Math.round(stepsX);
        int row = dragStartRow + Math.round(stepsY);

        if (dragAnchorCol >= 0 && Math.abs(stepsX - (dragAnchorCol - dragStartCol)) < stick) {
            col = dragAnchorCol;
        }
        if (dragAnchorRow >= 0 && Math.abs(stepsY - (dragAnchorRow - dragStartRow)) < stick) {
            row = dragAnchorRow;
        }

        col = Math.max(0, Math.min(col, maxCol));
        row = Math.max(0, Math.min(row, dragRowLimit()));
        dragAnchorCol = col;
        dragAnchorRow = row;
        return new int[]{col, row};
    }

    /** 占的格子多于一个就算大模块：落点判断和滞回都按整块来 */
    private boolean dragBigModule(int[] span) {
        return span == null || span[0] * span[1] > 1;
    }

    /** 拖起来那一刻：先照原样存一份，一个格子都不重排 */
    private void beginDragPreview() {
        dragPreviewChanged = false;
        dragScrollY = 0;
        dragTargetIndex = dragPos;
        dragPreviewOrder.clear();
        dragPreviewOrder.addAll(items);
        dragPreviewCells.clear();
        dragPreviewCells.addAll(placedCells);
        Rect own = (dragPos >= 0 && dragPos < placedCells.size()) ? placedCells.get(dragPos) : null;
        dragStartCol = own == null ? -1 : own.left;
        dragStartRow = own == null ? -1 : own.top;
        dragAnchorCol = dragStartCol;
        dragAnchorRow = dragStartRow;
    }

    /**
     * 手指移到 (col,row)：
     * 空格能满足就直接占这一格，别的模块一个都不动；
     * 压到别的模块就顺移 —— 整页按阅读顺序排成一串，被拖的插到那一项的位置，
     * 中间那些依次让一格，往上往下同一套算法，空格不参与也不动。
     */
    private void updateDragPreview(int col, int row) {
        if (dragPos < 0 || dragPos >= items.size()) return;
        File dragged = items.get(dragPos);
        int[] s = ModuleGrid.span(ModuleGrid.sizeCode(prefs, dragged));
        int c = Math.max(0, Math.min(col, COLUMNS - s[0]));
        int r = Math.max(0, row);
        Rect target = new Rect(c, r, c + s[0], r + s[1]);

        List<Rect> cells = new ArrayList<>(placedCells);
        cells.set(dragPos, target);

        // 纵向两个横向换位：只换这一列这两行里的模块，别的区域一格不碰
        List<Rect> swapped = swapVerticalTwo(dragPos, target);
        if (swapped != null) {
            applyPreview(swapped);
            return;
        }

        // 被这块格子压到的所有模块（多格模块按它整块算，占到的每一格都要查）
        List<Integer> hits = new ArrayList<>();
        int insertAt = -1;
        for (int i = 0; i < placedCells.size(); i++) {
            if (i == dragPos) continue;
            Rect o = placedCells.get(i);
            if (o == null) continue;
            if (target.left < o.right && target.right > o.left
                    && target.top < o.bottom && target.bottom > o.top) {
                hits.add(i);
                // 手指真正压住的那一块当插入点
                if (insertAt < 0 && col >= o.left && col < o.right && row >= o.top && row < o.bottom) {
                    insertAt = i;
                }
            }
        }
        if (hits.isEmpty()) {
            applyPreview(cells);
            return;
        }
        // 拖的是大模块，或者压到的是大模块：整页按整行分档重排
        boolean bigHit = false;
        for (int i : hits) {
            if (!isSmallModule(i)) {
                bigHit = true;
                break;
            }
        }
        if (s[0] * s[1] > 1 || bigHit) {
            applyPreview(bandReflow(dragPos, target));
            return;
        }
        // 小模块压小模块：只在同样的小模块之间顺移
        applyPreview(reflow(dragPos, target, hits));
    }

    /**
     * 纵向两个往左／往右挪一格时用的局部换位：只处理“自己这两行 + 隔壁那一列”里的模块，
     * 对面是另一个纵向两个，或者上下各一个小模块，就把它们挪到自己原来那一列，其余区域一概不动。
     * 对面是横向的模块（塞不进一列）或者纵向挪得超过一格，就返回 null，交给整行重排。
     */
    private List<Rect> swapVerticalTwo(int dragPos, Rect target) {
        Rect own = placedCells.get(dragPos);
        if (own == null) return null;
        int[] sp = ModuleGrid.span(ModuleGrid.sizeCode(prefs, items.get(dragPos)));
        boolean selfVertical = sp[0] == 1 && sp[1] == 2;
        boolean selfSmall = sp[0] == 1 && sp[1] == 1;
        if (!selfVertical && !selfSmall) return null;
        if (target.left == own.left) return null;
        if (Math.abs(target.top - own.top) > 1) return null;

        int oldCol = own.left;
        int newCol = oldCol == 0 ? 1 : 0;
        List<Rect> out = new ArrayList<>(placedCells);

        if (selfSmall) {
            // 小模块横着压住隔壁的纵向两个：两块换列，行不动
            int vert = -1;
            for (int i = 0; i < placedCells.size(); i++) {
                if (i == dragPos) continue;
                Rect r = placedCells.get(i);
                if (r == null) continue;
                if (r.left != newCol) continue;
                int[] os = ModuleGrid.span(ModuleGrid.sizeCode(prefs, items.get(i)));
                if (os[0] != 1 || os[1] != 2) continue;
                // 只在这块真的压住它时才换位；落在它正上方那格空格里就只是填空格，谁都不动
                if (target.top >= r.bottom || target.bottom <= r.top) continue;
                vert = i;
                break;
            }
            if (vert < 0) return null;
            Rect v = placedCells.get(vert);
            out.set(dragPos, new Rect(newCol, own.top, newCol + 1, own.top + 1));
            out.set(vert, new Rect(oldCol, v.top, oldCol + 1, v.top + 2));
            // 纵向模块原来旁边的小模块被占了位，让它挪到对面同一行
            for (int i = 0; i < placedCells.size(); i++) {
                if (i == dragPos || i == vert) continue;
                Rect r = placedCells.get(i);
                if (r == null) continue;
                Rect nv = out.get(vert);
                boolean conflict = r.left < nv.right && r.right > nv.left
                        && r.top < nv.bottom && r.bottom > nv.top;
                if (!conflict) continue;
                int[] os = ModuleGrid.span(ModuleGrid.sizeCode(prefs, items.get(i)));
                if (os[0] != 1) return null;
                Rect cand = new Rect(newCol, r.top, newCol + 1, r.top + os[1]);
                if (!cellFree(out, cand, i, dragPos, vert)) return null;
                out.set(i, cand);
            }
            return validCells(out) ? out : null;
        }

        int top = own.top;
        out.set(dragPos, new Rect(newCol, top, newCol + 1, top + 2));
        for (int i = 0; i < placedCells.size(); i++) {
            if (i == dragPos) continue;
            Rect r = placedCells.get(i);
            if (r == null) continue;
            boolean inZone = r.left < newCol + 1 && r.right > newCol
                    && r.top < top + 2 && r.bottom > top;
            if (!inZone) continue;
            int[] os = ModuleGrid.span(ModuleGrid.sizeCode(prefs, items.get(i)));
            if (os[0] != 1) return null;    // 横向模块塞不进一列
            int row = Math.max(top, Math.min(r.top, top + 2 - os[1]));
            out.set(i, new Rect(oldCol, row, oldCol + 1, row + os[1]));
        }
        return validCells(out) ? out : null;
    }

    /** 这块格子放下去会不会压到别人（self 和 1、2 是本次刚改过的，跳过） */
    private boolean cellFree(List<Rect> cells, Rect cand, int self, int skipA, int skipB) {
        for (int i = 0; i < cells.size(); i++) {
            if (i == self || i == skipA || i == skipB) continue;
            Rect o = cells.get(i);
            if (o == null) continue;
            if (cand.left < o.right && cand.right > o.left
                    && cand.top < o.bottom && cand.bottom > o.top) return false;
        }
        return true;
    }

    /**
     * 整行重排：整页先按“档”分好 —— 纵向范围连在一起的模块算一档：
     * 同一行并排的两个小模块是一档一行；一个纵向两个和它旁边的模块也是一档（整块按两行算），
     * 横向两个一行、四个两行、六个三行。一行里只有一个小模块、旁边空着，也照样算一整行。
     * 换档判定按“被拖这一档拿掉之后其余各档回填到哪儿”来算，所以往上往下是同一套、都跟手。
     * 最后从最上面那一行开始一档一档紧挨着排，空缺整行回填。
     */
    private List<Rect> bandReflow(int dragPos, Rect target) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < placedCells.size(); i++) {
            if (placedCells.get(i) != null) order.add(i);
        }
        order.sort((a, b) -> {
            Rect ra = placedCells.get(a);
            Rect rb = placedCells.get(b);
            if (ra.top != rb.top) return Integer.compare(ra.top, rb.top);
            return Integer.compare(ra.left, rb.left);
        });

        // 分档：纵向有重叠的都算同一档（并排的两个小模块、纵向两个和它旁边的模块）
        List<List<Integer>> blocks = new ArrayList<>();
        List<Integer> cur = null;
        int curBottom = -1;
        int startRow = Integer.MAX_VALUE;
        for (int i : order) {
            Rect r = placedCells.get(i);
            startRow = Math.min(startRow, r.top);
            if (cur != null && r.top < curBottom) {
                cur.add(i);
                curBottom = Math.max(curBottom, r.bottom);
            } else {
                cur = new ArrayList<>();
                cur.add(i);
                blocks.add(cur);
                curBottom = r.bottom;
            }
        }
        if (blocks.isEmpty() || startRow == Integer.MAX_VALUE) return null;

        // 被拖的那一档
        int bD = -1;
        for (int b = 0; b < blocks.size(); b++) {
            if (blocks.get(b).contains(dragPos)) {
                bD = b;
                break;
            }
        }
        if (bD < 0) return null;
        List<Integer> moving = blocks.remove(bD);

        // 其余各档回填后落在第几行（虚拟排一遍）
        int[] projTop = new int[blocks.size()];
        int[] projH = new int[blocks.size()];
        int rr = startRow;
        for (int b = 0; b < blocks.size(); b++) {
            projTop[b] = rr;
            projH[b] = Math.max(1, blockHeight(blocks.get(b)));
            rr += projH[b];
        }

        // 落点越过哪一档的中线，就插到它前面：往上往下同一套
        int bT = blocks.size();
        for (int b = 0; b < blocks.size(); b++) {
            if (target.top < projTop[b] + projH[b] / 2f) {
                bT = b;
                break;
            }
        }
        blocks.add(Math.max(0, Math.min(bT, blocks.size())), moving);

        // 从最上面那一行开始一档一档紧挨着排：空缺整行回填
        List<Rect> out = new ArrayList<>(placedCells);
        int row = startRow;
        for (List<Integer> blk : blocks) {
            row += placeBlock(blk, row, out);
        }
        return validCells(out) ? out : null;
    }

    /** 把一档里的模块摆到 fromRow 这一行起：各自还站在原来那一列，站不下就换列、再不成就往下错一行 */
    private int placeBlock(List<Integer> blk, int fromRow, List<Rect> out) {
        boolean[][] used = new boolean[16][COLUMNS];
        int height = 1;
        for (int i : blk) {
            int[] sp = ModuleGrid.span(ModuleGrid.sizeCode(prefs, items.get(i)));
            Rect old = placedCells.get(i);
            int prefer = sp[0] >= COLUMNS ? 0 : Math.max(0, Math.min(old.left, COLUMNS - sp[0]));
            int rel = -1;
            int col = 0;
            for (int r = 0; r + sp[1] <= used.length && rel < 0; r++) {
                for (int k = 0; k < COLUMNS; k++) {
                    int cc = k == 0 ? prefer : (prefer == 0 ? COLUMNS - sp[0] : 0);
                    if (cc + sp[0] > COLUMNS) continue;
                    if (!fitsCells(used, r, cc, sp[0], sp[1])) continue;
                    rel = r;
                    col = cc;
                    break;
                }
            }
            if (rel < 0) return height;
            for (int r = rel; r < rel + sp[1]; r++) {
                for (int c = col; c < col + sp[0]; c++) used[r][c] = true;
            }
            out.set(i, new Rect(col, fromRow + rel, col + sp[0], fromRow + rel + sp[1]));
            height = Math.max(height, rel + sp[1]);
        }
        return height;
    }

    private boolean fitsCells(boolean[][] used, int row, int col, int w, int h) {
        for (int r = row; r < row + h; r++) {
            for (int c = col; c < col + w; c++) {
                if (used[r][c]) return false;
            }
        }
        return true;
    }

    private int blockHeight(List<Integer> blk) {
        int h = 0;
        for (int i : blk) {
            int[] sp = ModuleGrid.span(ModuleGrid.sizeCode(prefs, items.get(i)));
            h = Math.max(h, sp[1]);
        }
        return Math.max(1, h);
    }

    private boolean isSmallModule(int i) {
        int[] sp = ModuleGrid.span(ModuleGrid.sizeCode(prefs, items.get(i)));
        return sp[0] == 1 && sp[1] == 1;
    }

    /**
     * 顺移：整页所有模块一起算，包括已经滚到屏幕上方看不见的那些。
     * 落点之前的模块按各自占的格子原样占住（它们占了哪些格全部计入），
     * 被拖的就落在落点上，排在它后面的模块从落点这一行开始依次往下让位，
     * 所以既不会压到屏幕外的模块，也不会往上填空、跑到页首。
     */
    private List<Rect> reflow(int dragPos, Rect target, List<Integer> hits) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < placedCells.size(); i++) {
            if (placedCells.get(i) != null) order.add(i);
        }
        order.sort((a, b) -> {
            Rect ra = placedCells.get(a);
            Rect rb = placedCells.get(b);
            if (ra.top != rb.top) return Integer.compare(ra.top, rb.top);
            return Integer.compare(ra.left, rb.left);
        });

        int iD = order.indexOf(dragPos);
        // 被压到的模块里按阅读顺序最靠前的那个，就是被拖模块要插进去的位置
        int insertIdx = Integer.MAX_VALUE;
        for (int i : hits) {
            int k = order.indexOf(i);
            if (k >= 0) insertIdx = Math.min(insertIdx, k);
        }
        if (iD < 0 || insertIdx == Integer.MAX_VALUE) return null;

        List<Integer> seq = new ArrayList<>(order);
        seq.remove(Integer.valueOf(dragPos));
        int pos = Math.max(0, Math.min(insertIdx, seq.size()));
        seq.add(pos, dragPos);

        // 受影响的区段：新旧位置之间 + 所有被压到的模块，段外的模块一格都不动
        int lo = Math.min(iD, pos);
        int hi = Math.max(iD, pos);
        for (int i : hits) {
            int k = order.indexOf(i);
            if (k >= 0) {
                lo = Math.min(lo, k);
                hi = Math.max(hi, k);
            }
        }
        Set<Integer> group = new HashSet<>(order.subList(lo, hi + 1));

        List<Rect> slots = new ArrayList<>();
        int top = Integer.MAX_VALUE;
        for (int i : order.subList(lo, hi + 1)) {
            Rect r = placedCells.get(i);
            if (r == null) continue;
            slots.add(new Rect(r));
            top = Math.min(top, r.top);
        }
        if (slots.isEmpty()) return null;
        slots.sort((a, b) -> {
            if (a.top != b.top) return Integer.compare(a.top, b.top);
            return Integer.compare(a.left, b.left);
        });

        Set<Integer> used = new HashSet<>();
        for (int i = 0; i < placedCells.size(); i++) {
            if (group.contains(i)) continue;
            markCells(used, placedCells.get(i));
        }

        // 段内按新顺序各占一档：先挑同样大小的格子，其次挑装得下的，实在没有才往下找空位
        List<Rect> out = new ArrayList<>(placedCells);
        boolean[] taken = new boolean[slots.size()];
        for (int k = 0; k < seq.size(); k++) {
            int i = seq.get(k);
            if (!group.contains(i)) continue;
            Rect old = placedCells.get(i);
            if (old == null) continue;
            int w = old.width();
            int h = old.height();
            int chosen = -1;
            for (int t = 0; t < slots.size(); t++) {
                if (taken[t]) continue;
                Rect s = slots.get(t);
                if (s.width() == w && s.height() == h) {
                    chosen = t;
                    break;
                }
            }
            if (chosen < 0) {
                for (int t = 0; t < slots.size(); t++) {
                    if (taken[t]) continue;
                    Rect s = slots.get(t);
                    if (s.width() >= w && s.height() >= h) {
                        chosen = t;
                        break;
                    }
                }
            }
            Rect cell;
            if (chosen >= 0) {
                taken[chosen] = true;
                Rect s = slots.get(chosen);
                cell = new Rect(s.left, s.top, s.left + w, s.top + h);
            } else {
                cell = firstFreeSlot(used, w, h, top);
                if (cell == null) return null;
            }
            markCells(used, cell);
            out.set(i, cell);
        }
        return validCells(out) ? out : null;
    }

    private void markCells(Set<Integer> used, Rect r) {
        if (r == null) return;
        for (int row = r.top; row < r.bottom; row++) {
            for (int col = r.left; col < r.right; col++) used.add(row * COLUMNS + col);
        }
    }

    private Rect firstFreeSlot(Set<Integer> used, int w, int h, int fromRow) {
        int start = Math.max(0, fromRow);
        int limit = start + placedCells.size() * 3 + 24;
        for (int row = start; row <= limit; row++) {
            for (int col = 0; col + w <= COLUMNS; col++) {
                boolean free = true;
                for (int r = row; r < row + h && free; r++) {
                    for (int c = col; c < col + w; c++) {
                        if (used.contains(r * COLUMNS + c)) {
                            free = false;
                            break;
                        }
                    }
                }
                if (free) return new Rect(col, row, col + w, row + h);
            }
        }
        return null;
    }


    private void applyPreview(List<Rect> cells) {
        if (cells == null || !validCells(cells)) return;
        if (sameCells(cells, dragPreviewCells)) return;
        dragPreviewChanged = true;
        dragPreviewOrder.clear();
        dragPreviewOrder.addAll(items);
        dragPreviewCells.clear();
        dragPreviewCells.addAll(cells);
        animateOthersToPreview();
    }

    /** 所有格子都在列范围内、互相不压 */
    private boolean validCells(List<Rect> cells) {
        for (int i = 0; i < cells.size(); i++) {
            Rect a = cells.get(i);
            if (a == null) continue;
            if (a.left < 0 || a.top < 0 || a.right > COLUMNS || a.bottom <= a.top) return false;
            for (int j = i + 1; j < cells.size(); j++) {
                Rect b = cells.get(j);
                if (b == null) continue;
                if (a.left < b.right && a.right > b.left
                        && a.top < b.bottom && a.bottom > b.top) return false;
            }
        }
        return true;
    }

    private boolean sameCells(List<Rect> a, List<Rect> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Rect x = a.get(i);
            Rect y = b.get(i);
            if (x == null && y == null) continue;
            if (x == null || y == null) return false;
            if (!x.equals(y)) return false;
        }
        return true;
    }

    private boolean sameFiles(List<File> a, List<File> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).equals(b.get(i))) return false;
        }
        return true;
    }

    /** 除被拖那个之外，所有模块滑到新格子上 */
    private void animateOthersToPreview() {
        if (recyclerView == null) return;
        for (int p = 0; p < items.size(); p++) {
            if (p == dragPos) continue;
            RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(p);
            if (vh == null) continue;
            View cv = vh.itemView;
            Rect from = placedCells.get(p);
            Rect to = p < dragPreviewCells.size() ? dragPreviewCells.get(p) : null;
            if (from == null || to == null) continue;
            int[] a = cellTopLeftPx(from.left, from.top);
            int[] b = cellTopLeftPx(to.left, to.top);
            cv.animate().cancel();
            if (a[0] == b[0] && a[1] == b[1]) {
                cv.setTranslationX(0f);
                cv.setTranslationY(0f);
                continue;
            }
            cv.animate().translationX(b[0] - a[0]).translationY(b[1] - a[1])
                    .setDuration(110).start();
        }
    }

    /** 松手：按预览定下的格子一次写死，先排好新位置再清临时位移，中间不跨帧就不会闪 */
    private void dropDragged() {
        final View v = dragChild;
        dragChild = null;
        boolean ready = dragPreviewChanged
                && dragTargetIndex >= 0
                && dragPreviewOrder.size() == items.size()
                && dragPreviewCells.size() == items.size();
        dragging = false;

        // 动画先停住，免得和接下来的落位抢同一个 translation
        if (v != null) v.animate().cancel();
        if (recyclerView != null) {
            for (int p = 0; p < items.size(); p++) {
                RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(p);
                if (vh != null) vh.itemView.animate().cancel();
            }
        }

        if (ready) {
            if (!sameFiles(items, dragPreviewOrder)) {
                items.clear();
                items.addAll(dragPreviewOrder);
            }
            ModuleGrid.commit(prefs, items, dragPreviewCells);
        }
        dragPos = -1;
        dragTargetIndex = -1;
        dragPreviewChanged = false;
        dragAnchorCol = -1;
        dragAnchorRow = -1;

        // 顺序：先把视图排到新位置，再把位移清零，这两步不跨帧，屏幕上就没那一闪
        computePlacement();
        layoutNow();
        if (recyclerView != null) {
            for (int p = 0; p < items.size(); p++) {
                RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(p);
                if (vh == null) continue;
                View cv = vh.itemView;
                cv.setTranslationX(0f);
                cv.setTranslationY(0f);
            }
        }
        resetDragVisual(v);
        persistCurrentOrder();
    }

    private void resetDragVisual(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setTranslationX(0f);
        v.setTranslationY(0f);
        dragScrollY = 0;
        v.setAlpha(1f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setElevation(0f);
    }

    /** 某个格子左上角在 RecyclerView 里的像素位置，和 getLeft/getTop 同一套坐标 */
    private int[] cellTopLeftPx(int col, int row) {
        int padL = recyclerView.getPaddingLeft();
        int padT = recyclerView.getPaddingTop();
        int width = recyclerView.getWidth() - padL - recyclerView.getPaddingRight();
        int colW = Math.max(1, width / COLUMNS);
        int cellH = Math.max(1, dp(CELL_HEIGHT_DP));
        int scroll = 0;
        RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (lm instanceof TileLayoutManager) scroll = ((TileLayoutManager) lm).scrollOffset();
        return new int[]{padL + col * colW, padT + contentShift() + row * cellH - scroll};
    }

    /** 马上重排一遍：requestLayout 默认要等下一帧，那一帧就是“先弹回原位”的来源 */
    private void layoutNow() {
        if (recyclerView == null) return;
        int w = recyclerView.getWidth();
        int h = recyclerView.getHeight();
        if (w <= 0 || h <= 0) {
            recyclerView.requestLayout();
            return;
        }
        recyclerView.requestLayout();
        recyclerView.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        recyclerView.layout(recyclerView.getLeft(), recyclerView.getTop(),
                recyclerView.getRight(), recyclerView.getBottom());
    }

    /** 布局器把内容整体下压的那一段，算格子时要扣掉 */
    private int contentShift() {
        RecyclerView.LayoutManager lm = recyclerView == null ? null : recyclerView.getLayoutManager();
        if (lm instanceof TileLayoutManager) return ((TileLayoutManager) lm).contentTopShift();
        return 0;
    }

    /**
     * 视图现在压在哪个格子上：用出现视觉位置（含位移）折算，四舍五入到最近的格子，
     * 再按模块自己占几列几行夹回可放的范围。
     */
    private int[] cellUnderView(View v) {
        if (v == null || recyclerView == null) return null;
        int padL = recyclerView.getPaddingLeft();
        int padT = recyclerView.getPaddingTop();
        int width = recyclerView.getWidth() - padL - recyclerView.getPaddingRight();
        if (width <= 0) return null;
        int colW = Math.max(1, width / COLUMNS);
        int cellH = Math.max(1, dp(CELL_HEIGHT_DP));
        float x = v.getLeft() + v.getTranslationX() - padL;
        float y = v.getTop() + v.getTranslationY() - padT - contentShift();
        int col = Math.round(x / colW);
        int row = Math.round(y / cellH);
        int spanW = 1;
        int index = recyclerView.getChildAdapterPosition(v);
        if (index >= 0 && index < placedCells.size()) {
            Rect cell = placedCells.get(index);
            if (cell != null) spanW = Math.max(1, cell.width());
        }
        col = Math.max(0, Math.min(col, COLUMNS - spanW));
        row = Math.max(0, row);
        return new int[]{col, row};
    }

    /** 把当前列表顺序落到当前模式该写的那一套数据里 */
    private void persistCurrentOrder() {
        if (mode == MODE_BROWSE) {
            saveOrder(currentDir, showFiles);
        } else if (mode == MODE_CARD) {
            saveCardOrder();
        }
    }

    /**
     * 浏览态顺序：默认态（隐藏/显现混合）和全展开态各存一套，互不干扰。
     */
    private void saveOrder(File dir, boolean allVisible) {
        if (dir == null) return;
        JSONArray arr = new JSONArray();
        List<String> saved = new ArrayList<>();
        for (File f : items) {
            arr.put(f.getName());
            saved.add(f.getName());
        }
        // 当前没显示（被收起或被标记隐藏）的也要记位置，否则再出现时顺序全丢
        File[] all = dir.listFiles();
        if (all != null) {
            for (File f : all) {
                if (f.getName().startsWith(".")) continue;
                if (!saved.contains(f.getName())) {
                    arr.put(f.getName());
                    saved.add(f.getName());
                }
            }
        }
        String key = (allVisible ? ORDER_ALL_PREFIX : ORDER_PREFIX) + keyOf(dir);
        prefs.edit().putString(key, arr.toString()).apply();
    }

    /** 记忆卡的顺序按来源文件记事，同一条记忆卡下次打开沿用（第三套数据） */
    private void saveCardOrder() {
        File source = cardStack.peek();
        if (source == null) return;
        JSONArray arr = new JSONArray();
        for (File f : items) {
            arr.put(f.getName());
        }
        prefs.edit().putString(CARD_ORDER_PREFIX + keyOf(source), arr.toString()).apply();
    }

    private List<String> readOrder(File dir, boolean allVisible) {
        List<String> list = new ArrayList<>();
        if (dir == null) return list;
        String s = prefs.getString((allVisible ? ORDER_ALL_PREFIX : ORDER_PREFIX) + keyOf(dir), null);
        if (s == null) return list;
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                list.add(arr.optString(i));
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    /** 记忆卡顺序：先读自己的那套，没有就回退到旧版存在 order: 里的记录 */
    private List<String> readCardOrder(File source) {
        if (source == null) return new ArrayList<>();
        List<String> list = readJsonList(CARD_ORDER_PREFIX + keyOf(source));
        if (list.isEmpty()) list = readJsonList(ORDER_PREFIX + keyOf(source));
        return list;
    }

    private List<String> readJsonList(String key) {
        List<String> list = new ArrayList<>();
        String s = prefs.getString(key, null);
        if (s == null) return list;
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) list.add(arr.optString(i));
        } catch (JSONException ignored) {
        }
        return list;
    }

    // ================= 新建 =================

    /** 新建 md 直接进编辑页：正文有内容才会真正建文件 */
    private void promptCreateMarkdown() {
        if (currentDir == null) return;
        // 新建的文件自带「显现」标记，不需要再切到展开模式
        Intent i = new Intent(this, EditorActivity.class);
        i.putExtra(EditorActivity.EXTRA_DIR, currentDir.getAbsolutePath());
        startActivity(i);
    }

    private void promptCreateFolder() {
        if (currentDir == null) return;
        View view = getLayoutInflater().inflate(R.layout.dialog_new_folder, null);
        EditText etName = view.findViewById(R.id.et_folder_name);
        TextView btnOk = view.findViewById(R.id.btn_folder_ok);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();
        // 圆角靠窗口背景，系统默认的底是方的
        Window dw = dialog.getWindow();
        if (dw != null) dw.setBackgroundDrawableResource(R.drawable.bg_dialog);

        dialog.setOnShowListener(d -> {
            etName.requestFocus();
            Window w = dialog.getWindow();
            if (w != null) {
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
            btnOk.setOnClickListener(v -> createFolderNamed(etName, dialog));
        });
        // 返回键：框里有字就直接用这个字建文件夹，没字就静默关掉，不弹提示
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() != KeyEvent.ACTION_UP) return true;
            if (RenameHelper.cleanName(etName.getText().toString()).isEmpty()) {
                dialog.dismiss();
                return true;
            }
            createFolderNamed(etName, dialog);
            return true;
        });
        dialog.show();
    }

    /** 用输入框里的文字建文件夹；建成了返回 true（返回键也走这里） */
    private boolean createFolderNamed(EditText etName, AlertDialog dialog) {
        String name = RenameHelper.cleanName(etName.getText().toString());
        if (name.isEmpty()) {
            Toast.makeText(this, "请输入文件夹名称", Toast.LENGTH_SHORT).show();
            return false;
        }
        // 整个 记忆卡 里主体名不能重复，重了就自动加 (2)(3)
        String full = RenameHelper.uniqueName(scopeRoot(currentDir), name, "", null);
        File f = new File(currentDir, full);
        boolean made = f.mkdirs();
        // 建完立刻回读一次磁盘，别只信返回值：失败要说清楚建的是哪条路径
        if (!made && !f.isDirectory()) {
            new AlertDialog.Builder(this)
                    .setTitle("创建失败")
                    .setMessage("没有建成：\n" + f.getAbsolutePath()
                            + "\n\n常见原因：名称里带 / \\ : * ? \" < > |，或者存储权限被系统收回了。")
                    .setPositiveButton("知道了", null)
                    .show();
            return false;
        }
        rememberBirthColors(f);
        markVisible(this, f);   // 新建的文件夹同样是显现
        MirrorStore.sync(this, f);   // 新建的文件夹立刻进镜像
        showFiles = false;
        dialog.dismiss();
        refreshCurrent();
        return true;
    }

    private void promptInput(String title, String hint, Consumer<String> onConfirm) {
        promptInput(title, hint, null, onConfirm);
    }

    private void promptInput(String title, String hint, String initial, Consumer<String> onConfirm) {
        EditText et = new EditText(this);
        et.setHint(hint);
        // 和新文件夹对话框一样留 12 行，名字长也能一眼看全
        et.setSingleLine(false);
        et.setMinLines(12);
        et.setMaxLines(12);
        et.setGravity(Gravity.TOP | Gravity.START);
        InputFont.apply(this, et);   // 跟随设置里的「输入文字风格」
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (initial != null) {
            et.setText(initial);
            et.setSelection(initial.length());
        }

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(et);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(container)
                .setPositiveButton("确定", null)
                .setNegativeButton("取消", (d, w) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = et.getText().toString().trim();
                    if (TextUtils.isEmpty(name)) {
                        Toast.makeText(this, "名称不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (name.contains("/") || name.contains("\\") || name.contains(":")) {
                        Toast.makeText(this, "名称不能包含 / \\ : 等字符", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    dialog.dismiss();
                    onConfirm.accept(name);
                }));
        dialog.show();
    }

    // ================= 搜索 =================

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        // 书本按钮已经挪到左下角，这里同步它的出现与图标
        updateToggleFab();
        return super.onPrepareOptionsMenu(menu);
    }

    /**
     * 左下角书本：浏览态只要有内容就出现，哪怕全是文件夹。
     * 只要还有标记隐藏的项，两种状态都用实心图标（点开确实还有东西显现出来）；
     * 全都标记为显现了，两种状态都换成挖空的同款，仍可切换显示模式，同时表示没有更多可显现。
     */
    private void updateToggleFab() {
        if (fabToggle == null) return;
        // 全都隐藏起来列表为空时，这个按钮更要留着，不然没地方把内容显现回来
        boolean showBook = mode == MODE_BROWSE && (!items.isEmpty() || hasHiddenItems);
        fabToggle.setVisibility(showBook ? View.VISIBLE : View.GONE);
        if (hasHiddenItems) {
            fabToggle.setImageResource(showFiles ? R.drawable.ic_book : R.drawable.ic_book_closed);
        } else {
            fabToggle.setImageResource(showFiles ? R.drawable.ic_book_hollow : R.drawable.ic_book_closed_hollow);
        }
        fabToggle.setContentDescription(showFiles ? "收起文件" : "显示文件");
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_search) {
            showSearchDialog();
            return true;
        }
        if (item.getItemId() == R.id.action_settings) {
            showSettingsDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showSearchDialog() {
        if (rootDir == null) {
            Toast.makeText(this, "目录未就绪", Toast.LENGTH_SHORT).show();
            return;
        }
        View view = getLayoutInflater().inflate(R.layout.dialog_search, null);
        EditText et = view.findViewById(R.id.et_search);
        InputFont.apply(this, et);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("搜索 " + (currentDir == null ? ROOT_NAME : relativeTitle(currentDir)))
                .setView(view)
                // 按钮栏从左到右依次是 neutral / negative / positive，
                // 所以「取消」放 neutral、「搜索+」放 negative，看起来才是 取消 | 搜索+ | 搜索
                .setPositiveButton("搜索", null)
                .setNegativeButton("搜索+", null)
                .setNeutralButton("取消", null)
                .create();

        dialog.setOnShowListener(d -> {
            Window w = dialog.getWindow();
            if (w != null) {
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
            et.requestFocus();
            // 有些机型弹窗刚显示时抢不到输入焦点，延后再补一次
            et.postDelayed(() -> {
                et.requestFocus();
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager)
                                getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }, 200);

            et.setOnEditorActionListener((v, actionId, event) -> {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                return true;
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String query = et.getText().toString().trim();
                if (TextUtils.isEmpty(query)) {
                    Toast.makeText(this, "请输入关键词", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                runSearch(query, false);
            });
            // 「搜索+」：连文件内容一起搜
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
                String query = et.getText().toString().trim();
                if (TextUtils.isEmpty(query)) {
                    Toast.makeText(this, "请输入关键词", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                runSearch(query, true);
            });
        });
        dialog.show();
    }

    /** 搜索：普通搜索只比名称，搜索+ 连文件内容一起查；范围是当前目录及其子文件夹 */
    private void runSearch(String keyword, boolean withContent) {
        if (rootDir == null) return;
        resetDragMode();   // 搜索结果页也退出拖动模式
        lastQuery = keyword;
        lastSearchWithContent = withContent;
        if (keyword.isEmpty()) return;
        String key = keyword.toLowerCase(Locale.getDefault());

        hideListForRefresh();
        File scope = currentDir == null ? rootDir : currentDir;
        List<File> folders = new ArrayList<>();
        List<File> files = new ArrayList<>();
        collectSearchHits(scope, key, withContent, folders, files, new java.util.HashSet<String>());

        if (folders.isEmpty() && files.isEmpty()) {
            Toast.makeText(this, "没有找到 " + keyword, Toast.LENGTH_SHORT).show();
            showListAfterRefresh();
            return;
        }

        items.clear();
        items.addAll(folders);
        items.addAll(files);
        mode = MODE_SEARCH;
        computePlacement();
        adapter.notifyDataSetChanged();
        applyGridHeight();

        emptyView.setVisibility(View.GONE);
        applyLongPressState();
        // 搜索结果里加号照常显示
        if (fab != null) fab.setVisibility(View.VISIBLE);
        if (fabFolder != null) fabFolder.setVisibility(View.VISIBLE);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle((withContent ? "搜索+：" : "搜索：") + keyword);
            getSupportActionBar().setSubtitle(items.size() + " 个结果");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeAsUpIndicator(R.drawable.ic_home);
        }
        invalidateOptionsMenu();
        recyclerView.scrollToPosition(0);
        showListAfterRefresh();
    }

    private void collectSearchHits(File dir, String key, boolean withContent,
                                   List<File> folders, List<File> files, java.util.Set<String> visited) {
        if (dir == null) return;
        if (folders.size() + files.size() >= 200) return;
        String self;
        try {
            self = dir.getCanonicalPath();
        } catch (IOException e) {
            self = dir.getAbsolutePath();
        }
        if (!visited.add(self)) return;   // 防止软链环，不限制层数
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.getName().startsWith(".")) continue;
            if (isMarkedHidden(f)) {   // 标记隐藏的不进搜索结果，连同里面的内容
                continue;
            }
            if (f.isDirectory()) {
                if (f.getName().toLowerCase(Locale.getDefault()).contains(key)) {
                    folders.add(f);
                }
                collectSearchHits(f, key, withContent, folders, files, visited);
            } else {
                boolean hit = f.getName().toLowerCase(Locale.getDefault()).contains(key);
                if (!hit && withContent && isTextFile(f.getName())) {
                    String text = readAllText(f);
                    hit = text != null && text.toLowerCase(Locale.getDefault()).contains(key);
                }
                if (hit) files.add(f);
            }
        }
    }

    private String readAllText(File f) {
        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(new java.io.FileInputStream(f),
                        java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = reader.read(buf)) != -1) {
                sb.append(buf, 0, n);
                if (sb.length() > 200000) break;
            }
            return sb.toString();
        } catch (IOException e) {
            return null;
        }
    }

    // ================= 返回 =================

    @Override
    public boolean onSupportNavigateUp() {
        goHome();
        return true;
    }

    /** 左上角房子：回到 记忆卡 文件夹 */
    private void goHome() {
        File target = baseDir;
        if (target == null || !target.exists()) target = rootDir;
        if (target == null) return;
        cardStack.clear();
        cardFromEditor = false;
        cardListMode = false;
        mode = MODE_BROWSE;
        if (fab != null) fab.setVisibility(View.VISIBLE);
        if (fabFolder != null) fabFolder.setVisibility(View.VISIBLE);
        loadDir(target);
    }

    private void goUp() {
        if (currentDir == null || rootDir == null) return;
        if (currentDir.equals(rootDir)) return;
        File parent = currentDir.getParentFile();
        if (parent != null && isInsideRoot(parent)) {
            loadDir(parent);
        }
    }
}
