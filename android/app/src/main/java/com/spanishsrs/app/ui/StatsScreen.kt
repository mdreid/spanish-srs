package com.spanishsrs.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spanishsrs.app.domain.srs.Rating
import com.spanishsrs.app.domain.stats.StatsCalculator
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HeatmapPalette = listOf(
    Color(0xFF222733), // 0 reviews
    Color(0xFF144334), // level 1
    Color(0xFF1D6E52), // level 2
    Color(0xFF29A074), // level 3
    Color(0xFF4CD99B)  // level 4
)

private val GateBarColor = Color(0xFF7CC4FA)
private val PracticeBarColor = Color(0xFF81E6D9)
private val ForecastBarColor = Color(0xFF9F8CFF)

@Composable
fun StatsScreen(
    refreshKey: Int,
    onLoadStats: suspend () -> StatsCalculator.StatsSummary
) {
    var summary by remember { mutableStateOf<StatsCalculator.StatsSummary?>(null) }

    LaunchedEffect(refreshKey) {
        summary = onLoadStats()
    }

    val data = summary
    if (data == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Statistics",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        // 2x2 Summary KPI Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Current Streak",
                value = "${data.currentStreakDays}d",
                subtitle = "Longest: ${data.longestStreakDays}d"
            )
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Daily Average",
                value = String.format(Locale.US, "%.1f", data.dailyAverageLast30),
                subtitle = "Today: ${data.reviewsToday}"
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Retention",
                value = StatsCalculator.formatPercent(data.retentionPercent),
                subtitle = "${data.totalReviews} total reviews"
            )
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Avg Pace",
                value = String.format(Locale.US, "%.1fs", data.avgSecondsPerCard),
                subtitle = "per card"
            )
        }

        // Daily es-MX Reading Streak KPI Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Reading Streak",
                value = "${data.readingStreakDays}d",
                subtitle = "Daily es-MX articles"
            )
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Articles Read",
                value = "${data.articlesReadTotal}",
                subtitle = "completed"
            )
        }

        // Calendar Heatmap
        CalendarHeatmapCard(days = data.heatmapDays)

        // Daily Reviews (Last 14 Days)
        DailyReviewsBarCard(days = data.last14Days)

        // Upcoming 7-Day Review Forecast
        ForecastCard(days = data.upcoming7Days)

        // Card Maturity Breakdown
        MaturityCard(maturity = data.maturity)

        // Answer Buttons Breakdown
        AnswerBreakdownCard(ratingCounts = data.ratingCounts)

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun KpiCard(
    modifier: Modifier,
    label: String,
    value: String,
    subtitle: String
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CalendarHeatmapCard(days: List<StatsCalculator.DayActivity>) {
    val weeks = remember(days) { days.chunked(7) }
    val maxCount = remember(days) { days.maxOfOrNull { it.total } ?: 0 }
    val today = remember(days) { StatsCalculator.studyDateFor(System.currentTimeMillis()) }
    var selectedDay by remember(days) {
        mutableStateOf(days.firstOrNull { it.date == today } ?: days.lastOrNull())
    }
    val scrollState = rememberScrollState()
    val dateFormatter = remember { DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US) }
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMM", Locale.US) }

    LaunchedEffect(weeks.size) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Review Heatmap (16 Weeks)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(verticalAlignment = Alignment.Top) {
                // Day-of-week labels column
                Column(
                    modifier = Modifier.padding(top = 18.dp, end = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    listOf("M", "", "W", "", "F", "", "S").forEach { lbl ->
                        Box(
                            modifier = Modifier.size(width = 14.dp, height = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (lbl.isNotEmpty()) {
                                Text(
                                    text = lbl,
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Scrollable grid of week columns
                Column(modifier = Modifier.horizontalScroll(scrollState)) {
                    // Month header labels
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        var lastMonth = -1
                        weeks.forEach { week ->
                            val firstOfWeek = week.first().date
                            val showMonth = firstOfWeek.monthValue != lastMonth
                            lastMonth = firstOfWeek.monthValue
                            Box(modifier = Modifier.width(14.dp)) {
                                if (showMonth) {
                                    Text(
                                        text = firstOfWeek.format(monthFormatter),
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        weeks.forEach { week ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                week.forEach { day ->
                                    val isFuture = day.date.isAfter(today)
                                    val level = if (isFuture) 0 else StatsCalculator.heatmapLevel(day.total, maxCount)
                                    val isSelected = selectedDay?.date == day.date
                                    val cellColor = if (isFuture) {
                                        Color(0xFF171A21)
                                    } else {
                                        HeatmapPalette[level]
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(cellColor)
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(
                                                        1.5.dp,
                                                        MaterialTheme.colorScheme.onSurface,
                                                        RoundedCornerShape(3.dp)
                                                    )
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .clickable(enabled = !isFuture) { selectedDay = day }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Legend + selected day details
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val infoText = selectedDay?.let { d ->
                    "${d.date.format(dateFormatter)}: ${d.total} (${d.gateCount} gate · ${d.practiceCount} practice)"
                } ?: "Tap a day to inspect"
                Text(
                    text = infoText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Less",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HeatmapPalette.forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(color)
                        )
                    }
                    Text(
                        text = "More",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyReviewsBarCard(days: List<StatsCalculator.DayActivity>) {
    val maxTotal = (days.maxOfOrNull { it.total } ?: 0).coerceAtLeast(1)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Reviews / Day (Last 14 Days)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot(color = GateBarColor, label = "Gate")
                    LegendDot(color = PracticeBarColor, label = "Practice")
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                val count = days.size.coerceAtLeast(1)
                val gap = 6.dp.toPx()
                val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(4f)
                val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                days.forEachIndexed { idx, day ->
                    val x = idx * (barWidth + gap)
                    val totalH = (day.total.toFloat() / maxTotal.toFloat()) * size.height
                    val gateH = if (day.total > 0) {
                        (day.gateCount.toFloat() / day.total.toFloat()) * totalH
                    } else 0f
                    val practiceH = totalH - gateH

                    if (day.total == 0) {
                        drawRoundRect(
                            color = Color(0xFF222733),
                            topLeft = Offset(x, size.height - 3.dp.toPx()),
                            size = Size(barWidth, 3.dp.toPx()),
                            cornerRadius = corner
                        )
                    } else {
                        if (practiceH > 0f) {
                            drawRoundRect(
                                color = PracticeBarColor,
                                topLeft = Offset(x, size.height - totalH),
                                size = Size(barWidth, totalH),
                                cornerRadius = corner
                            )
                        }
                        if (gateH > 0f) {
                            drawRoundRect(
                                color = GateBarColor,
                                topLeft = Offset(x, size.height - gateH),
                                size = Size(barWidth, gateH),
                                cornerRadius = corner
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                days.forEachIndexed { idx, day ->
                    val label = when {
                        idx == days.lastIndex -> "Today"
                        idx % 3 == 0 -> "${day.date.dayOfMonth}"
                        else -> ""
                    }
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun ForecastCard(days: List<StatsCalculator.ForecastDay>) {
    val maxCount = (days.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Upcoming Review Forecast (7 Days)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                days.forEachIndexed { idx, day ->
                    val fraction = (day.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(88.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = "${day.count}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height((fraction * 64f).dp.coerceAtLeast(4.dp))
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                        .background(
                                            if (day.count > 0) ForecastBarColor else Color(0xFF222733)
                                        )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (idx == 0) "Today" else "+${idx}d",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MaturityCard(maturity: StatsCalculator.MaturityCounts) {
    val total = maturity.total.coerceAtLeast(1).toFloat()
    val segments = listOf(
        Triple("Mature", maturity.matureCount, Color(0xFF4CD99B)),
        Triple("Young", maturity.youngCount, Color(0xFF7CC4FA)),
        Triple("Learning", maturity.learningCount, Color(0xFFFFD699)),
        Triple("New", maturity.newCount, Color(0xFF4A5162))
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
                text = "Card Maturity (${maturity.total} cards)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
            ) {
                segments.forEach { (_, count, color) ->
                    if (count > 0) {
                        Box(
                            modifier = Modifier
                                .weight((count / total).coerceAtLeast(0.01f))
                                .fillMaxSize()
                                .background(color)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                segments.forEach { (label, count, color) ->
                    Column(horizontalAlignment = Alignment.Start) {
                        LegendDot(color = color, label = label)
                        Text(
                            text = "$count",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerBreakdownCard(ratingCounts: Map<Rating, Int>) {
    val total = ratingCounts.values.sum().coerceAtLeast(1).toFloat()
    val rows = listOf(
        Triple(Rating.AGAIN, Color(0xFFFF6B6B), ratingCounts[Rating.AGAIN] ?: 0),
        Triple(Rating.HARD, Color(0xFFFFD699), ratingCounts[Rating.HARD] ?: 0),
        Triple(Rating.GOOD, Color(0xFF4CD99B), ratingCounts[Rating.GOOD] ?: 0),
        Triple(Rating.EASY, Color(0xFF7CC4FA), ratingCounts[Rating.EASY] ?: 0)
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Answer Buttons",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            rows.forEach { (rating, color, count) ->
                val pct = if (ratingCounts.values.sum() > 0) (count / total) * 100f else 0f
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = rating.label,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.width(46.dp)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xFF222733))
                    ) {
                        if (pct > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((pct / 100f).coerceIn(0.02f, 1f))
                                    .fillMaxSize()
                                    .background(color)
                            )
                        }
                    }
                    Text(
                        text = "$count (${pct.toInt()}%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(68.dp),
                        textAlign = TextAlign.End
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
