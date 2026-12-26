package com.example.myapplication;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.File;

/**
 * 浏览轨迹库：每次进文件夹、进/退编辑页、改显现隐藏都记一行，
 * 另外存一份「上次关掉时停在哪」，下次打开直接回到那一页。
 * 用 SQLite，日志量大了也只是删旧行，不占内存。
 */
final class SessionStore extends SQLiteOpenHelper {

    private static final String DB_NAME = "session.db";
    private static final int VERSION = 1;
    /** 轨迹只留最近这么多条 */
    private static final int KEEP_ROWS = 3000;

    static final int KIND_FOLDER = 1;        // 进入文件夹
    static final int KIND_EDITOR = 2;        // 进入编辑页
    static final int KIND_EDITOR_EXIT = 3;   // 退出编辑页
    static final int KIND_MARK = 4;          // 显现 / 隐藏标记，state 存 0 或 1
    static final int KIND_CARD = 5;          // 进入记忆卡

    private static final String KEY_DIR = "dir";
    private static final String KEY_SHOW_FILES = "show_files";
    private static final String KEY_MODE = "mode";
    private static final String KEY_CARD = "card";
    private static final String KEY_MIRROR = "mirror";
    private static final String KEY_EDITOR = "editor";

    private static SessionStore instance;

    private SessionStore(Context c) {
        super(c.getApplicationContext(), DB_NAME, null, VERSION);
    }

    private static synchronized SessionStore of(Context c) {
        if (instance == null) instance = new SessionStore(c);
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS visits(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "ts INTEGER NOT NULL," +
                "kind INTEGER NOT NULL," +
                "path TEXT," +
                "state INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS state(k TEXT PRIMARY KEY, v TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
    }

    // ================= 轨迹 =================

    static void record(Context c, int kind, String path, int state) {
        if (c == null) return;
        try {
            SQLiteDatabase db = of(c).getWritableDatabase();
            ContentValues v = new ContentValues();
            v.put("ts", System.currentTimeMillis());
            v.put("kind", kind);
            v.put("path", path == null ? "" : path);
            v.put("state", state);
            db.insert("visits", null, v);
            db.execSQL("DELETE FROM visits WHERE id NOT IN (SELECT id FROM visits ORDER BY id DESC LIMIT "
                    + KEEP_ROWS + ")");
        } catch (Throwable ignored) {
        }
    }

    // ================= 上次停在哪里 =================

    static void savePosition(Context c, File dir, boolean showFiles, int mode,
                             File card, boolean mirror) {
        if (c == null || dir == null) return;
        try {
            SQLiteDatabase db = of(c).getWritableDatabase();
            db.beginTransaction();
            try {
                putIn(db, KEY_DIR, dir.getAbsolutePath());
                putIn(db, KEY_SHOW_FILES, showFiles ? "1" : "0");
                putIn(db, KEY_MODE, String.valueOf(mode));
                putIn(db, KEY_CARD, card == null ? "" : card.getAbsolutePath());
                putIn(db, KEY_MIRROR, mirror ? "1" : "0");
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        } catch (Throwable ignored) {
        }
    }

    /** 编辑页打开时记下文件，关掉时清掉；被杀掉没走销毁，记录就留着下次接着打开 */
    static void setEditor(Context c, String path) {
        if (c == null) return;
        try {
            SQLiteDatabase db = of(c).getWritableDatabase();
            putIn(db, KEY_EDITOR, path == null ? "" : path);
        } catch (Throwable ignored) {
        }
    }

    /** 上次的状态快照 */
    static class Snapshot {
        String dirPath;
        boolean showFiles;
        int mode;
        String cardPath;
        String editorPath;
        boolean mirror;
    }

    static Snapshot restore(Context c) {
        Snapshot s = new Snapshot();
        if (c == null) return s;
        try {
            SQLiteDatabase db = of(c).getReadableDatabase();
            s.dirPath = getFrom(db, KEY_DIR);
            s.showFiles = "1".equals(getFrom(db, KEY_SHOW_FILES));
            s.mirror = "1".equals(getFrom(db, KEY_MIRROR));
            String m = getFrom(db, KEY_MODE);
            try {
                s.mode = m == null ? 0 : Integer.parseInt(m);
            } catch (NumberFormatException e) {
                s.mode = 0;
            }
            s.cardPath = getFrom(db, KEY_CARD);
            s.editorPath = getFrom(db, KEY_EDITOR);
        } catch (Throwable ignored) {
        }
        return s;
    }

    // ================= 内部 =================

    private static void putIn(SQLiteDatabase db, String k, String v) {
        ContentValues cv = new ContentValues();
        cv.put("k", k);
        cv.put("v", v);
        db.insertWithOnConflict("state", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static String getFrom(SQLiteDatabase db, String k) {
        Cursor cur = null;
        try {
            cur = db.rawQuery("SELECT v FROM state WHERE k = ?", new String[]{k});
            if (cur.moveToFirst()) return cur.getString(0);
        } catch (Throwable ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        return null;
    }
}
