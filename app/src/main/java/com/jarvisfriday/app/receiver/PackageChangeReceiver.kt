package com.jarvisfriday.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvisfriday.app.automation.InstalledAppRegistry

class PackageChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_PACKAGE_ADDED ||
            action == Intent.ACTION_PACKAGE_REMOVED ||
            action == Intent.ACTION_PACKAGE_REPLACED
        ) {
            InstalledAppRegistry.invalidate()
            InstalledAppRegistry.getAllApps(context.applicationContext, forceRefresh = true)
        }
    }
}
