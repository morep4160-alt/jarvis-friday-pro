package com.jarvisfriday.app

import android.app.Application
import com.jarvisfriday.app.service.NotificationHelper

class JarvisFridayApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
    }
}
