package com.borroldan.movefm

import com.borroldan.movefm.ui.theme.BackdropHost
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.Choreographer
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.lifecycle.lifecycleScope
import com.borroldan.movefm.data.SettingsRepository
import com.borroldan.movefm.ui.main.DevOrientation
import com.borroldan.movefm.ui.theme.Appearance
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.borroldan.movefm.live.LiveTrackingController
import com.borroldan.movefm.ui.MoveFmNavHost
import com.borroldan.movefm.ui.main.SettingsViewModel
import com.borroldan.movefm.ui.theme.MoveFmTheme
import com.borroldan.movefm.work.DailyPickScheduler
import com.borroldan.movefm.work.DailyReminder
import com.borroldan.movefm.work.EXTRA_OPEN_HOME
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var liveTracking: LiveTrackingController
    @Inject lateinit var dailyPick: DailyPickScheduler
    @Inject lateinit var reminder: DailyReminder
    @Inject lateinit var settingsRepository: SettingsRepository

    /** Counts the taps on the daily reminder; each one shows the Home page. */
    private val openHome = mutableIntStateOf(0)

    override fun onStart() {
        super.onStart()
        // Android only allows starting the tracking service while the app is visible.
        liveTracking.onAppVisible((application as MoveFmApp).appScope)
        // Whichever page opens, the day's pick is prepared: the days with a pick are the days the app was used.
        dailyPick.onAppOpened()
        // Restores the daily reminder if it went missing (WorkManager keeps it otherwise).
        (application as MoveFmApp).appScope.launch { reminder.schedule(replace = false) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_HOME, false)) openHome.intValue++
    }

    /** Opens when the start-up logo leaves, so the cards make their entrance after it. */
    private val entranceOpenedAt = mutableLongStateOf(0L)

    /** The user's splash choice, null until read; the logo stays until it is known. */
    @Volatile private var splashAnimated: Boolean? = null

    /** Set when the logo starts to leave; the cards' entrance then waits for it. */
    private var splashLeaving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) DevOrientation.apply(this)
        splash.setKeepOnScreenCondition { splashAnimated == null }
        lifecycleScope.launch { splashAnimated = settingsRepository.splashAnimation.first() }
        splash.setOnExitAnimationListener { provider -> leaveSplash(provider) }
        // Android may skip the logo on some starts; the cards then come anyway, shortly after the page is
        // first drawn. (Counted from the first drawing, not from here: a slow start would use up the time.)
        val root = window.decorView
        root.viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            var seen = false

            override fun onDraw() {
                if (seen) return
                seen = true
                root.post { root.viewTreeObserver.removeOnDrawListener(this) }
                lifecycleScope.launch {
                    delay(SPLASH_FALLBACK_MS)
                    if (!splashLeaving) openEntrance()
                }
            }
        })
        enableEdgeToEdge()
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_OPEN_HOME, false)) openHome.intValue++
        val firstStart = savedInstanceState == null
        setContent {
            val settings: SettingsViewModel = hiltViewModel()
            val darkMode by settings.darkMode.collectAsStateWithLifecycle()
            val movingBackground by settings.movingBackground.collectAsStateWithLifecycle()
            val cardEntrance by settings.cardEntrance.collectAsStateWithLifecycle()
            val lightBackground by settings.lightBackground.collectAsStateWithLifecycle()
            val darkTheme = darkMode ?: isSystemInDarkTheme()
            val appearance = Appearance(darkTheme, movingBackground, cardEntrance, lightBackground, entranceOpenedAt, entranceThisStart = firstStart)
            // The system bars follow the app's own dark mode setting, not the phone's: light icons on the
            // dark theme, dark icons on the light one, and a matching veil behind the navigation buttons.
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { darkTheme },
                )
                onDispose {}
            }
            MoveFmTheme(darkTheme, appearance) {
                BackdropHost { MoveFmNavHost(settings, darkTheme, openHome.intValue) }
            }
        }
    }

    /** The logo grows a little and fades as the page appears, unless the user turned that off. */
    private fun leaveSplash(provider: SplashScreenViewProvider) {
        splashLeaving = true
        if (splashAnimated == false) {
            openEntrance()
            provider.remove()
            return
        }
        // The first frames after start-up are slow while the page is built (a few hundred milliseconds
        // on the test phone), and an animation started then is skipped. The logo waits over the page
        // until the frames come smoothly, so the page's slow start stays hidden and the animation plays.
        afterSmoothFrames {
            openEntrance()
            provider.iconView.animate().scaleX(1.35f).scaleY(1.35f).alpha(0f).setDuration(SPLASH_EXIT_MS).start()
            provider.view.animate().alpha(0f).setStartDelay(SPLASH_EXIT_MS / 3).setDuration(SPLASH_EXIT_MS)
                .withEndAction { provider.remove() }.start()
        }
    }

    /** Runs [action] once a few frames in a row have come on time, or after [SPLASH_SETTLE_MAX_MS] at most. */
    private fun afterSmoothFrames(action: () -> Unit) {
        val start = SystemClock.uptimeMillis()
        val choreographer = Choreographer.getInstance()
        choreographer.postFrameCallback(object : Choreographer.FrameCallback {
            var last = 0L
            var smooth = 0

            override fun doFrame(frameTimeNanos: Long) {
                smooth = if (last != 0L && frameTimeNanos - last <= SMOOTH_FRAME_NS) smooth + 1 else 0
                last = frameTimeNanos
                if (smooth >= SMOOTH_FRAMES || SystemClock.uptimeMillis() - start >= SPLASH_SETTLE_MAX_MS) action()
                else choreographer.postFrameCallback(this)
            }
        })
    }

    private fun openEntrance() {
        if (entranceOpenedAt.longValue == 0L) entranceOpenedAt.longValue = SystemClock.uptimeMillis()
    }

    private companion object {
        const val SPLASH_EXIT_MS = 320L
        const val SPLASH_FALLBACK_MS = 1_000L

        /** The longest the logo waits for smooth frames, and what counts as smooth: a frame within 20 ms, three in a row. */
        const val SPLASH_SETTLE_MAX_MS = 700L
        const val SMOOTH_FRAME_NS = 20_000_000L
        const val SMOOTH_FRAMES = 3

        /** The veils Android itself puts behind three-button navigation (androidx.activity's defaults). */
        val LIGHT_SCRIM = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
