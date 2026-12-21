package com.glassprolauncher;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.StatFs;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * GitHub apps (phone page › More): other apps on the TV that come from GitHub Releases, checked
 * along with Glass Pro Launcher's own updates (the same daily switch; with it off, no requests).
 * A newer release shows as a row at the top of Settings, like Glass's own update.
 *
 * Picking the file: only .apk files; one for the TV's own processor (ABI) before a universal one,
 * a TV build before a phone one. Once the file is chosen on the phone, its name with the version
 * taken out becomes the rule for every later release. Following an app: the TV downloads the
 * chosen file once and checks it is the same app signed by the same key as the one installed
 * (then deletes it), so a wrong repository or file is caught before any update is offered.
 * Installing streams the download straight into Android's installer, like Glass's own updates.
 *
 * Written only by the home screen's process; the phone page's process only reads github.json.
 */
final class GitHubApps {

    private static final String TAG = "GitHubApps";
    static final String FILE = "github.json";
    static final int MAX = 30;
    private static final long CHECK_EVERY = 24 * 3600_000L, RETRY_AFTER = 3600_000L;
    private static final String VERIFY_FILE = "gh-verify.apk";
    /** One download at a time, apart from the home screen's own background work. */
    static final ExecutorService net = Executors.newSingleThreadExecutor();
    private static final Object lock = new Object();

    /** One followed app. state: verifying, ok, noapk, norepo, other_app, other_key, failed. */
    static final class Sub {
        String pkg, repo, pattern, tag, version, assetName, assetUrl, etag, state, installedTag;
        /** The installed version at the last check: when it changes, the releases are read afresh. */
        String seenInstalled;
        long size, checkedAt;
        boolean verified;
        /** Betas too (true), stable only (false), or null: decided from what is installed (see wantsBeta). */
        Boolean beta;
        /** What the last check used. */
        boolean betaNow;
        List<String> assets = new ArrayList<>();

        JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject().put("pkg", pkg).put("repo", repo).put("state", state)
                    .put("size", size).put("checkedAt", checkedAt).put("verified", verified);
            putIf(o, "pattern", pattern);
            putIf(o, "tag", tag);
            putIf(o, "version", version);
            putIf(o, "assetName", assetName);
            putIf(o, "assetUrl", assetUrl);
            putIf(o, "etag", etag);
            putIf(o, "installedTag", installedTag);
            putIf(o, "seenInstalled", seenInstalled);
            if (beta != null) o.put("beta", beta);
            o.put("betaNow", betaNow);
            o.put("assets", new JSONArray(assets));
            return o;
        }

        static Sub from(JSONObject o) {
            Sub s = new Sub();
            s.pkg = o.optString("pkg");
            s.repo = o.optString("repo");
            s.state = o.optString("state", "failed");
            s.size = o.optLong("size");
            s.checkedAt = o.optLong("checkedAt");
            s.verified = o.optBoolean("verified");
            s.pattern = opt(o, "pattern");
            s.tag = opt(o, "tag");
            s.version = opt(o, "version");
            s.assetName = opt(o, "assetName");
            s.assetUrl = opt(o, "assetUrl");
            s.etag = opt(o, "etag");
            s.installedTag = opt(o, "installedTag");
            s.seenInstalled = opt(o, "seenInstalled");
            s.beta = o.has("beta") && !o.isNull("beta") ? o.optBoolean("beta") : null;
            s.betaNow = o.optBoolean("betaNow");
            JSONArray a = o.optJSONArray("assets");
            for (int i = 0; a != null && i < a.length(); i++) s.assets.add(a.optString(i));
            return s;
        }

        private static void putIf(JSONObject o, String k, String v) throws JSONException {
            if (v != null) o.put(k, v);
        }

        private static String opt(JSONObject o, String k) {
            return o.isNull(k) ? null : o.optString(k, null);
        }
    }

    // ---------------------------------------------------------------- the list

    static List<Sub> load(Context context) {
        List<Sub> list = new ArrayList<>();
        byte[] bytes = Store.read(new File(context.getFilesDir(), FILE), 1 << 20);
        if (bytes == null) return list;
        try {
            JSONArray a = new JSONObject(new String(bytes, StandardCharsets.UTF_8)).optJSONArray("subs");
            for (int i = 0; a != null && i < a.length(); i++) {
                Sub s = Sub.from(a.getJSONObject(i));
                if (!s.pkg.isEmpty() && parseRepo(s.repo) != null) list.add(s);
            }
        } catch (JSONException ignored) { // damaged: as if nothing were followed
        }
        return list;
    }

    private static void save(Context context, List<Sub> list) {
        try {
            JSONArray a = new JSONArray();
            for (Sub s : list) a.put(s.toJson());
            Store.writeText(new File(context.getFilesDir(), FILE), new JSONObject().put("subs", a).toString());
        } catch (JSONException | IOException e) {
            Log.w(TAG, "save failed: " + e);
        }
    }

    private static Sub find(List<Sub> list, String pkg) {
        for (Sub s : list) if (s.pkg.equals(pkg)) return s;
        return null;
    }

    /** Changes one app's entry under the lock and saves; null if it isn't followed. */
    private interface Edit {
        void apply(Sub s);
    }

    private static Sub edit(Context context, String pkg, Edit edit) {
        synchronized (lock) {
            List<Sub> list = load(context);
            Sub s = find(list, pkg);
            if (s == null) return null;
            edit.apply(s);
            save(context, list);
            return s;
        }
    }

    // ---------------------------------------------------------------- what the phone asks for

    /** Follows (or re-points) an app; then fetches its latest release and checks the file. Blocking. */
    static void follow(Context context, String pkg, String repo) {
        if (!Hardening.GITHUB_APPS) return; // hardened fork
        String r = parseRepo(repo);
        if (r == null || installedVersion(context, pkg) == null) return;
        synchronized (lock) {
            List<Sub> list = load(context);
            Sub s = find(list, pkg);
            if (s == null) {
                if (list.size() >= MAX) return;
                s = new Sub();
                s.pkg = pkg;
                list.add(s);
            }
            if (!r.equalsIgnoreCase(s.repo)) { // another repository: start over
                s.pattern = null;
                s.installedTag = null;
                s.beta = null;
            }
            s.repo = r;
            s.etag = null;
            s.state = "verifying";
            s.verified = false;
            save(context, list);
        }
        refreshAndVerify(context, pkg);
    }

    /** The file chosen on the phone: its name becomes the rule for later releases. Blocking. */
    static void chooseAsset(Context context, String pkg, String assetName) {
        Sub s = edit(context, pkg, x -> {
            if (!x.assets.contains(assetName)) return;
            x.pattern = patternFor(assetName);
            x.etag = null;
            x.state = "verifying";
            x.verified = false;
        });
        if (s != null && "verifying".equals(s.state)) refreshAndVerify(context, pkg);
    }

    /** Stable releases only, or betas too, chosen on the phone (instead of decided). Blocking. */
    static void chooseChannel(Context context, String pkg, boolean beta) {
        Sub s = edit(context, pkg, x -> {
            x.beta = beta;
            x.etag = null;
            x.state = "verifying";
            x.verified = false;
        });
        if (s != null) refreshAndVerify(context, pkg);
    }

    static void unfollow(Context context, String pkg) {
        synchronized (lock) {
            List<Sub> list = load(context);
            Sub s = find(list, pkg);
            if (s != null) {
                list.remove(s);
                save(context, list);
            }
        }
    }

    private static void refreshAndVerify(Context context, String pkg) {
        Sub s;
        synchronized (lock) {
            s = find(load(context), pkg);
        }
        if (s == null) return;
        refresh(context, s);
        if ("ok".equals(s.state)) verify(context, s);
        edit(context, pkg, x -> copyRelease(s, x));
    }

    private static void copyRelease(Sub from, Sub to) {
        to.tag = from.tag;
        to.version = from.version;
        to.assetName = from.assetName;
        to.assetUrl = from.assetUrl;
        to.size = from.size;
        to.etag = from.etag;
        to.assets = from.assets;
        to.state = from.state;
        to.verified = from.verified;
        to.checkedAt = from.checkedAt;
        to.betaNow = from.betaNow;
        to.seenInstalled = from.seenInstalled;
    }

    // ---------------------------------------------------------------- checking

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("home", Context.MODE_PRIVATE);
    }

    /** Once a day with Glass's own update checks (an hour after a failed try), if anything is followed. */
    static boolean due(Context context) {
        if (!Hardening.GITHUB_APPS) return false; // hardened fork
        SharedPreferences p = prefs(context);
        long now = System.currentTimeMillis();
        return Updater.enabled(context) && new File(context.getFilesDir(), FILE).isFile()
                && now - p.getLong("ghCheckedAt", 0) > CHECK_EVERY && now - p.getLong("ghTriedAt", 0) > RETRY_AFTER;
    }

    /** Asks GitHub about every followed app (an unchanged release costs nothing: ETag). Blocking. */
    static void checkAll(Context context) {
        if (!Hardening.GITHUB_APPS) return; // hardened fork
        prefs(context).edit().putLong("ghTriedAt", System.currentTimeMillis()).apply();
        SharedState.sync(context);
        List<Sub> list;
        synchronized (lock) {
            list = load(context);
        }
        boolean anyFailed = false;
        for (Sub s : list) {
            if ("verifying".equals(s.state)) continue;
            String before = s.state;
            refresh(context, s);
            if ("failed".equals(s.state)) anyFailed = true;
            // a file never checked (it failed then) gets checked once it can be
            if ("ok".equals(s.state) && !s.verified && !"ok".equals(before)) verify(context, s);
            edit(context, s.pkg, x -> copyRelease(s, x));
        }
        if (!anyFailed) prefs(context).edit().putLong("ghCheckedAt", System.currentTimeMillis()).apply();
    }

    /**
     * The latest release with a file for this TV, into s (state ok / noapk / norepo / failed).
     * Pre-releases count only for an app that takes betas (chosen on the phone, or see wantsBeta).
     */
    private static void refresh(Context context, Sub s) {
        try {
            String installed = installedVersion(context, s.pkg);
            HttpURLConnection c = open("https://api.github.com/repos/" + s.repo + "/releases?per_page=30");
            boolean sameInstalled = installed == null ? s.seenInstalled == null : installed.equals(s.seenInstalled);
            if (s.etag != null && s.tag != null && sameInstalled) c.setRequestProperty("If-None-Match", s.etag);
            int code = c.getResponseCode();
            s.checkedAt = System.currentTimeMillis();
            if (code == 304) {
                s.state = keepWrong(s.state);
                return;
            }
            if (code == 404) {
                s.state = "norepo";
                return;
            }
            if (code != 200) throw new IOException("HTTP " + code);
            String etag = c.getHeaderField("ETag");
            JSONArray releases;
            try (InputStream in = c.getInputStream()) {
                releases = new JSONArray(new String(readAll(in, 4 << 20), StandardCharsets.UTF_8));
            }
            String[] abis = Build.SUPPORTED_ABIS;
            String stable = null; // the newest stable release's version
            for (int i = 0; i < releases.length() && stable == null; i++) {
                JSONObject rel = releases.getJSONObject(i);
                if (rel.optBoolean("draft") || rel.optBoolean("prerelease")) continue;
                stable = versionOf(rel.optString("tag_name"));
                if (stable == null) stable = versionOf(rel.optString("name"));
            }
            boolean beta = s.beta != null ? s.beta : wantsBeta(s.pkg, installed, stable);
            s.betaNow = beta;
            s.seenInstalled = installed;
            for (int i = 0; i < releases.length(); i++) {
                JSONObject rel = releases.getJSONObject(i);
                if (rel.optBoolean("draft") || rel.optBoolean("prerelease") && !beta) continue;
                List<String> names = new ArrayList<>();
                Map<String, JSONObject> byName = new HashMap<>();
                JSONArray assets = rel.optJSONArray("assets");
                for (int j = 0; assets != null && j < assets.length(); j++) {
                    JSONObject a = assets.getJSONObject(j);
                    String name = a.optString("name");
                    if (!name.toLowerCase(Locale.ROOT).endsWith(".apk")) continue;
                    names.add(name);
                    byName.put(name, a);
                }
                String pick = pickAsset(names, abis, s.pattern, beta);
                if (pick == null) continue;
                JSONObject a = byName.get(pick);
                String newUrl = a.optString("browser_download_url");
                s.tag = rel.optString("tag_name");
                s.version = versionOf(s.tag);
                if (s.version == null) s.version = versionOf(rel.optString("name"));
                s.assetName = pick;
                s.assetUrl = newUrl;
                s.size = a.optLong("size");
                s.assets = names;
                s.etag = etag;
                s.state = keepWrong(s.state);
                return;
            }
            s.state = "noapk";
            s.etag = null;
        } catch (Exception e) {
            Log.w(TAG, "check " + s.repo + " failed: " + e);
            s.state = "failed";
        }
    }

    /** A wrong app or key found by verify stays until the app is followed again or another file is chosen. */
    private static String keepWrong(String state) {
        return "other_app".equals(state) || "other_key".equals(state) ? state : "ok";
    }

    /**
     * Downloads the chosen file once and checks it is the installed app, signed by the same key.
     * The file is always deleted again. Without room for it, the check waits for the next time.
     */
    private static void verify(Context context, Sub s) {
        File f = new File(context.getCacheDir(), VERIFY_FILE);
        Store.delete(f);
        try {
            if (freeSpace(context.getCacheDir()) - s.size < 200L * 1024 * 1024) return; // not now: stays unverified
            HttpURLConnection c = open(s.assetUrl);
            c.setReadTimeout(30_000);
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[64 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            PackageManager pm = context.getPackageManager();
            @SuppressWarnings("deprecation")
            PackageInfo archive = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNATURES);
            if (archive == null) {
                s.state = "noapk";
                return;
            }
            if (!s.pkg.equals(archive.packageName)) {
                s.state = "other_app";
                return;
            }
            Boolean same = sameSigner(pm, s.pkg, archive);
            if (same == null) { // this Android can't tell: Android itself still refuses a wrong key on install
                s.state = "ok";
                s.verified = false;
            } else if (same) {
                s.state = "ok";
                s.verified = true;
            } else {
                s.state = "other_key";
            }
        } catch (Exception e) {
            Log.w(TAG, "verify " + s.repo + " failed: " + e);
        } finally {
            Store.delete(f);
        }
    }

    /** True / false, or null when the signatures can't be read (Android 7 can't from a file). */
    @SuppressWarnings("deprecation")
    private static Boolean sameSigner(PackageManager pm, String pkg, PackageInfo archive) throws PackageManager.NameNotFoundException {
        Signature[] theirs = archive.signatures;
        if (theirs == null || theirs.length == 0) return null;
        Signature[] ours = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
        if (ours == null || ours.length == 0) return null;
        return Arrays.equals(sorted(ours), sorted(theirs));
    }

    private static String[] sorted(Signature[] sigs) {
        String[] s = new String[sigs.length];
        for (int i = 0; i < sigs.length; i++) s[i] = sigs[i].toCharsString();
        Arrays.sort(s);
        return s;
    }

    /**
     * Leftovers of a check or an update cut off by a killed process or a power cut: the checked
     * file, and update sessions (GitHub apps' and Glass's own) never committed: their download ran
     * in this process, now gone.
     * Called once when the home screen's process starts. Blocking but quick.
     */
    static void cleanUp(Context context) {
        Store.delete(new File(context.getCacheDir(), VERIFY_FILE));
        try {
            PackageInstaller installer = context.getPackageManager().getPackageInstaller();
            for (PackageInstaller.SessionInfo info : installer.getMySessions()) {
                String app = info.getAppPackageName();
                if (app == null) continue; // a Push APK: ApkPush.sweep looks after those
                // committed: the TV is asking about it (its answer still arrives). Before Android 10 a
                // session being written is all that can be told apart: the rest goes
                boolean keep = Build.VERSION.SDK_INT >= 29 ? info.isCommitted() : info.isActive();
                if (!keep) {
                    try {
                        installer.abandonSession(info.getSessionId());
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "clean-up failed: " + e);
        }
    }

    // ---------------------------------------------------------------- what's newer

    /** The installed versionName, or null if the app isn't installed (or Glass can't see it). */
    static String installedVersion(Context context, String pkg) {
        try {
            String v = context.getPackageManager().getPackageInfo(pkg, 0).versionName;
            return v == null ? "" : v;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    static String label(Context context, String pkg) {
        try {
            PackageManager pm = context.getPackageManager();
            return String.valueOf(pm.getApplicationInfo(pkg, 0).loadLabel(pm));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    /** Followed apps with a newer release ready to install. */
    static List<Sub> updates(Context context) {
        List<Sub> out = new ArrayList<>();
        for (Sub s : load(context)) if (hasUpdate(context, s)) out.add(s);
        return out;
    }

    static boolean hasUpdate(Context context, Sub s) {
        if (!"ok".equals(s.state) || s.assetUrl == null) return false;
        String installed = installedVersion(context, s.pkg);
        return installed != null && isNewer(s.tag, installed, s.installedTag);
    }

    // ---------------------------------------------------------------- installing

    /** Streams the release into an install session for that app only, and commits it; the TV then asks. Blocking. */
    static void install(Context context, Sub s, IntConsumer percent) throws Exception {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(s.pkg); // marks it as an update of this app (and not a Push APK: see ApkPush.sweep)
        if (s.size > 0) params.setSize(s.size);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            HttpURLConnection c = open(s.assetUrl);
            c.setReadTimeout(30_000);
            long size = c.getContentLengthLong();
            try (InputStream in = c.getInputStream(); OutputStream out = session.openWrite("base.apk", 0, size)) {
                byte[] buf = new byte[64 * 1024];
                long done = 0;
                int shown = -1;
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    done += n;
                    int now = size > 0 ? (int) (done * 100 / size) / 10 * 10 : -1;
                    if (now != shown) percent.accept(shown = now);
                }
                session.fsync(out);
            }
            Intent result = new Intent(context, Result.class).putExtra("pkg", s.pkg).putExtra("tag", s.tag)
                    .putExtra("version", s.version == null ? s.tag : s.version);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(PendingIntent.getBroadcast(context, id, result, flags).getIntentSender());
        } catch (Exception e) {
            try {
                installer.abandonSession(id);
            } catch (RuntimeException ignored) {
            }
            throw e;
        }
    }

    /** Android's answer: the TV's confirm screen, then a notice on the home screen either way. */
    public static final class Result extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            int st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            String pkg = intent.getStringExtra("pkg"), tag = intent.getStringExtra("tag");
            String version = intent.getStringExtra("version");
            if (pkg == null) return;
            Context text = Lang.wrap(context);
            String name = label(context, pkg), notice;
            if (st == PackageInstaller.STATUS_SUCCESS) {
                PendingResult pending = goAsync();
                net.execute(() -> {
                    edit(context, pkg, x -> x.installedTag = tag);
                    pending.finish();
                });
                notice = text.getString(R.string.notice_gh_installed, name, version);
            } else {
                String m = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Log.w(TAG, "install failed: " + st + " " + m);
                String why = ApkPush.reason(st, m);
                int res = "cancelled".equals(why) ? R.string.gh_failed_cancelled
                        : "conflict".equals(why) ? R.string.gh_failed_key
                        : "older".equals(why) ? R.string.gh_failed_older
                        : "space".equals(why) ? R.string.gh_failed_space : R.string.gh_failed;
                notice = text.getString(res, name);
            }
            context.startActivity(new Intent(context, HomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("updateFailed", notice));
        }
    }

    // ---------------------------------------------------------------- network

    /**
     * The release notes (Markdown) of one release, for the TV's panel before updating: "" when it has none, null
     * when GitHub can't be reached. Blocking.
     */
    static String releaseNotes(String repo, String tag) {
        if (repo == null || tag == null) return null;
        try {
            HttpURLConnection c = open("https://api.github.com/repos/" + repo + "/releases/tags/"
                    + java.net.URLEncoder.encode(tag, "UTF-8").replace("+", "%20"));
            c.setConnectTimeout(5000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() != 200) return null;
            JSONObject rel;
            try (InputStream in = c.getInputStream()) {
                rel = new JSONObject(new String(readAll(in, 1 << 20), StandardCharsets.UTF_8));
            }
            return rel.isNull("body") ? "" : rel.optString("body", "");
        } catch (Exception e) {
            Log.w(TAG, "release notes " + repo + " failed: " + e);
            return null;
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        if (url == null) throw new IOException("missing url");
        URL parsed = new URL(url);
        if (!"https".equalsIgnoreCase(parsed.getProtocol())) throw new IOException("HTTPS required");
        HttpURLConnection c = (HttpURLConnection) parsed.openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(15_000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "GlassProLauncher");
        return c;
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        for (int n; (n = in.read(buf)) > 0; ) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new IOException("too big");
        }
        return out.toByteArray();
    }

    private static long freeSpace(File dir) {
        try {
            return new StatFs(dir.getPath()).getAvailableBytes();
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- pure rules (tested on the computer)

    private static final Pattern REPO = Pattern.compile("([A-Za-z0-9](?:[A-Za-z0-9-]{0,38}))/([A-Za-z0-9._-]{1,100})");

    /** "owner/repo" from that or from a github.com address; null if it isn't one. */
    static String parseRepo(String input) {
        if (input == null) return null;
        String s = input.trim();
        s = s.replaceFirst("^(?i)(https?://)?(www\\.)?github\\.com/", "");
        s = s.replaceFirst("(?i)\\.git$", "").replaceFirst("/+$", "");
        String[] parts = s.split("/");
        if (parts.length < 2) return null;
        String candidate = parts[0] + "/" + parts[1];
        if (parts[1].equals(".") || parts[1].equals("..")) return null;
        return REPO.matcher(candidate).matches() ? candidate : null;
    }

    /** ABIs as release files name them, the longest spellings first so "x86_64" isn't read as "x86". */
    private static final String[][] ABI_NAMES = {
            {"arm64-v8a", "arm64-v8a", "arm64_v8a", "aarch64", "arm64", "armv8"},
            {"armeabi-v7a", "armeabi-v7a", "armeabi_v7a", "armeabi", "armv7a", "armv7", "arm32"},
            {"x86_64", "x86_64", "x86-64", "amd64", "x64"},
            {"x86", "x86", "i686", "i386"},
    };

    /**
     * The release file to install: one matching the learned rule if there is one; otherwise the
     * best for this TV. Files for a processor the TV can't run are never picked. Null if none fits.
     */
    static String pickAsset(List<String> names, String[] abis, String pattern) {
        return pickAsset(names, abis, pattern, false);
    }

    /** beta: a file named as a beta is preferred (otherwise one that isn't). */
    static String pickAsset(List<String> names, String[] abis, String pattern, boolean beta) {
        if (pattern != null) {
            try {
                Pattern p = Pattern.compile(pattern);
                for (String n : names) if (p.matcher(n).matches()) return n;
            } catch (PatternSyntaxException ignored) {
            }
        }
        String best = null;
        int bestScore = Integer.MIN_VALUE;
        for (String n : names) {
            if (!n.toLowerCase(Locale.ROOT).endsWith(".apk")) continue;
            int score = score(n, abis);
            if (score >= 0 && BETA.matcher(n.toLowerCase(Locale.ROOT)).find()) score += beta ? 3 : -3;
            if (score > bestScore) {
                best = n;
                bestScore = score;
            }
        }
        return bestScore == Integer.MIN_VALUE || bestScore < 0 ? null : best;
    }

    static int score(String name, String[] abis) {
        String n = name.toLowerCase(Locale.ROOT);
        List<String> mentioned = new ArrayList<>();
        String rest = n;
        for (String[] abi : ABI_NAMES) {
            for (int i = 1; i < abi.length; i++) {
                if (rest.contains(abi[i])) {
                    mentioned.add(abi[0]);
                    rest = rest.replace(abi[i], " ");
                }
            }
        }
        int score;
        if (mentioned.isEmpty()) {
            score = n.contains("universal") || n.contains("fat") ? 60 : 50;
        } else {
            int rank = -1;
            for (int i = 0; i < abis.length && rank < 0; i++) if (mentioned.contains(abis[i])) rank = i;
            if (rank < 0) return -1000; // not for this processor
            score = 100 - rank * 10;
        }
        if (n.matches(".*(\\b|_|-)(tv|leanback|androidtv|firetv|atv)(\\b|_|-|\\.).*")) score += 5;
        if (n.contains("mobile") || n.contains("phone")) score -= 20;
        if (n.contains("debug")) score -= 30;
        if (n.contains("unsigned")) score -= 40;
        return score;
    }

    /** A rule matching this file name in later releases: the version in it may change, nothing else. */
    static String patternFor(String name) {
        Matcher m = Pattern.compile("(?<![A-Za-z0-9])[vV]?\\d+(?:\\.\\d+)*(?![A-Za-z0-9])").matcher(name);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(Pattern.quote(name.substring(last, m.start())));
            sb.append("[vV]?\\d+(?:\\.\\d+)*");
            last = m.end();
        }
        sb.append(Pattern.quote(name.substring(last)));
        return sb.toString();
    }

    /** A beta, alpha, release candidate or nightly in a version, file or package name. */
    private static final Pattern BETA = Pattern.compile(
            "(?<![a-z])(beta|alpha|rc|pre|preview|nightly|canary|dev)(?![a-z])");
    /** The same in a package name, without words a package often starts with ("dev.someone.app"). */
    private static final Pattern BETA_PACKAGE = Pattern.compile("(?<![a-z])(beta|alpha|nightly|canary)(?![a-z])");

    /**
     * Whether an app wants betas when nothing was chosen on the phone: its package or installed
     * version is named as a beta, or the installed version is newer than the newest stable release
     * (a beta was installed by hand).
     */
    static boolean wantsBeta(String pkg, String installedVersion, String newestStable) {
        if (pkg != null && BETA_PACKAGE.matcher(pkg.toLowerCase(Locale.ROOT)).find()) return true;
        if (installedVersion == null) return false;
        if (BETA.matcher(installedVersion.toLowerCase(Locale.ROOT)).find()) return true;
        String i = versionOf(installedVersion);
        if (i == null || newestStable == null) return false;
        try {
            return Updater.compare(i, newestStable) > 0;
        } catch (NumberFormatException e) { // a part too long to be a version
            return false;
        }
    }

    /** The first version number in a tag or versionName ("v29.34-beta" → "29.34"), or null. */
    static String versionOf(String s) {
        if (s == null) return null;
        Matcher m = Pattern.compile("\\d+(?:\\.\\d+)*").matcher(s);
        return m.find() ? m.group() : null;
    }

    /**
     * Whether the release with this tag is newer than what is installed. Numbers when both have one
     * (so an older version put back by hand is offered the update again); otherwise only a tag other
     * than the one Glass last installed (a tag without numbers can't be compared).
     */
    static boolean isNewer(String tag, String installedVersion, String installedTag) {
        if (tag == null) return false;
        String t = versionOf(tag), i = versionOf(installedVersion);
        if (t != null && i != null) {
            try {
                return Updater.compare(t, i) > 0;
            } catch (NumberFormatException ignored) { // a part too long to be a version (a date-time stamp)
            }
        }
        return installedTag != null && !tag.equals(installedTag);
    }

    private GitHubApps() {}
}
