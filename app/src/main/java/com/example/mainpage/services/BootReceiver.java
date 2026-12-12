package com.example.mainpage.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;
import com.example.mainpage.helpers.WeatherHelper;

/**
 * BroadcastReceiver triggered on system boot or app update.
 * Schedules background weather work and restarts monitoring where Android permits it.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || context == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) ||
                "android.intent.action.QUICKBOOT_POWERON".equals(action) ||
                Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM
                    || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
                Intent serviceIntent = new Intent(context, FloodMonitorService.class);
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent);
                    } else {
                        context.startService(serviceIntent);
                    }
                } catch (IllegalStateException | SecurityException e) {
                    Log.w(TAG, "Monitoring service start deferred until app launch", e);
                }
            }

            // Ensure background weather WorkManager is scheduled
            WeatherHelper.schedulePeriodicWeatherCheck(context);
        }
    }
}
