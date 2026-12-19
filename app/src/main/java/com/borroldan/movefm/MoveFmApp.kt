package com.borroldan.movefm

import coil.ImageLoader
import coil.ImageLoaderFactory
import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.borroldan.movefm.live.LiveTrackingController
import com.borroldan.movefm.work.GenreTaggingScheduler
import com.borroldan.movefm.work.HistorySyncScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@HiltAndroidApp
class MoveFmApp : Application(), Configuration.Provider, ImageLoaderFactory {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var syncScheduler: HistorySyncScheduler
    @Inject lateinit var liveTracking: LiveTrackingController
    @Inject lateinit var genreTagging: GenreTaggingScheduler

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // WorkManager is initialised on demand with this configuration (see the manifest), so the
    // workers can receive their dependencies from Hilt.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    /** Every picture (covers, artists) fades in when it arrives instead of popping in. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this).crossfade(true).build()

    override fun onCreate() {
        super.onCreate()
        syncScheduler.start(appScope)
        liveTracking.start(appScope)
        // Catches up on listens that still have no genres, for example after an interrupted pass.
        genreTagging.request()
    }
}
