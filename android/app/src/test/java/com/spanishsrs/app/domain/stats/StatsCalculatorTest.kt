package com.spanishsrs.app.domain.stats

import com.spanishsrs.app.domain.srs.Rating
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class StatsCalculatorTest {
    private val zone = ZoneOffset.UTC

    private fun ms(year: Int, month: Int, day: Int, hour: Int): Long =
        LocalDateTime.of(year, month, day, hour, 0).toInstant(zone).toEpochMilli()

    @Test
    fun computesStreaksRetentionAndDailyAverage() {
        val now = ms(2026, 11, 28, 10)
        val events = listOf(
            // Nov 26 (2 reviews)
            StatsCalculator.ReviewEvent(3, ms(2026, 11, 26, 12), "gate", 4000L),
            StatsCalculator.ReviewEvent(1, ms(2026, 11, 26, 13), "gate", 6000L),
            // Nov 27 (2 reviews + 1 snooze which must be ignored)
            StatsCalculator.ReviewEvent(3, ms(2026, 11, 27, 15), "practice", 5000L),
            StatsCalculator.ReviewEvent(4, ms(2026, 11, 27, 16), "gate", 3000L),
            StatsCalculator.ReviewEvent(0, ms(2026, 11, 27, 17), "snooze", 0L),
            // Nov 28 (1 review)
            StatsCalculator.ReviewEvent(3, ms(2026, 11, 28, 9), "gate", 2000L)
        )

        val maturity = StatsCalculator.MaturityCounts(
            newCount = 100,
            learningCount = 2,
            youngCount = 3,
            matureCount = 1
        )
        val upcoming = listOf(
            ms(2026, 11, 28, 4), // today
            ms(2026, 11, 29, 4), // +1d
            ms(2026, 11, 29, 4), // +1d
            ms(2026, 12, 1, 4)   // +3d
        )

        val summary = StatsCalculator.compute(
            events = events,
            maturity = maturity,
            upcomingReviewDueMs = upcoming,
            nowMs = now,
            zoneId = zone
        )

        assertEquals(5, summary.totalReviews)
        assertEquals(1, summary.reviewsToday)
        assertEquals(3, summary.currentStreakDays)
        assertEquals(3, summary.longestStreakDays)
        assertEquals(5.0 / 3.0, summary.dailyAverageLast30, 0.01)
        assertEquals(80.0, summary.retentionPercent, 0.01) // 4 passed / 5 graded
        assertEquals(4.0, summary.avgSecondsPerCard, 0.01)
        assertEquals(1, summary.ratingCounts[Rating.AGAIN])
        assertEquals(3, summary.ratingCounts[Rating.GOOD])
        assertEquals(1, summary.ratingCounts[Rating.EASY])
        assertEquals(1, summary.upcoming7Days[0].count)
        assertEquals(2, summary.upcoming7Days[1].count)
        assertEquals(0, summary.upcoming7Days[2].count)
        assertEquals(1, summary.upcoming7Days[3].count)
        assertEquals(16 * 7, summary.heatmapDays.size)
        assertEquals(14, summary.last14Days.size)
        assertEquals(LocalDate.of(2026, 11, 28), summary.last14Days.last().date)
    }

    @Test
    fun respects4AmRolloverForStudyDate() {
        // 2:00 AM on Nov 28 belongs to Nov 27
        val lateNight = ms(2026, 11, 28, 2)
        assertEquals(LocalDate.of(2026, 11, 27), StatsCalculator.studyDateFor(lateNight, zone))

        // 4:00 AM on Nov 28 belongs to Nov 28
        val earlyMorning = ms(2026, 11, 28, 4)
        assertEquals(LocalDate.of(2026, 11, 28), StatsCalculator.studyDateFor(earlyMorning, zone))
    }
}
