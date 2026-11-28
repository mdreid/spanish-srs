package com.spanishsrs.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spanishsrs.app.data.db.CardEntity
import com.spanishsrs.app.domain.srs.Rating

@Composable
fun ReviewCardScreen(
    card: CardEntity,
    completedCount: Int,
    targetCount: Int,
    revealed: Boolean,
    intervalPreviews: Map<Rating, String>,
    isGateMode: Boolean,
    onReveal: () -> Unit,
    onGrade: (Rating) -> Unit,
    onSnooze: (() -> Unit)? = null,
    onExitPractice: (() -> Unit)? = null
) {
    val directionLabel = if (card.direction == "es_to_en") "ES → EN" else "EN → ES"

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: progress + chips + escape hatch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(onClick = {}, label = { Text(directionLabel) })
                    if (card.posTag.isNotBlank()) {
                        AssistChip(onClick = {}, label = { Text(card.posTag) })
                    }
                    Text(
                        text = "${completedCount + 1} / $targetCount",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isGateMode && onSnooze != null) {
                    TextButton(onClick = onSnooze) {
                        Text(
                            text = "Snooze (15m)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (!isGateMode && onExitPractice != null) {
                    TextButton(onClick = onExitPractice) {
                        Text("Close")
                    }
                }
            }

            // Center flashcard
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 20.dp)
                    .clickable(enabled = !revealed, onClick = onReveal),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = card.prompt,
                        fontSize = 30.sp,
                        lineHeight = 38.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (revealed) {
                        Spacer(modifier = Modifier.height(24.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            text = card.answer,
                            fontSize = 24.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    } else {
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = "Tap anywhere to reveal",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Bottom action area
            if (!revealed) {
                Button(
                    onClick = onReveal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = "Show Answer",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GradeButton(
                        modifier = Modifier.weight(1f),
                        label = "Again",
                        interval = intervalPreviews[Rating.AGAIN] ?: "1m",
                        containerColor = Color(0xFF4A1D24),
                        contentColor = Color(0xFFFFB4AB),
                        onClick = { onGrade(Rating.AGAIN) }
                    )
                    GradeButton(
                        modifier = Modifier.weight(1f),
                        label = "Hard",
                        interval = intervalPreviews[Rating.HARD] ?: "10m",
                        containerColor = Color(0xFF433219),
                        contentColor = Color(0xFFFFD699),
                        onClick = { onGrade(Rating.HARD) }
                    )
                    GradeButton(
                        modifier = Modifier.weight(1f),
                        label = "Good",
                        interval = intervalPreviews[Rating.GOOD] ?: "1d",
                        containerColor = Color(0xFF173A2B),
                        contentColor = Color(0xFF9BF0C3),
                        onClick = { onGrade(Rating.GOOD) }
                    )
                    GradeButton(
                        modifier = Modifier.weight(1f),
                        label = "Easy",
                        interval = intervalPreviews[Rating.EASY] ?: "4d",
                        containerColor = Color(0xFF17344E),
                        contentColor = Color(0xFFA6DAFF),
                        onClick = { onGrade(Rating.EASY) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GradeButton(
    modifier: Modifier,
    label: String,
    interval: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(60.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 4.dp,
            vertical = 6.dp
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = interval,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.85f)
                )
            }
        }
    }
}
