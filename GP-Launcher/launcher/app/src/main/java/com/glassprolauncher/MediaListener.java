package com.glassprolauncher;

import android.service.notification.NotificationListenerService;

/**
 * Exists only so Glass can be granted notification access, which is what Android requires
 * before MediaSessionManager.getActiveSessions() lists other apps' players (Now Playing pill).
 * It reads no notifications. Granted over adb (Android 8.1+; older versions get the secure setting written directly):
 *   cmd notification allow_listener com.glassprolauncher/com.glassprolauncher.MediaListener
 * Android rebinds it (restarting Glass's process) right after the process is killed, unlike the
 * Home button service, so it is also where Glass notices that service is gone and repairs it
 * (only with the optional WRITE_SECURE_SETTINGS grant).
 */
public class MediaListener extends NotificationListenerService {
    @Override
    public void onListenerConnected() {
        HomeButtonService.ensureRunning(this);
        // Fire OS 6: Android binds this listener before it launches the home screen at boot, the
        // earliest Glass can run there, so the keeper is already watching when Amazon's home comes up
        HomeKeeper.start(this);
    }
}
