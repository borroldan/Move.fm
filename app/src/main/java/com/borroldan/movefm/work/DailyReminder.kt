package com.borroldan.movefm.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.borroldan.movefm.MainActivity
import com.borroldan.movefm.R
import com.borroldan.movefm.data.SettingsRepository
import com.borroldan.movefm.data.home.DailyPick
import com.borroldan.movefm.data.home.DiscoveryClock
import com.borroldan.movefm.data.home.HomeRepository
import com.borroldan.movefm.data.home.PickStatus
import com.google.firebase.auth.FirebaseAuth
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

private const val TAG = "MoveFmReminder"
private const val WORK = "daily-reminder"
private const val TEST_WORK = "daily-reminder-test"
private const val FORCE = "force"
private const val CHANNEL_ID = "daily_reminder"
private const val NOTIFICATION_ID = 2
private const val KEY_SEEN = "homeSeenOn"

/** Set on the intent of the reminder, so the app opens on the Home page. */
const val EXTRA_OPEN_HOME = "com.borroldan.movefm.OPEN_HOME"

/**
 * The time from [now] until the next [minutes] after midnight, by the wall clock (so a change to or
 * from summer time does not move the reminder); always in the future.
 */
fun untilNextReminder(now: ZonedDateTime, minutes: Int): Duration {
    val today = now.with(LocalTime.of(minutes / 60, minutes % 60))
    val next = if (today.isAfter(now)) today else today.plusDays(1)
    return Duration.between(now, next)
}

/**
 * The daily reminder: a notification at the time the user chose, saying which genre is today's.
 * Not sent on days the Home page was already seen, since then the user knows. WorkManager runs it
 * close to the time, not to the minute: Android may hold back background work to save battery, and
 * exact alarms would need a permission that a reminder does not justify.
 */
@Singleton
class DailyReminder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val clock: DiscoveryClock,
) {
    private val prefs = context.getSharedPreferences("reminder", Context.MODE_PRIVATE)

    /** Called when the Home page is shown: today's reminder is no longer needed. */
    fun homeShown() {
        prefs.edit { putString(KEY_SEEN, clock.today().toString()) }
    }

    fun homeSeenToday(): Boolean = prefs.getString(KEY_SEEN, null) == clock.today().toString()

    /** Whether Android lets the app show notifications (on Android 13 and later, the user must allow it). */
    fun allowed(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /**
     * Schedules the next reminder as the settings say, or cancels it if it is off. With [replace]
     * (the settings changed) a scheduled one is replaced; otherwise it is kept, so opening the app
     * only restores a reminder that went missing.
     */
    suspend fun schedule(replace: Boolean) {
        val work = WorkManager.getInstance(context)
        if (!settings.dailyReminder.first()) {
            work.cancelUniqueWork(WORK)
            return
        }
        val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        work.enqueueUniqueWork(WORK, policy, request(settings.reminderMinutes.first()))
    }

    /** From the running reminder: the next day's one follows it once it has finished. */
    internal suspend fun scheduleNext() {
        if (!settings.dailyReminder.first()) return
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request(settings.reminderMinutes.first()))
    }

    /** Sends the reminder at once, even if Home was seen today; for the developer tools of debug builds. */
    fun sendNow() {
        val work = OneTimeWorkRequestBuilder<DailyReminderWorker>().setInputData(workDataOf(FORCE to true)).build()
        WorkManager.getInstance(context).enqueueUniqueWork(TEST_WORK, ExistingWorkPolicy.REPLACE, work)
    }

    private fun request(minutes: Int): OneTimeWorkRequest = OneTimeWorkRequestBuilder<DailyReminderWorker>()
        .setInitialDelay(untilNextReminder(ZonedDateTime.now(), minutes).toMillis(), TimeUnit.MILLISECONDS)
        .build()

    /** Shows the reminder: today's genre and artist if the pick is ready, else a general line. */
    internal fun show(pick: DailyPick?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.reminder_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = context.getString(R.string.reminder_channel_description) }
        manager.createNotificationChannel(channel)
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_HOME, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val ready = pick?.takeIf { it.status == PickStatus.READY && it.genre != null }
        val title = ready?.genre?.let { g -> context.getString(R.string.reminder_title, g.replaceFirstChar { it.titlecase(Locale.getDefault()) }) }
            ?: context.getString(R.string.reminder_title_general)
        val text = ready?.artist?.name?.let { context.getString(R.string.reminder_text_artist, it) } ?: context.getString(R.string.reminder_text)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_movefm)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }
}

@HiltWorker
class DailyReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val settings: SettingsRepository,
    private val home: HomeRepository,
    private val reminder: DailyReminder,
    private val auth: FirebaseAuth,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val force = inputData.getBoolean(FORCE, false)
        if (!force && !settings.dailyReminder.first()) return Result.success()
        try {
            if (auth.currentUser != null && reminder.allowed() && (force || !reminder.homeSeenToday())) reminder.show(todayPick())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Reminder not shown", e)
        } finally {
            if (!force) reminder.scheduleNext()
        }
        return Result.success()
    }

    /** Today's pick, made now if the app has not been opened today; null if it could not be read. */
    private suspend fun todayPick(): DailyPick? {
        try {
            home.prepare()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline, or the sources could not be reached: the reminder still comes, without the genre.
            Log.w(TAG, "Pick not prepared for the reminder", e)
        }
        return runCatching { home.todayPick() }.onFailure { if (it is CancellationException) throw it }.getOrNull()
    }
}
