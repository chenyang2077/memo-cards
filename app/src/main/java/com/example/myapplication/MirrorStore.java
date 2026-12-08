package com.example.myapplication;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 数据与镜像的关系：
 * 数据放在应用私有外部目录 Android/data/<包名>/files/记忆卡，别的应用读不到、清理工具也不动；
 * 镜像放在公共存储的 中转站/记忆卡，用文件管理器看得见、能自己拷走。
 * 新建、改内容、改名、删除都走这里，保证两边动作一致。
 */
final class MirrorStore {

    static final String ROOT_NAME = "中转站";
    static final String BASE_NAME = "记忆卡";
    /** 镜像文件夹名，和 记忆卡 并列 */
    static final String MIRROR_NAME = "记忆卡镜像";

    private MirrorStore() {
    }

    /** 正在操作的数据目录（私有，外面删不到） */
    static File base(Context ctx) {
        File ext = ctx.getExternalFilesDir(null);
        if (ext == null) ext = new File(ctx.getFilesDir(), "ext");
        return new File(ext, BASE_NAME);
    }

    /** 镜像目录（公共存储里，看得见） */
    static File root(Context ctx) {
        return root();
    }

    /** 不依赖 Context 的版本，改名同步那边直接算路径用 */
    static File root() {
        return new File(new File(Environment.getExternalStorageDirectory(), ROOT_NAME), MIRROR_NAME);
    }

    /** 把旧的 中转站/记忆卡 改名成 中转站/记忆卡镜像；两个都在就不动 */
    static void migrateRename() {
        File oldRoot = legacyMirror(null);
        File newRoot = root();
        if (!oldRoot.exists() || newRoot.exists()) return;
        if (!oldRoot.renameTo(newRoot)) {
            File[] kids = oldRoot.listFiles();
            if (kids == null) return;
            boolean all = true;
            for (File k : kids) {
                if (!copy(k, new File(newRoot, k.getName()))) all = false;
            }
            if (all) deleteTree(oldRoot);
        }
    }

    /** 旧版镜像位置（就是现在的中转站/记忆卡），保留给迁移判断用 */
    static File legacyMirror(Context ctx) {
        return new File(new File(Environment.getExternalStorageDirectory(), ROOT_NAME), BASE_NAME);
    }

    /** 相对 记忆卡 的路径；不在 记忆卡 以内返回 null */
    static String relative(Context ctx, File f) {
        if (f == null) return null;
        try {
            String base = base(ctx).getCanonicalPath();
            String path = f.getCanonicalPath();
            if (!path.startsWith(base + File.separator)) return null;
            return path.substring(base.length() + 1);
        } catch (IOException e) {
            return null;
        }
    }

    /** 把一个文件或整个文件夹同步进镜像，失败返回 false */
    static boolean sync(Context ctx, File f) {
        String rel = relative(ctx, f);
        if (rel == null || f == null || !f.exists()) return false;
        return copy(f, new File(root(ctx), rel));
    }

    /** 删掉镜像里的对应项，不让镜像越用越大 */
    static void drop(Context ctx, File f) {
        String rel = relative(ctx, f);
        if (rel == null) return;
        deleteTree(new File(root(ctx), rel));
    }

    static boolean copy(File src, File dst) {
        if (src == null || !src.exists()) return false;
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) return false;
            File[] kids = src.listFiles();
            boolean ok = true;
            if (kids != null) {
                for (File k : kids) {
                    if (!copy(k, new File(dst, k.getName()))) ok = false;
                }
            }
            return ok;
        }
        InputStream in = null;
        OutputStream out = null;
        try {
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            in = new FileInputStream(src);
            out = new FileOutputStream(dst);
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

    static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) deleteTree(k);
            }
        }
        f.delete();
    }
}