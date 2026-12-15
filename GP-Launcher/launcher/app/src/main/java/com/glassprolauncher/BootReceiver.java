package com.glassprolauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Fire OS 6: starts HomeKeeper after a restart in case the notification listener (which normally
 * starts it earlier in the boot) wasn't bound. Its permission is declared only on Android 7.1.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) HomeKeeper.start(context);
    }
}
