package com.borroldan.movefm.data.home

import android.content.Context
import androidx.core.content.edit
import com.borroldan.movefm.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The day the home page works with. Debug builds can move it ahead ([shift]), so that several days
 * of picks, ratings, gaps and weekly goals can be tried in a few minutes; release builds always use
 * the real date. Only the home page uses it: listens and statistics keep the real time.
 */
@Singleton
class DiscoveryClock @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val offset = MutableStateFlow(if (BuildConfig.DEBUG) prefs.getInt(KEY, 0) else 0)

    /** Days the home page is ahead of the real date; always 0 in release builds. */
    val offsetDays: StateFlow<Int> = offset

    fun today(zone: ZoneId = ZoneId.systemDefault()): LocalDate = LocalDate.now(zone).plusDays(offset.value.toLong())

    fun shift(days: Int) = set(offset.value + days)

    fun reset() = set(0)

    private fun set(days: Int) {
        if (!BuildConfig.DEBUG) return
        offset.value = days
        prefs.edit { putInt(KEY, days) }
    }

    private companion object {
        const val PREFS = "developer"
        const val KEY = "discoveryOffsetDays"
    }
}
