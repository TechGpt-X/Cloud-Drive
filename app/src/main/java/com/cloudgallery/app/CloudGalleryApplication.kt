package com.cloudgallery.app

import android.app.Application
import androidx.annotation.VisibleForTesting
import com.cloudgallery.app.di.AppContainer
import com.cloudgallery.app.worker.NotificationHelper

class CloudGalleryApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationHelper.ensureChannels(this)
    }

    @VisibleForTesting
    fun overrideContainerForTest(testContainer: AppContainer) {
        container = testContainer
    }
}
