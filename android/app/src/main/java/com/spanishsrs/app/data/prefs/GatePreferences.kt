package com.spanishsrs.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spanishsrs.app.domain.srs.GatePolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.gateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gate_settings"
)

class GatePreferences(private val context: Context) {

    data class Snapshot(
        val config: GatePolicy.Config,
        val lastGateCompletedMs: Long,
        val snoozeUntilMs: Long
    )

    val snapshotFlow: Flow<Snapshot> = context.gateDataStore.data.map { prefs ->
        Snapshot(
            config = GatePolicy.Config(
                gateEnabled = prefs[KEY_GATE_ENABLED] ?: true,
                cardsPerUnlock = (prefs[KEY_CARDS_PER_UNLOCK] ?: 1).coerceIn(1, 5),
                cooldownMinutes = (prefs[KEY_COOLDOWN_MINUTES] ?: 5).coerceIn(0, 120),
                dailyGateCap = (prefs[KEY_DAILY_GATE_CAP] ?: 25).coerceIn(1, 200),
                newCardsPerDay = (prefs[KEY_NEW_CARDS_PER_DAY] ?: 15).coerceIn(0, 100)
            ),
            lastGateCompletedMs = prefs[KEY_LAST_GATE_COMPLETED_MS] ?: 0L,
            snoozeUntilMs = prefs[KEY_SNOOZE_UNTIL_MS] ?: 0L
        )
    }

    suspend fun getSnapshot(): Snapshot = snapshotFlow.first()

    suspend fun setGateEnabled(enabled: Boolean) {
        context.gateDataStore.edit { it[KEY_GATE_ENABLED] = enabled }
    }

    suspend fun setCardsPerUnlock(count: Int) {
        context.gateDataStore.edit { it[KEY_CARDS_PER_UNLOCK] = count.coerceIn(1, 5) }
    }

    suspend fun setCooldownMinutes(minutes: Int) {
        context.gateDataStore.edit { it[KEY_COOLDOWN_MINUTES] = minutes.coerceIn(0, 120) }
    }

    suspend fun setDailyGateCap(cap: Int) {
        context.gateDataStore.edit { it[KEY_DAILY_GATE_CAP] = cap.coerceIn(1, 200) }
    }

    suspend fun setNewCardsPerDay(limit: Int) {
        context.gateDataStore.edit { it[KEY_NEW_CARDS_PER_DAY] = limit.coerceIn(0, 100) }
    }

    suspend fun markGateCompleted(nowMs: Long) {
        context.gateDataStore.edit { it[KEY_LAST_GATE_COMPLETED_MS] = nowMs }
    }

    suspend fun snoozeUntil(untilMs: Long) {
        context.gateDataStore.edit { it[KEY_SNOOZE_UNTIL_MS] = untilMs }
    }

    suspend fun clearSnooze() {
        context.gateDataStore.edit { it[KEY_SNOOZE_UNTIL_MS] = 0L }
    }

    companion object {
        private val KEY_GATE_ENABLED = booleanPreferencesKey("gate_enabled")
        private val KEY_CARDS_PER_UNLOCK = intPreferencesKey("cards_per_unlock")
        private val KEY_COOLDOWN_MINUTES = intPreferencesKey("cooldown_minutes")
        private val KEY_DAILY_GATE_CAP = intPreferencesKey("daily_gate_cap")
        private val KEY_NEW_CARDS_PER_DAY = intPreferencesKey("new_cards_per_day")
        private val KEY_LAST_GATE_COMPLETED_MS = longPreferencesKey("last_gate_completed_ms")
        private val KEY_SNOOZE_UNTIL_MS = longPreferencesKey("snooze_until_ms")
    }
}
