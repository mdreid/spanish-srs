package com.spanishsrs.app.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spanishsrs.app.data.db.CardEntity
import com.spanishsrs.app.data.db.DailyArticleEntity
import com.spanishsrs.app.domain.cards.CardTextUtils
import com.spanishsrs.app.domain.reading.ArticleParser
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleReaderScreen(
    article: DailyArticleEntity,
    swapping: Boolean,
    onBack: () -> Unit,
    onToggleRead: (Boolean) -> Unit,
    onSwapArticle: () -> Unit,
    onLookupWord: suspend (String) -> CardEntity?,
    onPrioritizeCard: suspend (Long) -> Unit,
    onAddCustomCard: suspend (spanish: String, english: String, cardType: String, prioritizeNext: Boolean) -> Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tappedWord by remember { mutableStateOf<String?>(null) }
    var existingMatch by remember { mutableStateOf<CardEntity?>(null) }
    var lookupLoading by remember { mutableStateOf(false) }

    LaunchedEffect(tappedWord) {
        val word = tappedWord ?: return@LaunchedEffect
        lookupLoading = true
        existingMatch = onLookupWord(word)
        lookupLoading = false
    }

    val paragraphs = remember(article.bodyText) {
        article.bodyText.split("\n\n").filter { it.isNotBlank() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = article.sourceName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onSwapArticle,
                        enabled = !swapping
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Swap Article"
                        )
                    }
                    IconButton(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(article.url)))
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open in Browser"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (article.isRead) {
                        OutlinedButton(
                            onClick = { onToggleRead(false) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF4CD99B)
                            )
                            Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                            Text("Read Today ✓ (Tap to undo)")
                        }
                    } else {
                        Button(
                            onClick = {
                                onToggleRead(true)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Daily es-MX read checked off!")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text("Mark as Read ✓")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = article.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                lineHeight = 32.sp
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = {},
                    label = { Text("~${article.estimatedMinutes} min read") }
                )
                Text(
                    text = "Tap any word to look up or add",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            paragraphs.forEach { paragraph ->
                TappableSpanishParagraph(
                    text = paragraph,
                    onWordClick = { raw ->
                        val clean = ArticleParser.cleanTappedWord(raw)
                        if (clean.length >= 2) {
                            tappedWord = clean
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(article.url)))
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open Original Article in Browser")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    val activeWord = tappedWord
    if (activeWord != null) {
        TapToAddWordSheet(
            initialWord = activeWord,
            existingCard = existingMatch,
            loading = lookupLoading,
            onDismiss = {
                tappedWord = null
                existingMatch = null
            },
            onPrioritizeExisting = { card ->
                scope.launch {
                    onPrioritizeCard(card.id)
                    tappedWord = null
                    existingMatch = null
                    snackbarHostState.showSnackbar("Prioritized \"${card.prompt}\" for next unlock")
                }
            },
            onSaveNew = { spanish, english, cardType, prioritize ->
                scope.launch {
                    val inserted = onAddCustomCard(spanish, english, cardType, prioritize)
                    tappedWord = null
                    existingMatch = null
                    val msg = if (inserted) {
                        "Added \"$spanish\" to unlock queue"
                    } else {
                        "\"$spanish\" is already in your deck"
                    }
                    snackbarHostState.showSnackbar(msg)
                }
            }
        )
    }
}

@Composable
private fun TappableSpanishParagraph(
    text: String,
    onWordClick: (String) -> Unit
) {
    val bodyColor = MaterialTheme.colorScheme.onBackground
    val pressedColor = MaterialTheme.colorScheme.primary
    val annotated = remember(text, bodyColor, pressedColor) {
        buildAnnotatedString {
            val regex = Regex("\\S+")
            var lastIdx = 0
            for (match in regex.findAll(text)) {
                if (match.range.first > lastIdx) {
                    append(text.substring(lastIdx, match.range.first))
                }
                val token = match.value
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "word",
                        styles = TextLinkStyles(
                            style = SpanStyle(color = bodyColor),
                            pressedStyle = SpanStyle(
                                color = pressedColor,
                                background = pressedColor.copy(alpha = 0.18f)
                            )
                        ),
                        linkInteractionListener = { onWordClick(token) }
                    )
                ) {
                    append(token)
                }
                lastIdx = match.range.last + 1
            }
            if (lastIdx < text.length) {
                append(text.substring(lastIdx))
            }
        }
    }

    Text(
        text = annotated,
        fontSize = 18.sp,
        lineHeight = 29.sp
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TapToAddWordSheet(
    initialWord: String,
    existingCard: CardEntity?,
    loading: Boolean,
    onDismiss: () -> Unit,
    onPrioritizeExisting: (CardEntity) -> Unit,
    onSaveNew: (spanish: String, english: String, cardType: String, prioritizeNext: Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var spanishText by remember(initialWord) { mutableStateOf(initialWord) }
    var englishText by remember(initialWord) { mutableStateOf("") }
    var manualType by remember(initialWord) { mutableStateOf<String?>(null) }
    var prioritizeNext by remember(initialWord) { mutableStateOf(true) }

    val effectiveType = manualType ?: CardTextUtils.inferCardType(spanishText)
    val canSave = CardTextUtils.normalizeWhitespace(spanishText).isNotEmpty() &&
        CardTextUtils.normalizeWhitespace(englishText).isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Tap-to-Add Vocab",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            if (!loading && existingCard != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Already in your deck",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${existingCard.prompt} → ${existingCard.answer}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            onClick = { onPrioritizeExisting(existingCard) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Prioritize for Next Unlock")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = spanishText,
                onValueChange = { spanishText = it },
                label = { Text("Spanish Word / Phrase") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = englishText,
                onValueChange = { englishText = it },
                label = { Text("English Meaning") },
                placeholder = { Text("Type translation to add as new card") },
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("word" to "Word", "phrase" to "Phrase", "sentence" to "Sentence")
                    .forEach { (value, label) ->
                        FilterChip(
                            selected = effectiveType == value,
                            onClick = { manualType = value },
                            label = { Text(label) }
                        )
                    }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Prioritize Next Unlock",
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(
                    checked = prioritizeNext,
                    onCheckedChange = { prioritizeNext = it }
                )
            }

            Button(
                onClick = {
                    onSaveNew(
                        CardTextUtils.normalizeWhitespace(spanishText),
                        CardTextUtils.normalizeWhitespace(englishText),
                        effectiveType,
                        prioritizeNext
                    )
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Add Card")
            }
        }
    }
}
