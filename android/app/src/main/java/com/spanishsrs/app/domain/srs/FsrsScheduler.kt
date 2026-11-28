package com.spanishsrs.app.domain.srs

import java.time.Instant
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Pure-Kotlin FSRS-5 spaced-repetition scheduler.
 *
 * Implements the Free Spaced Repetition Scheduler (v5) memory model with
 * default global weights (w[0..18]), 90% target retention, 4:00 AM local
 * calendar-day rollover for day-level reviews, and short learning/relearning
 * steps for intra-session re-queueing on [Rating.AGAIN].
 */
class FsrsScheduler(
    private val requestRetention: Double = 0.90,
    private val maximumIntervalDays: Double = 36500.0,
    private val weights: DoubleArray = DEFAULT_WEIGHTS,
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    data class CardMemory(
        val state: CardState,
        val stability: Double,
        val difficulty: Double,
        val reps: Int,
        val lapses: Int,
        val lastReviewAtMs: Long
    )

    data class ScheduleResult(
        val nextState: CardState,
        val nextStability: Double,
        val nextDifficulty: Double,
        val nextDueAtMs: Long,
        val intervalMs: Long,
        val reps: Int,
        val lapses: Int,
        val requeueInSession: Boolean
    )

    fun schedule(
        card: CardMemory,
        rating: Rating,
        nowMs: Long
    ): ScheduleResult {
        val elapsedDays = if (card.lastReviewAtMs > 0L && nowMs > card.lastReviewAtMs) {
            (nowMs - card.lastReviewAtMs).toDouble() / MILLIS_PER_DAY
        } else {
            0.0
        }

        return when (card.state) {
            CardState.NEW -> scheduleNew(card, rating, nowMs)
            CardState.LEARNING, CardState.RELEARNING -> scheduleShortTerm(card, rating, nowMs)
            CardState.REVIEW -> scheduleReview(card, rating, elapsedDays, nowMs)
        }
    }

    fun previewIntervals(card: CardMemory, nowMs: Long): Map<Rating, String> {
        return Rating.entries.associateWith { rating ->
            val result = schedule(card, rating, nowMs)
            formatInterval(result.intervalMs)
        }
    }

    private fun scheduleNew(
        card: CardMemory,
        rating: Rating,
        nowMs: Long
    ): ScheduleResult {
        val initS = initStability(rating)
        val initD = initDifficulty(rating)
        val nextReps = card.reps + 1

        return when (rating) {
            Rating.AGAIN -> ScheduleResult(
                nextState = CardState.LEARNING,
                nextStability = initS,
                nextDifficulty = initD,
                nextDueAtMs = nowMs + AGAIN_STEP_MS,
                intervalMs = AGAIN_STEP_MS,
                reps = nextReps,
                lapses = card.lapses,
                requeueInSession = true
            )
            Rating.HARD -> ScheduleResult(
                nextState = CardState.LEARNING,
                nextStability = initS,
                nextDifficulty = initD,
                nextDueAtMs = nowMs + HARD_STEP_MS,
                intervalMs = HARD_STEP_MS,
                reps = nextReps,
                lapses = card.lapses,
                requeueInSession = false
            )
            Rating.GOOD -> {
                val intervalDays = nextIntervalDays(initS)
                val intervalMs = daysToMs(intervalDays)
                ScheduleResult(
                    nextState = CardState.REVIEW,
                    nextStability = initS,
                    nextDifficulty = initD,
                    nextDueAtMs = dueAtRolloverMs(nowMs, intervalDays, zoneId),
                    intervalMs = intervalMs,
                    reps = nextReps,
                    lapses = card.lapses,
                    requeueInSession = false
                )
            }
            Rating.EASY -> {
                val intervalDays = nextIntervalDays(initS)
                val intervalMs = daysToMs(intervalDays)
                ScheduleResult(
                    nextState = CardState.REVIEW,
                    nextStability = initS,
                    nextDifficulty = initD,
                    nextDueAtMs = dueAtRolloverMs(nowMs, intervalDays, zoneId),
                    intervalMs = intervalMs,
                    reps = nextReps,
                    lapses = card.lapses,
                    requeueInSession = false
                )
            }
        }
    }

    private fun scheduleShortTerm(
        card: CardMemory,
        rating: Rating,
        nowMs: Long
    ): ScheduleResult {
        val currentS = max(card.stability, 0.1)
        val nextS = shortTermStability(currentS, rating)
        val nextD = nextDifficulty(card.difficulty.takeIf { it > 0.0 } ?: initDifficulty(Rating.GOOD), rating)
        val nextReps = card.reps + 1

        return when (rating) {
            Rating.AGAIN -> ScheduleResult(
                nextState = card.state,
                nextStability = nextS,
                nextDifficulty = nextD,
                nextDueAtMs = nowMs + AGAIN_STEP_MS,
                intervalMs = AGAIN_STEP_MS,
                reps = nextReps,
                lapses = card.lapses,
                requeueInSession = true
            )
            Rating.HARD -> ScheduleResult(
                nextState = card.state,
                nextStability = nextS,
                nextDifficulty = nextD,
                nextDueAtMs = nowMs + HARD_STEP_MS,
                intervalMs = HARD_STEP_MS,
                reps = nextReps,
                lapses = card.lapses,
                requeueInSession = false
            )
            Rating.GOOD, Rating.EASY -> {
                val intervalDays = nextIntervalDays(nextS)
                val intervalMs = daysToMs(intervalDays)
                ScheduleResult(
                    nextState = CardState.REVIEW,
                    nextStability = nextS,
                    nextDifficulty = nextD,
                    nextDueAtMs = dueAtRolloverMs(nowMs, intervalDays, zoneId),
                    intervalMs = intervalMs,
                    reps = nextReps,
                    lapses = card.lapses,
                    requeueInSession = false
                )
            }
        }
    }

    private fun scheduleReview(
        card: CardMemory,
        rating: Rating,
        elapsedDays: Double,
        nowMs: Long
    ): ScheduleResult {
        val s = max(card.stability, 0.1)
        val d = card.difficulty.coerceIn(1.0, 10.0)
        val retrievability = forgettingCurve(elapsedDays, s)
        val nextD = nextDifficulty(d, rating)
        val nextReps = card.reps + 1

        if (rating == Rating.AGAIN) {
            val nextS = nextForgetStability(d, s, retrievability)
            return ScheduleResult(
                nextState = CardState.RELEARNING,
                nextStability = nextS,
                nextDifficulty = nextD,
                nextDueAtMs = nowMs + AGAIN_STEP_MS,
                intervalMs = AGAIN_STEP_MS,
                reps = nextReps,
                lapses = card.lapses + 1,
                requeueInSession = true
            )
        }

        val nextS = if (elapsedDays < 1.0) {
            shortTermStability(s, rating)
        } else {
            nextRecallStability(d, s, retrievability, rating)
        }

        val baseHardInterval = nextIntervalDays(
            if (elapsedDays < 1.0) shortTermStability(s, Rating.HARD)
            else nextRecallStability(d, s, retrievability, Rating.HARD)
        )
        val baseGoodInterval = max(
            nextIntervalDays(
                if (elapsedDays < 1.0) shortTermStability(s, Rating.GOOD)
                else nextRecallStability(d, s, retrievability, Rating.GOOD)
            ),
            baseHardInterval + 1.0
        )
        val baseEasyInterval = max(
            nextIntervalDays(
                if (elapsedDays < 1.0) shortTermStability(s, Rating.EASY)
                else nextRecallStability(d, s, retrievability, Rating.EASY)
            ),
            baseGoodInterval + 1.0
        )

        val intervalDays = when (rating) {
            Rating.HARD -> baseHardInterval
            Rating.GOOD -> baseGoodInterval
            Rating.EASY -> baseEasyInterval
            Rating.AGAIN -> 1.0
        }.coerceIn(1.0, maximumIntervalDays)

        val intervalMs = daysToMs(intervalDays)
        return ScheduleResult(
            nextState = CardState.REVIEW,
            nextStability = nextS,
            nextDifficulty = nextD,
            nextDueAtMs = dueAtRolloverMs(nowMs, intervalDays, zoneId),
            intervalMs = intervalMs,
            reps = nextReps,
            lapses = card.lapses,
            requeueInSession = false
        )
    }

    private fun initStability(rating: Rating): Double =
        max(weights[rating.value - 1], 0.1)

    private fun initDifficulty(rating: Rating): Double {
        val d = weights[4] - exp(weights[5] * (rating.value - 1)) + 1.0
        return d.coerceIn(1.0, 10.0)
    }

    private fun nextDifficulty(d: Double, rating: Rating): Double {
        val deltaD = -weights[6] * (rating.value - 3)
        val damped = d + deltaD * (10.0 - d) / 9.0
        val meanReverted = weights[7] * initDifficulty(Rating.EASY) + (1.0 - weights[7]) * damped
        return meanReverted.coerceIn(1.0, 10.0)
    }

    private fun shortTermStability(s: Double, rating: Rating): Double {
        return max(s * exp(weights[17] * (rating.value - 3 + weights[18])), 0.1)
    }

    private fun forgettingCurve(elapsedDays: Double, stability: Double): Double {
        return (1.0 + FACTOR * elapsedDays / stability).pow(DECAY)
    }

    private fun nextRecallStability(
        d: Double,
        s: Double,
        r: Double,
        rating: Rating
    ): Double {
        val hardPenalty = if (rating == Rating.HARD) weights[15] else 1.0
        val easyBonus = if (rating == Rating.EASY) weights[16] else 1.0
        val growth = exp(weights[8]) *
            (11.0 - d) *
            s.pow(-weights[9]) *
            (exp((1.0 - r) * weights[10]) - 1.0) *
            hardPenalty *
            easyBonus
        return max(s * (1.0 + growth), 0.1)
    }

    private fun nextForgetStability(d: Double, s: Double, r: Double): Double {
        val sMin = s / exp(weights[17] * weights[18])
        val candidate = weights[11] *
            d.pow(-weights[12]) *
            ((s + 1.0).pow(weights[13]) - 1.0) *
            exp((1.0 - r) * weights[14])
        return max(min(candidate, sMin), 0.1)
    }

    private fun nextIntervalDays(stability: Double): Double {
        val raw = (stability / FACTOR) * (requestRetention.pow(1.0 / DECAY) - 1.0)
        return raw.roundToLong().toDouble().coerceIn(1.0, maximumIntervalDays)
    }

    private fun daysToMs(days: Double): Long = (days * MILLIS_PER_DAY).roundToLong()

    companion object {
        const val DAY_ROLLOVER_HOUR = 4
        private const val DECAY = -0.5
        private const val FACTOR = 19.0 / 81.0 // 0.9^(1/DECAY) - 1
        private const val MILLIS_PER_DAY = 86_400_000L
        private const val AGAIN_STEP_MS = 60_000L       // 1 min (re-queued in session)
        private const val HARD_STEP_MS = 10 * 60_000L   // 10 min

        /**
         * Returns the 4:00 AM local start timestamp of the current study day.
         * Times between 00:00 and 03:59 belong to the previous calendar day's study day.
         */
        fun startOfStudyDayMs(
            nowMs: Long,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): Long {
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zoneId)
            val studyDate = if (zdt.hour < DAY_ROLLOVER_HOUR) {
                zdt.toLocalDate().minusDays(1)
            } else {
                zdt.toLocalDate()
            }
            return studyDate.atTime(DAY_ROLLOVER_HOUR, 0).atZone(zoneId).toInstant().toEpochMilli()
        }

        /**
         * Returns the 4:00 AM local timestamp of the *next* study day rollover.
         * Any REVIEW card with due_at < nextStudyDayRolloverMs is due today.
         */
        fun nextStudyDayRolloverMs(
            nowMs: Long,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): Long {
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zoneId)
            val nextDate = if (zdt.hour < DAY_ROLLOVER_HOUR) {
                zdt.toLocalDate()
            } else {
                zdt.toLocalDate().plusDays(1)
            }
            return nextDate.atTime(DAY_ROLLOVER_HOUR, 0).atZone(zoneId).toInstant().toEpochMilli()
        }

        /**
         * Snaps a day-level review due timestamp to 4:00 AM local time on the target study day.
         */
        fun dueAtRolloverMs(
            nowMs: Long,
            intervalDays: Double,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): Long {
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zoneId)
            val studyDate = if (zdt.hour < DAY_ROLLOVER_HOUR) {
                zdt.toLocalDate().minusDays(1)
            } else {
                zdt.toLocalDate()
            }
            val targetDate = studyDate.plusDays(intervalDays.roundToLong().coerceAtLeast(1L))
            return targetDate.atTime(DAY_ROLLOVER_HOUR, 0).atZone(zoneId).toInstant().toEpochMilli()
        }

        // Official FSRS-5 default parameters (19 weights)
        val DEFAULT_WEIGHTS = doubleArrayOf(
            0.40255, 1.18385, 3.173, 15.69105,
            7.1949, 0.5345, 1.4604, 0.0046,
            1.54575, 0.1192, 1.01925, 1.9395,
            0.11, 0.29605, 2.2698, 0.2315,
            2.9898, 0.51655, 0.6621
        )

        fun formatInterval(intervalMs: Long): String {
            val minutes = intervalMs / 60_000L
            if (minutes < 60L) return "${max(1L, minutes)}m"
            val hours = minutes / 60L
            if (hours < 24L) return "${hours}h"
            val days = intervalMs.toDouble() / MILLIS_PER_DAY
            if (days < 30.0) return "${days.roundToLong()}d"
            val months = days / 30.0
            if (months < 12.0) return "${String.format("%.1f", months)}mo"
            val years = days / 365.0
            return "${String.format("%.1f", years)}y"
        }
    }
}
