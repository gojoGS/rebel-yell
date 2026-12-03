package com.rebelyell

import android.app.Application
import com.rebelyell.service.NotificationHelper

class RebelYellApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannel(this)
    }
}
