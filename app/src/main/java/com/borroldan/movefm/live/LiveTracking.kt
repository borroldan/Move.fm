package com.borroldan.movefm.live

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.borroldan.movefm.MainActivity
import com.borroldan.movefm.R
import com.borroldan.movefm.data.SettingsRepository
import com.borroldan.movefm.data.SpotifyAuthRepository
import com.borroldan.movefm.data.SpotifyTokenStore
import com.borroldan.movefm.data.history.HistoryRepository
import com.borroldan.movefm.data.history.PlaybackTracker
import com.borroldan.movefm.data.spotify.CurrentlyPlayingResponse
import com.borroldan.movefm.data.spotify.SpotifyAccessTokens
import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import com.borroldan.movefm.data.spotify.SpotifyWebApi
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException

private const val TAG = "MoveFmLive"
private const val CHANNEL_ID = "live_tracking"
private const val NOTIFICATION_ID = 1

/** Polling interval while music plays, and while nothing plays or after an error. */
internal const val PLAYING_POLL_MS = 5_000L
internal const val IDLE_POLL_MS = 60_000L

/**
 * Starts and stops [LiveTrackingService]. Android only lets an app start a foreground service
 * while it is visible, so the service is started when the app comes to the foreground and
 * otherwise keeps running until it is switched off or Spotify is disconnected.
 */
@Singleton
class LiveTrackingController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val spotify: SpotifyAuthRepository,
    private val tokens: SpotifyTokenStore,
) {
    private val _missingPermission = MutableStateFlow(false)

    /** True when the Spotify connection predates live tracking and has to be renewed. */
    val missingPermission = _missingPermission.asStateFlow()

    fun start(scope: CoroutineScope) {
        // A new refresh token (reconnecting, also on another device) may carry the new permission.
        scope.launch {
            tokens.tokens.map { it?.refreshToken }.distinctUntilChanged().collect { _missingPermission.value = false }
        }
        scope.launch {
            combine(settings.liveTracking, spotify.isConnected, _missingPermission) { on, connected, missing ->
                on && connected && !missing
            }.distinctUntilChanged().collect { wanted -> if (wanted) startTracking() else stopTracking() }
        }
    }

    fun onAppVisible(scope: CoroutineScope) {
        scope.launch {
            if (settings.liveTracking.first() && spotify.isConnected.first() && !_missingPermission.value) startTracking()
        }
    }

    internal fun reportMissingPermission() {
        _missingPermission.value = true
    }

    private fun startTracking() {
        // Refused while the app is in the background; it is retried when the app is opened.
        runCatching { ContextCompat.startForegroundService(context, Intent(context, LiveTrackingService::class.java)) }
            .onFailure { Log.i(TAG, "Live tracking not started now: ${it.javaClass.simpleName}") }
    }

    // Lint mistakes the Intent for a lambda; stopService matches services by component, not instance.
    @Suppress("ImplicitSamInstance")
    private fun stopTracking() {
        context.stopService(Intent(context, LiveTrackingService::class.java))
    }
}

/**
 * Asks Spotify what is playing every few seconds while music plays and about once a minute
 * otherwise, and saves a listen after a few seconds of playback. Android requires a visible
 * notification for this; it uses the lowest importance, so it stays silent and collapsed.
 */
@AndroidEntryPoint
class LiveTrackingService : Service() {
    @Inject lateinit var api: SpotifyWebApi
    @Inject lateinit var tokens: SpotifyAccessTokens
    @Inject lateinit var history: HistoryRepository
    @Inject lateinit var controller: LiveTrackingController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
        if (!running) {
            running = true
            scope.launch { poll() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun poll() {
        val tracker = PlaybackTracker()
        // Start times of the listens this device saved; only those get their listened time.
        val saved = ArrayDeque<Long>()
        while (scope.isActive) {
            val wait = try {
                val now = System.currentTimeMillis()
                val snapshot = currentlyPlaying()
                tracker.observe(now, snapshot)?.let { play ->
                    if (history.saveLive(play)) {
                        Log.i(TAG, "Saved a live listen")
                        saved.addLast(play.playedAt)
                        if (saved.size > 10) saved.removeFirst()
                    }
                }
                tracker.takeEnded()?.let { (startedAt, listenedMs) ->
                    if (startedAt in saved) history.setListened(startedAt, listenedMs)
                }
                if (snapshot?.isPlaying == true) PLAYING_POLL_MS else IDLE_POLL_MS
            } catch (e: SpotifyNotConnectedException) {
                stopSelf()
                return
            } catch (e: HttpException) {
                when (e.code()) {
                    401, 403 -> {
                        // The token was issued before live tracking asked for this permission.
                        Log.w(TAG, "Spotify refused the currently playing request: ${e.code()}")
                        controller.reportMissingPermission()
                        stopSelf()
                        return
                    }
                    429 -> (e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: 60L) * 1000L
                    else -> IDLE_POLL_MS
                }
            } catch (e: Exception) {
                Log.w(TAG, "Live tracking request failed", e)
                IDLE_POLL_MS
            }
            delay(wait)
        }
    }

    /** Null when nothing is playing. A 401 is retried once with a fresh token. */
    private suspend fun currentlyPlaying(): CurrentlyPlayingResponse? {
        var response = api.currentlyPlaying("Bearer ${tokens.accessToken()}")
        if (response.code() == 401) response = api.currentlyPlaying("Bearer ${tokens.accessToken(forceRefresh = true)}")
        if (!response.isSuccessful) throw HttpException(response)
        return if (response.code() == 204) null else response.body()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, getString(R.string.live_channel_name), NotificationManager.IMPORTANCE_MIN)
            .apply {
                description = getString(R.string.live_channel_description)
                setShowBadge(false)
                setSound(null, null)
            }
        manager.createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.live_notification_title))
            .setContentText(getString(R.string.live_notification_text))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .build()
    }
}
