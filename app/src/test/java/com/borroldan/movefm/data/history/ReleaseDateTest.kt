package com.borroldan.movefm.data.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class ReleaseDateTest {
    @Test
    fun theYearIsReadAtEveryPrecision() {
        assertEquals(listOf(1997, 1997, 1997), listOf("1997", "1997-05", "1997-05-21").map(::releaseYear))
    }

    @Test
    fun unknownAndMalformedDatesHaveNoYear() {
        assertEquals(listOf(null, null, null, null), listOf("0000", "", "97", "1997/05/21").map(::releaseYear))
    }

    @Test
    fun datesAreShownAsPreciselyAsTheyAreKnown() {
        assertEquals("1997", formatReleaseDate("1997", Locale.US))
        assertEquals("May 1997", formatReleaseDate("1997-05", Locale.US))
        assertEquals("May 21, 1997", formatReleaseDate("1997-05-21", Locale.US))
        assertNull(formatReleaseDate("0000", Locale.US))
    }

    @Test
    fun aSongOlderThanItsAlbumShowsBothYears() {
        assertEquals(ReleaseLabel("1994", albumYear = 2026), releaseLabel("2026-09-03", 1994, Locale.US))
    }

    @Test
    fun aSongFromItsOriginalAlbumShowsOnlyTheAlbumDate() {
        assertEquals(ReleaseLabel("May 21, 1997"), releaseLabel("1997-05-21", 1997, Locale.US))
        assertEquals(ReleaseLabel("1997"), releaseLabel("1997", 0, Locale.US))
        assertEquals(ReleaseLabel("1997"), releaseLabel("1997", null, Locale.US))
    }

    @Test
    fun withoutAnAlbumDateOnlyTheOriginalYearIsShown() {
        assertEquals(ReleaseLabel("1994"), releaseLabel(null, 1994, Locale.US))
        assertNull(releaseLabel(null, 0, Locale.US))
    }
}
