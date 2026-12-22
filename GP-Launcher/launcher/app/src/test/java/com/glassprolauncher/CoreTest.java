package com.glassprolauncher;

import static org.junit.Assert.*;

import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.DecoderResult;
import com.google.zxing.qrcode.decoder.Decoder;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

/** The home screen's pure logic: QR codes, settings, tiers, safe mode, blur, atomic files. */
public class CoreTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    // ---------------------------------------------------------------- QR

    private static String decode(QrCode qr) throws Exception {
        BitMatrix m = new BitMatrix(qr.size);
        for (int y = 0; y < qr.size; y++) for (int x = 0; x < qr.size; x++) if (qr.get(x, y)) m.set(x, y);
        DecoderResult r = new Decoder().decode(m);
        return r.getText();
    }

    @Test public void qrRoundTripsTypicalUrls() throws Exception {
        String[] urls = {
                "http://192.168.1.20:8080/#k=AbCdEfGhIjKlMnOpQrStUv",
                "http://10.0.0.5:8888/#k=_-_-_-_-_-_-_-_-_-_-_-",
                "http://172.16.254.254:65535/#k=0123456789abcdefABCDEF",
                "a",
                "",
        };
        for (String url : urls) {
            for (int ecc = QrCode.ECC_L; ecc <= QrCode.ECC_H; ecc++) {
                assertEquals(url, decode(QrCode.encode(url, ecc)));
            }
        }
    }

    @Test public void qrRoundTripsEveryVersionSize() throws Exception {
        StringBuilder sb = new StringBuilder();
        int lastVersion = 0;
        for (int len = 1; len <= 2300; len += 37) {
            while (sb.length() < len) sb.append((char) ('A' + sb.length() % 26));
            String text = sb.toString();
            QrCode qr = QrCode.encode(text, QrCode.ECC_M);
            assertTrue(qr.version >= lastVersion);
            lastVersion = qr.version;
            assertEquals(text, decode(qr));
        }
        assertTrue("reached large versions", lastVersion >= 30);
    }

    @Test public void qrUtf8() throws Exception {
        String text = "電視 · テレビ · ТВ";
        assertEquals(text, decode(QrCode.encode(text, QrCode.ECC_Q)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void qrTooLong() {
        char[] c = new char[3000];
        Arrays.fill(c, 'x');
        QrCode.encode(new String(c), QrCode.ECC_H);
    }

    // ---------------------------------------------------------------- Advanced settings

    @Test public void advancedDefaultsAndValidation() {
        Properties p = new Properties();
        Advanced a = Advanced.fromProperties(p);
        assertEquals(Advanced.GLASS_BASIC, a.glass);
        assertEquals(Advanced.GLOW_AUTO, a.glow);
        assertEquals(Advanced.TIER_AUTO, a.tier);
        p.setProperty("glass", " frost ");
        p.setProperty("glow", "rainbow");
        p.setProperty("quality", "saver");
        p.setProperty("tier", "ultra");
        p.setProperty("changedAt", "-5");
        a = Advanced.fromProperties(p);
        assertEquals(Advanced.GLASS_FROST, a.glass);
        assertEquals(Advanced.GLOW_AUTO, a.glow); // unknown value falls back
        assertEquals(Advanced.QUALITY_SAVER, a.quality);
        assertEquals(Advanced.TIER_AUTO, a.tier);
        assertEquals(0, a.changedAt);
        p.setProperty("changedAt", "not a number");
        assertEquals(0, Advanced.fromProperties(p).changedAt);
    }

    @Test public void advancedDockAndClearGlass() throws Exception {
        Advanced a = Advanced.fromProperties(new Properties());
        assertEquals(100, a.dockSize);
        assertEquals(Advanced.HIDE_OFF, a.dockHide);
        assertFalse(a.hideWhenIdle());
        assertFalse(a.clearOn());
        Properties p = new Properties();
        p.setProperty("glass", "clear");
        p.setProperty("dockSize", "65");
        p.setProperty("dockHide", "idle");
        a = Advanced.fromProperties(p);
        assertTrue(a.clearOn());
        assertFalse(a.frostOn(true)); // clear is its own style, not frost
        assertEquals(65, a.dockSize);
        assertTrue(a.hideWhenIdle());
        File dir = java.nio.file.Files.createTempDirectory("adv").toFile();
        a.save(dir);
        Advanced b = Advanced.load(dir);
        assertEquals(Advanced.GLASS_CLEAR, b.glass);
        assertEquals(65, b.dockSize);
        assertEquals(Advanced.HIDE_IDLE, b.dockHide);
        p.setProperty("dockHide", "always");
        for (String bad : new String[] {"huge", "55", "105", "72", "-75", ""}) {
            p.setProperty("dockSize", bad);
            assertEquals(bad, 100, Advanced.fromProperties(p).dockSize); // unknown values fall back
        }
        a = Advanced.fromProperties(p);
        assertEquals(Advanced.HIDE_OFF, a.dockHide);
    }

    @Test public void advancedIdleFade() throws Exception {
        Advanced a = Advanced.fromProperties(new Properties());
        assertEquals(10, a.fadeSeconds);
        assertFalse(a.fadeClock);
        Properties p = new Properties();
        p.setProperty("fadeSeconds", "30");
        p.setProperty("fadeClock", "on");
        File dir = java.nio.file.Files.createTempDirectory("fade").toFile();
        Advanced.fromProperties(p).save(dir);
        Advanced b = Advanced.load(dir);
        assertEquals(30, b.fadeSeconds);
        assertTrue(b.fadeClock);
        for (String bad : new String[] {"0", "15", "61", "ten", ""}) {
            p.setProperty("fadeSeconds", bad);
            assertEquals(bad, 10, Advanced.fromProperties(p).fadeSeconds);
        }
        p.setProperty("fadeClock", "maybe");
        assertFalse(Advanced.fromProperties(p).fadeClock);
    }

    @Test public void advancedClockSizeAndDockApps() throws Exception {
        Advanced a = Advanced.fromProperties(new Properties());
        assertEquals(100, a.clockSize);
        assertEquals(4, a.dockApps);
        Properties p = new Properties();
        p.setProperty("clockSize", "60");
        p.setProperty("dockApps", "6");
        a = Advanced.fromProperties(p);
        assertEquals(60, a.clockSize);
        assertEquals(6, a.dockApps);
        File dir = java.nio.file.Files.createTempDirectory("adv").toFile();
        a.save(dir);
        Advanced b = Advanced.load(dir);
        assertEquals(60, b.clockSize);
        assertEquals(6, b.dockApps);
        for (String bad : new String[] {"55", "105", "72", "big", ""}) {
            p.setProperty("clockSize", bad);
            assertEquals(bad, 100, Advanced.fromProperties(p).clockSize); // unknown values fall back
        }
        for (String bad : new String[] {"3", "7", "0", "five", ""}) {
            p.setProperty("dockApps", bad);
            assertEquals(bad, 4, Advanced.fromProperties(p).dockApps);
        }
    }

    @Test public void advancedOldCompactDockBecomes75() {
        Properties p = new Properties();
        p.setProperty("dock", "compact");
        assertEquals(Advanced.DOCK_OLD_COMPACT, Advanced.fromProperties(p).dockSize);
        p.setProperty("dock", "normal");
        assertEquals(100, Advanced.fromProperties(p).dockSize);
        p.setProperty("dockSize", "80"); // the new key wins
        p.setProperty("dock", "compact");
        assertEquals(80, Advanced.fromProperties(p).dockSize);
        assertFalse(Advanced.fromProperties(p).toProperties().containsKey("dock"));
    }

    @Test public void advancedRoundTripAndRules() throws Exception {
        File dir = tmp.newFolder();
        Advanced a = new Advanced();
        a.glass = Advanced.GLASS_FROST;
        a.glow = Advanced.GLOW_OFF;
        a.tier = DeviceTier.HIGH;
        a.changedAt = 1234;
        a.save(dir);
        Advanced b = Advanced.load(dir);
        assertEquals(a.glass, b.glass);
        assertEquals(a.glow, b.glow);
        assertEquals(a.tier, b.tier);
        assertEquals(1234, b.changedAt);

        Advanced auto = new Advanced();
        assertTrue(auto.glowOn(false));
        assertFalse(auto.glowOn(true)); // auto: off over the user's own background
        auto.glow = Advanced.GLOW_ON;
        assertTrue(auto.glowOn(true));
        auto.glass = Advanced.GLASS_FROST;
        assertFalse(auto.frostOn(false)); // nothing to blur
        assertTrue(auto.frostOn(true));
    }

    // ---------------------------------------------------------------- device tier

    private static DeviceTier.Specs specs(int sdk, long ram, boolean lowRam, boolean hevc4k, String chip) {
        DeviceTier.Specs s = new DeviceTier.Specs();
        s.sdk = sdk;
        s.ramMb = ram;
        s.lowRam = lowRam;
        s.hevc4k = hevc4k;
        s.chip = chip;
        s.uiWidth = 1920;
        s.uiHeight = 1080;
        return s;
    }

    @Test public void classify() {
        assertEquals(DeviceTier.ENTRY, DeviceTier.classify(specs(30, 1800, false, true, ""))); // Fire TV 1.8 GB
        assertEquals(DeviceTier.ENTRY, DeviceTier.classify(specs(30, 4096, true, true, "")));
        assertEquals(DeviceTier.ENTRY, DeviceTier.classify(specs(25, 4096, false, true, "")));
        assertEquals(DeviceTier.ENTRY, DeviceTier.classify(specs(30, 4096, false, true, "Amlogic S905W")));
        assertEquals(DeviceTier.ENTRY, DeviceTier.classify(specs(30, 4096, false, true, "allwinner h6")));
        assertEquals(DeviceTier.MID, DeviceTier.classify(specs(30, 2800, false, true, "")));
        assertEquals(DeviceTier.MID, DeviceTier.classify(specs(30, 4096, false, false, "")));
        assertEquals(DeviceTier.HIGH, DeviceTier.classify(specs(30, 3072, false, true, "tegra x1")));
        assertFalse(DeviceTier.weakChip("mt8693h3x"));
        assertFalse(DeviceTier.weakChip(null));
        assertTrue(DeviceTier.weakChip("rk3318-box"));
    }

    @Test public void tierDropsAfterSteadyJank() {
        DeviceTier.Specs s = specs(30, 4096, false, true, "");
        Advanced auto = new Advanced();
        DeviceTier.Measured m = new DeviceTier.Measured();
        assertEquals(DeviceTier.HIGH, DeviceTier.effective(auto, s, m));
        for (int i = 0; i < DeviceTier.BAD_WINDOWS_TO_DROP - 1; i++) DeviceTier.recordWindow(m, s, auto, 0.5f);
        assertNull(m.tier);
        DeviceTier.recordWindow(m, s, auto, 0.5f);
        assertEquals(DeviceTier.MID, m.tier);
        assertTrue(m.droppedNotice);
        // a smooth window in between starts the count again
        m.droppedNotice = false;
        DeviceTier.recordWindow(m, s, auto, 0.5f);
        DeviceTier.recordWindow(m, s, auto, 0.05f);
        DeviceTier.recordWindow(m, s, auto, 0.5f);
        DeviceTier.recordWindow(m, s, auto, 0.5f);
        assertEquals(DeviceTier.MID, m.tier);
        DeviceTier.recordWindow(m, s, auto, 0.5f);
        assertEquals(DeviceTier.ENTRY, m.tier);
        for (int i = 0; i < 10; i++) DeviceTier.recordWindow(m, s, auto, 0.9f);
        assertEquals(DeviceTier.ENTRY, m.tier); // never below entry
    }

    @Test public void manualTierIsNeverChanged() {
        DeviceTier.Specs s = specs(30, 4096, false, true, "");
        Advanced manual = new Advanced();
        manual.tier = DeviceTier.HIGH;
        DeviceTier.Measured m = new DeviceTier.Measured();
        for (int i = 0; i < 20; i++) DeviceTier.recordWindow(m, s, manual, 0.9f);
        assertNull(m.tier);
        assertFalse(m.droppedNotice);
        assertEquals(DeviceTier.HIGH, DeviceTier.effective(manual, s, m));
    }

    @Test public void smoothRunSuggestsUpgradeOnlyAboveFloor() {
        Advanced auto = new Advanced();
        DeviceTier.Specs weak = specs(30, 1800, false, true, ""); // entry; floor for mid is 1536 MB
        DeviceTier.Measured m = new DeviceTier.Measured();
        for (int i = 0; i < DeviceTier.GOOD_WINDOWS_TO_SUGGEST; i++) DeviceTier.recordWindow(m, weak, auto, 0f);
        assertEquals(DeviceTier.MID, m.suggestion);
        assertNull(m.tier); // only suggested: the user accepts it on the phone page

        DeviceTier.Specs tiny = specs(30, 1024, false, true, "");
        DeviceTier.Measured t = new DeviceTier.Measured();
        for (int i = 0; i < 30; i++) DeviceTier.recordWindow(t, tiny, auto, 0f);
        assertNull(t.suggestion);
    }

    @Test public void memoryIsOnlyAFloor() {
        Advanced auto = new Advanced();
        // a 1.8 GB TV measured at mid that keeps running smoothly is offered high (memory no longer caps it)
        DeviceTier.Specs fire = specs(30, 1800, false, true, "");
        DeviceTier.Measured m = new DeviceTier.Measured();
        m.tier = DeviceTier.MID;
        for (int i = 0; i < DeviceTier.GOOD_WINDOWS_TO_SUGGEST; i++) DeviceTier.recordWindow(m, fire, auto, 0f);
        assertEquals(DeviceTier.HIGH, m.suggestion);
        assertEquals(DeviceTier.ENTRY, DeviceTier.classify(fire)); // the first guess is still careful
    }

    @Test public void lastLateSaved() throws Exception {
        File dir = tmp.newFolder();
        DeviceTier.Measured m = new DeviceTier.Measured();
        assertEquals(-1, m.lastLate);
        m.lastLate = 31;
        m.lateTier = DeviceTier.HIGH;
        m.save(dir);
        DeviceTier.Measured n = DeviceTier.Measured.load(dir);
        assertEquals(31, n.lastLate);
        assertEquals(DeviceTier.HIGH, n.lateTier);
    }

    @Test public void measuredSaveLoad() throws Exception {
        File dir = tmp.newFolder();
        DeviceTier.Measured m = new DeviceTier.Measured();
        m.tier = DeviceTier.MID;
        m.suggestion = DeviceTier.HIGH;
        m.badWindows = 2;
        m.droppedNotice = true;
        m.save(dir);
        DeviceTier.Measured n = DeviceTier.Measured.load(dir);
        assertEquals(DeviceTier.MID, n.tier);
        assertEquals(DeviceTier.HIGH, n.suggestion);
        assertEquals(2, n.badWindows);
        assertTrue(n.droppedNotice);
        Files.write(new File(dir, "tier.properties").toPath(), "tier=ultra\nbad=x\n".getBytes(StandardCharsets.UTF_8));
        n = DeviceTier.Measured.load(dir);
        assertNull(n.tier);
        assertEquals(0, n.badWindows);
    }

    // ---------------------------------------------------------------- safe mode

    @Test public void safeModeDecision() {
        long now = 1_000_000;
        assertFalse(SafeMode.shouldRevert(Collections.emptyList(), 0, now));
        assertFalse(SafeMode.shouldRevert(Arrays.asList(now - 1000), now - 5000, now));
        assertTrue(SafeMode.shouldRevert(Arrays.asList(now - 1000, now - 500), now - 5000, now)); // 2 after a change
        assertFalse(SafeMode.shouldRevert(Arrays.asList(now - 1000, now - 500), 0, now)); // no change: needs 3
        assertTrue(SafeMode.shouldRevert(Arrays.asList(now - 100_000, now - 1000, now - 500), 0, now));
        assertFalse(SafeMode.shouldRevert(Arrays.asList(now - 500_000, now - 400_000, now - 300_000), 0, now)); // old
        assertFalse(SafeMode.shouldRevert(Arrays.asList(now + 60_000, now + 70_000, now + 80_000), 0, now)); // clock jumped
    }

    @Test public void safeModeRevertsAfterCrashLoop() throws Exception {
        File dir = tmp.newFolder();
        Files.write(new File(dir, "background.mp4").toPath(), new byte[] {1, 2, 3});
        Advanced a = new Advanced();
        a.glass = Advanced.GLASS_FROST;
        a.changedAt = 1_000;
        a.save(dir);
        assertFalse(SafeMode.onStart(dir, 2_000)); // first start: nothing yet
        // crashed before ready (the mark stays): counted as a crash at the next start
        assertFalse(SafeMode.onStart(dir, 3_000));
        assertTrue(SafeMode.onStart(dir, 4_000));
        assertFalse(new File(dir, "background.mp4").exists());
        assertTrue(new File(dir, "safe/background.mp4").exists());
        Advanced after = Advanced.load(dir);
        assertEquals(Advanced.GLASS_BASIC, after.glass);
        assertEquals(0, after.changedAt);
    }

    @Test public void safeModeReadyMeansNoCrash() throws Exception {
        File dir = tmp.newFolder();
        long t = 10_000;
        for (int i = 0; i < 6; i++) {
            assertFalse(SafeMode.onStart(dir, t));
            SafeMode.ready(dir);
            t += 1000;
        }
    }

    // ---------------------------------------------------------------- background maths

    @Test public void centerCrop() {
        assertArrayEquals(new int[] {0, 0, 1920, 1080}, Background.centerCrop(1920, 1080, 1920, 1080));
        assertArrayEquals(new int[] {0, 0, 3840, 2160}, Background.centerCrop(3840, 2160, 1920, 1080));
        int[] r = Background.centerCrop(1000, 1000, 1920, 1080); // square picture: top and bottom cut
        assertEquals(0, r[0]);
        assertEquals(1000, r[2]);
        assertEquals(563, r[3] - r[1], 1);
        r = Background.centerCrop(1080, 1920, 1920, 1080); // portrait
        assertEquals(1080, r[2] - r[0]);
        assertEquals(608, r[3] - r[1], 1);
    }

    @Test public void blurKeepsFlatColourAndSpreadsEdges() {
        int w = 64, h = 36;
        int[] px = new int[w * h];
        Arrays.fill(px, 0xFF336699);
        Background.blur(px, w, h, Background.BLUR_RADIUS, Background.BLUR_PASSES);
        for (int c : px) assertEquals(0xFF336699, c);
        Arrays.fill(px, 0xFF000000);
        for (int y = 0; y < h; y++) for (int x = w / 2; x < w; x++) px[y * w + x] = 0xFFFFFFFF;
        Background.blur(px, w, h, Background.BLUR_RADIUS, Background.BLUR_PASSES);
        int mid = px[(h / 2) * w + w / 2] & 0xFF;
        assertTrue(mid > 60 && mid < 200);
        assertEquals(0, px[0] & 0xFF);
        assertEquals(0xFF, px[w - 1] & 0xFF);
        for (int c : px) assertEquals(0xFF, c >>> 24); // stays opaque
        Background.blur(new int[1], 1, 1, 6, 3); // tiny images are fine
        assertFalse(Background.liveFrost(DeviceTier.HIGH, 30)); // GPU blur only: Android 12+
        assertTrue(Background.liveFrost(DeviceTier.HIGH, 31));
        assertFalse(Background.liveFrost(DeviceTier.MID, 30));
        assertTrue(Background.liveFrost(DeviceTier.MID, 31)); // GPU blur only
        assertFalse(Background.liveFrost(DeviceTier.ENTRY, 34));
        assertFalse(Background.frostOverVideo(30)); // a still blur under a moving video: clear glass instead
        assertTrue(Background.frostOverVideo(31));
        assertEquals(10.36f, Background.gpuBlurRadius(Background.BLUR_RADIUS), 0.05f); // same softness as the CPU blur
        assertEquals(5.13f, Background.gpuBlurRadius(Background.BLUR_RADIUS_LIGHT), 0.05f); // mid and high: lighter
    }

    // ---------------------------------------------------------------- atomic files

    @Test public void storeWritesWholeFilesOnly() throws Exception {
        File dir = tmp.newFolder();
        File f = new File(dir, "names.txt");
        Store.writeText(f, "one");
        Store.writeText(f, "two");
        assertEquals("two", new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        String[] left = dir.list();
        assertEquals(Collections.singletonList("names.txt"), Arrays.asList(left)); // no temp files left behind
        assertNull(Store.read(f, 2)); // over the limit
        assertArrayEquals("two".getBytes(StandardCharsets.UTF_8), Store.read(f, 3));
        Properties p = new Properties();
        p.setProperty("a", "b");
        File props = new File(dir, "x/y.properties");
        Store.writeProperties(props, p);
        assertEquals("b", Store.readProperties(props).getProperty("a"));
        assertTrue(Store.readProperties(new File(dir, "missing")).isEmpty());
        Store.delete(new File(dir, "x"));
        assertFalse(new File(dir, "x").exists());
    }

    // ---------------------------------------------------------------- Push APK

    @Test public void apkPushChecksAndNamesSplits() {
        assertTrue(ApkPush.isZip(new byte[]{'P', 'K', 3, 4}));
        assertFalse(ApkPush.isZip(new byte[]{'<', 'h', 't', 'm'})); // an error page saved as .apk
        assertFalse(ApkPush.isZip(new byte[]{'P', 'K'}));
        java.util.Set<String> taken = new java.util.HashSet<>();
        assertEquals("base.apk", ApkPush.splitName("base.apk", taken));
        assertEquals("config.arm64_v8a.apk", ApkPush.splitName("splits/config.arm64_v8a.apk", taken));
        assertEquals("2_base.apk", ApkPush.splitName("other/base.apk", taken)); // same name twice: still two splits
        assertEquals("_.._evil_.apk", ApkPush.splitName("x/_.._evil_.apk", taken));
        assertEquals("a_b_.apk", ApkPush.splitName("a b?.apk", taken)); // only safe characters
        assertTrue(ApkPush.splitName(new String(new char[200]).replace('\0', 'x') + ".apk", taken).length() <= 80);
        assertEquals("cancelled", ApkPush.reason(android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED, null));
        assertEquals("conflict", ApkPush.reason(android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT, null));
        assertEquals("failed", ApkPush.reason(android.content.pm.PackageInstaller.STATUS_FAILURE, ""));
        // what Android 14 sends for an older version and for another signature
        assertEquals("older", ApkPush.reason(android.content.pm.PackageInstaller.STATUS_FAILURE_INVALID,
                "INSTALL_FAILED_VERSION_DOWNGRADE: Downgrade detected: Update version code 2 is older than current 3"));
        assertEquals("conflict", ApkPush.reason(android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT,
                "INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package signatures do not match"));
        assertEquals("invalid", ApkPush.reason(android.content.pm.PackageInstaller.STATUS_FAILURE_INVALID, "INSTALL_PARSE_FAILED_NOT_APK"));
    }

    @Test public void gitHubAppsPicksTheRightFile() {
        String[] arm64 = {"arm64-v8a", "armeabi-v7a", "armeabi"}, arm32 = {"armeabi-v7a", "armeabi"};
        String[] x86 = {"x86", "armeabi-v7a"};
        // SmartTube-style release: one file per processor
        List<String> st = Arrays.asList("SmartTube_stable_29.34_arm64-v8a.apk", "SmartTube_stable_29.34_armeabi-v7a.apk",
                "SmartTube_stable_29.34_x86.apk", "SmartTube_stable_29.34_universal.apk");
        assertEquals("SmartTube_stable_29.34_arm64-v8a.apk", GitHubApps.pickAsset(st, arm64, null));
        assertEquals("SmartTube_stable_29.34_armeabi-v7a.apk", GitHubApps.pickAsset(st, arm32, null));
        assertEquals("SmartTube_stable_29.34_x86.apk", GitHubApps.pickAsset(st, x86, null));
        // x86_64 is not x86
        assertEquals("app-universal.apk", GitHubApps.pickAsset(Arrays.asList("app-x86_64.apk", "app-universal.apk"), x86, null));
        // Never a file this processor can't run
        assertNull(GitHubApps.pickAsset(Arrays.asList("app-arm64-v8a.apk", "app-x86_64.apk"), arm32, null));
        assertNull(GitHubApps.pickAsset(Arrays.asList("notes.txt", "app.aab"), arm64, null));
        // A TV build before a phone one; a release build before a debug one
        assertEquals("app-tv-release.apk", GitHubApps.pickAsset(Arrays.asList("app-mobile-release.apk", "app-tv-release.apk"), arm64, null));
        assertEquals("app-release.apk", GitHubApps.pickAsset(Arrays.asList("app-debug.apk", "app-release.apk"), arm64, null));
        // The chosen file's rule follows it to the next release
        String rule = GitHubApps.patternFor("SmartTube_beta_29.34_armeabi-v7a.apk");
        List<String> next = Arrays.asList("SmartTube_stable_30.1_armeabi-v7a.apk", "SmartTube_beta_30.1_armeabi-v7a.apk",
                "SmartTube_beta_30.1_arm64-v8a.apk");
        assertEquals("SmartTube_beta_30.1_armeabi-v7a.apk", GitHubApps.pickAsset(next, arm64, rule));
        assertEquals("NewPipe_v0.27.6.apk", GitHubApps.pickAsset(Collections.singletonList("NewPipe_v0.27.6.apk"), arm64,
                GitHubApps.patternFor("NewPipe_v0.27.5.apk")));
        // "v7a" and "arm64" aren't versions: the rule keeps them
        assertFalse("app-arm64-v8a-2.0.apk".matches(GitHubApps.patternFor("app-armeabi-v7a-1.0.apk")));
    }

    @Test public void gitHubAppsReadsReposAndVersions() {
        String[] arm64 = {"arm64-v8a", "armeabi-v7a", "armeabi"};
        assertEquals("yuliskov/SmartTube", GitHubApps.parseRepo("yuliskov/SmartTube"));
        assertEquals("yuliskov/SmartTube", GitHubApps.parseRepo(" https://github.com/yuliskov/SmartTube/releases/latest "));
        assertEquals("TeamNewPipe/NewPipe", GitHubApps.parseRepo("github.com/TeamNewPipe/NewPipe.git"));
        assertNull(GitHubApps.parseRepo("SmartTube"));
        assertNull(GitHubApps.parseRepo("a/.."));
        assertNull(GitHubApps.parseRepo("-bad/name"));
        assertNull(GitHubApps.parseRepo("owner/re po"));

        assertTrue(GitHubApps.wantsBeta("com.liskovsoft.smarttubetv.beta", "32.97", "31.20"));
        assertTrue(GitHubApps.wantsBeta("com.example.app", "2.1.0-beta3", "2.0.0"));
        assertTrue(GitHubApps.wantsBeta("com.example.app", "32.97", "31.20")); // newer than any stable: a beta
        assertFalse(GitHubApps.wantsBeta("com.example.app", "31.20", "31.20"));
        assertFalse(GitHubApps.wantsBeta("dev.imranr.obtainium", "1.1.0", "1.1.0"));
        assertFalse(GitHubApps.wantsBeta("com.example.app", "1.0", null));
        List<String> both = Arrays.asList("SmartTube_stable_32.97_arm64-v8a.apk", "SmartTube_beta_32.97_arm64-v8a.apk");
        assertEquals("SmartTube_beta_32.97_arm64-v8a.apk", GitHubApps.pickAsset(both, arm64, null, true));
        assertEquals("SmartTube_stable_32.97_arm64-v8a.apk", GitHubApps.pickAsset(both, arm64, null, false));
        assertEquals("3.2", Updater.shown("3.2.0"));
        assertEquals("4.0", Updater.shown("4.0.0"));
        assertEquals("3.2.1", Updater.shown("3.2.1"));
        assertEquals("4.0", Updater.shown("4.0"));

        assertEquals("29.34", GitHubApps.versionOf("v29.34-beta"));
        assertNull(GitHubApps.versionOf("latest"));
        assertTrue(GitHubApps.isNewer("v29.35", "29.34", null));
        assertFalse(GitHubApps.isNewer("v29.34", "29.34", null));
        assertFalse(GitHubApps.isNewer("v1.9", "2.0", null));
        // The tag last installed by Glass is never offered again
        assertFalse(GitHubApps.isNewer("nightly-a", "1.0", "nightly-a"));
        // ...but an older version put back by hand gets the update offered again
        assertTrue(GitHubApps.isNewer("v0.29.3", "0.29.2", "v0.29.3"));
        // A tag without numbers: only once Glass has installed a release itself
        assertFalse(GitHubApps.isNewer("nightly-a", "release", null));
        assertTrue(GitHubApps.isNewer("nightly-b", "release", "nightly-a"));
        // A date-time stamp too long to compare doesn't crash the check
        assertFalse(GitHubApps.isNewer("build-20261213120000999", "20261212", null));
    }

    // ---------------------------------------------------------------- release notes (What's new, GitHub)

    @Test
    public void whatsNewPicksTheVersionsSection() {
        String log = "# Changelog\n\nIntro.\n\n## 4.2 · 2026-12-15\n\n### Fixed\n\n- One\n  wrapped\n\n## 4.1 · 2026-12-15\n\n- Old\n\n## 4.0.1\n\n- Patch\n";
        assertEquals("### Fixed\n\n- One\n  wrapped", ReleaseNotes.section(log, "4.2.0"));
        assertEquals("- Old", ReleaseNotes.section(log, "4.1.0"));
        assertEquals("- Patch", ReleaseNotes.section(log, "4.0.1"));
        assertNull(ReleaseNotes.section(log, "9.9.0"));
        assertNull(ReleaseNotes.section(null, "4.2.0"));
    }

    @Test
    public void releaseNotesBecomePlainLines() {
        List<ReleaseNotes.Line> lines = ReleaseNotes.parse("## What's Changed\r\n"
                + "* Fix **Home** by @someone in https://github.com/a/b/pull/1\r\n"
                + "  - nested [link](https://x.y) and `code`\r\n"
                + "  continued\n\n"
                + "A paragraph\nthat wraps\n\n\n"
                + "![shot](https://x.y/a.png)\n<details><summary>More</summary>\n"
                + "```\nlog output\n```\n"
                + "| a | b |\n|---|---|\n| 1 | 2 |\n---\n");
        assertEquals(ReleaseNotes.HEADING, lines.get(0).kind);
        assertEquals("What's Changed", lines.get(0).text);
        assertEquals(ReleaseNotes.BULLET, lines.get(1).kind);
        assertEquals(0, lines.get(1).level);
        assertEquals("Fix **Home** by @someone in https://github.com/a/b/pull/1", lines.get(1).text);
        assertEquals(1, lines.get(2).level);
        assertEquals("nested link and code continued", lines.get(2).text); // a wrapped line joins its item
        assertEquals(ReleaseNotes.BLANK, lines.get(3).kind);
        assertEquals("A paragraph that wraps", lines.get(4).text);
        assertEquals(ReleaseNotes.BLANK, lines.get(5).kind); // three blank lines: one
        assertEquals("More", lines.get(6).text); // the picture and the HTML tags are gone, the code block too
        assertEquals("a · b", lines.get(7).text); // table rows read as text, one a line, the rule left out
        assertEquals("1 · 2", lines.get(8).text);
        assertEquals(9, lines.size()); // nothing blank at the end
        assertTrue(ReleaseNotes.parse("").isEmpty());
        assertTrue(ReleaseNotes.parse(null).isEmpty());
        assertTrue(ReleaseNotes.parse("\n\n<!-- a\ncomment -->\n").isEmpty());
        // a badge: a picture inside a link leaves nothing behind, nor does a link with no text
        assertEquals("app.apk · report", ReleaseNotes.inline("app.apk · [![ok](https://x.y/b.svg)](https://x.y/r) report"));
        assertEquals("a b", ReleaseNotes.inline("a [](https://x.y) b"));
        assertEquals("**Update app to version** in Settings", ReleaseNotes.inline("**Update *app* to *version*** in Settings"));
        assertEquals("app.apk · Report", ReleaseNotes.parse("| app.apk | [![ok](https://x.y/b.svg)](https://x.y/r) | Report |").get(0).text);
    }

    // ---------------------------------------------------------------- Fire OS 6 home keeper

    @Test
    public void keeperBringsGlassBackOnlyForTheStockHome() {
        String own = "com.glassprolauncher", amazon = "com.amazon.tv.launcher";
        java.util.Set<String> none = Collections.emptySet();
        boolean[] visiting = {false, false}; // visiting, and the visit has reached the stock home
        // Amazon's home: back to Glass; its Settings (same package) and other screens are left alone
        assertEquals(HomeKeeper.OPEN_GLASS, HomeKeeper.decide(amazon, amazon + ".ui.HomeActivity_vNext", own, null, none, visiting));
        assertEquals(HomeKeeper.NOTHING, HomeKeeper.decide(amazon, amazon + ".settings.MainSettingsActivity", own, null, none, visiting));
        assertEquals(HomeKeeper.NOTHING, HomeKeeper.decide(amazon, amazon + ".ui.SearchActivity", own, null, none, visiting));
        assertEquals(HomeKeeper.NOTHING, HomeKeeper.decide("com.netflix.ninja", "com.netflix.ninja.MainActivity", own, null, none, visiting));
        assertEquals(HomeKeeper.NOTHING, HomeKeeper.decide(null, null, own, null, none, visiting));

        // A visit from the System Home tile stays until another app or Fire OS Settings opens
        visiting[0] = true;
        HomeKeeper.decide(own, own + ".HomeActivity", own, null, none, visiting); // Glass from before the visit doesn't end it
        assertTrue(visiting[0]);
        assertEquals(HomeKeeper.NOTHING, HomeKeeper.decide(amazon, amazon + ".ui.HomeActivity_vNext", own, null, none, visiting));
        assertTrue(visiting[0]);
        HomeKeeper.decide(HomeButtonService.AMAZON_HOME_STARTER, HomeButtonService.AMAZON_HOME_STARTER + ".HomeStarterActivity", own, null, none, visiting); // trampoline doesn't end it
        assertTrue(visiting[0]);
        HomeKeeper.decide("com.netflix.ninja", "com.netflix.ninja.MainActivity", own, null, none, visiting);
        assertFalse(visiting[0]);
        visiting[0] = true;
        HomeKeeper.decide(amazon, amazon + ".settings.MainSettingsActivity", own, null, none, visiting);
        assertFalse(visiting[0]);

        // Home during a visit opens the stock home a second time: that ends it (Fire OS 6 doesn't announce the press)
        boolean[] home = {true, false};
        assertEquals(HomeKeeper.NOTHING, HomeKeeper.decide(amazon, amazon + ".ui.HomeActivity_vNext", own, null, none, home));
        assertEquals(HomeKeeper.OPEN_GLASS, HomeKeeper.decide(amazon, amazon + ".ui.HomeActivity_vNext", own, null, none, home));
        assertFalse(home[0]);
        // Glass opened from the stock home ends it too, so the next Home press comes back to Glass
        boolean[] reopened = {true, false};
        HomeKeeper.decide(amazon, amazon + ".ui.HomeActivity_vNext", own, null, none, reopened);
        HomeKeeper.decide(own, own + ".HomeActivity", own, null, none, reopened);
        assertFalse(reopened[0]);
        assertEquals(HomeKeeper.OPEN_GLASS, HomeKeeper.decide(amazon, amazon + ".ui.HomeActivity_vNext", own, null, none, reopened));

        // Other TVs: their stock launcher's home screen, matched by class
        java.util.Set<String> tvHome = Collections.singleton("com.google.android.leanbacklauncher.MainActivity");
        String tv = "com.google.android.leanbacklauncher";
        assertEquals(HomeKeeper.OPEN_GLASS, HomeKeeper.decide(tv, tv + ".MainActivity", own, tv, tvHome, visiting));
        assertEquals(HomeKeeper.NOTHING, HomeKeeper.decide(tv, tv + ".SettingsActivity", own, tv, tvHome, visiting));
    }

    @Test public void homeIsLaidOutFor960By540OnEveryScreen() {
        // Standard TVs keep the density they have: nothing changes there
        assertEquals(320, HomeActivity.layoutDpi(1920, 1080));
        assertEquals(640, HomeActivity.layoutDpi(3840, 2160));
        assertEquals(213, HomeActivity.layoutDpi(1280, 720));
        // Wider than 16:9: the height decides, so the dock stays on screen
        assertEquals(320, HomeActivity.layoutDpi(2560, 1080));
        assertEquals(0, HomeActivity.layoutDpi(0, 1080));
    }

    @Test public void pondStartsBeforeTheTvsOwnScreensaver() {
        long min = 60_000L;
        assertEquals(0, HomeButtonService.pondDelay(0, 5 * min)); // off stays off
        assertEquals(10 * min, HomeButtonService.pondDelay(10, 0)); // no TV screensaver: the chosen time
        assertEquals(10 * min, HomeButtonService.pondDelay(10, 15 * min)); // it comes later: the chosen time
        assertEquals(5 * min - 5_000, HomeButtonService.pondDelay(10, 5 * min)); // it comes first: just before it
        assertEquals(30_000, HomeButtonService.pondDelay(10, 20_000)); // never sooner than 30 s
    }

    @Test public void powerDumpGivesLastKeyPressAndWakefulness() {
        String dump = "POWER MANAGER (dumpsys power)\n\nPower Manager State:\n  mDirty=0x0\n  mWakefulness=Awake\n"
                + "  mLastWakeTime=1000 (5000 ms ago)\n  mLastUserActivityTime=123456 (2000 ms ago)\n";
        HomeKeeper.PowerState p = HomeKeeper.PowerState.parse(dump);
        assertNotNull(p);
        assertEquals(123456, p.lastUserActivity);
        assertTrue(p.awake);
        assertFalse(HomeKeeper.PowerState.parse(dump.replace("Awake", "Dreaming")).awake); // the TV's own screensaver
        assertNull(HomeKeeper.PowerState.parse("no such lines"));
        assertNull(HomeKeeper.PowerState.parse(null));
    }

    // ---------------------------------------------------------------- glass tone

    @Test
    public void lumaGridAveragesTheRightPartOfTheScreen() {
        // 96 x 54: left half white, right half black
        int w = 96, h = 54;
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = x < w / 2 ? 0xFFFFFFFF : 0xFF000000;
        Luma l = Luma.of(px, w, h);
        assertEquals(Luma.COLUMNS, l.columns);
        assertEquals(27, l.rows);
        assertEquals(1f, l.average(0f, 0f, 0.5f, 1f), 0.001f);
        assertEquals(0f, l.average(0.5f, 0f, 1f, 1f), 0.001f);
        assertEquals(0.5f, l.average(0f, 0f, 1f, 1f), 0.001f);
        assertEquals(0.5f, l.average(0.25f, 0.8f, 0.75f, 0.9f), 0.02f);
        // Out of range (a panel partly off screen) is clamped, not a crash
        assertEquals(0f, l.average(0.99f, 0.99f, 1.5f, 1.5f), 0.001f);
        assertNull(Luma.of(new int[0], 0, 0));
    }

    @Test
    public void glassLightAndToneFollowTheDeviceLevel() {
        // Entry: the plain glass, as before; mid: light and tone, the light staying above; high: the light follows the focus
        assertFalse(Background.glassExtras(DeviceTier.ENTRY));
        assertFalse(Background.shineFollowsFocus(DeviceTier.ENTRY));
        assertTrue(Background.glassExtras(DeviceTier.MID));
        assertFalse(Background.shineFollowsFocus(DeviceTier.MID));
        assertTrue(Background.glassExtras(DeviceTier.HIGH));
        assertTrue(Background.shineFollowsFocus(DeviceTier.HIGH));
        // Frosted glass's bent edges: high only
        assertFalse(Background.frostRefraction(DeviceTier.ENTRY));
        assertFalse(Background.frostRefraction(DeviceTier.MID));
        assertTrue(Background.frostRefraction(DeviceTier.HIGH));
    }

    @Test
    public void glassToneFollowsTheBackgroundButNotOnClearGlass() {
        for (int glass : new int[] {Luma.BASIC, Luma.FROST}) {
            assertTrue(Luma.tone(glass, 0.55f) > 0f); // bright: darker, so white words read
            assertTrue(Luma.tone(glass, 0.5f) <= Luma.tone(glass, 0.9f));
        }
        // Frosted changes, basic only a touch
        assertTrue(Luma.tone(Luma.FROST, 0.55f) > Luma.tone(Luma.BASIC, 0.55f));
        assertTrue(Luma.tone(Luma.BASIC, 1f) <= 0.08f);
        // Clear glass is never tinted: it must stay as see-through as it is
        for (float l : new float[] {0f, 0.05f, 0.3f, 0.55f, 1f}) assertEquals(0f, Luma.tone(Luma.CLEAR, l), 0f);
        // Very dark: frosted lightens a little so the glass still shows; basic doesn't
        assertTrue(Luma.tone(Luma.FROST, 0f) < 0f);
        assertEquals(0f, Luma.tone(Luma.BASIC, 0f), 0f);
        // A middling background is left as it is
        assertEquals(0f, Luma.tone(Luma.FROST, 0.12f), 0f);
    }

    @SuppressWarnings("unused")
    private static List<Long> list(Long... v) {
        return Arrays.asList(v);
    }
}
