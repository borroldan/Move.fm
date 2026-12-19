package com.borroldan.movefm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.borroldan.movefm.live.LiveTrackingController
import com.borroldan.movefm.ui.MoveFmNavHost
import com.borroldan.movefm.ui.main.SettingsViewModel
import com.borroldan.movefm.ui.theme.MoveFmTheme
import com.borroldan.movefm.work.DailyPickScheduler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var liveTracking: LiveTrackingController
    @Inject lateinit var dailyPick: DailyPickScheduler

    override fun onStart() {
        super.onStart()
        // Android only allows starting the tracking service while the app is visible.
        liveTracking.onAppVisible((application as MoveFmApp).appScope)
        // Whichever page opens, the day's pick is prepared: the days with a pick are the days the app was used.
        dailyPick.onAppOpened()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings: SettingsViewModel = hiltViewModel()
            val darkMode by settings.darkMode.collectAsStateWithLifecycle()
            val darkTheme = darkMode ?: isSystemInDarkTheme()
            MoveFmTheme(darkTheme) {
                MoveFmNavHost(settings, darkTheme)
            }
        }
    }
}
