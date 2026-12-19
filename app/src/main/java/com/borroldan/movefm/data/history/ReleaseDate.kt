package com.borroldan.movefm.data.history

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// Compiled once: releaseYear runs for every listen when the statistics are counted.
private val RELEASE_DATE = Regex("""(\d{4})(-\d{2}(-\d{2})?)?""")

/**
 * The year of a release date as Spotify gives it ("1997", "1997-05" or "1997-05-21"), or null if
 * it is malformed or unknown (Spotify sends "0000" for some old recordings).
 */
fun releaseYear(date: String): Int? =
    RELEASE_DATE.matchEntire(date)?.groupValues?.get(1)?.toInt()?.takeIf { it > 0 }

/**
 * What the details view shows: [date], and [albumYear] when the song is older than its album, as
 * on a compilation or a remaster ("1994 (this album: 2026)").
 */
data class ReleaseLabel(val date: String, val albumYear: Int? = null)

/** The label for a listen: its original year if the album came out later, otherwise the album's date. */
fun releaseLabel(albumDate: String?, originalYear: Int?, locale: Locale): ReleaseLabel? {
    val albumYear = albumDate?.let(::releaseYear)
    val original = originalYear?.takeIf { it > 0 }
    if (original != null && albumYear != null && original < albumYear) return ReleaseLabel(original.toString(), albumYear)
    return albumDate?.let { formatReleaseDate(it, locale) }?.let { ReleaseLabel(it) } ?: original?.let { ReleaseLabel(it.toString()) }
}

/** The release date as precisely as it is known: "1997", "May 1997" or "May 21, 1997" (by [locale]). */
fun formatReleaseDate(date: String, locale: Locale): String? {
    releaseYear(date) ?: return null
    return runCatching {
        when (date.length) {
            4 -> date
            7 -> YearMonth.parse(date).format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
            else -> LocalDate.parse(date).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
        }
    }.getOrNull()
}
