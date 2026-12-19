package com.borroldan.movefm.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.vector.ImageVector
import com.borroldan.movefm.R
import com.borroldan.movefm.ui.home.CompassIcon

/**
 * The main pages, in the order of the bottom bar and of swiping. [route] is also what the start-page
 * setting stores; a stored page that no longer exists (the former profile page) opens Home.
 */
enum class MainTab(val route: String, @StringRes val label: Int, val icon: ImageVector) {
    HOME("home", R.string.tab_home, CompassIcon),
    HISTORY("history", R.string.tab_history, Icons.AutoMirrored.Filled.List),
    STATISTICS("statistics", R.string.tab_statistics, Icons.Default.Star),
    SETTINGS("settings", R.string.tab_settings, Icons.Default.Settings),
    ;

    companion object {
        fun of(route: String?): MainTab = entries.firstOrNull { it.route == route } ?: HOME
    }
}
