package com.glassprolauncher;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Fails the build if a risky feature gets switched back on by accident (e.g. in an upstream merge). */
public class HardeningTest {

    @Test
    public void riskyFeaturesAreOff() {
        assertFalse(Hardening.IN_APP_ADB);
        assertFalse(Hardening.PHONE_ADB);
        assertFalse(Hardening.PHONE_APK_PUSH);
        assertFalse(Hardening.GITHUB_APPS);
        assertFalse(Hardening.SELF_UPDATE);
        assertFalse(Hardening.POND_WEATHER);
    }

    @Test
    public void phonePageRefusesDangerousEndpoints() {
        for (String p : new String[]{"/api/adb/run", "/api/adb/pair", "/api/adb/setup", "/api/adb/result",
                "/api/apk", "/api/apk/status", "/api/apk/cancel", "/api/github", "/api/github/follow",
                "/api/github/install", "/api/updates/check", "/api/updates/install"}) {
            assertTrue(p, WebApi.blocked(p));
        }
        for (String p : new String[]{"/api/state", "/api/name", "/api/order", "/api/icon", "/api/wallpaper",
                "/api/hidden", "/api/settings", "/api/export"}) {
            assertFalse(p, WebApi.blocked(p));
        }
    }
}
