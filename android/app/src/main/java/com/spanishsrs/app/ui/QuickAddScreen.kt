package com.spanishsrs.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.spanishsrs.app.domain.cards.CardTextUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddScreen(
    onSaveCard: suspend (spanish: String, english: String, cardType: String, prioritizeNext: Boolean) -> Boolean,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val spanishFocusRequester = remember { FocusRequester() }
    val englishFocusRequester = remember { FocusRequester() }

    var spanishText by remember { mutableStateOf("") }
    var englishText by remember { mutableStateOf("") }
    var manualCardType by remember { mutableStateOf<String?>(null) }
    var prioritizeNext by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }

    val effectiveCardType = manualCardType ?: CardTextUtils.inferCardType(spanishText)
    val canSave = !saving &&
        CardTextUtils.normalizeWhitespace(spanishText).isNotEmpty() &&
        CardTextUtils.normalizeWhitespace(englishText).isNotEmpty()

    LaunchedEffect(Unit) {
        spanishFocusRequester.requestFocus()
    }

    fun submit() {
        if (!canSave) return
        val cleanSpanish = CardTextUtils.normalizeWhitespace(spanishText)
        val cleanEnglish = CardTextUtils.normalizeWhitespace(englishText)
        val chosenType = effectiveCardType
        val prioritize = prioritizeNext

        scope.launch {
            saving = true
            try {
                val inserted = onSaveCard(cleanSpanish, cleanEnglish, chosenType, prioritize)
                spanishText = ""
                englishText = ""
                manualCardType = null
                spanishFocusRequester.requestFocus()
                val msg = if (inserted) {
                    if (prioritize) {
                        "Added \"$cleanSpanish\" (prioritized next)"
                    } else {
                        "Added \"$cleanSpanish\" to backlog"
                    }
                } else {
                    "Skipped duplicate: \"$cleanSpanish\" already exists"
                }
                snackbarHostState.showSnackbar(msg)
            } finally {
                saving = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Quick Add Card") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = spanishText,
                onValueChange = { spanishText = it },
                label = { Text("Spanish Text *") },
                placeholder = { Text("e.g. qué padre") },
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(
                    onNext = { englishFocusRequester.requestFocus() }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(spanishFocusRequester)
            )

            OutlinedTextField(
                value = englishText,
                onValueChange = { englishText = it },
                label = { Text("English Meaning *") },
                placeholder = { Text("e.g. how cool / awesome") },
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(englishFocusRequester)
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (manualCardType == null) {
                        "Card Type (auto-detected)"
                    } else {
                        "Card Type (manual override)"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("word" to "Word", "phrase" to "Phrase", "sentence" to "Sentence")
                        .forEach { (value, label) ->
                            FilterChip(
                                selected = effectiveCardType == value,
                                onClick = { manualCardType = value },
                                label = { Text(label) }
                            )
                        }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Prioritize Next",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Surface this card on your next unlock ahead of the Anki backlog.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prioritizeNext,
                        onCheckedChange = { prioritizeNext = it }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = { submit() },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (saving) "Saving..." else "Add Card")
            }
        }
    }
}
