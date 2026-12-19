package com.borroldan.movefm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.net.Uri
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.borroldan.movefm.R
import com.borroldan.movefm.ui.auth.LoginScreen
import com.borroldan.movefm.ui.auth.RegisterScreen
import com.borroldan.movefm.ui.explore.ExploreScreen
import com.borroldan.movefm.ui.explore.GENRE_ARG
import com.borroldan.movefm.ui.history.HistoryScreen
import com.borroldan.movefm.ui.home.HomeScreen
import com.borroldan.movefm.ui.main.ConnectivityViewModel
import com.borroldan.movefm.ui.main.OfflineNote
import com.borroldan.movefm.ui.main.ProfileScreen
import com.borroldan.movefm.ui.main.SettingsScreen
import com.borroldan.movefm.ui.main.SettingsViewModel
import com.borroldan.movefm.ui.spotify.SpotifyGate
import com.borroldan.movefm.ui.spotify.SpotifyViewModel
import com.borroldan.movefm.ui.spotify.rememberSpotifyConnect
import com.borroldan.movefm.ui.stats.StatsScreen
import kotlin.math.abs
import kotlinx.coroutines.launch

private const val LOGIN = "login"
private const val REGISTER = "register"
private const val MAIN = "main"
private const val EXPLORE = "explore"

/** [openHome] grows each time the daily reminder is tapped: the Home page is then shown. */
@Composable
fun MoveFmNavHost(settings: SettingsViewModel, darkTheme: Boolean, openHome: Int) {
    val navController = rememberNavController()
    val start = remember { if (settings.isLoggedIn) MAIN else LOGIN }
    LaunchedEffect(openHome) { if (openHome > 0) navController.popBackStack(MAIN, inclusive = false) }

    // Auth screens handle their own insets; the main pages get theirs from the Scaffold in MainPages.
    NavHost(navController, startDestination = start) {
        composable(LOGIN) {
            LoginScreen(
                onLoggedIn = { navController.replaceAll(MAIN) },
                onRegisterClick = { navController.navigate(REGISTER) },
            )
        }
        composable(REGISTER) {
            RegisterScreen(
                onRegistered = { navController.replaceAll(MAIN) },
                onLoginClick = { navController.popBackStack() },
            )
        }
        composable(MAIN) {
            MainPages(
                settings,
                darkTheme,
                openHome = openHome,
                onExplore = { genre ->
                    val route = if (genre == null) EXPLORE else "$EXPLORE?$GENRE_ARG=${Uri.encode(genre)}"
                    navController.navigate(route) { launchSingleTop = true }
                },
                onLogOut = {
                    settings.logOut()
                    navController.replaceAll(LOGIN)
                },
            )
        }
        composable(
            "$EXPLORE?$GENRE_ARG={$GENRE_ARG}",
            arguments = listOf(navArgument(GENRE_ARG) { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { ExploreScreen(onBack = { navController.popBackStack() }) }
    }
}

/** The five main pages side by side: the bottom bar picks one, and if the setting allows, so does swiping. */
@Composable
private fun MainPages(settings: SettingsViewModel, darkTheme: Boolean, openHome: Int, onExplore: (String?) -> Unit, onLogOut: () -> Unit) {
    val startPage by settings.startPage.collectAsStateWithLifecycle()
    // Wait for the setting, so the app does not open on one page and then jump to another.
    val first = startPage ?: return
    val swipe by settings.swipePages.collectAsStateWithLifecycle()
    val pager = rememberPagerState(initialPage = first.ordinal) { MainTab.entries.size }
    val scope = rememberCoroutineScope()
    // Created here, so one instance serves every page.
    val spotify: SpotifyViewModel = hiltViewModel()
    val connectSpotify = rememberSpotifyConnect(spotify)
    val connectivity: ConnectivityViewModel = hiltViewModel()
    val isOnline by connectivity.isOnline.collectAsStateWithLifecycle()

    fun open(tab: MainTab) = scope.launch {
        // Next door slides over; farther pages are shown at once instead of sliding through the ones between.
        if (abs(tab.ordinal - pager.currentPage) == 1) pager.animateScrollToPage(tab.ordinal) else pager.scrollToPage(tab.ordinal)
    }
    LaunchedEffect(openHome) { if (openHome > 0) pager.scrollToPage(MainTab.HOME.ordinal) }
    // Back first returns to the start page, as Back from a tab used to return to the home page.
    BackHandler(enabled = pager.currentPage != first.ordinal) { open(first) }

    Scaffold(
        bottomBar = {
            Column {
                OfflineNote(visible = !isOnline)
                NavigationBar {
                    MainTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab.ordinal == pager.targetPage,
                            onClick = { open(tab) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label), maxLines = 1) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pager,
            userScrollEnabled = swipe,
            key = { MainTab.entries[it].route },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) { page ->
            Box(Modifier.fillMaxSize()) {
                // These pages need the listening history, so they require a connected Spotify account.
                when (MainTab.entries[page]) {
                    MainTab.HOME -> SpotifyGate(spotify, connectSpotify) { HomeScreen(onExplore = onExplore) }
                    MainTab.HISTORY -> SpotifyGate(spotify, connectSpotify) { HistoryScreen() }
                    MainTab.STATISTICS -> SpotifyGate(spotify, connectSpotify) { StatsScreen() }
                    MainTab.PROFILE -> ProfileScreen()
                    MainTab.SETTINGS -> SettingsScreen(
                        darkTheme = darkTheme,
                        onDarkModeChange = settings::setDarkMode,
                        startPage = first,
                        onStartPageChange = settings::setStartPage,
                        swipePages = swipe,
                        onSwipePagesChange = settings::setSwipePages,
                        onReconnectSpotify = connectSpotify,
                        onLogOut = onLogOut,
                    )
                }
            }
        }
    }
}

/** Clears the whole back stack, so Back never returns across a login or logout. */
private fun NavHostController.replaceAll(route: String) = navigate(route) {
    popUpTo(graph.id) { inclusive = true }
    launchSingleTop = true
}
