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
import com.borroldan.movefm.data.genre.GenreTagger
import com.borroldan.movefm.data.stats.StatsRepository
import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import com.google.firebase.auth.FirebaseAuth
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

private const val TAG = "MoveFmGenres"
private const val WORK = "genre-tagging"

/** WorkManager stops a worker after ten minutes; the pass stops earlier and continues in a new run. */
private const val RUN_BUDGET_MS = 8 * 60 * 1000L

/**
 * Adds genres to the listens that have none yet, then saves the comfort zone values of the
 * finished periods (see StatsRepository.fillComfortHistory), which need those genres.
 */
@HiltWorker
class GenreTaggingWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val tagger: GenreTagger,
    private val stats: StatsRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val deadline = System.currentTimeMillis() + RUN_BUDGET_MS
        if (tagger.tagPending(deadline) && stats.fillComfortHistory(deadline)) Result.success() else Result.retry()
    } catch (_: SpotifyNotConnectedException) {
        Result.success()
    } catch (e: CancellationException) {
        // Replaced by a newer request, which continues from the saved cursor.
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Genre tagging failed", e)
        Result.retry()
    }
}

@Singleton
class GenreTaggingScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: FirebaseAuth,
) {
    /** Starts a pass; a running one is replaced, and the new one continues from the saved cursor. */
    fun request() {
        if (auth.currentUser == null) return
        val work = OneTimeWorkRequestBuilder<GenreTaggingWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, work)
    }
}
