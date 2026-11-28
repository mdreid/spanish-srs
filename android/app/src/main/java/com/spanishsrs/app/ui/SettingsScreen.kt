package com.spanishsrs.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spanishsrs.app.data.prefs.GatePreferences
import com.spanishsrs.app.data.repository.SrsRepository
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    snapshot: GatePreferences.Snapshot,
    onCardsPerUnlockChange: (Int) -> Unit,
    onCooldownMinutesChange: (Int) -> Unit,
    onDailyGateCapChange: (Int) -> Unit,
    onNewCardsPerDayChange: (Int) -> Unit,
    onClearSnooze: () -> Unit,
    onImportCsvUri: suspend (Uri) -> Result<SrsRepository.ImportSummary>
) {
    val scope = rememberCoroutineScope()
    val config = snapshot.config
    val nowMs = System.currentTimeMillis()
    val snoozeRemainingMin = ((snapshot.snoozeUntilMs - nowMs) / 60_000L).coerceAtLeast(0L)

    var importing by remember { mutableStateOf(false) }
    var importDialogTitle by remember { mutableStateOf<String?>(null) }
    var importDialogMessage by remember { mutableStateOf<String?>(null) }

    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importing = true
            try {
                val outcome = onImportCsvUri(uri)
                outcome.onSuccess { summary ->
                    importDialogTitle = "CSV Import Complete"
                    val base = "Imported ${summary.importedCount} new cards, skipped ${summary.skippedDuplicates} duplicates."
                    importDialogMessage = if (summary.invalidRows > 0) {
                        "$base\n(${summary.invalidRows} malformed row(s) ignored.)"
                    } else {
                        base
                    }
                }.onFailure { err ->
                    importDialogTitle = "CSV Import Failed"
                    importDialogMessage = err.message ?: "Unable to read the selected CSV file."
                }
            } finally {
                importing = false
            }
        }
    }

    if (importDialogTitle != null && importDialogMessage != null) {
        AlertDialog(
            onDismissRequest = {
                importDialogTitle = null
                importDialogMessage = null
            },
            title = { Text(importDialogTitle!!) },
            text = { Text(importDialogMessage!!) },
            confirmButton = {
                TextButton(
                    onClick = {
                        importDialogTitle = null
                        importDialogMessage = null
                    }
                ) {
                    Text("OK")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Unlock Gate Guardrails",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )

        if (snapshot.snoozeUntilMs > nowMs) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gate Snoozed",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Resumes in ~${snoozeRemainingMin + 1} min",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(onClick = onClearSnooze) {
                        Text("Resume Now")
                    }
                }
            }
        }

        SliderSettingCard(
            title = "Cards per unlock",
            valueLabel = "${config.cardsPerUnlock}",
            description = "Number of flashcards required to clear each unlock gate (default 1).",
            value = config.cardsPerUnlock.toFloat(),
            valueRange = 1f..5f,
            steps = 3,
            onValueChange = { onCardsPerUnlockChange(it.roundToInt()) }
        )

        SliderSettingCard(
            title = "Cooldown window",
            valueLabel = "${config.cooldownMinutes} min",
            description = "Minimum minutes between unlock gates to prevent rapid re-triggering.",
            value = config.cooldownMinutes.toFloat(),
            valueRange = 0f..60f,
            steps = 11,
            onValueChange = { onCooldownMinutesChange(it.roundToInt()) }
        )

        SliderSettingCard(
            title = "Daily gate cap",
            valueLabel = "${config.dailyGateCap} cards",
            description = "Stop gating unlocks after reaching this daily review count.",
            value = config.dailyGateCap.toFloat(),
            valueRange = 5f..100f,
            steps = 18,
            onValueChange = { onDailyGateCapChange(it.roundToInt()) }
        )

        SliderSettingCard(
            title = "New cards per day",
            valueLabel = "${config.newCardsPerDay} cards",
            description = "Drip-feed rate from the ranked Anki backlog.",
            value = config.newCardsPerDay.toFloat(),
            valueRange = 0f..50f,
            steps = 9,
            onValueChange = { onNewCardsPerDayChange(it.roundToInt()) }
        )

        Text(
            text = "Deck Management",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "CSV Card Importer",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Expected header: spanish,english,card_type (card_type optional). Existing cards and SRS history are preserved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        csvPickerLauncher.launch(
                            arrayOf(
                                "text/csv",
                                "text/comma-separated-values",
                                "text/plain"
                            )
                        )
                    },
                    enabled = !importing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (importing) "Importing..." else "Import Cards (CSV)")
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SliderSettingCard(
    title: String,
    valueLabel: String,
    description: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                steps = steps
            )
        }
    }
}
