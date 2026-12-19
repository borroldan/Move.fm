package com.borroldan.movefm.work

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.borroldan.movefm.data.home.DiscoveryClock
import com.borroldan.movefm.data.home.HomeRepository
import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import com.google.firebase.auth.FirebaseAuth
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

private const val TAG = "MoveFmHome"
private const val WORK = "daily-pick"
private const val AGAIN = "again"

/** Stops trying for the day after this many failed runs; the next opening of the app starts over. */
private const val MAX_ATTEMPTS = 5

/**
 * Prepares the day's recommendations in the background, so the home page never waits for
 * MusicBrainz, ListenBrainz or Spotify. Started when the app is opened, so the days on which a pick
 * exists are the days the app was used.
 */
@HiltWorker
class DailyPickWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val home: HomeRepository,
    private val clock: DiscoveryClock,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        // The developer tools may move the date on while a pick is being made; that day needs one too.
        do {
            val day = clock.today()
            home.prepare(again = inputData.getBoolean(AGAIN, false))
        } while (day != clock.today())
        Result.success()
    } catch (_: SpotifyNotConnectedException) {
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Daily pick failed (attempt ${runAttemptCount + 1})", e)
        if (runAttemptCount + 1 < MAX_ATTEMPTS) {
            Result.retry()
        } else {
            runCatching { home.markUnreachable() }
            Result.failure()
        }
    }
}

@Singleton
class DailyPickScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: FirebaseAuth,
    private val clock: DiscoveryClock,
) {
    private var openedOn: LocalDate? = null

    /** Once a day, when the app comes to the screen. */
    fun onAppOpened() {
        val today = clock.today()
        if (openedOn == today) return
        openedOn = today
        request()
    }

    /** Prepares today's pick if there is none; with [again], also replaces one that found nothing. */
    fun request(again: Boolean = false) {
        if (auth.currentUser == null) return
        val work = OneTimeWorkRequestBuilder<DailyPickWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .setInputData(workDataOf(AGAIN to again))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK, if (again) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, work)
    }
}
