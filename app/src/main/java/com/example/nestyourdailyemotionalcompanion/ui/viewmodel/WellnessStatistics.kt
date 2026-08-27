package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import kotlin.math.abs

enum class WellnessRange(val label: String, val days: Int?) { WEEK("7 days", 7), MONTH("30 days", 30), ALL("All", null) }

data class WellnessMetric(
    val name: String,
    val current: Double?,
    val previous: Double?,
    val difference: Double?,
    val percentageChange: Double?
) {
    val displayValue: String get() = current?.let { "%.1f".format(it) } ?: "—"
}

data class WellnessStatistics(
    val metrics: Map<String, WellnessMetric> = emptyMap(),
    val checkIns: Int = 0,
    val summary: String = "Complete a check-in to see your wellness patterns."
)

object WellnessStatisticsCalculator {
    private const val DAY_MS = 86_400_000L
    private val extractors: LinkedHashMap<String, (EmotionRecord) -> Int> = linkedMapOf(
        "Mood" to { it.mood }, "Stress" to { it.stress }, "Anxiety" to { it.anxiety },
        "Energy" to { it.energy }, "Confidence" to { it.confidence },
        "Productivity" to { it.productivity }, "Sleep" to { it.sleep },
        "Hope" to { it.hope }, "Social" to { it.social }
    )

    fun calculate(records: List<EmotionRecord>, range: WellnessRange = WellnessRange.WEEK, now: Long = System.currentTimeMillis()): WellnessStatistics {
        val current = range.days?.let { days -> records.filter { it.timestamp in (now - days * DAY_MS)..now } } ?: records
        val previous = range.days?.let { days ->
            val start = now - days * DAY_MS
            records.filter { it.timestamp >= start - days * DAY_MS && it.timestamp < start }
        }.orEmpty()
        val metrics = extractors.mapValues { (name, extractor) ->
            val currentAverage = current.takeIf { it.isNotEmpty() }?.map(extractor)?.average()
            val previousAverage = previous.takeIf { it.isNotEmpty() }?.map(extractor)?.average()
            val difference = if (currentAverage != null && previousAverage != null) currentAverage - previousAverage else null
            val percent = if (difference != null && previousAverage != null && abs(previousAverage) > .01) difference / previousAverage * 100 else null
            WellnessMetric(name, currentAverage, previousAverage, difference, percent)
        }
        return WellnessStatistics(metrics, current.size, summary(metrics, current.size))
    }

    private fun summary(metrics: Map<String, WellnessMetric>, checkIns: Int): String {
        if (checkIns == 0) return "Complete a check-in to see your wellness patterns."
        val stress = metrics["Stress"]?.difference
        val mood = metrics["Mood"]?.difference
        return when {
            stress != null && stress <= -.5 -> "Your stress has been lower in this period."
            mood != null && abs(mood) < .5 -> "Your mood has stayed fairly steady."
            mood != null && mood >= .5 -> "Your mood has been trending upward."
            else -> "You checked in $checkIns ${if (checkIns == 1) "time" else "times"} in this period."
        }
    }
}
