package com.example.myapplication;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 兜底：任何线程崩了都先把堆栈写到 中转站/.错误.txt，方便定位 */
public final class CrashGuard {

    private static boolean installed;

    private CrashGuard() {
    }

    public static synchronized void install(final Context ctx) {
        if (installed) return;
        installed = true;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                File dir = new File(Environment.getExternalStorageDirectory(), "中转站");
                if (!dir.exists()) dir.mkdirs();
                File log = new File(dir, ".错误.txt");
                String head = "时间 " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())
                        + "  线程 " + t.getName() + "\n";
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                try (FileOutputStream out = new FileOutputStream(log, true)) {
                    out.write((head + sw.toString() + "\n\n").getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
            } catch (IOException ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    /** 记一条非致命异常，不崩 */
    public static void log(Throwable e, String where) {
        try {
            File dir = new File(Environment.getExternalStorageDirectory(), "中转站");
            if (!dir.exists()) dir.mkdirs();
            File log = new File(dir, ".错误.txt");
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            try (FileOutputStream out = new FileOutputStream(log, true)) {
                out.write(("[" + where + "] " + sw + "\n\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (Throwable ignored) {
        }
    }
}