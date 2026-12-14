package com.glassprolauncher;

import android.app.Application;
import android.os.Build;

import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;

/**
 * Counts the home screen's crashes for SafeMode. Only in the main process: the koi pond (:pond)
 * and the phone page's server (:web) run apart, so their troubles never count against the home screen.
 */
public class GlassApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        if (!getPackageName().equals(processName())) return;
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            SafeMode.recordCrash(getFilesDir(), System.currentTimeMillis());
            if (previous != null) previous.uncaughtException(thread, error);
        });
        ApkPush.sweepIfIdle(this); // a Push APK cut off by a power cut leaves nothing staged for long
        GitHubApps.net.execute(() -> GitHubApps.cleanUp(this)); // nothing of a GitHub app update cut off is kept
    }

    private String processName() {
        if (Build.VERSION.SDK_INT >= 28) return Application.getProcessName();
        try (FileInputStream in = new FileInputStream("/proc/self/cmdline")) {
            byte[] buf = new byte[256];
            int n = in.read(buf);
            int end = 0;
            while (end < n && buf[end] != 0) end++;
            return new String(buf, 0, end, StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return getPackageName();
        }
    }
}
