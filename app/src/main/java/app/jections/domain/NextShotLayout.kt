package app.jections.domain

import java.time.temporal.ChronoUnit

/** How much the next shot widget has room to say. */
enum class WidgetTier {
    /** Countdown and date only. */
    SMALL,
    /** Adds the dose, the injection site and "Mark as taken". */
    MEDIUM,
    /** Adds the estimated level chart, the weight trend and the action buttons. */
    LARGE,
    ;

    companion object {
        /** Thresholds are in dp, as launchers report widget sizes. */
        fun forSize(widthDp: Float, heightDp: Float): WidgetTier = when {
            widthDp >= 220f && heightDp >= 280f -> LARGE
            heightDp >= 110f -> MEDIUM
            else -> SMALL
        }
    }
}

object WeightTrend {
    /**
     * Change from the weigh-in about a week before the latest one, or null when there is none
     * between 7 and 14 days back. An older reference would not be "this week".
     */
    fun weeklyChangeKg(weights: List<WeightPoint>): Double? {
        val sorted = weights.sortedBy { it.date }
        val latest = sorted.lastOrNull() ?: return null
        val reference = sorted.lastOrNull { ChronoUnit.DAYS.between(it.date, latest.date) >= 7 } ?: return null
        if (ChronoUnit.DAYS.between(reference.date, latest.date) > 14) return null
        return latest.kg - reference.kg
    }
}
