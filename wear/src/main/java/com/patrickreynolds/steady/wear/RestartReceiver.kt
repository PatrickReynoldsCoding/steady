package com.patrickreynolds.steady.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Starts monitoring again after the watch restarts or the app is updated, if it was on. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!WatchPrefs.get(context).current.monitoring || !hasSensorPermission(context)) return
        try {
            HeartService.start(context)
        } catch (e: IllegalStateException) {
            Log.w("Steady", "Monitoring could not start", e)
        }
    }
}
