package com.neodesk.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.neodesk.core.ml.MediaPipeOnDeviceLlm
import com.neodesk.core.notifications.NotificationChannels
import dagger.hilt.android.HiltAndroidApp
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class NeoDeskApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var onDevice: MediaPipeOnDeviceLlm
    @Inject lateinit var work: NeoDeskWorkController

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree()) else Timber.plant(ReleaseTree())
        NotificationChannels.create(this)
        work.scheduleRecurring()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) onDevice.onTrimMemory()
    }
}

private class ReleaseTree : Timber.Tree() {
    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        // Release logs keep ids, durations, and error codes only.
        val safe = message.replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+"), "redacted")
        if (safe.length > 120) return
    }
}
