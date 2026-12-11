package com.example.mainpage.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;
import com.example.mainpage.helpers.WeatherHelper;

/**
 * BroadcastReceiver triggered on system boot or app update.
 * Automatically restarts background FloodMonitorService and schedules WorkManager jobs.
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

            Log.d(TAG, "Re-starting FloodMonitorService following system boot or update.");
            Intent serviceIntent = new Intent(context, FloodMonitorService.class);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent);
                } else {
                    context.startService(serviceIntent);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error starting FloodMonitorService from boot: " + e.getMessage());
            }

            // Ensure background weather WorkManager is scheduled
            WeatherHelper.schedulePeriodicWeatherCheck(context);
        }
    }
}
