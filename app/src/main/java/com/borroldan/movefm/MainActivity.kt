package com.borroldan.movefm

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_OPEN_HOME, false)) openHome.intValue++
        setContent {
            val settings: SettingsViewModel = hiltViewModel()
            val darkMode by settings.darkMode.collectAsStateWithLifecycle()
            val darkTheme = darkMode ?: isSystemInDarkTheme()
            MoveFmTheme(darkTheme) {
                MoveFmNavHost(settings, darkTheme, openHome.intValue)
            }
        }
    }
}
