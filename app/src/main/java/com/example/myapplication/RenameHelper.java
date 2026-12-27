package com.example.myapplication;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 重命名辅助：
 * 1) 整个 记忆卡 里 文件名/文件夹名 的主体部分不能重名，重复就自动加 (2)(3) 直到不重；
 * 2) 改名之后后台一个个文件扫，把旧名字的关联改成新名字，全部改完再提示；
 * 3) 全过程写进 中转站/.同步日志.txt，追加不覆盖，方便查为什么没改到。
 * 4) 只改两种结构里的名字：[文字](路径) 与 [[名称]]，括号外面一个字符都不动。
 */
public final class RenameHelper {

    /** [文字](路径)：路径里允许出现一层括号，避免 名字(2).md 被截断 */
    private static final Pattern MD_LINK =
            Pattern.compile("\\[([^\\[\\]]*)\\]\\(((?:[^()\\n]|\\([^()\\n]*\\))+)\\)");
    /** 只认 [[名称]]：两个连续中括号，中间的字符不含括号和换行 */
    private static final Pattern DOUBLE_BRACKET = Pattern.compile("\\[\\[([^\\[\\]\\n]+)\\]\\]");

    /** 递归深度上限 */
    public static final int MAX_DEPTH = 2000;
    /** 每个文件之间歇一下 */
    private static final long THROTTLE_MS = 40L;
    /** 日志超过这个大小就轮换到 .旧.txt */
    private static final long LOG_MAX_BYTES = 400 * 1024;
    /** 布尔开关：改名同步已经稳定，不再写 .同步日志.txt */
    private static final boolean ENABLE_LOG = false;

    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private RenameHelper() {
    }

    /** 主体名：文件去掉最后一个后缀，文件夹就是原名 */
    public static String baseName(File f) {
        if (f == null) return "";
        String n = f.getName();
        if (f.isDirectory()) return n;
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    /** 文件的扩展名（含点），文件夹返回空串 */
    public static String extensionOf(File f) {
        if (f == null || f.isDirectory()) return "";
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(dot) : "";
    }

    // ================= 名字查重 =================
    // 全域查重，但文件与文件夹分成两个名字池：文件名只跟文件比，文件夹名只跟文件夹比。

    public static Set<String> collectBaseNames(File baseDir, File ignore) {
        Set<String> dirs = collectBaseNames(baseDir, ignore, true);
        Set<String> files = collectBaseNames(baseDir, ignore, false);
        dirs.addAll(files);
        return dirs;
    }

    /**
     * 只收一种类型的名字：folders=true 只收文件夹，false 只收文件。
     * 文件按去掉后缀的主体名比，文件夹就是原名。
     */
    public static Set<String> collectBaseNames(File baseDir, File ignore, boolean folders) {
        Set<String> taken = new HashSet<>();
        if (baseDir == null) return taken;
        String ignorePath = ignore == null ? null : pathOf(ignore);
        Set<String> visited = new HashSet<>();
        ArrayDeque<File> stack = new ArrayDeque<>();
        ArrayDeque<Integer> depths = new ArrayDeque<>();
        stack.push(baseDir);
        depths.push(0);
        while (!stack.isEmpty()) {
            File dir = stack.pop();
            int depth = depths.pop();
            if (depth > MAX_DEPTH) continue;
            if (!visited.add(pathOf(dir))) continue;
            File[] kids;
            try {
                kids = dir.listFiles();
            } catch (Throwable t) {
                continue;
            }
            if (kids == null) continue;
            for (File f : kids) {
                if (f == null || f.getName().startsWith(".")) continue;
                String p = pathOf(f);
                if (ignorePath != null && p.equals(ignorePath)) continue;
                if (f.isDirectory() == folders) {
                    taken.add(baseName(f).toLowerCase(Locale.getDefault()));
                }
                if (f.isDirectory()) {
                    stack.push(f);
                    depths.push(depth + 1);
                }
            }
        }
        return taken;
    }

    /** 在一个名字池里取不重的名字：重名就加 1、2、3… */
    public static String uniqueIn(Set<String> taken, String desiredBase) {
        String base = desiredBase == null ? "" : desiredBase.trim();
        if (base.isEmpty()) base = "未命名";
        String candidate = base;
        int n = 1;
        while (taken.contains(candidate.toLowerCase(Locale.getDefault()))) {
            candidate = base + n;
            n++;
            if (n > 9999) break;
        }
        return candidate;
    }

    public static String uniqueName(File baseDir, String desiredBase, String ext, File ignore) {
        boolean folder = ext == null || ext.isEmpty();
        return uniqueName(baseDir, desiredBase, ext, ignore, folder);
    }

    public static String uniqueName(File baseDir, String desiredBase, String ext, File ignore,
                                    boolean folder) {
        Set<String> taken = collectBaseNames(baseDir, ignore, folder);
        return uniqueIn(taken, desiredBase) + (ext == null ? "" : ext);
    }

    // ================= 关联同步 =================

    public static void rewriteLinksAsync(Context ctx, File baseDir, File renamed,
                                         String oldBase, String newBase) {
        if (ctx == null || baseDir == null || oldBase == null || newBase == null) return;
        if (oldBase.equals(newBase)) return;
        final Context app = ctx.getApplicationContext();
        POOL.execute(() -> {
            int[] stat = new int[]{0, 0};
            try {
                stat = rewriteLinksStat(baseDir, renamed, oldBase, newBase);
            } catch (Throwable t) {
                CrashGuard.log(t, "同步关联");
            }
            final int scanned = stat[0];
            final int changed = stat[1];
            // 没有文件真的被改动就不打扰用户
            if (changed <= 0) return;
            MAIN.post(() -> {
                try {
                    Toast.makeText(app, "关联同步：" + scanned + " 个文件里改了 " + changed + " 个",
                            Toast.LENGTH_LONG).show();
                } catch (Throwable ignored) {
                }
            });
        });
    }

    public static int rewriteLinks(File baseDir, File renamed, String oldBase, String newBase) {
        return rewriteLinksStat(baseDir, renamed, oldBase, newBase)[1];
    }

    /** 返回 {扫描的文本文件数, 改动的文件数} */
    private static int[] rewriteLinksStat(File baseDir, File renamed, String oldBase, String newBase) {
        int[] stat = new int[]{0, 0};
        StringBuilder trace = new StringBuilder();
        String oldNorm = normalize(oldBase);

        trace.append("根目录: ").append(baseDir == null ? "null" : baseDir.getAbsolutePath())
                .append("  存在=").append(baseDir != null && baseDir.exists())
                .append("  可读=").append(baseDir != null && baseDir.canRead())
                .append('\n');
        trace.append("旧名原文: 「").append(oldBase).append("」  归一化: 「").append(oldNorm).append("」\n");
        trace.append("新名原文: 「").append(newBase).append("」\n");

        if (baseDir == null || oldBase == null || newBase == null) {
            trace.append("参数为空，直接退出\n");
            appendLog(baseDir, oldBase, newBase, stat, trace);
            return stat;
        }
        if (oldBase.equals(newBase)) {
            trace.append("新旧名字相同，无需处理\n");
            appendLog(baseDir, oldBase, newBase, stat, trace);
            return stat;
        }

        File[] roots = baseDir.listFiles();
        if (roots == null) {
            trace.append("listFiles() 返回 null，无法读取目录\n");
            appendLog(baseDir, oldBase, newBase, stat, trace);
            return stat;
        }
        trace.append("根目录一级子项 ").append(roots.length).append(" 个\n");

        String skipPath = renamed == null ? null : pathOf(renamed);
        trace.append("跳过的文件（刚改名那个自己）: ").append(skipPath).append('\n');

        Set<String> visited = new HashSet<>();
        ArrayDeque<File> stack = new ArrayDeque<>();
        ArrayDeque<Integer> depths = new ArrayDeque<>();
        for (File r : roots) {
            stack.push(r);
            depths.push(0);
        }
        int dirCount = 0;
        while (!stack.isEmpty()) {
            File f = stack.pop();
            int depth = depths.pop();
            if (f == null || depth > MAX_DEPTH) continue;
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                if (!visited.add(pathOf(f))) continue;
                dirCount++;
                File[] kids;
                try {
                    kids = f.listFiles();
                } catch (Throwable t) {
                    trace.append("目录读取异常: ").append(f.getAbsolutePath()).append(" ").append(t).append('\n');
                    continue;
                }
                if (kids == null) {
                    trace.append("目录不可读: ").append(f.getAbsolutePath()).append('\n');
                    continue;
                }
                for (File k : kids) {
                    stack.push(k);
                    depths.push(depth + 1);
                }
                continue;
            }
            if (skipPath != null && pathOf(f).equals(skipPath)) {
                trace.append("跳过自己: ").append(f.getName()).append('\n');
                continue;
            }
            if (!isText(f.getName())) continue;

            try {
                if (f.length() > 2 * 1024 * 1024) {
                    trace.append("跳过超大文件: ").append(f.getName()).append(" ").append(f.length()).append(" 字节\n");
                    continue;
                }
                String text = read(f);
                if (text == null) {
                    trace.append("读取失败: ").append(f.getAbsolutePath()).append('\n');
                    continue;
                }
                if (text.isEmpty()) {
                    trace.append("空文件: ").append(f.getName()).append('\n');
                    continue;
                }
                stat[0]++;
                Result r = replaceLinksDetailed(text, oldBase, newBase, oldNorm);
                trace.append("文件 ").append(f.getAbsolutePath())
                        .append(" 大小 ").append(text.length())
                        .append(" 链接 ").append(r.links)
                        .append(" 标签命中 ").append(r.labelHits)
                        .append(" 路径命中 ").append(r.pathHits)
                        .append(" 含旧名 ").append(r.containsOld ? "是" : "否").append('\n');
                if (r.nearMiss) {
                    trace.append("  半匹配线索: ").append(r.nearMissText).append('\n');
                }
                if (!r.text.equals(text)) {
                    if (write(f, r.text)) {
                        stat[1]++;
                        trace.append("  → 已改写并写入成功\n");
                    } else {
                        trace.append("  → 需要改写但写入失败（权限或存储问题）\n");
                    }
                } else {
                    trace.append("  → 无需改动\n");
                }

                // 镜像里同一个文件也照同样规则改一遍，否则两边内容会不一致
                File mir = mirrorOf(baseDir, f);
                if (mir != null && mir.isFile()) {
                    String mt = read(mir);
                    if (mt != null && !mt.isEmpty()) {
                        Result mr = replaceLinksDetailed(mt, oldBase, newBase, oldNorm);
                        if (!mr.text.equals(mt)) {
                            trace.append("  镜像 ").append(mir.getAbsolutePath())
                                    .append(" → ").append(write(mir, mr.text) ? "已同步" : "写入失败").append('\n');
                        }
                    }
                }
            } catch (Throwable t) {
                trace.append("处理异常: ").append(f.getName()).append(' ').append(t).append('\n');
                CrashGuard.log(t, "改关联 " + f.getName());
            }
            try {
                Thread.sleep(THROTTLE_MS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        trace.append("遍历目录 ").append(dirCount).append(" 个，检查文本文件 ").append(stat[0])
                .append(" 个，改写 ").append(stat[1]).append(" 个\n");
        appendLog(baseDir, oldBase, newBase, stat, trace);
        return stat;
    }

    /** 同一相对路径在镜像里的那份；不在 记忆卡 以内返回 null */
    private static File mirrorOf(File baseDir, File f) {
        if (baseDir == null || f == null) return null;
        try {
            String base = baseDir.getCanonicalPath();
            String path = f.getCanonicalPath();
            if (!path.startsWith(base + File.separator)) return null;
            return new File(MirrorStore.root(), path.substring(base.length() + 1));
        } catch (Throwable t) {
            return null;
        }
    }

    /** 详细的替换结果 */
    private static class Result {
        String text;
        int links;          // 命中的 [x](y) 链接总数
        int labelHits;      // 标签被换的次数
        int pathHits;       // 路径段被换的次数
        boolean containsOld;
        boolean nearMiss;
        String nearMissText = "";
    }

    private static Result replaceLinksDetailed(String text, String oldBase, String newBase, String oldNorm) {
        Result res = new Result();
        res.containsOld = containsIgnoreCase(text, oldBase) || text.contains(oldBase);

        // 1. [标签](路径)
        // 不用 Matcher.appendReplacement/appendTail：compileSdk 36 下这些重载的返回类型
        // 与 API 34 以下的手机运行时不一致，会抛 NoSuchMethodError。这里手动拼字符串。
        Matcher m = MD_LINK.matcher(text);
        StringBuilder sb = new StringBuilder(text.length() + 32);
        int cursor = 0;
        while (m.find()) {
            res.links++;
            String label = m.group(1);
            String path = m.group(2);
            String newLabel = label;
            if (nearMatch(label, oldNorm)) {
                newLabel = newBase;
                res.labelHits++;
            } else if (label.length() > 0 && normalize(label).contains(oldNorm)) {
                res.nearMiss = true;
                if (res.nearMissText.isEmpty()) res.nearMissText = "标签包含旧名但没完全相等：「" + label + "」";
            }
            String[] segs = path.split("(?<=[/\\\\])");
            StringBuilder psb = new StringBuilder();
            for (String seg : segs) {
                String body = seg;
                String tail = "";
                if (body.endsWith("/") || body.endsWith("\\")) {
                    tail = body.substring(body.length() - 1);
                    body = body.substring(0, body.length() - 1);
                }
                String decoded = decodePath(body);
                int dot = decoded.lastIndexOf('.');
                String bare = dot > 0 ? decoded.substring(0, dot) : decoded;
                String ext = dot > 0 ? decoded.substring(dot) : "";
                if (nearMatch(bare, oldNorm)) {
                    // 新名字里的括号、空格必须编码，否则会截断链接
                    psb.append(encodePath(newBase)).append(ext).append(tail);
                    res.pathHits++;
                } else {
                    psb.append(seg);
                    if (normalize(bare).contains(oldNorm) && res.nearMissText.isEmpty()) {
                        res.nearMiss = true;
                        res.nearMissText = "路径段包含旧名但没完全相等：「" + seg + "」";
                    }
                }
            }
            sb.append(text, cursor, m.start());
            sb.append('[').append(newLabel).append("](").append(psb).append(')');
            cursor = m.end();
        }
        sb.append(text, cursor, text.length());
        String step1 = sb.toString();

        // 2. [[名称]]：只认双中括号，括号里的字必须和旧名完全一致才换
        Matcher b = DOUBLE_BRACKET.matcher(step1);
        StringBuilder sb2 = new StringBuilder(step1.length() + 16);
        int cursor2 = 0;
        while (b.find()) {
            String name = b.group(1);
            String replaced = name;
            if (nearMatch(name, oldNorm)) {
                replaced = newBase;
                res.labelHits++;
            } else if (normalize(name).contains(oldNorm) && res.nearMissText.isEmpty()) {
                res.nearMiss = true;
                res.nearMissText = "双括号内包含旧名但没完全相等：「" + name + "」";
            }
            sb2.append(step1, cursor2, b.start());
            sb2.append("[[").append(replaced).append("]]");
            cursor2 = b.end();
        }
        sb2.append(step1, cursor2, step1.length());
        String step2 = sb2.toString();

        // 3. 括号外面一律不动：正文里同样的字、标题、代码块里的内容都不改
        res.text = step2;
        return res;
    }

    // ================= 路径编解码 =================

    /**
     * 新建文件 / 文件夹时的名字清理。
     * 路径非法字符和关联语法用到的半角符号都会把 [文字](路径)、[[名称]] 弄坏，
     * 一律换成空格，再压缩空格、限长；开头的点会变成隐藏项，也去掉。
     */
    public static String cleanName(String name) {
        if (name == null) return "";
        String s = name.replace("\r", " ").replace("\n", " ").replace("\t", " ");
        s = s.replaceAll("[\\\\/:*?\"<>|\\[\\](){}\\#%;&+,^~`$!']", " ");
        s = s.replaceAll("\\s+", " ").trim();
        while (s.startsWith(".")) s = s.substring(1).trim();
        if (".".equals(s) || "..".equals(s)) s = "";
        if (s.length() > 60) s = s.substring(0, 60).trim();
        return s;
    }

    /** 括号、空格、# 等会破坏 [文字](路径) 结构，写进路径时一律编码 */
    public static String encodePath(String path) {
        if (path == null) return "";
        StringBuilder sb = new StringBuilder(path.length() + 16);
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            switch (c) {
                case ' ':
                    sb.append("%20");
                    break;
                case '(':
                    sb.append("%28");
                    break;
                case ')':
                    sb.append("%29");
                    break;
                case '#':
                    sb.append("%23");
                    break;
                case '?':
                    sb.append("%3F");
                    break;
                case '%':
                    sb.append("%25");
                    break;
                default:
                    sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 反向解码，%25 放最后，避免把已解码出来的 % 再解一次 */
    public static String decodePath(String path) {
        if (path == null) return "";
        return path.replace("%20", " ")
                .replace("%28", "(")
                .replace("%29", ")")
                .replace("%23", "#")
                .replace("%3F", "?")
                .replace("%25", "%");
    }

    /** 归一化：去空白、全角转半角、小写 */
    private static String normalize(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            if (c == ' ' || c == '\t' || c == '\u3000' || c == '\u00A0') continue;
            if (c >= '！' && c <= '～') c = (char) (c - 0xFEE0);   // 全角转半角
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    private static boolean nearMatch(String candidate, String oldNorm) {
        if (candidate == null) return false;
        return normalize(candidate).equals(oldNorm);
    }

    private static boolean containsIgnoreCase(String text, String key) {
        return text.toLowerCase(Locale.getDefault()).contains(key.toLowerCase(Locale.getDefault()));
    }

    /** 追加写日志，不覆盖历史；超过上限就轮换 */
    private static void appendLog(File baseDir, String oldBase, String newBase,
                                  int[] stat, StringBuilder trace) {
        if (!ENABLE_LOG) return;   // 日志已关闭，不再落文件
        try {
            File root = baseDir == null ? null : baseDir.getParentFile();
            if (root == null) return;
            File log = new File(root, ".同步日志.txt");
            if (log.exists() && log.length() > LOG_MAX_BYTES) {
                File old = new File(root, ".同步日志.旧.txt");
                if (old.exists()) old.delete();
                log.renameTo(old);
            }
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
            String head = "\n========== " + stamp + "  「" + oldBase + "」→「" + newBase + "」"
                    + "  检查 " + stat[0] + " 个，改写 " + stat[1] + " 个 ==========\n";
            try (FileOutputStream out = new FileOutputStream(log, true)) {
                out.write((head + trace + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (Throwable t) {
            CrashGuard.log(t, "写同步日志");
        }
    }

    private static boolean isText(String name) {
        String n = name.toLowerCase(Locale.getDefault());
        return n.endsWith(".md") || n.endsWith(".markdown") || n.endsWith(".txt") || n.endsWith(".json");
    }

    private static String read(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            int len = (int) Math.min(f.length(), 2 * 1024 * 1024);
            if (len <= 0) return "";
            byte[] buf = new byte[len];
            int off = 0;
            while (off < len) {
                int n = in.read(buf, off, len - off);
                if (n <= 0) break;
                off += n;
            }
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean write(File f, String text) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String pathOf(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }
}