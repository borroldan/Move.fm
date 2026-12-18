package com.borroldan.movefm.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.borroldan.movefm.R
import com.borroldan.movefm.ui.auth.LoginScreen
import com.borroldan.movefm.ui.auth.RegisterScreen
import com.borroldan.movefm.ui.history.HistoryScreen
import com.borroldan.movefm.ui.stats.StatsScreen
import com.borroldan.movefm.ui.main.EmptyScreen
import com.borroldan.movefm.ui.main.ProfileScreen
import com.borroldan.movefm.ui.main.SettingsScreen
import com.borroldan.movefm.ui.main.SettingsViewModel
import com.borroldan.movefm.ui.spotify.SpotifyGate
import com.borroldan.movefm.ui.spotify.SpotifyViewModel
import com.borroldan.movefm.ui.spotify.rememberSpotifyConnect

private const val LOGIN = "login"
private const val REGISTER = "register"

private enum class Tab(val route: String, val label: Int, val icon: ImageVector) {
    HOME("home", R.string.tab_home, Icons.Default.Home),
    HISTORY("history", R.string.tab_history, Icons.AutoMirrored.Filled.List),
    STATISTICS("statistics", R.string.tab_statistics, Icons.Default.Star),
    PROFILE("profile", R.string.tab_profile, Icons.Default.Person),
    SETTINGS("settings", R.string.tab_settings, Icons.Default.Settings),
}

@Composable
fun MoveFmNavHost(settings: SettingsViewModel, darkTheme: Boolean) {
    val navController = rememberNavController()
    val start = remember { if (settings.isLoggedIn) Tab.HOME.route else LOGIN }
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    // Created here, outside the NavHost, so one instance serves every tab.
    val spotify: SpotifyViewModel = hiltViewModel()
    val connectSpotify = rememberSpotifyConnect(spotify)

    Scaffold(
        bottomBar = {
            if (Tab.entries.any { it.route == currentRoute }) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab.route == currentRoute,
                            onClick = { navController.openTab(tab) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label), maxLines = 1) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        // Auth screens handle their own insets.
        val isAuth = currentRoute == LOGIN || currentRoute == REGISTER
        Box(if (isAuth) Modifier else Modifier.padding(padding)) {
            NavHost(navController, startDestination = start) {
                composable(LOGIN) {
                    LoginScreen(
                        onLoggedIn = { navController.replaceAll(Tab.HOME.route) },
                        onRegisterClick = { navController.navigate(REGISTER) },
                    )
                }
                composable(REGISTER) {
                    RegisterScreen(
                        onRegistered = { navController.replaceAll(Tab.HOME.route) },
                        onLoginClick = { navController.popBackStack() },
                    )
                }
                // These tabs need the listening history, so they require a connected Spotify account.
                composable(Tab.HOME.route) {
                    SpotifyGate(spotify, connectSpotify) { EmptyScreen(R.string.home_empty) }
                }
                composable(Tab.HISTORY.route) {
                    SpotifyGate(spotify, connectSpotify) { HistoryScreen() }
                }
                composable(Tab.STATISTICS.route) {
                    SpotifyGate(spotify, connectSpotify) { StatsScreen() }
                }
                composable(Tab.PROFILE.route) { ProfileScreen() }
                composable(Tab.SETTINGS.route) {
                    SettingsScreen(
                        darkTheme = darkTheme,
                        onDarkModeChange = settings::setDarkMode,
                        onReconnectSpotify = connectSpotify,
                        onLogOut = {
                            settings.logOut()
                            navController.replaceAll(LOGIN)
                        },
                    )
                }
            }
        }
    }
}

private fun NavHostController.openTab(tab: Tab) = navigate(tab.route) {
    popUpTo(Tab.HOME.route) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Clears the whole back stack, so Back never returns across a login or logout. */
private fun NavHostController.replaceAll(route: String) = navigate(route) {
    popUpTo(graph.id) { inclusive = true }
    launchSingleTop = true
}
