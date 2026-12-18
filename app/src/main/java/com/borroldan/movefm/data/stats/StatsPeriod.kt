package com.borroldan.movefm.data.stats

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class PeriodKind { WEEK, MONTH, YEAR }

/** A calendar week (Monday to Sunday), month or year in the user's time zone. */
data class StatsPeriod(val kind: PeriodKind, val start: LocalDate) {
    /** The first day after the period. */
    val end: LocalDate
        get() = when (kind) {
            PeriodKind.WEEK -> start.plusWeeks(1)
            PeriodKind.MONTH -> start.plusMonths(1)
            PeriodKind.YEAR -> start.plusYears(1)
        }

    /** Stable name, also the key of its saved summary: "2026-W51", "2026-12" or "2026". */
    val id: String
        get() = when (kind) {
            PeriodKind.WEEK -> String.format(
                Locale.ROOT, "%d-W%02d",
                start.get(IsoFields.WEEK_BASED_YEAR), start.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
            )
            PeriodKind.MONTH -> String.format(Locale.ROOT, "%d-%02d", start.year, start.monthValue)
            PeriodKind.YEAR -> start.year.toString()
        }

    val days: Int get() = ChronoUnit.DAYS.between(start, end).toInt()

    fun minus(count: Long): StatsPeriod = copy(
        start = when (kind) {
            PeriodKind.WEEK -> start.minusWeeks(count)
            PeriodKind.MONTH -> start.minusMonths(count)
            PeriodKind.YEAR -> start.minusYears(count)
        },
    )

    fun previous(): StatsPeriod = minus(1)

    fun next(): StatsPeriod = minus(-1)

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && date.isBefore(end)

    fun startMillis(zone: ZoneId): Long = start.atStartOfDay(zone).toInstant().toEpochMilli()

    fun endMillis(zone: ZoneId): Long = end.atStartOfDay(zone).toInstant().toEpochMilli()

    /** The twelve months of a year; years are put together from them. */
    fun months(): List<StatsPeriod> = (0L until 12L).map { StatsPeriod(PeriodKind.MONTH, start.plusMonths(it)) }

    /**
     * The periods "your usual" is the average of: the weeks or months of the previous three months,
     * or, for a year, the previous year.
     */
    fun usualPeriods(): List<StatsPeriod> = when (kind) {
        PeriodKind.WEEK -> (1L..USUAL_WEEKS).map(::minus)
        PeriodKind.MONTH -> (1L..USUAL_MONTHS).map(::minus)
        PeriodKind.YEAR -> listOf(previous())
    }

    /** The periods of the genre chart, oldest first: the last 8 weeks, the last 6 months, or the months of a year. */
    fun trendPeriods(): List<StatsPeriod> = when (kind) {
        PeriodKind.WEEK -> (TREND_WEEKS - 1 downTo 0L).map(::minus)
        PeriodKind.MONTH -> (TREND_MONTHS - 1 downTo 0L).map(::minus)
        PeriodKind.YEAR -> months()
    }

    /**
     * The periods that define the comfort zone: the usual weeks or months, or for a year the months
     * of the previous year (a single previous year would make every genre either core or not).
     */
    fun comfortPeriods(): List<StatsPeriod> = when (kind) {
        PeriodKind.YEAR -> previous().months()
        else -> usualPeriods()
    }

    companion object {
        /** About three months of weeks. */
        const val USUAL_WEEKS = 13L
        const val USUAL_MONTHS = 3L
        const val TREND_WEEKS = 8L
        const val TREND_MONTHS = 6L

        fun containing(kind: PeriodKind, date: LocalDate) = StatsPeriod(
            kind,
            when (kind) {
                PeriodKind.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                PeriodKind.MONTH -> date.withDayOfMonth(1)
                PeriodKind.YEAR -> date.withDayOfYear(1)
            },
        )
    }
}
