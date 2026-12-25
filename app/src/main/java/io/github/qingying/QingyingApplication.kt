package io.github.qingying

import android.app.Application
import io.github.qingying.data.AppLogger

class QingyingApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLogger.init(this)
    }
}
