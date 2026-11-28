package com.spanishsrs.app.domain.srs

/**
 * Pure decision policy for whether an unlock event should trigger the review gate.
 */
object GatePolicy {
    data class Config(
        val gateEnabled: Boolean = true,
        val cardsPerUnlock: Int = 1,
        val cooldownMinutes: Int = 5,
        val dailyGateCap: Int = 25,
        val newCardsPerDay: Int = 15
    )

    data class RuntimeState(
        val nowMs: Long,
        val lastGateCompletedMs: Long,
        val snoozeUntilMs: Long,
        val gatedReviewsToday: Int,
        val hasAvailableCard: Boolean
    )

    sealed class Decision {
        data object Trigger : Decision()
        data class Skip(val reason: String) : Decision()
    }

    fun evaluate(config: Config, state: RuntimeState): Decision {
        if (!config.gateEnabled) {
            return Decision.Skip("Gate disabled")
        }
        if (state.nowMs < state.snoozeUntilMs) {
            return Decision.Skip("Gate snoozed")
        }
        val cooldownMs = config.cooldownMinutes.coerceAtLeast(0) * 60_000L
        if (state.lastGateCompletedMs > 0L && (state.nowMs - state.lastGateCompletedMs) < cooldownMs) {
            return Decision.Skip("Within cooldown window")
        }
        if (state.gatedReviewsToday >= config.dailyGateCap) {
            return Decision.Skip("Daily gate cap reached")
        }
        if (!state.hasAvailableCard) {
            return Decision.Skip("No due or eligible new cards")
        }
        return Decision.Trigger
    }
}
