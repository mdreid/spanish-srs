package com.spanishsrs.app.domain.srs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class FsrsSchedulerTest {
    private val scheduler = FsrsScheduler(zoneId = ZoneOffset.UTC)
    private val baseTimeMs = 1_700_000_000_000L
    private val dayMs = 86_400_000L

    private fun newCard() = FsrsScheduler.CardMemory(
        state = CardState.NEW,
        stability = 0.0,
        difficulty = 0.0,
        reps = 0,
        lapses = 0,
        lastReviewAtMs = 0L
    )

    @Test
    fun newCardAgainRequeuesInSession() {
        val result = scheduler.schedule(newCard(), Rating.AGAIN, baseTimeMs)
        assertEquals(CardState.LEARNING, result.nextState)
        assertTrue(result.requeueInSession)
        assertEquals(1, result.reps)
        assertEquals(0, result.lapses)
        assertTrue(result.nextDueAtMs > baseTimeMs)
    }

    @Test
    fun newCardGoodGraduatesToReviewWithPositiveInterval() {
        val result = scheduler.schedule(newCard(), Rating.GOOD, baseTimeMs)
        assertEquals(CardState.REVIEW, result.nextState)
        assertFalse(result.requeueInSession)
        assertTrue(result.intervalMs >= dayMs)
        assertTrue(result.nextStability > 0.0)
        assertTrue(result.nextDifficulty in 1.0..10.0)
    }

    @Test
    fun newCardEasyProducesLongerIntervalThanGood() {
        val good = scheduler.schedule(newCard(), Rating.GOOD, baseTimeMs)
        val easy = scheduler.schedule(newCard(), Rating.EASY, baseTimeMs)
        assertTrue(easy.intervalMs > good.intervalMs)
    }

    @Test
    fun reviewCardIntervalsStrictlyIncreaseAcrossHardGoodEasy() {
        val first = scheduler.schedule(newCard(), Rating.GOOD, baseTimeMs)
        val reviewCard = FsrsScheduler.CardMemory(
            state = first.nextState,
            stability = first.nextStability,
            difficulty = first.nextDifficulty,
            reps = first.reps,
            lapses = first.lapses,
            lastReviewAtMs = baseTimeMs
        )
        val reviewTime = baseTimeMs + first.intervalMs
        val hard = scheduler.schedule(reviewCard, Rating.HARD, reviewTime)
        val good = scheduler.schedule(reviewCard, Rating.GOOD, reviewTime)
        val easy = scheduler.schedule(reviewCard, Rating.EASY, reviewTime)

        assertTrue("Hard (${hard.intervalMs}) < Good (${good.intervalMs})", hard.intervalMs < good.intervalMs)
        assertTrue("Good (${good.intervalMs}) < Easy (${easy.intervalMs})", good.intervalMs < easy.intervalMs)
    }

    @Test
    fun reviewCardAgainIncrementsLapsesAndRequeues() {
        val first = scheduler.schedule(newCard(), Rating.GOOD, baseTimeMs)
        val reviewCard = FsrsScheduler.CardMemory(
            state = first.nextState,
            stability = first.nextStability,
            difficulty = first.nextDifficulty,
            reps = first.reps,
            lapses = first.lapses,
            lastReviewAtMs = baseTimeMs
        )
        val lapsed = scheduler.schedule(reviewCard, Rating.AGAIN, baseTimeMs + first.intervalMs)
        assertEquals(CardState.RELEARNING, lapsed.nextState)
        assertEquals(1, lapsed.lapses)
        assertTrue(lapsed.requeueInSession)
    }

    @Test
    fun formatIntervalHandlesMinutesHoursDays() {
        assertEquals("1m", FsrsScheduler.formatInterval(60_000L))
        assertEquals("10m", FsrsScheduler.formatInterval(10 * 60_000L))
        assertEquals("3d", FsrsScheduler.formatInterval(3 * dayMs))
    }

    @Test
    fun dayRolloverSnapsTo4AmLocalTime() {
        val afternoonNov27 = LocalDateTime.of(2026, 11, 27, 15, 45)
            .toInstant(ZoneOffset.UTC).toEpochMilli()
        val expectedNov28At4Am = LocalDateTime.of(2026, 11, 28, 4, 0)
            .toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(
            expectedNov28At4Am,
            FsrsScheduler.dueAtRolloverMs(afternoonNov27, 1.0, ZoneOffset.UTC)
        )

        // 2:00 AM on Nov 28 still belongs to Nov 27's study day -> +1 day = Nov 28 at 4:00 AM
        val lateNightNov28 = LocalDateTime.of(2026, 11, 28, 2, 0)
            .toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(
            expectedNov28At4Am,
            FsrsScheduler.dueAtRolloverMs(lateNightNov28, 1.0, ZoneOffset.UTC)
        )
    }
}
