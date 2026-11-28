package com.spanishsrs.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.spanishsrs.app.SpanishSrsApp
import com.spanishsrs.app.data.db.CardEntity
import com.spanishsrs.app.domain.srs.Rating
import com.spanishsrs.app.ui.theme.SpanishSrsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen hard-gated review Activity launched by [UnlockMonitorService]
 * on ACTION_USER_PRESENT. Blocks Back dismissal until the unlock quota is met
 * or the user taps the discrete Snooze Gate (15 min) escape hatch.
 */
class ReviewGateActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SpanishSrsApp

        setContent {
            SpanishSrsTheme {
                val scope = rememberCoroutineScope()
                val queue = remember { mutableStateListOf<CardEntity>() }
                var targetCount by remember { mutableIntStateOf(1) }
                var completedCount by remember { mutableIntStateOf(0) }
                var revealed by remember { mutableStateOf(false) }
                var loaded by remember { mutableStateOf(false) }
                var cardShownAtMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

                // Block Back dismissal until session finishes
                BackHandler(enabled = true) { /* Intentionally blocked until quota met or snoozed */ }

                LaunchedEffect(Unit) {
                    val (cardsPerUnlock, cards) = withContext(Dispatchers.IO) {
                        val snap = app.preferences.getSnapshot()
                        val n = snap.config.cardsPerUnlock
                        n to app.repository.fetchSessionQueue(requestedCount = n)
                    }
                    targetCount = cardsPerUnlock
                    if (cards.isEmpty()) {
                        finish()
                    } else {
                        queue.clear()
                        queue.addAll(cards)
                        cardShownAtMs = System.currentTimeMillis()
                        loaded = true
                    }
                }

                if (!loaded || queue.isEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else {
                    val currentCard = queue.first()
                    val previews = remember(currentCard.id, currentCard.reps) {
                        app.repository.previewIntervals(currentCard)
                    }

                    ReviewCardScreen(
                        card = currentCard,
                        completedCount = completedCount,
                        targetCount = targetCount,
                        revealed = revealed,
                        intervalPreviews = previews,
                        isGateMode = true,
                        onReveal = { revealed = true },
                        onGrade = { rating ->
                            val elapsed = System.currentTimeMillis() - cardShownAtMs
                            scope.launch {
                                val (updatedCard, result) = withContext(Dispatchers.IO) {
                                    app.repository.recordReview(
                                        card = currentCard,
                                        rating = rating,
                                        source = "gate",
                                        elapsedMs = elapsed
                                    )
                                }
                                queue.removeAt(0)
                                if (result.requeueInSession) {
                                    // Re-queue inside current session so 'Again' must be recalled
                                    queue.add(updatedCard)
                                } else {
                                    completedCount += 1
                                }
                                revealed = false
                                cardShownAtMs = System.currentTimeMillis()

                                if (queue.isEmpty() || completedCount >= targetCount) {
                                    withContext(Dispatchers.IO) {
                                        app.repository.markGateSessionCompleted()
                                    }
                                    finish()
                                }
                            }
                        },
                        onSnooze = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    app.repository.recordSnooze(
                                        cardId = currentCard.id,
                                        snoozeMinutes = 15
                                    )
                                }
                                finish()
                            }
                        }
                    )
                }
            }
        }
    }
}
