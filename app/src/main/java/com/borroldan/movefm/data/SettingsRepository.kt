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

    private val introSeenKey = booleanPreferencesKey("intro_seen")

    /** Whether the short introduction shown on the app's first start has been gone through on this device. */
    val introSeen: Flow<Boolean> = context.dataStore.data.map { it[introSeenKey] ?: false }

    suspend fun setIntroSeen(seen: Boolean) {
        context.dataStore.edit { it[introSeenKey] = seen }
    }

    private val pendingProfileUidKey = stringPreferencesKey("pending_profile_uid")
    private val pendingProfileUsernameKey = stringPreferencesKey("pending_profile_username")
    private val pendingProfileEmailKey = stringPreferencesKey("pending_profile_email")

    /**
     * A profile entered at registration whose saving to the database has not been confirmed yet,
     * with the account it belongs to; null if there is none.
     */
    val pendingProfile: Flow<PendingProfile?> = context.dataStore.data.map { prefs ->
        val uid = prefs[pendingProfileUidKey] ?: return@map null
        PendingProfile(uid, UserProfile(prefs[pendingProfileUsernameKey].orEmpty(), prefs[pendingProfileEmailKey].orEmpty()))
    }

    suspend fun setPendingProfile(pending: PendingProfile?) {
        context.dataStore.edit {
            if (pending == null) {
                it.remove(pendingProfileUidKey)
                it.remove(pendingProfileUsernameKey)
                it.remove(pendingProfileEmailKey)
            } else {
                it[pendingProfileUidKey] = pending.uid
                it[pendingProfileUsernameKey] = pending.profile.username
                it[pendingProfileEmailKey] = pending.profile.email
            }
        }
    }

    private val movingBackgroundKey = booleanPreferencesKey("moving_background")
    private val splashKey = booleanPreferencesKey("splash_animation")
    private val entranceKey = booleanPreferencesKey("card_entrance")
    private val lightBackgroundKey = booleanPreferencesKey("light_background")

    /** The slowly moving glow and waves behind the pages; on unless turned off. */
    val movingBackground: Flow<Boolean> = context.dataStore.data.map { it[movingBackgroundKey] ?: true }

    /** Whether the logo shown while the app starts leaves with an animation; on unless turned off. */
    val splashAnimation: Flow<Boolean> = context.dataStore.data.map { it[splashKey] ?: true }

    /** Whether the cards fade in one after another when the app opens; on unless turned off. */
    val cardEntrance: Flow<Boolean> = context.dataStore.data.map { it[entranceKey] ?: true }

    /** The lighter moving background for slower phones (fewer frames, lower resolution); off unless turned on. */
    val lightBackground: Flow<Boolean> = context.dataStore.data.map { it[lightBackgroundKey] ?: false }

    suspend fun setLightBackground(enabled: Boolean) {
        context.dataStore.edit { it[lightBackgroundKey] = enabled }
    }

    suspend fun setMovingBackground(enabled: Boolean) {
        context.dataStore.edit { it[movingBackgroundKey] = enabled }
    }

    suspend fun setSplashAnimation(enabled: Boolean) {
        context.dataStore.edit { it[splashKey] = enabled }
    }

    suspend fun setCardEntrance(enabled: Boolean) {
        context.dataStore.edit { it[entranceKey] = enabled }
    }

    private val reminderKey = booleanPreferencesKey("daily_reminder")
    private val reminderTimeKey = intPreferencesKey("daily_reminder_minutes")

    /** Whether a notification tells the user each day that the day's genre is ready; off unless turned on. */
    val dailyReminder: Flow<Boolean> = context.dataStore.data.map { it[reminderKey] ?: false }

    /** When the reminder comes, in minutes after midnight. */
    val reminderMinutes: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[reminderTimeKey]?.takeIf { it in 0 until MINUTES_PER_DAY } ?: DEFAULT_REMINDER_MINUTES
    }

    suspend fun setDailyReminder(enabled: Boolean) {
        context.dataStore.edit { it[reminderKey] = enabled }
    }

    suspend fun setReminderMinutes(minutes: Int) {
        require(minutes in 0 until MINUTES_PER_DAY)
        context.dataStore.edit { it[reminderTimeKey] = minutes }
    }

    companion object {
        const val MINUTES_PER_DAY = 24 * 60
        const val DEFAULT_REMINDER_MINUTES = 18 * 60
        val SYNC_INTERVALS = listOf(5, 15, 30, 60)
        const val DEFAULT_SYNC_INTERVAL = 30
    }
}
