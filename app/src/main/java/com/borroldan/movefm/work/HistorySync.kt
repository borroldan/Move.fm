package com.borroldan.movefm.work

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.borroldan.movefm.data.SettingsRepository
import com.borroldan.movefm.data.SpotifyAuthRepository
import com.borroldan.movefm.data.history.HistoryRepository
import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAG = "MoveFmSync"
private const val PERIODIC_WORK = "history-sync"
private const val CHAIN_WORK = "history-sync-chain"
private const val KEY_CHAIN = "chain"

/** WorkManager runs periodic work at most every 15 minutes, shorter intervals need a chain. */
internal const val MIN_PERIODIC_MINUTES = 15

/** Copies new plays from Spotify; runs only with a network connection. */
@HiltWorker
class HistorySyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    private val scheduler: HistorySyncScheduler,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val result = runCatching { history.sync() }
        result.onSuccess { if (it > 0) Log.i(TAG, "Synced $it new plays") }
            .onFailure { Log.w(TAG, "Sync failed", it) }
        val chained = inputData.getBoolean(KEY_CHAIN, false)
        if (chained) {
            // The next link is queued behind this one. A failed link would cancel it, so a chain
            // link always reports success; a missed run is caught up by the next one.
            scheduler.continueChain(settings.syncIntervalMinutes.first())
            return Result.success()
        }
        val error = result.exceptionOrNull()
        return when {
            error == null || error is SpotifyNotConnectedException -> Result.success()
            else -> Result.retry()
        }
    }
}

/** Keeps the background sync running while a Spotify account is connected, at the chosen interval. */
@Singleton
class HistorySyncScheduler @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: SettingsRepository,
    private val spotify: SpotifyAuthRepository,
) {
    private val workManager = WorkManager.getInstance(context)
    private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(spotify.isConnected, settings.syncIntervalMinutes) { connected, minutes -> connected to minutes }
                .distinctUntilChanged()
                .collect { (connected, minutes) -> if (connected) schedule(minutes) else cancel() }
        }
    }

    private fun schedule(minutes: Int) {
        if (minutes >= MIN_PERIODIC_MINUTES) {
            workManager.cancelUniqueWork(CHAIN_WORK)
            val request = PeriodicWorkRequestBuilder<HistorySyncWorker>(minutes.toLong(), TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else {
            workManager.cancelUniqueWork(PERIODIC_WORK)
            workManager.enqueueUniqueWork(CHAIN_WORK, ExistingWorkPolicy.REPLACE, chainLink(delayMinutes = 0))
        }
    }

    internal fun continueChain(minutes: Int) {
        if (minutes >= MIN_PERIODIC_MINUTES) return
        workManager.enqueueUniqueWork(CHAIN_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, chainLink(minutes.toLong()))
    }

    private fun chainLink(delayMinutes: Long) = OneTimeWorkRequestBuilder<HistorySyncWorker>()
        .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
        .setConstraints(constraints)
        .setInputData(workDataOf(KEY_CHAIN to true))
        .build()

    private fun cancel() {
        workManager.cancelUniqueWork(PERIODIC_WORK)
        workManager.cancelUniqueWork(CHAIN_WORK)
    }
}
