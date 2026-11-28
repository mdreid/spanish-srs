package com.spanishsrs.app.data.repository

import com.spanishsrs.app.data.db.CardDao
import com.spanishsrs.app.data.db.CardEntity
import com.spanishsrs.app.data.db.DailyArticleDao
import com.spanishsrs.app.data.db.DailyArticleEntity
import com.spanishsrs.app.data.db.ReviewLogEntity
import com.spanishsrs.app.data.prefs.GatePreferences
import com.spanishsrs.app.data.reading.DailyArticleFetcher
import com.spanishsrs.app.domain.cards.CardTextUtils
import com.spanishsrs.app.domain.cards.CsvCardParser
import com.spanishsrs.app.domain.reading.ArticleParser
import com.spanishsrs.app.domain.srs.FsrsScheduler
import com.spanishsrs.app.domain.srs.GatePolicy
import com.spanishsrs.app.domain.srs.Rating
import com.spanishsrs.app.domain.stats.StatsCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.Reader
import java.util.Locale

class SrsRepository(
    private val cardDao: CardDao,
    private val dailyArticleDao: DailyArticleDao,
    private val preferences: GatePreferences,
    private val scheduler: FsrsScheduler = FsrsScheduler(),
    private val articleFetcher: DailyArticleFetcher = DailyArticleFetcher()
) {
    data class DashboardStats(
        val totalCards: Int,
        val dueNow: Int,
        val newBacklog: Int,
        val newIntroducedToday: Int,
        val gatedToday: Int,
        val totalReviewsToday: Int
    )

    data class ImportSummary(
        val importedCount: Int,
        val skippedDuplicates: Int,
        val invalidRows: Int
    )

    fun observeDashboardStats(nowMs: Long = System.currentTimeMillis()): Flow<DashboardStats> {
        val startOfDay = FsrsScheduler.startOfStudyDayMs(nowMs)
        val nextRollover = FsrsScheduler.nextStudyDayRolloverMs(nowMs)
        return combine(
            cardDao.observeTotalCardsCount(),
            cardDao.observeDueCount(nowMs, nextRollover),
            cardDao.observeNewBacklogCount(),
            cardDao.observeNewIntroducedToday(startOfDay),
            cardDao.observeGatedReviewsSince(startOfDay),
            cardDao.observeTotalReviewsSince(startOfDay)
        ) { values ->
            DashboardStats(
                totalCards = values[0],
                dueNow = values[1],
                newBacklog = values[2],
                newIntroducedToday = values[3],
                gatedToday = values[4],
                totalReviewsToday = values[5]
            )
        }
    }

    suspend fun evaluateUnlockGate(nowMs: Long = System.currentTimeMillis()): GatePolicy.Decision {
        val snap = preferences.getSnapshot()
        val startOfDay = FsrsScheduler.startOfStudyDayMs(nowMs)
        val nextRollover = FsrsScheduler.nextStudyDayRolloverMs(nowMs)
        val gatedToday = cardDao.countGatedReviewsSince(startOfDay)
        val hasCard = hasAvailableCard(nowMs, nextRollover, snap.config.newCardsPerDay, startOfDay)

        return GatePolicy.evaluate(
            config = snap.config,
            state = GatePolicy.RuntimeState(
                nowMs = nowMs,
                lastGateCompletedMs = snap.lastGateCompletedMs,
                snoozeUntilMs = snap.snoozeUntilMs,
                gatedReviewsToday = gatedToday,
                hasAvailableCard = hasCard
            )
        )
    }

    /**
     * Fetches Today's unified queue: prioritized user/CSV cards first, followed
     * by due review/learning cards and today's remaining new cards mixed together.
     */
    suspend fun fetchTodayQueue(
        maxCards: Int = 100,
        nowMs: Long = System.currentTimeMillis()
    ): List<CardEntity> {
        val snap = preferences.getSnapshot()
        val startOfDay = FsrsScheduler.startOfStudyDayMs(nowMs)
        val nextRollover = FsrsScheduler.nextStudyDayRolloverMs(nowMs)

        val prioritized = cardDao.getPrioritizedNewCards(nowMs, maxCards)
        if (prioritized.size >= maxCards) return prioritized

        val remainingSlots = maxCards - prioritized.size
        val due = cardDao.getDueCards(nowMs, nextRollover, remainingSlots)

        val newUsed = cardDao.countNewIntroducedToday(startOfDay)
        val newBudget = (snap.config.newCardsPerDay - newUsed).coerceAtLeast(0)
        val existingIds = (prioritized + due).map { it.id }.toSet()
        val newCards = if (newBudget > 0) {
            cardDao.getNextNewCards(newBudget + existingIds.size)
                .filterNot { it.id in existingIds }
                .take(newBudget)
        } else {
            emptyList()
        }

        val mixed = (due + newCards).shuffled().take(remainingSlots)
        return prioritized + mixed
    }

    suspend fun fetchSessionQueue(
        requestedCount: Int,
        allowExtraNew: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): List<CardEntity> {
        val snap = preferences.getSnapshot()
        val startOfDay = FsrsScheduler.startOfStudyDayMs(nowMs)
        val nextRollover = FsrsScheduler.nextStudyDayRolloverMs(nowMs)

        // 1. User-prioritized new cards (initial_rank = 0, due_at <= now) surface first
        val prioritized = cardDao.getPrioritizedNewCards(nowMs, requestedCount)
        if (prioritized.size >= requestedCount) return prioritized

        val remaining = requestedCount - prioritized.size
        val due = cardDao.getDueCards(nowMs, nextRollover, remaining)

        val newUsed = cardDao.countNewIntroducedToday(startOfDay)
        val newBudget = if (allowExtraNew) {
            remaining
        } else {
            (snap.config.newCardsPerDay - newUsed).coerceAtLeast(0)
        }

        val existingIds = (prioritized + due).map { it.id }.toSet()
        val newCards = if (newBudget > 0) {
            cardDao.getNextNewCards(minOf(remaining, newBudget) + existingIds.size)
                .filterNot { it.id in existingIds }
                .take(minOf(remaining, newBudget))
        } else {
            emptyList()
        }

        val mixed = (due + newCards).shuffled().take(remaining)
        return prioritized + mixed
    }

    /**
     * Adds a single user-created card using INSERT OR IGNORE on normalized Spanish text.
     * Returns true if inserted, false if skipped as duplicate.
     */
    suspend fun addCustomCard(
        spanishRaw: String,
        englishRaw: String,
        cardTypeRaw: String?,
        prioritizeNext: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val spanish = CardTextUtils.normalizeWhitespace(spanishRaw)
        val english = CardTextUtils.normalizeWhitespace(englishRaw)
        require(spanish.isNotEmpty() && english.isNotEmpty()) {
            "Spanish and English fields are required"
        }

        val cardType = CardTextUtils.normalizeCardType(cardTypeRaw, spanish)
        val rank = if (prioritizeNext) 0 else (cardDao.getMaxInitialRank() + 1)
        val dueAt = if (prioritizeNext) nowMs else 0L
        val entity = CardEntity(
            noteId = -nowMs,
            direction = "es_to_en",
            prompt = spanish,
            answer = english,
            posTag = "custom",
            cardType = cardType,
            initialRank = rank,
            state = 0,
            dueAt = dueAt,
            stability = 0.0,
            difficulty = 0.0,
            reps = 0,
            lapses = 0,
            lastReviewAt = 0L,
            normalizedKey = CardTextUtils.normalizedKey("es_to_en", spanish)
        )
        return cardDao.insertCardIgnore(entity) != -1L
    }

    /**
     * Batch-imports cards from a CSV reader in a single Room @Transaction using
     * INSERT OR IGNORE so existing cards and their SRS history stay untouched.
     */
    suspend fun importCsvCards(
        reader: Reader,
        nowMs: Long = System.currentTimeMillis()
    ): ImportSummary {
        val parsed = CsvCardParser.parse(reader)
        if (parsed.rows.isEmpty()) {
            return ImportSummary(
                importedCount = 0,
                skippedDuplicates = 0,
                invalidRows = parsed.invalidRowCount
            )
        }

        val entities = parsed.rows.mapIndexed { idx, row ->
            CardEntity(
                noteId = -(nowMs + idx),
                direction = "es_to_en",
                prompt = row.spanish,
                answer = row.english,
                posTag = "csv",
                cardType = row.cardType,
                initialRank = 0,
                state = 0,
                dueAt = nowMs + idx,
                stability = 0.0,
                difficulty = 0.0,
                reps = 0,
                lapses = 0,
                lastReviewAt = 0L,
                normalizedKey = CardTextUtils.normalizedKey("es_to_en", row.spanish)
            )
        }

        val (inserted, skipped) = cardDao.insertCardsBatch(entities)
        return ImportSummary(
            importedCount = inserted,
            skippedDuplicates = skipped,
            invalidRows = parsed.invalidRowCount
        )
    }

    fun previewIntervals(card: CardEntity, nowMs: Long = System.currentTimeMillis()): Map<Rating, String> {
        return scheduler.previewIntervals(card.toMemory(), nowMs)
    }

    suspend fun recordReview(
        card: CardEntity,
        rating: Rating,
        source: String,
        elapsedMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<CardEntity, FsrsScheduler.ScheduleResult> {
        val result = scheduler.schedule(card.toMemory(), rating, nowMs)
        val updated = card.copy(
            state = result.nextState.value,
            dueAt = result.nextDueAtMs,
            stability = result.nextStability,
            difficulty = result.nextDifficulty,
            reps = result.reps,
            lapses = result.lapses,
            lastReviewAt = nowMs
        )
        cardDao.updateCard(updated)
        cardDao.insertReviewLog(
            ReviewLogEntity(
                cardId = card.id,
                rating = rating.value,
                reviewedAt = nowMs,
                source = source,
                elapsedMs = elapsedMs.coerceAtLeast(0L)
            )
        )
        return updated to result
    }

    suspend fun recordSnooze(
        cardId: Long?,
        snoozeMinutes: Int = 15,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (cardId != null) {
            cardDao.insertReviewLog(
                ReviewLogEntity(
                    cardId = cardId,
                    rating = 0,
                    reviewedAt = nowMs,
                    source = "snooze",
                    elapsedMs = 0L
                )
            )
        }
        preferences.snoozeUntil(nowMs + snoozeMinutes * 60_000L)
    }

    fun currentStudyDateKey(nowMs: Long = System.currentTimeMillis()): String {
        return StatsCalculator.studyDateFor(nowMs).toString()
    }

    fun observeTodayArticle(nowMs: Long = System.currentTimeMillis()): Flow<DailyArticleEntity?> {
        return dailyArticleDao.observeArticleForDate(currentStudyDateKey(nowMs))
    }

    suspend fun ensureTodayArticle(
        forceSwap: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): DailyArticleEntity {
        val studyDate = currentStudyDateKey(nowMs)
        val existing = dailyArticleDao.getArticleForDate(studyDate)
        if (existing != null && !forceSwap) return existing

        val seenUrls = dailyArticleDao.getSeenUrls().toMutableSet()
        if (existing != null) seenUrls.add(existing.url)

        val fetched = articleFetcher.fetchFreshArticle(
            studyDate = studyDate,
            excludedUrls = seenUrls,
            nowMs = nowMs
        )
        dailyArticleDao.upsertArticle(fetched)
        return fetched
    }

    suspend fun setTodayArticleRead(
        read: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val studyDate = currentStudyDateKey(nowMs)
        dailyArticleDao.updateReadAt(studyDate, if (read) nowMs else 0L)
    }

    suspend fun lookupSpanishWord(rawWord: String): CardEntity? {
        val cleaned = ArticleParser.cleanTappedWord(rawWord).lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return null
        return cardDao.lookupBySpanishWord(cleaned)
    }

    suspend fun prioritizeExistingCard(
        cardId: Long,
        nowMs: Long = System.currentTimeMillis()
    ) {
        cardDao.prioritizeCard(cardId, nowMs)
    }

    suspend fun loadStatistics(
        nowMs: Long = System.currentTimeMillis()
    ): StatsCalculator.StatsSummary {
        val logs = cardDao.getAllReviewLogs().map {
            StatsCalculator.ReviewEvent(
                rating = it.rating,
                reviewedAtMs = it.reviewedAt,
                source = it.source,
                elapsedMs = it.elapsedMs
            )
        }
        val maturity = StatsCalculator.MaturityCounts(
            newCount = cardDao.countNewCards(),
            learningCount = cardDao.countLearningCards(),
            youngCount = cardDao.countYoungCards(),
            matureCount = cardDao.countMatureCards()
        )
        val forecastUntilMs = FsrsScheduler.nextStudyDayRolloverMs(nowMs) + 6L * 86_400_000L
        val upcomingDue = cardDao.getUpcomingReviewDueTimestamps(forecastUntilMs)
        val readDates = dailyArticleDao.getReadStudyDates()
        return StatsCalculator.compute(
            events = logs,
            maturity = maturity,
            upcomingReviewDueMs = upcomingDue,
            nowMs = nowMs,
            readArticleStudyDates = readDates
        )
    }

    suspend fun markGateSessionCompleted(nowMs: Long = System.currentTimeMillis()) {
        preferences.markGateCompleted(nowMs)
    }

    private suspend fun hasAvailableCard(
        nowMs: Long,
        nextRolloverMs: Long,
        newCardsPerDay: Int,
        startOfDayMs: Long
    ): Boolean {
        if (cardDao.countPrioritizedNewCards(nowMs) > 0) return true
        if (cardDao.countDueCards(nowMs, nextRolloverMs) > 0) return true
        val newUsed = cardDao.countNewIntroducedToday(startOfDayMs)
        if (newUsed >= newCardsPerDay) return false
        return cardDao.getNextNewCards(1).isNotEmpty()
    }
}
