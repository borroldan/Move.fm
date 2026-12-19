package com.borroldan.movefm.data.home

import com.borroldan.movefm.data.stats.PeriodMetrics
import java.time.LocalDate

/** What the weekly goals measure, for one week. [outsideComfort] is a percent, null if unknown. */
data class WeekValues(
    val newGenres: Double,
    val newArtists: Double,
    val variety: Double,
    val outsideComfort: Double?,
    val picksTried: Double,
) {
    fun of(type: GoalType): Double? = when (type) {
        GoalType.NEW_GENRES -> newGenres
        GoalType.NEW_ARTISTS -> newArtists
        GoalType.VARIETY -> variety
        GoalType.OUTSIDE_COMFORT -> outsideComfort
        GoalType.DAILY_PICKS -> picksTried
    }

    companion object {
        /** [outsideCore] is a share (0–1) as the statistics give it. */
        fun of(metrics: PeriodMetrics, outsideCore: Double?, picksTried: Int) = WeekValues(
            newGenres = metrics.newGenres,
            newArtists = metrics.newArtists,
            variety = metrics.variety,
            outsideComfort = outsideCore?.let { it * 100 },
            picksTried = picksTried.toDouble(),
        )
    }
}

data class GoalProgress(val type: GoalType, val value: Double, val target: Double) {
    val done: Boolean get() = value >= target - 1e-9
    val fraction: Float get() = if (target <= 0) 1f else (value / target).coerceIn(0.0, 1.0).toFloat()
}

/** Progress towards each goal, in the order of [GoalType]. */
fun progress(goals: WeekGoals, values: WeekValues): List<GoalProgress> =
    GoalType.entries.mapNotNull { type -> goals.targets[type]?.let { GoalProgress(type, values.of(type) ?: 0.0, it) } }

/** A goal the user can choose, with their weekly average and the suggested target. */
data class GoalOption(val type: GoalType, val average: Double?, val suggested: Double)

/** The usual week's values ([usual], null if there is no history) turned into goal suggestions. */
fun goalOptions(usual: WeekValues?, picksAverage: Double?): List<GoalOption> = GoalType.entries.map { type ->
    val average = if (type == GoalType.DAILY_PICKS) picksAverage else usual?.of(type)
    GoalOption(type, average, suggestedTarget(type, average))
}

/**
 * The average number of picks tried per week, over the weeks before [weekStart] that had picks;
 * null if there were none.
 */
fun picksTriedPerWeek(picks: List<DailyPick>, weekStart: LocalDate): Double? {
    val before = picks.filter { it.day < weekStart && it.status == PickStatus.READY }
    if (before.isEmpty()) return null
    val weeks = before.groupBy { it.day.minusDays(it.day.dayOfWeek.value - 1L) }
    return weeks.values.map { week -> week.count { it.feedback != null || it.listens > 0 } }.average()
}
