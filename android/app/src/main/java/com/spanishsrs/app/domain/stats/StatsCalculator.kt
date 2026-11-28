package com.spanishsrs.app.domain.stats

import com.spanishsrs.app.domain.srs.FsrsScheduler
import com.spanishsrs.app.domain.srs.Rating
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin Anki-style statistics calculator using 4:00 AM local study-day boundaries.
 */
object StatsCalculator {

    data class ReviewEvent(
        val rating: Int,
        val reviewedAtMs: Long,
        val source: String,
        val elapsedMs: Long
    )

    data class MaturityCounts(
        val newCount: Int,
        val learningCount: Int,
        val youngCount: Int,
        val matureCount: Int
    ) {
        val total: Int get() = newCount + learningCount + youngCount + matureCount
    }

    data class DayActivity(
        val date: LocalDate,
        val gateCount: Int,
        val practiceCount: Int
    ) {
        val total: Int get() = gateCount + practiceCount
    }

    data class ForecastDay(
        val date: LocalDate,
        val count: Int
    )

    data class StatsSummary(
        val totalReviews: Int,
        val reviewsToday: Int,
        val currentStreakDays: Int,
        val longestStreakDays: Int,
        val dailyAverageLast30: Double,
        val retentionPercent: Double,
        val avgSecondsPerCard: Double,
        val ratingCounts: Map<Rating, Int>,
        val maturity: MaturityCounts,
        val heatmapDays: List<DayActivity>,      // ordered oldest -> newest (16 weeks)
        val last14Days: List<DayActivity>,       // ordered oldest -> newest (14 days)
        val upcoming7Days: List<ForecastDay>,    // today .. +6d
        val articlesReadTotal: Int = 0,
        val readingStreakDays: Int = 0
    )

    private const val MAX_COUNTED_ELAPSED_MS = 60_000L

    fun studyDateFor(timestampMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): LocalDate {
        val zdt = Instant.ofEpochMilli(timestampMs).atZone(zoneId)
        return if (zdt.hour < FsrsScheduler.DAY_ROLLOVER_HOUR) {
            zdt.toLocalDate().minusDays(1)
        } else {
            zdt.toLocalDate()
        }
    }

    fun compute(
        events: List<ReviewEvent>,
        maturity: MaturityCounts,
        upcomingReviewDueMs: List<Long>,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        heatmapWeeks: Int = 16,
        readArticleStudyDates: List<String> = emptyList()
    ): StatsSummary {
        val today = studyDateFor(nowMs, zoneId)
        val studyEvents = events.filter { it.source == "gate" || it.source == "practice" }

        val gateByDay = mutableMapOf<LocalDate, Int>()
        val practiceByDay = mutableMapOf<LocalDate, Int>()
        val ratingCounts = mutableMapOf(
            Rating.AGAIN to 0,
            Rating.HARD to 0,
            Rating.GOOD to 0,
            Rating.EASY to 0
        )

        var elapsedTotalMs = 0L
        var elapsedSamples = 0

        for (event in studyEvents) {
            val day = studyDateFor(event.reviewedAtMs, zoneId)
            if (event.source == "gate") {
                gateByDay[day] = (gateByDay[day] ?: 0) + 1
            } else {
                practiceByDay[day] = (practiceByDay[day] ?: 0) + 1
            }

            if (event.rating in 1..4) {
                val r = Rating.fromValue(event.rating)
                ratingCounts[r] = (ratingCounts[r] ?: 0) + 1
            }
            if (event.elapsedMs > 0L) {
                elapsedTotalMs += min(event.elapsedMs, MAX_COUNTED_ELAPSED_MS)
                elapsedSamples++
            }
        }

        val activeDates = (gateByDay.keys + practiceByDay.keys).toSortedSet()
        val reviewsToday = (gateByDay[today] ?: 0) + (practiceByDay[today] ?: 0)

        // Current streak: count backwards from today (or yesterday if not yet studied today)
        var currentStreak = 0
        var cursor = if (today in activeDates) today else today.minusDays(1)
        while (cursor in activeDates) {
            currentStreak++
            cursor = cursor.minusDays(1)
        }

        // Longest streak across all active dates
        var longestStreak = 0
        var run = 0
        var prevDate: LocalDate? = null
        for (d in activeDates) {
            if (prevDate != null && prevDate.plusDays(1) == d) {
                run++
            } else {
                run = 1
            }
            if (run > longestStreak) longestStreak = run
            prevDate = d
        }

        // Daily average over the last 30 days (or since first review if < 30 days)
        val firstDate = activeDates.firstOrNull()
        val windowStart = if (firstDate != null && firstDate.isAfter(today.minusDays(29))) {
            firstDate
        } else {
            today.minusDays(29)
        }
        val windowDays = (today.toEpochDay() - windowStart.toEpochDay() + 1).coerceAtLeast(1L)
        var reviewsInWindow = 0
        var dIter = windowStart
        while (!dIter.isAfter(today)) {
            reviewsInWindow += (gateByDay[dIter] ?: 0) + (practiceByDay[dIter] ?: 0)
            dIter = dIter.plusDays(1)
        }
        val dailyAvg = reviewsInWindow.toDouble() / windowDays.toDouble()

        // Retention: non-Again / total graded
        val againCount = ratingCounts[Rating.AGAIN] ?: 0
        val totalGraded = ratingCounts.values.sum()
        val retentionPct = if (totalGraded > 0) {
            ((totalGraded - againCount).toDouble() / totalGraded.toDouble()) * 100.0
        } else {
            0.0
        }

        val avgSeconds = if (elapsedSamples > 0) {
            (elapsedTotalMs.toDouble() / elapsedSamples.toDouble()) / 1000.0
        } else {
            0.0
        }

        // Heatmap: align start to Monday of (heatmapWeeks - 1) weeks before current week's Monday
        val mondayOfThisWeek = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val heatmapStart = mondayOfThisWeek.minusWeeks((heatmapWeeks - 1).toLong())
        val heatmapEnd = mondayOfThisWeek.plusDays(6)
        val heatmapDays = mutableListOf<DayActivity>()
        var hDay = heatmapStart
        while (!hDay.isAfter(heatmapEnd)) {
            heatmapDays.add(
                DayActivity(
                    date = hDay,
                    gateCount = gateByDay[hDay] ?: 0,
                    practiceCount = practiceByDay[hDay] ?: 0
                )
            )
            hDay = hDay.plusDays(1)
        }

        // Last 14 days bar chart
        val last14Days = (13 downTo 0).map { offset ->
            val day = today.minusDays(offset.toLong())
            DayActivity(
                date = day,
                gateCount = gateByDay[day] ?: 0,
                practiceCount = practiceByDay[day] ?: 0
            )
        }

        // Upcoming 7-day forecast (overdue + due today bucketed into today)
        val forecastCounts = IntArray(7)
        for (dueMs in upcomingReviewDueMs) {
            val dueDate = studyDateFor(dueMs, zoneId)
            val diff = (dueDate.toEpochDay() - today.toEpochDay()).toInt()
            when {
                diff <= 0 -> forecastCounts[0]++
                diff in 1..6 -> forecastCounts[diff]++
            }
        }
        val upcoming7Days = (0 until 7).map { offset ->
            ForecastDay(
                date = today.plusDays(offset.toLong()),
                count = forecastCounts[offset]
            )
        }

        val readDates = readArticleStudyDates.mapNotNull {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }.toSet()
        var readingStreak = 0
        var readCursor = if (today in readDates) today else today.minusDays(1)
        while (readCursor in readDates) {
            readingStreak++
            readCursor = readCursor.minusDays(1)
        }

        return StatsSummary(
            totalReviews = studyEvents.size,
            reviewsToday = reviewsToday,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            dailyAverageLast30 = dailyAvg,
            retentionPercent = retentionPct,
            avgSecondsPerCard = avgSeconds,
            ratingCounts = ratingCounts,
            maturity = maturity,
            heatmapDays = heatmapDays,
            last14Days = last14Days,
            upcoming7Days = upcoming7Days,
            articlesReadTotal = readDates.size,
            readingStreakDays = readingStreak
        )
    }

    /**
     * Maps a daily review count to a 0..4 heatmap intensity bucket.
     */
    fun heatmapLevel(count: Int, maxCount: Int): Int {
        if (count <= 0) return 0
        val ref = maxCount.coerceAtLeast(20)
        val ratio = count.toDouble() / ref.toDouble()
        return when {
            ratio <= 0.25 -> 1
            ratio <= 0.50 -> 2
            ratio <= 0.75 -> 3
            else -> 4
        }
    }

    fun formatPercent(value: Double): String = "${value.roundToInt()}%"
}
