package com.glassprolauncher;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;

import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.ExecutorService;

/**
 * Dispatches actions requested by the phone page's More tab (WebService.ACTION_DO)
 * on behalf of HomeActivity: screensaver preview, Glass updates, GitHub app subscriptions,
 * and ADB Shell setup/pairing/command execution.
 */
final class PhoneCommandDispatcher {

    interface Host {
        void checkForUpdate(boolean asked);
        void installUpdate(Updater.Release update);
        void showUpdateDot();
        void checkGitHub();
        void installGitHub(GitHubApps.Sub app);
        AdbShell adb();
        boolean isAlive();
    }

    private final Context context;
    private final Handler main;
    private final ExecutorService io;
    private final Host host;

    PhoneCommandDispatcher(Context context, Handler main, ExecutorService io, Host host) {
        this.context = context;
        this.main = main;
        this.io = io;
        this.host = host;
    }

    void dispatch(Intent intent) {
        String what = intent.getStringExtra("do");
        if (what == null) return;
        // Hardened fork: defense in depth behind WebApi.blocked
        if (what.startsWith("adb") && !(Hardening.IN_APP_ADB && Hardening.PHONE_ADB)) return;
        if (what.startsWith("gh") && !Hardening.GITHUB_APPS) return;
        if (what.startsWith("update") && !Hardening.SELF_UPDATE) return;
        switch (what) {
            case "screensaver":
                ScreensaverActivity.start(context);
                break;
            case "updateCheck":
                host.checkForUpdate(true);
                break;
            case "updateInstall": {
                Updater.Release update = Updater.available(context);
                if (update != null) host.installUpdate(update);
                else host.checkForUpdate(true);
                break;
            }
            case "ghFollow": case "ghAsset": case "ghChannel": case "ghUnfollow": {
                // GitHub apps: only this process writes github.json; the phone page reads it back
                String pkg = intent.getStringExtra("pkg"), value = intent.getStringExtra("value");
                if (pkg == null) break;
                Context app = context.getApplicationContext();
                GitHubApps.net.execute(() -> {
                    if (what.equals("ghFollow") && value != null) GitHubApps.follow(app, pkg, value);
                    else if (what.equals("ghAsset") && value != null) GitHubApps.chooseAsset(app, pkg, value);
                    else if (what.equals("ghChannel") && value != null) GitHubApps.chooseChannel(app, pkg, value.equals("beta"));
                    else if (what.equals("ghUnfollow")) GitHubApps.unfollow(app, pkg);
                    main.post(host::showUpdateDot);
                });
                break;
            }
            case "ghCheck":
                host.checkGitHub();
                break;
            case "ghInstall": {
                String pkg = intent.getStringExtra("pkg");
                if (pkg == null || io.isShutdown()) break;
                Context app = context.getApplicationContext();
                io.execute(() -> {
                    GitHubApps.Sub match = null;
                    for (GitHubApps.Sub s : GitHubApps.updates(app)) if (s.pkg.equals(pkg)) { match = s; break; }
                    GitHubApps.Sub target = match;
                    if (target != null) main.post(() -> {
                        if (host.isAlive()) host.installGitHub(target);
                    });
                });
                break;
            }
            case "adbSetup":
                host.adb().setUp();
                break;
            case "adbPair":
                host.adb().pairAndSetUp(intent.getStringExtra("code"), intent.getIntExtra("port", -1));
                break;
            case "adbRun": {
                String id = intent.getStringExtra("id"), cmd = intent.getStringExtra("cmd");
                if (id == null || cmd == null) break;
                File out = new File(context.getFilesDir(), WebApi.ADB_RESULT);
                host.adb().runForPhone(cmd, output -> io.execute(() -> {
                    try {
                        Store.writeText(out, new JSONObject().put("id", id).put("output", output).toString());
                    } catch (Exception ignored) {
                    }
                }));
                break;
            }
            default:
                break;
        }
    }
}
