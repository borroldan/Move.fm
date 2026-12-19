package com.borroldan.movefm.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val darkModeKey = booleanPreferencesKey("dark_mode")

    /** Null until the user chooses, which means: follow the system setting. */
    val darkMode: Flow<Boolean?> = context.dataStore.data.map { it[darkModeKey] }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[darkModeKey] = enabled }
    }

    private val syncIntervalKey = intPreferencesKey("sync_interval_minutes")

    /** How often the listening history is copied from Spotify, in minutes. */
    val syncIntervalMinutes: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[syncIntervalKey]?.takeIf { it in SYNC_INTERVALS } ?: DEFAULT_SYNC_INTERVAL
    }

    suspend fun setSyncIntervalMinutes(minutes: Int) {
        require(minutes in SYNC_INTERVALS)
        context.dataStore.edit { it[syncIntervalKey] = minutes }
    }

    private val liveTrackingKey = booleanPreferencesKey("live_tracking")

    /** Live tracking of what is playing; on unless the user turns it off. */
    val liveTracking: Flow<Boolean> = context.dataStore.data.map { it[liveTrackingKey] ?: true }

    suspend fun setLiveTracking(enabled: Boolean) {
        context.dataStore.edit { it[liveTrackingKey] = enabled }
    }

    private val startPageKey = stringPreferencesKey("start_page")

    /** The route of the page shown when the app opens; null means the home page. */
    val startPage: Flow<String?> = context.dataStore.data.map { it[startPageKey] }

    suspend fun setStartPage(route: String) {
        context.dataStore.edit { it[startPageKey] = route }
    }

    private val swipePagesKey = booleanPreferencesKey("swipe_pages")

    /** Whether the main pages can be switched by swiping left and right; on unless turned off. */
    val swipePages: Flow<Boolean> = context.dataStore.data.map { it[swipePagesKey] ?: true }

    suspend fun setSwipePages(enabled: Boolean) {
        context.dataStore.edit { it[swipePagesKey] = enabled }
    }

    companion object {
        val SYNC_INTERVALS = listOf(5, 15, 30, 60)
        const val DEFAULT_SYNC_INTERVAL = 30
    }
}
