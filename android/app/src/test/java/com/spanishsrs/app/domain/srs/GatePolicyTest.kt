package com.spanishsrs.app.domain.srs

import org.junit.Assert.assertTrue
import org.junit.Test

class GatePolicyTest {
    private val nowMs = 1_700_000_000_000L
    private val minMs = 60_000L

    @Test
    fun triggersWhenAllGuardrailsPass() {
        val decision = GatePolicy.evaluate(
            config = GatePolicy.Config(),
            state = GatePolicy.RuntimeState(
                nowMs = nowMs,
                lastGateCompletedMs = nowMs - 10 * minMs,
                snoozeUntilMs = 0L,
                gatedReviewsToday = 5,
                hasAvailableCard = true
            )
        )
        assertTrue(decision is GatePolicy.Decision.Trigger)
    }

    @Test
    fun skipsWhenWithinCooldown() {
        val decision = GatePolicy.evaluate(
            config = GatePolicy.Config(cooldownMinutes = 5),
            state = GatePolicy.RuntimeState(
                nowMs = nowMs,
                lastGateCompletedMs = nowMs - 3 * minMs,
                snoozeUntilMs = 0L,
                gatedReviewsToday = 2,
                hasAvailableCard = true
            )
        )
        assertTrue(decision is GatePolicy.Decision.Skip)
    }

    @Test
    fun skipsWhenSnoozed() {
        val decision = GatePolicy.evaluate(
            config = GatePolicy.Config(),
            state = GatePolicy.RuntimeState(
                nowMs = nowMs,
                lastGateCompletedMs = 0L,
                snoozeUntilMs = nowMs + 10 * minMs,
                gatedReviewsToday = 0,
                hasAvailableCard = true
            )
        )
        assertTrue(decision is GatePolicy.Decision.Skip)
    }

    @Test
    fun skipsWhenDailyCapReached() {
        val decision = GatePolicy.evaluate(
            config = GatePolicy.Config(dailyGateCap = 25),
            state = GatePolicy.RuntimeState(
                nowMs = nowMs,
                lastGateCompletedMs = 0L,
                snoozeUntilMs = 0L,
                gatedReviewsToday = 25,
                hasAvailableCard = true
            )
        )
        assertTrue(decision is GatePolicy.Decision.Skip)
    }

    @Test
    fun skipsWhenNoCardsAvailable() {
        val decision = GatePolicy.evaluate(
            config = GatePolicy.Config(),
            state = GatePolicy.RuntimeState(
                nowMs = nowMs,
                lastGateCompletedMs = 0L,
                snoozeUntilMs = 0L,
                gatedReviewsToday = 0,
                hasAvailableCard = false
            )
        )
        assertTrue(decision is GatePolicy.Decision.Skip)
    }
}
