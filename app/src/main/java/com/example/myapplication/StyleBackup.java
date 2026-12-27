package com.example.myapplication;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 风格数据的导出 / 导入，两种文件：
 * 软件风格备份.md —— 颜色设置、默认模板、全部色号、两套风格模板，放在 记忆卡 根目录；
 * 模块风格备份.md —— 某个文件夹里各模块的风格、大小、位置，放在那个文件夹自己里面。
 * 导出时色号与模板只增不减；导入时颜色设置、默认模板、模块风格直接覆盖。
 */
final class StyleBackup {

    static final String FILE_NAME = "软件风格备份.md";
    static final String MODULE_STEM = "模块风格备份";
    static final String MODULE_FILE_NAME = MODULE_STEM + ".md";

    private static final String HEAD_COLORS = "颜色设置";
    private static final String HEAD_DEFAULTS = "默认模板";
    private static final String HEAD_PALETTE = "色号";
    private static final String HEAD_FOLDER_TPL = "文件夹风格模板";
    private static final String HEAD_FILE_TPL = "文件风格模板";
    private static final String HEAD_MODULES = "模块数据";
    private static final String HEAD_ORDER = "默认顺序";
    private static final String HEAD_ORDER_ALL = "全部显现顺序";

    /** 一个风格模板：名称、模块底色、字色、字体、正文（文件夹模板正文为空） */
    static class Tpl {
        String name = "";
        int color;
        int textColor;
        int font;
        String content = "";
    }

    /** 页面里某个模块的风格、大小、位置；path 是它在所属文件夹里的文件名 */
    static class Module {
        String path = "";
        String name = "";
        int dir;
        int color;
        int textColor;
        int font;
        int bornBg;
        int bornFg;
        int bornFont;
        int legacyFont;
        int size;
        /** 1 标记隐藏、0 标记显现、-1 没记录（跟随默认规则） */
        int hide = -1;
        String pos = "";
        /** 这几个字段在文件里有没有：有才覆盖，没有就保持原样 */
        boolean hasSize;
        boolean hasHide;
        boolean hasPos;
    }

    private StyleBackup() {
    }

    static File backupFile(Context ctx) {
        return new File(MirrorStore.base(ctx), FILE_NAME);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static File tplRoot(Context ctx) {
        return new File(ctx.getFilesDir(), "模板");
    }

    private static File folderTplDir(Context ctx) {
        return new File(tplRoot(ctx), "文件夹");
    }

    private static File fileTplDir(Context ctx) {
        return new File(tplRoot(ctx), "文件");
    }

    // ================= 导出 =================

    /**
     * 把当前数据写进根目录那份 md：文件已有就先读出来，色号、模板按名字去重后并进去，
     * 颜色设置和默认模板用当前值替换。写完自动同步进镜像。
     */
    static File export(Context ctx) throws IOException {
        SharedPreferences sp = prefs(ctx);
        File out = backupFile(ctx);

        Map<String, String> oldColors = new LinkedHashMap<>();
        Map<String, String> oldDefaults = new LinkedHashMap<>();
        List<String[]> oldPalette = new ArrayList<>();      // {名称, 色号}
        List<Tpl> oldFolderTpl = new ArrayList<>();
        List<Tpl> oldFileTpl = new ArrayList<>();
        if (out.isFile()) {
            String old = read(out);
            putAll(oldColors, readMap(old, HEAD_COLORS));
            putAll(oldDefaults, readMap(old, HEAD_DEFAULTS));
            oldPalette.addAll(readPalette(old, HEAD_PALETTE));
            oldFolderTpl.addAll(readTpls(old, HEAD_FOLDER_TPL));
            oldFileTpl.addAll(readTpls(old, HEAD_FILE_TPL));
        }

        // 颜色设置：当前值（没设过的按默认色）直接覆盖
        Map<String, String> colors = new LinkedHashMap<>();
        colors.put(MainActivity.BG_COLOR_KEY, hex(sp.getInt(MainActivity.BG_COLOR_KEY, MainActivity.DEFAULT_BG)));
        colors.put(MainActivity.EDITOR_BG_KEY,
                hex(sp.getInt(MainActivity.EDITOR_BG_KEY, MainActivity.DEFAULT_EDITOR_BG)));
        colors.put(MainActivity.EDITOR_TEXT_KEY,
                hex(sp.getInt(MainActivity.EDITOR_TEXT_KEY, MainActivity.DEFAULT_EDITOR_TEXT)));
        colors.put(MainActivity.EDITOR_PANEL_KEY,
                hex(sp.getInt(MainActivity.EDITOR_PANEL_KEY, MainActivity.DEFAULT_EDITOR_PANEL)));

        // 默认模板：就是「应用模板」写进去的那一组默认配色
        Map<String, String> defaults = new LinkedHashMap<>();
        defaults.put(MainActivity.DEF_FOLDER_BG_KEY,
                hex(sp.getInt(MainActivity.DEF_FOLDER_BG_KEY, MainActivity.DEFAULT_FOLDER_BG)));
        defaults.put(MainActivity.DEF_FOLDER_FG_KEY,
                hex(sp.getInt(MainActivity.DEF_FOLDER_FG_KEY, MainActivity.DEFAULT_FOLDER_FG)));
        defaults.put(MainActivity.DEF_FOLDER_FONT_KEY,
                String.valueOf(NameFont.clamp(sp.getInt(MainActivity.DEF_FOLDER_FONT_KEY, 0))));
        defaults.put(MainActivity.DEF_FILE_BG_KEY,
                hex(sp.getInt(MainActivity.DEF_FILE_BG_KEY, MainActivity.DEFAULT_FILE_BG)));
        defaults.put(MainActivity.DEF_FILE_FG_KEY,
                hex(sp.getInt(MainActivity.DEF_FILE_FG_KEY, MainActivity.DEFAULT_FILE_FG)));
        defaults.put(MainActivity.DEF_FILE_FONT_KEY,
                String.valueOf(NameFont.clamp(sp.getInt(MainActivity.DEF_FILE_FONT_KEY, 0))));

        // 色号：当前这份在前，旧文件里没有的补在后面
        List<String[]> palette = new ArrayList<>();
        for (PaletteKit.PaletteColor c : PaletteKit.load(ctx)) {
            palette.add(new String[]{c.name, hex(c.value)});
        }
        for (String[] old : oldPalette) {
            if (!hasColor(palette, old[1])) palette.add(old);
        }

        // 两套模板：同样按名字去重，旧的补在后面
        List<Tpl> folderTpl = readTemplates(ctx, true);
        for (Tpl old : oldFolderTpl) {
            if (findTpl(folderTpl, old.name) == null) folderTpl.add(old);
        }
        List<Tpl> fileTpl = readTemplates(ctx, false);
        for (Tpl old : oldFileTpl) {
            if (findTpl(fileTpl, old.name) == null) fileTpl.add(old);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("# 吉记忆卡 软件风格备份\n\n");
        sb.append("最近导出：")
                .append(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()))
                .append("\n\n");
        sb.append("这份文件只记录风格数据。导入时颜色设置、默认模板直接覆盖，")
                .append("色号与风格模板只增不减；模块的风格、大小、位置另外存在各文件夹自己的")
                .append("「").append(MODULE_FILE_NAME).append("」里。\n\n");

        appendMap(sb, HEAD_COLORS, colors);
        appendMap(sb, HEAD_DEFAULTS, defaults);

        JSONArray pal = new JSONArray();
        try {
            for (String[] p : palette) {
                JSONObject o = new JSONObject();
                o.put("n", p[0]);
                o.put("v", p[1]);
                pal.put(o);
            }
        } catch (Exception ignored) {
        }
        appendJson(sb, HEAD_PALETTE, pal.toString());

        appendJson(sb, HEAD_FOLDER_TPL, tplsToJson(folderTpl));
        appendJson(sb, HEAD_FILE_TPL, tplsToJson(fileTpl));

        write(out, sb.toString());
        // 生成出来的备份文件默认标记显现，和文件夹一起显示
        MainActivity.markVisible(ctx, out);
        // 导出的这份就在 记忆卡 根目录里，顺手同步进镜像
        MirrorStore.sync(ctx, out);
        return out;
    }

    private static void putAll(Map<String, String> dst, Map<String, String> src) {
        if (src != null) dst.putAll(src);
    }

    private static boolean hasColor(List<String[]> list, String value) {
        for (String[] p : list) {
            if (p[1].equalsIgnoreCase(value)) return true;
        }
        return false;
    }

    private static Tpl findTpl(List<Tpl> list, String name) {
        String key = normName(name);
        for (Tpl t : list) {
            if (normName(t.name).equals(key)) return t;
        }
        return null;
    }

    private static String tplsToJson(List<Tpl> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Tpl t : list) {
                JSONObject o = new JSONObject();
                o.put("name", t.name);
                o.put("color", t.color == 0 ? "" : hex(t.color));
                o.put("textcolor", t.textColor == 0 ? "" : hex(t.textColor));
                o.put("font", t.font);
                o.put("content", t.content == null ? "" : t.content);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        return arr.toString();
    }

    private static void appendMap(StringBuilder sb, String head, Map<String, String> map) {
        JSONObject o = new JSONObject();
        try {
            for (Map.Entry<String, String> e : map.entrySet()) {
                o.put(e.getKey(), e.getValue());
            }
        } catch (Exception ignored) {
        }
        appendJson(sb, head, o.toString());
    }

    private static void appendJson(StringBuilder sb, String head, String json) {
        sb.append("## ").append(head).append("\n\n");
        sb.append("```json\n").append(json).append("\n```\n\n");
    }

    /** 读磁盘上现有的模板：名称、色号、字体、正文 */
    private static List<Tpl> readTemplates(Context ctx, boolean folder) {
        List<Tpl> list = new ArrayList<>();
        SharedPreferences sp = prefs(ctx);
        File dir = folder ? folderTplDir(ctx) : fileTplDir(ctx);
        File[] all = dir.listFiles();
        if (all == null) return list;
        for (File f : all) {
            if (f.getName().startsWith(".")) continue;
            String key;
            try {
                key = f.getCanonicalPath();
            } catch (IOException e) {
                key = f.getAbsolutePath();
            }
            Tpl t = new Tpl();
            t.name = FileAdapter.displayName(f);
            t.color = sp.getInt(MainActivity.COLOR_PREFIX + key, 0);
            t.textColor = sp.getInt(MainActivity.TEXT_COLOR_PREFIX + key, 0);
            t.font = NameFont.clamp(sp.getInt(MainActivity.NAME_FONT_PREFIX + key, 0));
            t.content = f.isFile() ? read(f) : "";
            list.add(t);
        }
        return list;
    }

    /** 某个文件夹里每个模块（只看这一层）的风格、大小、位置 */
    private static List<Module> readModulesOf(Context ctx, File dir) {
        List<Module> list = new ArrayList<>();
        SharedPreferences sp = prefs(ctx);
        File[] kids = dir == null ? null : dir.listFiles();
        if (kids == null) return list;
        for (File f : kids) {
            if (f.getName().startsWith(".")) continue;
            if (f.getName().contains(MODULE_STEM)) continue;   // 备份文件自己不算模块
            String key = pathOf(f);
            Module m = new Module();
            m.path = f.getName();
            m.name = FileAdapter.displayName(f);
            m.dir = f.isDirectory() ? 1 : 0;
            m.color = sp.getInt(MainActivity.COLOR_PREFIX + key, 0);
            m.textColor = sp.getInt(MainActivity.TEXT_COLOR_PREFIX + key, 0);
            m.font = NameFont.clamp(sp.getInt(MainActivity.NAME_FONT_PREFIX + key, 0));
            m.bornBg = sp.getInt(MainActivity.BORN_BG_PREFIX + key, 0);
            m.bornFg = sp.getInt(MainActivity.BORN_FG_PREFIX + key, 0);
            m.bornFont = sp.getInt(MainActivity.BORN_FONT_PREFIX + key, 0);
            m.legacyFont = sp.getInt(MainActivity.FONT_PREFIX + key, 0);
            m.size = sp.getInt(MainActivity.SIZE_PREFIX + key, 0);
            m.hide = sp.getInt(MainActivity.HIDE_PREFIX + key, -1);
            String pos = sp.getString(MainActivity.POS_PREFIX + key, null);
            m.pos = pos == null ? "" : pos;
            m.hasSize = true;
            m.hasHide = true;
            m.hasPos = true;
            list.add(m);
        }
        return list;
    }

    /**
     * 备份这个文件夹里各模块的风格、大小、位置，写进它自己的「文件夹名·模块风格备份.md」。
     * 返回有没有真的同步进镜像，调用方据此决定提示里说不说镜像。
     */
    static boolean exportFolder(Context ctx, File dir) throws IOException {
        if (dir == null || !dir.isDirectory()) throw new IOException("文件夹不存在");
        List<Module> list = readModulesOf(ctx, dir);
        StringBuilder sb = new StringBuilder();
        sb.append("# 吉记忆卡 模块风格备份\n\n");
        sb.append("文件夹：").append(dir.getName()).append("\n\n");
        sb.append("最近备份：").append(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                .format(new Date())).append("\n\n");
        sb.append("导入时只套到同一层里名字对得上的模块上，不做别的路径查找。\n\n");
        appendJson(sb, HEAD_MODULES, modulesToJson(list));
        // 两种显示状态各有一套顺序，一起备份
        appendJson(sb, HEAD_ORDER, orderJson(ctx, dir, false));
        appendJson(sb, HEAD_ORDER_ALL, orderJson(ctx, dir, true));
        File out = moduleFile(dir);
        write(out, sb.toString());
        // 生成出来的备份文件默认标记显现，和文件夹一起显示
        MainActivity.markVisible(ctx, out);
        return MirrorStore.sync(ctx, out);
    }

    /** 某个文件夹自己那份模块风格备份：文件夹名在前，几个文件夹的备份放一起也分得清 */
    static File moduleFile(File dir) {
        String prefix = dir == null ? "" : dir.getName() + "·";
        return new File(dir, prefix + MODULE_FILE_NAME);
    }

    /** 这份文件在镜像里现在到底有没有，提示里不要瞎说 */
    static boolean mirrored(Context ctx, File f) {
        String rel = MirrorStore.relative(ctx, f);
        return rel != null && new File(MirrorStore.root(ctx), rel).isFile();
    }

    /** 这一层是不是已经有备份文件了（旧版的固定名也算） */
    static boolean hasModuleBackup(File dir) {
        if (dir == null) return false;
        return moduleFile(dir).isFile() || new File(dir, MODULE_FILE_NAME).isFile();
    }

    /** 读这套顺序；没有记录就按磁盘上的样子给一份 */
    private static String orderJson(Context ctx, File dir, boolean allVisible) {
        String key = (allVisible ? MainActivity.ORDER_ALL_PREFIX : MainActivity.ORDER_PREFIX) + pathOf(dir);
        String s = prefs(ctx).getString(key, null);
        if (s != null) return s;
        JSONArray arr = new JSONArray();
        File[] kids = dir.listFiles();
        if (kids != null) {
            try {
                for (File f : kids) {
                    if (f.getName().startsWith(".")) continue;
                    arr.put(f.getName());
                }
            } catch (Exception ignored) {
            }
        }
        return arr.toString();
    }

    private static String modulesToJson(List<Module> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Module m : list) {
                JSONObject o = new JSONObject();
                o.put("path", m.path);
                o.put("name", m.name);
                o.put("dir", m.dir);
                if (m.color != 0) o.put("color", hex(m.color));
                if (m.textColor != 0) o.put("textcolor", hex(m.textColor));
                if (m.font != 0) o.put("font", m.font);
                if (m.bornBg != 0) o.put("bornbg", hex(m.bornBg));
                if (m.bornFg != 0) o.put("bornfg", hex(m.bornFg));
                if (m.bornFont != 0) o.put("bornfont", m.bornFont);
                if (m.legacyFont != 0) o.put("legacyfont", m.legacyFont);
                // 大小、显现/隐藏、位置一律写进去，哪怕取的是默认值，
                // 否则导入时「默认大小」这种空数据盖不掉原来的大小
                o.put("size", m.size);
                o.put("hide", m.hide);
                o.put("pos", m.pos == null ? "" : m.pos);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        return arr.toString();
    }

    private static List<Module> readModuleList(String text) {
        List<Module> list = new ArrayList<>();
        String json = section(text, HEAD_MODULES);
        if (json == null || json.isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Module m = new Module();
                m.path = o.optString("path", "");
                m.name = o.optString("name", "");
                if (m.name.isEmpty() && !m.path.isEmpty()) m.name = displayNameOf(m.path);
                m.dir = o.optInt("dir", 0);
                m.color = PaletteKit.parseColor(o.optString("color", ""));
                m.textColor = PaletteKit.parseColor(o.optString("textcolor", ""));
                m.font = NameFont.clamp(o.optInt("font", 0));
                m.bornBg = PaletteKit.parseColor(o.optString("bornbg", ""));
                m.bornFg = PaletteKit.parseColor(o.optString("bornfg", ""));
                m.bornFont = NameFont.clamp(o.optInt("bornfont", 0));
                m.legacyFont = o.optInt("legacyfont", 0);
                if (o.has("size")) {
                    m.size = o.optInt("size", 0);
                    m.hasSize = true;
                }
                if (o.has("hide")) {
                    m.hide = o.optInt("hide", -1);
                    m.hasHide = true;
                }
                if (o.has("pos")) {
                    m.pos = o.optString("pos", "");
                    m.hasPos = true;
                }
                if (!m.name.isEmpty()) list.add(m);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    /**
     * 模块风格直接覆盖到同一个文件夹里名字对得上的模块上。
     * 不做路径查找：备份文件就在这个文件夹里，导入也只作用于这一层。
     */
    private static int applyModulesToDir(Context ctx, List<Module> list, File dir) {
        if (list.isEmpty() || dir == null || !dir.isDirectory()) return 0;
        Map<String, File> byName = new LinkedHashMap<>();
        File[] kids = dir.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (k.getName().startsWith(".")) continue;
                byName.put(normName(FileAdapter.displayName(k)), k);
                byName.put(normName(k.getName()), k);
            }
        }
        SharedPreferences.Editor e = prefs(ctx).edit();
        int n = 0;
        for (Module m : list) {
            File t = null;
            if (!m.path.isEmpty()) t = byName.get(normName(m.path));
            if (t == null) t = byName.get(normName(m.name));
            if (t == null) continue;
            String key = pathOf(t);
            if (m.color != 0) e.putInt(MainActivity.COLOR_PREFIX + key, m.color);
            if (m.textColor != 0) e.putInt(MainActivity.TEXT_COLOR_PREFIX + key, m.textColor);
            if (m.font != 0) e.putInt(MainActivity.NAME_FONT_PREFIX + key, NameFont.clamp(m.font));
            if (m.bornBg != 0) e.putInt(MainActivity.BORN_BG_PREFIX + key, m.bornBg);
            if (m.bornFg != 0) e.putInt(MainActivity.BORN_FG_PREFIX + key, m.bornFg);
            if (m.bornFont != 0) e.putInt(MainActivity.BORN_FONT_PREFIX + key, NameFont.clamp(m.bornFont));
            if (m.legacyFont != 0) e.putInt(MainActivity.FONT_PREFIX + key, m.legacyFont);
            if (m.hasSize) e.putInt(MainActivity.SIZE_PREFIX + key, m.size);
            if (m.hasHide) {
                if (m.hide < 0) e.remove(MainActivity.HIDE_PREFIX + key);
                else e.putInt(MainActivity.HIDE_PREFIX + key, m.hide);
            }
            if (m.hasPos) {
                if (m.pos == null || m.pos.isEmpty()) e.remove(MainActivity.POS_PREFIX + key);
                else e.putString(MainActivity.POS_PREFIX + key, m.pos);
            }
            n++;
        }
        e.apply();
        return n;
    }

    /** 把某个文件夹里的 模块风格备份.md 套回这个文件夹 */
    static String importFolder(Context ctx, File backup, File dir) throws IOException {
        if (backup == null || !backup.isFile()) throw new IOException("找不到 " + MODULE_FILE_NAME);
        String text = read(backup);
        int n = applyModulesToDir(ctx, readModuleList(text), dir);
        // 两套顺序也一起还原
        applyOrder(ctx, text, HEAD_ORDER, dir, false);
        applyOrder(ctx, text, HEAD_ORDER_ALL, dir, true);
        return "已导入模块风格 " + n + " 处";
    }

    private static void applyOrder(Context ctx, String text, String head, File dir, boolean allVisible) {
        if (dir == null) return;
        String json = section(text, head);
        if (json == null || json.isEmpty()) return;
        try {
            new JSONArray(json);
        } catch (Exception e) {
            return;
        }
        String key = (allVisible ? MainActivity.ORDER_ALL_PREFIX : MainActivity.ORDER_PREFIX) + pathOf(dir);
        prefs(ctx).edit().putString(key, json).apply();
    }

    /** 名字比较用：去空格、忽略大小写，带不带扩展名都能对上 */
    private static String normName(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.US);
    }

    private static String displayNameOf(String path) {
        String p = path == null ? "" : path;
        int slash = p.lastIndexOf('/');
        String name = slash >= 0 ? p.substring(slash + 1) : p;
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String pathOf(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    // ================= 导入 =================
    /**
     * 从根目录那份 md 读数据：颜色设置、默认模板直接覆盖；
     * 色号、两套模板只加不减。返回一句话的结果说明。
     */
    static String importFrom(Context ctx) throws IOException {
        return importFrom(ctx, backupFile(ctx));
    }

    /** 指定那份文件导入（长按备份文件直接导入时走这里） */
    static String importFrom(Context ctx, File in) throws IOException {
        if (in == null || !in.isFile()) throw new IOException("找不到 " + FILE_NAME);
        return applyText(ctx, read(in));
    }

    /** 一段备份文本铺进设置里：颜色设置与默认模板覆盖，色号与两套模板只加不减 */
    private static String applyText(Context ctx, String text) {
        int colorCount = 0;
        colorCount += applyMap(ctx, readMap(text, HEAD_COLORS));
        colorCount += applyMap(ctx, readMap(text, HEAD_DEFAULTS));

        // 色号：色号本身已经有的就跳过
        List<PaletteKit.PaletteColor> palette = PaletteKit.load(ctx);
        int paletteAdded = 0;
        for (String[] p : readPalette(text, HEAD_PALETTE)) {
            String code = p[1];
            boolean exists = false;
            for (PaletteKit.PaletteColor c : palette) {
                if (hex(c.value).equalsIgnoreCase(code)) {
                    exists = true;
                    break;
                }
            }
            if (exists) continue;
            int value = PaletteKit.parseColor(code);
            if (value == 0) continue;
            palette.add(new PaletteKit.PaletteColor(p[0], value));
            paletteAdded++;
        }
        if (paletteAdded > 0) PaletteKit.save(ctx, palette);

        int folderAdded = addTemplates(ctx, readTpls(text, HEAD_FOLDER_TPL), true);
        int fileAdded = addTemplates(ctx, readTpls(text, HEAD_FILE_TPL), false);

        return "已导入：颜色 " + colorCount + " 项，色号 " + paletteAdded
                + " 个，文件夹模板 " + folderAdded + " 个，文件模板 " + fileAdded + " 个";
    }

    // ================= 出厂默认 =================

    /** 已经铺过内置默认的标记 */
    private static final String SEED_KEY = "factory_seed_v2";

    /** 模板改名表：按《千字文》顺序一段四字，文件夹与文件两套各自排 */
    private static final String[] FOLDER_TPL_OLD = {
            "默认样式", "样式设计", "发的模板", "警示", "模板是哪", "不敢好好", "样式模板",
            "悟空", "好好好", "速度", "墨绿", "戒律", "文件袋", "见底不破",
    };
    private static final String[] FOLDER_TPL_NEW = {
            "天地玄黄", "宇宙洪荒", "日月盈昃", "辰宿列张", "寒来暑往", "秋收冬藏", "闰余成岁",
            "律吕调阳", "云腾致雨", "露结为霜", "金生丽水", "玉出昆冈", "剑号巨阙", "珠称夜光",
    };
    private static final String[] FILE_TPL_OLD = {
            "默认样式", "模板始终", "那些年", "菲菲", "模板", "好好好", "红色", "颜色",
            "模板(2)", "不抽烟",
    };
    private static final String[] FILE_TPL_NEW = {
            "天地玄黄", "宇宙洪荒", "日月盈昃", "辰宿列张", "寒来暑往", "秋收冬藏", "闰余成岁",
            "律吕调阳", "云腾致雨", "露结为霜",
    };

    /**
     * 第一次运行时照内置的那份 软件风格备份 铺一遍：
     * 颜色设置、默认模板直接写成内置值，色号与两套模板只加不减；
     * 两套模板的名字换成《千字文》里一段四字，一个模板一段，不重名。
     */
    static void seedFactoryDefaults(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        if (sp.getBoolean(SEED_KEY, false)) return;

        String text;
        try (InputStream raw = ctx.getResources().openRawResource(R.raw.style_default)) {
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = raw.read(b)) > 0) buf.write(b, 0, n);
            text = new String(buf.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return;   // 读不到就什么都不做，下次启动再试
        }

        File folderDir = folderTplDir(ctx);
        File fileDir = fileTplDir(ctx);
        // 先按表改名：老名字有、新名字还没有的才动，颜色与字体记录跟着搬
        for (int i = 0; i < FOLDER_TPL_OLD.length && i < FOLDER_TPL_NEW.length; i++) {
            renameTpl(ctx, folderDir, FOLDER_TPL_OLD[i], FOLDER_TPL_NEW[i]);
        }
        for (int i = 0; i < FILE_TPL_OLD.length && i < FILE_TPL_NEW.length; i++) {
            renameTpl(ctx, fileDir, FILE_TPL_OLD[i], FILE_TPL_NEW[i]);
        }

        applyText(ctx, text);

        // 第一段就是默认模板，配色照内置那份定
        paintTpl(ctx, folderDir, "天地玄黄", 0xFF000000, 0xFFFFFFF0, 9);
        paintTpl(ctx, fileDir, "天地玄黄", 0xFFEE82EE, 0xFFFFFFF0, 3);

        sp.edit().putBoolean(SEED_KEY, true).apply();
    }

    /** 模板改名，颜色与字体记录跟着搬过去 */
    private static void renameTpl(Context ctx, File dir, String from, String to) {
        File old = findTplFile(dir, from);
        if (old == null) return;
        if (findTplFile(dir, to) != null) return;   // 目标已经有了就不动
        File dest = new File(dir, old.isDirectory() ? to : to + ".md");
        if (dest.exists()) return;
        String oldKey = pathOf(old);
        if (!old.renameTo(dest)) return;
        String newKey = pathOf(dest);
        SharedPreferences.Editor e = prefs(ctx).edit();
        String[] prefixes = {MainActivity.COLOR_PREFIX, MainActivity.TEXT_COLOR_PREFIX,
                MainActivity.NAME_FONT_PREFIX, MainActivity.BORN_BG_PREFIX,
                MainActivity.BORN_FG_PREFIX, MainActivity.FONT_PREFIX};
        for (String p : prefixes) {
            if (prefs(ctx).contains(p + oldKey)) {
                e.putInt(p + newKey, prefs(ctx).getInt(p + oldKey, 0));
                e.remove(p + oldKey);
            }
        }
        e.apply();
    }

    /** 按显示名在模板目录里找一个模板，找不到返回 null */
    private static File findTplFile(File dir, String name) {
        if (dir == null) return null;
        File[] all = dir.listFiles();
        if (all == null) return null;
        String want = normName(name);
        for (File f : all) {
            if (f.getName().startsWith(".")) continue;
            if (normName(FileAdapter.displayName(f)).equals(want)) return f;
        }
        return null;
    }

    /** 把某个模板的底色、字色、名称字体直接写成给定值 */
    private static void paintTpl(Context ctx, File dir, String name,
                                 int bg, int fg, int font) {
        File f = findTplFile(dir, name);
        if (f == null) return;
        String key = pathOf(f);
        prefs(ctx).edit()
                .putInt(MainActivity.COLOR_PREFIX + key, bg)
                .putInt(MainActivity.TEXT_COLOR_PREFIX + key, fg)
                .putInt(MainActivity.NAME_FONT_PREFIX + key, NameFont.clamp(font))
                .apply();
    }

    /** 颜色设置 / 默认模板：键在就写，字体键写数字，颜色键写色号 */
    private static int applyMap(Context ctx, Map<String, String> map) {
        if (map == null || map.isEmpty()) return 0;
        SharedPreferences.Editor e = prefs(ctx).edit();
        int n = 0;
        for (Map.Entry<String, String> en : map.entrySet()) {
            String key = en.getKey();
            String value = en.getValue();
            if (key.endsWith("_font")) {
                try {
                    e.putInt(key, NameFont.clamp(Integer.parseInt(value.trim())));
                    n++;
                } catch (NumberFormatException ignored) {
                }
                continue;
            }
            int color = PaletteKit.parseColor(value);
            if (color == 0) continue;
            e.putInt(key, color);
            n++;
        }
        e.apply();
        return n;
    }

    /** 只加不减：同名模板已经存在就不动（比名字时去空格、忽略大小写，带不带 .md 都算同一个） */
    private static int addTemplates(Context ctx, List<Tpl> list, boolean folder) {
        int added = 0;
        File dir = folder ? folderTplDir(ctx) : fileTplDir(ctx);
        if (!dir.exists()) dir.mkdirs();
        // 先把现有的名字登记一遍，避免同一份数据被加出第二份
        Map<String, File> existing = new LinkedHashMap<>();
        File[] all = dir.listFiles();
        if (all != null) {
            for (File f : all) {
                if (f.getName().startsWith(".")) continue;
                existing.put(normName(FileAdapter.displayName(f)), f);
                existing.put(normName(f.getName()), f);
            }
        }
        for (Tpl t : list) {
            if (t.name == null || t.name.trim().isEmpty()) continue;
            if (t.name.contains("/") || t.name.contains("\\")) continue;
            String name = t.name.trim();
            if (existing.containsKey(normName(name))
                    || existing.containsKey(normName(name + ".md"))) continue;
            File target = new File(dir, folder ? name : name + ".md");
            if (target.exists()) continue;
            try {
                if (folder) {
                    if (!target.mkdirs()) continue;
                } else {
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    write(target, t.content == null ? "" : t.content);
                }
                String key = target.getCanonicalPath();
                SharedPreferences.Editor e = prefs(ctx).edit();
                if (t.color != 0) e.putInt(MainActivity.COLOR_PREFIX + key, t.color);
                if (t.textColor != 0) e.putInt(MainActivity.TEXT_COLOR_PREFIX + key, t.textColor);
                if (t.font != 0) e.putInt(MainActivity.NAME_FONT_PREFIX + key, NameFont.clamp(t.font));
                e.apply();
                added++;
            } catch (IOException ignored) {
            }
        }
        return added;
    }

    // ================= 读写与解析 =================

    private static String hex(int color) {
        return String.format(Locale.US, "%08X", color);
    }

    /** 取某个 ## 小节里第一个 ```json 块的内容 */
    private static String section(String text, String head) {
        if (text == null) return null;
        int at = text.indexOf("## " + head);
        if (at < 0) return null;
        int fence = text.indexOf("```", at);
        if (fence < 0) return null;
        int bodyStart = text.indexOf('\n', fence);
        if (bodyStart < 0) return null;
        int end = text.indexOf("```", bodyStart);
        if (end < 0) return null;
        return text.substring(bodyStart + 1, end).trim();
    }

    private static Map<String, String> readMap(String text, String head) {
        Map<String, String> map = new LinkedHashMap<>();
        String json = section(text, head);
        if (json == null || json.isEmpty()) return map;
        try {
            JSONObject o = new JSONObject(json);
            JSONArray names = o.names();
            if (names == null) return map;
            for (int i = 0; i < names.length(); i++) {
                String k = names.getString(i);
                map.put(k, o.optString(k, ""));
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    private static List<String[]> readPalette(String text, String head) {
        List<String[]> list = new ArrayList<>();
        String json = section(text, head);
        if (json == null || json.isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String name = o.optString("n", "");
                String value = o.optString("v", "");
                if (value.isEmpty()) continue;
                if (name.isEmpty()) name = "#" + value.substring(Math.max(0, value.length() - 6));
                list.add(new String[]{name, value});
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private static List<Tpl> readTpls(String text, String head) {
        List<Tpl> list = new ArrayList<>();
        String json = section(text, head);
        if (json == null || json.isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Tpl t = new Tpl();
                t.name = o.optString("name", "").trim();
                t.color = PaletteKit.parseColor(o.optString("color", ""));
                t.textColor = PaletteKit.parseColor(o.optString("textcolor", ""));
                t.font = NameFont.clamp(o.optInt("font", 0));
                t.content = o.optString("content", "");
                if (!t.name.isEmpty()) list.add(t);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private static String read(File f) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            char[] buf = new char[4096];
            int n;
            while ((n = reader.read(buf)) != -1) sb.append(buf, 0, n);
        } catch (IOException e) {
            return sb.toString();
        }
        return sb.toString();
    }

    private static void write(File f, String text) throws IOException {
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
        }
    }
}
