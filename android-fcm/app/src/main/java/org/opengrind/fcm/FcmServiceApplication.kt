package org.opengrind.fcm

import android.app.Application

class FcmServiceApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PushFirebase.initialize(this)
    }
}
