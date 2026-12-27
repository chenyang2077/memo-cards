package com.example.myapplication;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析文本文件里的关联引用，支持两种写法：
 * [文字](相对路径)  和  [[文件名]]
 *
 * 解析顺序：与来源文件同目录的相对路径 → 相对 中转站 根目录的路径 →
 * 一次遍历建好的名称索引（避免每个失效链接都重新递归整棵树，文件被挪走后不卡）。
 */
public final class LinkResolver {

    /** 路径里允许一层括号，名字里有 ( ) 的链接也能正确解析 */
    private static final Pattern MD_LINK =
            Pattern.compile("\\[[^\\]]*\\]\\(((?:[^()\\n]|\\([^()\\n]*\\))+)\\)");
    private static final Pattern WIKI_LINK = Pattern.compile("\\[\\[([^\\]|#]+)");
    /** 快捷方式写法：[文字](路径){jump}，点了这个文件等同于点了目标那一项 */
    private static final Pattern JUMP_LINK =
            Pattern.compile("\\[[^\\]]*\\]\\(((?:[^()\\n]|\\([^()\\n]*\\))+)\\)\\{jump\\}");

    private LinkResolver() {
    }

    public static List<File> resolve(File source, File rootDir) {
        List<File> result = new ArrayList<>();
        if (source == null || !source.isFile()) return result;

        String text = readText(source);
        if (text == null || text.isEmpty()) return result;

        // 先把文本里所有的引用路径抽出来
        LinkedHashSet<String> raws = new LinkedHashSet<>();
        collectRaws(MD_LINK, text, raws);
        collectRaws(WIKI_LINK, text, raws);
        if (raws.isEmpty()) return result;

        Map<String, File> index = null;
        Set<String> seen = new HashSet<>();
        for (String raw : raws) {
            File target = null;

            // 1. 与来源文件同目录的相对路径（仅限 记忆卡 以内）
            File byParent = new File(source.getParentFile(), raw);
            if (byParent.exists() && isInside(byParent, rootDir)) {
                target = byParent;
            }

            // 2. 以 记忆卡 为根目录的路径，剪切、挪动后也能对上
            if (target == null && rootDir != null) {
                File byRoot = new File(rootDir, raw);
                if (byRoot.exists() && isInside(byRoot, rootDir)) target = byRoot;
            }

            // 3. 名称索引兜底，只遍历一次，同样只在 记忆卡 以内找
            if (target == null) {
                if (index == null) index = buildIndex(rootDir);
                File hit = index.get(fileNameOf(raw).toLowerCase(Locale.getDefault()));
                if (hit != null && hit.exists() && isInside(hit, rootDir)) target = hit;
            }

            if (target == null) continue;
            String key;
            try {
                key = target.getCanonicalPath();
            } catch (IOException e) {
                key = target.getAbsolutePath();
            }
            if (seen.add(key)) result.add(target);
        }
        return result;
    }

    /**
     * 快捷方式：[文字](路径){jump} 按出现在正文里的顺序，取第一个能对上的目标。
     * 前一条失效就往后面继续找，全失效返回 null，由调用方退回编辑。
     */
    public static File firstJumpTarget(File source, File rootDir) {
        if (source == null || !source.isFile()) return null;

        String text = readText(source);
        if (text == null || text.isEmpty()) return null;

        LinkedHashSet<String> raws = new LinkedHashSet<>();
        collectRaws(JUMP_LINK, text, raws);
        if (raws.isEmpty()) return null;

        Map<String, File> index = null;
        for (String raw : raws) {
            // 同目录相对路径 → 记忆卡根目录路径 → 名称索引兜底，和普通关联同一套找法
            File byParent = new File(source.getParentFile(), raw);
            if (byParent.exists() && isInside(byParent, rootDir)) return byParent;

            if (rootDir != null) {
                File byRoot = new File(rootDir, raw);
                if (byRoot.exists() && isInside(byRoot, rootDir)) return byRoot;
            }

            if (index == null) index = buildIndex(rootDir);
            File hit = index.get(fileNameOf(raw).toLowerCase(Locale.getDefault()));
            if (hit != null && hit.exists() && isInside(hit, rootDir)) return hit;
        }
        return null;
    }

    /**
     * 正文里带 {jump} 的那几条链接分别指向谁，返回目标的规范路径集合；
     * 记忆卡里据此在模块名称后面标「跳转打开」，其余关联标「跳转显示」。
     */
    public static Set<String> jumpTargetPaths(File source, File rootDir) {
        Set<String> out = new HashSet<>();
        if (source == null || !source.isFile()) return out;
        String text = readText(source);
        if (text == null || text.isEmpty()) return out;

        LinkedHashSet<String> raws = new LinkedHashSet<>();
        collectRaws(JUMP_LINK, text, raws);
        if (raws.isEmpty()) return out;

        Map<String, File> index = null;
        for (String raw : raws) {
            File byParent = new File(source.getParentFile(), raw);
            if (byParent.exists() && isInside(byParent, rootDir)) {
                out.add(pathOf(byParent));
                continue;
            }
            if (rootDir != null) {
                File byRoot = new File(rootDir, raw);
                if (byRoot.exists() && isInside(byRoot, rootDir)) {
                    out.add(pathOf(byRoot));
                    continue;
                }
            }
            if (index == null) index = buildIndex(rootDir);
            File hit = index.get(fileNameOf(raw).toLowerCase(Locale.getDefault()));
            if (hit != null && hit.exists() && isInside(hit, rootDir)) out.add(pathOf(hit));
        }
        return out;
    }

    /** 文本里有没有快捷方式写法（{jump}），不管目标还在不在 */
    public static boolean hasJumpLinks(File source) {
        if (source == null || !source.isFile()) return false;
        String text = readText(source);
        if (text == null || text.isEmpty()) return false;
        LinkedHashSet<String> raws = new LinkedHashSet<>();
        collectRaws(JUMP_LINK, text, raws);
        return !raws.isEmpty();
    }

    /** 文本里有没有关联写法（不管目标还在不在），用来决定要不要进记忆卡 */
    public static boolean hasLinks(File source) {
        if (source == null || !source.isFile()) return false;
        String text = readText(source);
        if (text == null || text.isEmpty()) return false;
        LinkedHashSet<String> raws = new LinkedHashSet<>();
        collectRaws(MD_LINK, text, raws);
        collectRaws(WIKI_LINK, text, raws);
        return !raws.isEmpty();
    }

    private static void collectRaws(Pattern pattern, String text, Set<String> out) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            String raw = matcher.group(1);
            if (raw == null) continue;
            raw = raw.trim();

            int hash = raw.indexOf('#');
            if (hash >= 0) raw = raw.substring(0, hash);
            raw = RenameHelper.decodePath(raw).trim();
            if (raw.isEmpty()) continue;

            String lower = raw.toLowerCase(Locale.getDefault());
            if (lower.startsWith("http") || lower.startsWith("mailto:")
                    || lower.startsWith("tel:") || lower.startsWith("content:")) {
                continue;
            }
            out.add(raw);
        }
    }

    private static String fileNameOf(String raw) {
        int slash = Math.max(raw.lastIndexOf('/'), raw.lastIndexOf('\\'));
        return slash >= 0 ? raw.substring(slash + 1) : raw;
    }

    /** 目标必须在记忆卡以内，避免 ../ 一路跑出边界 */
    private static boolean isInside(File f, File rootDir) {
        if (f == null || rootDir == null) return false;
        try {
            String root = rootDir.getCanonicalPath();
            String path = f.getCanonicalPath();
            return path.equals(root) || path.startsWith(root + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    /** 一次遍历 中转站，建立 名称(小写) → 文件 的索引，不设层数上限 */
    private static Map<String, File> buildIndex(File rootDir) {
        Map<String, File> index = new HashMap<>();
        if (rootDir == null) return index;
        walk(rootDir, index, new HashSet<String>());
        return index;
    }

    private static void walk(File dir, Map<String, File> index, Set<String> visited) {
        if (dir == null) return;
        if (!visited.add(pathOf(dir))) return;   // 防止软链环和重复目录
        File[] children = null;
        try {
            children = dir.listFiles();
        } catch (SecurityException ignored) {
        }
        if (children == null) return;
        for (File child : children) {
            if (child.getName().startsWith(".")) continue;
            String key = child.getName().toLowerCase(Locale.getDefault());
            if (!index.containsKey(key)) index.put(key, child);
            if (child.isDirectory()) walk(child, index, visited);
        }
    }

    private static String pathOf(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    private static String readText(File file) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            char[] buffer = new char[4096];
            int n;
            while ((n = reader.read(buffer)) != -1) {
                sb.append(buffer, 0, n);
            }
        } catch (IOException e) {
            return null;
        }
        return sb.toString();
    }
}