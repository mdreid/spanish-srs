package com.spanishsrs.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.spanishsrs.app.SpanishSrsApp
import com.spanishsrs.app.data.db.CardEntity
import com.spanishsrs.app.data.db.DailyArticleEntity
import com.spanishsrs.app.data.prefs.GatePreferences
import com.spanishsrs.app.data.repository.SrsRepository
import com.spanishsrs.app.domain.srs.GatePolicy
import com.spanishsrs.app.service.UnlockMonitorService
import com.spanishsrs.app.ui.theme.SpanishSrsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SpanishSrsApp

        setContent {
            SpanishSrsTheme {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val lifecycleOwner = LocalLifecycleOwner.current

                var selectedTab by remember { mutableIntStateOf(0) }
                var showQuickAdd by remember { mutableStateOf(false) }
                var showArticleReader by remember { mutableStateOf(false) }
                var articleLoading by remember { mutableStateOf(false) }
                var articleError by remember { mutableStateOf<String?>(null) }
                var resumeTick by remember { mutableIntStateOf(0) }
                var hasOverlayPerm by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
                var hasNotifPerm by remember {
                    mutableStateOf(
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                    )
                }

                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted -> hasNotifPerm = granted }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            hasOverlayPerm = Settings.canDrawOverlays(context)
                            resumeTick += 1
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val prefsSnapshot by app.preferences.snapshotFlow.collectAsState(
                    initial = GatePreferences.Snapshot(
                        config = GatePolicy.Config(),
                        lastGateCompletedMs = 0L,
                        snoozeUntilMs = 0L
                    )
                )
                val stats by remember(resumeTick) {
                    app.repository.observeDashboardStats(System.currentTimeMillis())
                }.collectAsState(
                    initial = SrsRepository.DashboardStats(0, 0, 0, 0, 0, 0)
                )
                val todayStudyDateKey = remember(resumeTick) {
                    app.repository.currentStudyDateKey(System.currentTimeMillis())
                }
                val todayArticle by remember(todayStudyDateKey) {
                    app.repository.observeTodayArticle(System.currentTimeMillis())
                }.collectAsState(initial = null)

                LaunchedEffect(todayStudyDateKey) {
                    articleLoading = true
                    articleError = null
                    try {
                        withContext(Dispatchers.IO) {
                            app.repository.ensureTodayArticle(forceSwap = false)
                        }
                    } catch (t: Throwable) {
                        articleError = t.message ?: "Unable to fetch today's article"
                    } finally {
                        articleLoading = false
                    }
                }
                val serviceRunning by UnlockMonitorService.isRunning.collectAsState()

                // Voluntary in-app practice state
                val practiceQueue = remember { mutableStateListOf<CardEntity>() }
                var practiceTarget by remember { mutableIntStateOf(0) }
                var practiceCompleted by remember { mutableIntStateOf(0) }
                var practiceRevealed by remember { mutableStateOf(false) }
                var practiceShownAtMs by remember { mutableLongStateOf(0L) }

                when {
                    practiceQueue.isNotEmpty() -> {
                        val current = practiceQueue.first()
                        val previews = remember(current.id, current.reps) {
                            app.repository.previewIntervals(current)
                        }
                        ReviewCardScreen(
                            card = current,
                            completedCount = practiceCompleted,
                            targetCount = practiceTarget,
                            revealed = practiceRevealed,
                            intervalPreviews = previews,
                            isGateMode = false,
                            onReveal = { practiceRevealed = true },
                            onGrade = { rating ->
                                val elapsed = System.currentTimeMillis() - practiceShownAtMs
                                scope.launch {
                                    val (updated, result) = withContext(Dispatchers.IO) {
                                        app.repository.recordReview(
                                            card = current,
                                            rating = rating,
                                            source = "practice",
                                            elapsedMs = elapsed
                                        )
                                    }
                                    practiceQueue.removeAt(0)
                                    if (result.requeueInSession) {
                                        practiceQueue.add(updated)
                                    } else {
                                        practiceCompleted += 1
                                    }
                                    practiceRevealed = false
                                    practiceShownAtMs = System.currentTimeMillis()
                                }
                            },
                            onExitPractice = {
                                practiceQueue.clear()
                                practiceRevealed = false
                            }
                        )
                    }

                    showArticleReader && todayArticle != null -> {
                        ArticleReaderScreen(
                            article = todayArticle!!,
                            swapping = articleLoading,
                            onBack = { showArticleReader = false },
                            onToggleRead = { read ->
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        app.repository.setTodayArticleRead(read)
                                    }
                                }
                            },
                            onSwapArticle = {
                                scope.launch {
                                    articleLoading = true
                                    articleError = null
                                    try {
                                        withContext(Dispatchers.IO) {
                                            app.repository.ensureTodayArticle(forceSwap = true)
                                        }
                                    } catch (t: Throwable) {
                                        articleError = t.message ?: "Unable to swap article"
                                    } finally {
                                        articleLoading = false
                                    }
                                }
                            },
                            onLookupWord = { word ->
                                withContext(Dispatchers.IO) {
                                    app.repository.lookupSpanishWord(word)
                                }
                            },
                            onPrioritizeCard = { cardId ->
                                withContext(Dispatchers.IO) {
                                    app.repository.prioritizeExistingCard(cardId)
                                }
                            },
                            onAddCustomCard = { spanish, english, cardType, prioritizeNext ->
                                withContext(Dispatchers.IO) {
                                    app.repository.addCustomCard(
                                        spanishRaw = spanish,
                                        englishRaw = english,
                                        cardTypeRaw = cardType,
                                        prioritizeNext = prioritizeNext
                                    )
                                }
                            }
                        )
                    }

                    showQuickAdd -> {
                        QuickAddScreen(
                            onSaveCard = { spanish, english, cardType, prioritizeNext ->
                                withContext(Dispatchers.IO) {
                                    app.repository.addCustomCard(
                                        spanishRaw = spanish,
                                        englishRaw = english,
                                        cardTypeRaw = cardType,
                                        prioritizeNext = prioritizeNext
                                    )
                                }
                            },
                            onBack = { showQuickAdd = false }
                        )
                    }

                    else -> {
                        Scaffold(
                            floatingActionButton = {
                                if (selectedTab == 0) {
                                    ExtendedFloatingActionButton(
                                        onClick = { showQuickAdd = true },
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = "Add Card"
                                            )
                                        },
                                        text = { Text("Add Card") }
                                    )
                                }
                            },
                            bottomBar = {
                                NavigationBar {
                                    NavigationBarItem(
                                        selected = selectedTab == 0,
                                        onClick = { selectedTab = 0 },
                                        icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                                        label = { Text("Home") }
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == 1,
                                        onClick = { selectedTab = 1 },
                                        icon = { Icon(Icons.Default.BarChart, contentDescription = "Stats") },
                                        label = { Text("Stats") }
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == 2,
                                        onClick = { selectedTab = 2 },
                                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                                        label = { Text("Settings") }
                                    )
                                }
                            }
                        ) { innerPadding ->
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                when (selectedTab) {
                                    0 -> HomeDashboard(
                                        stats = stats,
                                        prefs = prefsSnapshot,
                                        serviceRunning = serviceRunning,
                                        hasOverlayPerm = hasOverlayPerm,
                                        hasNotifPerm = hasNotifPerm,
                                        todayArticle = todayArticle,
                                        articleLoading = articleLoading,
                                        articleError = articleError,
                                        onRequestOverlay = {
                                            val intent = Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                            context.startActivity(intent)
                                        },
                                        onRequestNotifications = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        },
                                        onToggleService = { enabled ->
                                            scope.launch {
                                                app.preferences.setGateEnabled(enabled)
                                            }
                                            if (enabled) {
                                                UnlockMonitorService.start(context)
                                            } else {
                                                UnlockMonitorService.stop(context)
                                            }
                                        },
                                        onStudyTodayQueue = {
                                            scope.launch {
                                                val cards = withContext(Dispatchers.IO) {
                                                    app.repository.fetchTodayQueue()
                                                }
                                                if (cards.isNotEmpty()) {
                                                    practiceQueue.clear()
                                                    practiceQueue.addAll(cards)
                                                    practiceTarget = cards.size
                                                    practiceCompleted = 0
                                                    practiceRevealed = false
                                                    practiceShownAtMs = System.currentTimeMillis()
                                                }
                                            }
                                        },
                                        onStartPractice = {
                                            scope.launch {
                                                val cards = withContext(Dispatchers.IO) {
                                                    app.repository.fetchSessionQueue(
                                                        requestedCount = 10,
                                                        allowExtraNew = true
                                                    )
                                                }
                                                if (cards.isNotEmpty()) {
                                                    practiceQueue.clear()
                                                    practiceQueue.addAll(cards)
                                                    practiceTarget = cards.size
                                                    practiceCompleted = 0
                                                    practiceRevealed = false
                                                    practiceShownAtMs = System.currentTimeMillis()
                                                }
                                            }
                                        },
                                        onTestGateOverlay = {
                                            context.startActivity(
                                                Intent(context, ReviewGateActivity::class.java)
                                            )
                                        },
                                        onOpenArticle = { showArticleReader = true },
                                        onSwapArticle = {
                                            scope.launch {
                                                articleLoading = true
                                                articleError = null
                                                try {
                                                    withContext(Dispatchers.IO) {
                                                        app.repository.ensureTodayArticle(forceSwap = true)
                                                    }
                                                } catch (t: Throwable) {
                                                    articleError = t.message ?: "Unable to fetch article"
                                                } finally {
                                                    articleLoading = false
                                                }
                                            }
                                        },
                                        onToggleArticleRead = { read ->
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    app.repository.setTodayArticleRead(read)
                                                }
                                            }
                                        }
                                    )
                                    1 -> StatsScreen(
                                        refreshKey = resumeTick + stats.totalReviewsToday + (if (todayArticle?.isRead == true) 1 else 0),
                                        onLoadStats = {
                                            withContext(Dispatchers.IO) {
                                                app.repository.loadStatistics()
                                            }
                                        }
                                    )
                                    else -> SettingsScreen(
                                        snapshot = prefsSnapshot,
                                        onCardsPerUnlockChange = { v ->
                                            scope.launch { app.preferences.setCardsPerUnlock(v) }
                                        },
                                        onCooldownMinutesChange = { v ->
                                            scope.launch { app.preferences.setCooldownMinutes(v) }
                                        },
                                        onDailyGateCapChange = { v ->
                                            scope.launch { app.preferences.setDailyGateCap(v) }
                                        },
                                        onNewCardsPerDayChange = { v ->
                                            scope.launch { app.preferences.setNewCardsPerDay(v) }
                                        },
                                        onClearSnooze = {
                                            scope.launch { app.preferences.clearSnooze() }
                                        },
                                        onImportCsvUri = { uri ->
                                            withContext(Dispatchers.IO) {
                                                runCatching {
                                                    val stream = context.contentResolver.openInputStream(uri)
                                                        ?: error("Could not open selected file.")
                                                    stream.use { input ->
                                                        InputStreamReader(input, StandardCharsets.UTF_8).use { reader ->
                                                            app.repository.importCsvCards(reader)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeDashboard(
    stats: SrsRepository.DashboardStats,
    prefs: GatePreferences.Snapshot,
    serviceRunning: Boolean,
    hasOverlayPerm: Boolean,
    hasNotifPerm: Boolean,
    todayArticle: DailyArticleEntity?,
    articleLoading: Boolean,
    articleError: String?,
    onRequestOverlay: () -> Unit,
    onRequestNotifications: () -> Unit,
    onToggleService: (Boolean) -> Unit,
    onStudyTodayQueue: () -> Unit,
    onStartPractice: () -> Unit,
    onTestGateOverlay: () -> Unit,
    onOpenArticle: () -> Unit,
    onSwapArticle: () -> Unit,
    onToggleArticleRead: (Boolean) -> Unit
) {
    val newRemainingToday = (prefs.config.newCardsPerDay - stats.newIntroducedToday)
        .coerceAtLeast(0)
        .coerceAtMost(stats.newBacklog)
    val todayQueueCount = stats.dueNow + newRemainingToday

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Spanish Unlock-Gate SRS",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        if (!hasOverlayPerm || !hasNotifPerm) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Permissions Required",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!hasOverlayPerm) {
                        Text(
                            text = "Grant \"Display over other apps\" so the review card launches reliably on unlock.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = onRequestOverlay) {
                            Text("Grant Display Over Other Apps")
                        }
                    }
                    if (!hasNotifPerm) {
                        Text(
                            text = "Allow notifications so the minimal foreground monitor service stays alive.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = onRequestNotifications) {
                            Text("Allow Notifications")
                        }
                    }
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
                        text = "Unlock Gate Service",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (serviceRunning) {
                            "Active — ${prefs.config.cardsPerUnlock} card/unlock, ${prefs.config.cooldownMinutes}m cooldown"
                        } else {
                            "Paused — enable to gate phone unlocks"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = serviceRunning,
                    enabled = hasOverlayPerm,
                    onCheckedChange = onToggleService
                )
            }
        }

        DailyReadCard(
            article = todayArticle,
            loading = articleLoading,
            error = articleError,
            onRead = onOpenArticle,
            onSwap = onSwapArticle,
            onToggleRead = onToggleArticleRead
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatCard(
                modifier = Modifier.weight(1f),
                label = "Today's Queue",
                value = "$todayQueueCount",
                subtitle = "${stats.dueNow} due · $newRemainingToday new"
            )
            StatCard(
                modifier = Modifier.weight(1f),
                label = "Gated Today",
                value = "${stats.gatedToday} / ${prefs.config.dailyGateCap}"
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatCard(
                modifier = Modifier.weight(1f),
                label = "New Today",
                value = "${stats.newIntroducedToday} / ${prefs.config.newCardsPerDay}"
            )
            StatCard(
                modifier = Modifier.weight(1f),
                label = "Backlog",
                value = "${stats.newBacklog}"
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (todayQueueCount > 0) {
            Button(
                onClick = onStudyTodayQueue,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text("Study Today's Queue ($todayQueueCount)")
            }
            OutlinedButton(
                onClick = onStartPractice,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Practice Extra (10 cards)")
            }
        } else {
            Button(
                onClick = onStartPractice,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text("Practice Extra (10 cards)")
            }
        }

        OutlinedButton(
            onClick = onTestGateOverlay,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("Preview Unlock Gate Overlay")
        }
    }
}

@Composable
private fun DailyReadCard(
    article: DailyArticleEntity?,
    loading: Boolean,
    error: String?,
    onRead: () -> Unit,
    onSwap: () -> Unit,
    onToggleRead: (Boolean) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (article?.isRead == true) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.MenuBook
                        },
                        contentDescription = null,
                        tint = if (article?.isRead == true) {
                            Color(0xFF4CD99B)
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                    Text(
                        text = "Daily es-MX Read",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (article != null) {
                    Text(
                        text = if (article.isRead) "Done ✓" else "${article.sourceName} · ~${article.estimatedMinutes}m",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (article.isRead) {
                            Color(0xFF4CD99B)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            when {
                loading && article == null -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp)
                        Text(
                            text = "Finding today's Mexican Spanish article...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                article != null -> {
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onRead,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (article.isRead) "Re-read" else "Read Article")
                        }
                        OutlinedButton(
                            onClick = onSwap,
                            enabled = !loading
                        ) {
                            Text(if (loading) "..." else "Swap")
                        }
                        TextButton(onClick = { onToggleRead(!article.isRead) }) {
                            Text(if (article.isRead) "Undo" else "✓")
                        }
                    }
                }

                else -> {
                    Text(
                        text = error ?: "No article loaded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onSwap) {
                        Text("Retry Fetch")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    modifier: Modifier,
    label: String,
    value: String,
    subtitle: String? = null
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
