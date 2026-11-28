package com.spanishsrs.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CardDao {
    @Query(
        """
        SELECT * FROM cards
        WHERE state = 0 AND initial_rank = 0 AND due_at > 0 AND due_at <= :nowMs
        ORDER BY due_at ASC, id ASC
        LIMIT :limit
        """
    )
    suspend fun getPrioritizedNewCards(nowMs: Long, limit: Int): List<CardEntity>

    @Query(
        """
        SELECT COUNT(*) FROM cards
        WHERE state = 0 AND initial_rank = 0 AND due_at > 0 AND due_at <= :nowMs
        """
    )
    suspend fun countPrioritizedNewCards(nowMs: Long): Int

    @Query(
        """
        SELECT * FROM cards
        WHERE (state = 2 AND due_at < :nextRolloverMs)
           OR (state IN (1, 3) AND due_at <= :nowMs)
        ORDER BY due_at ASC
        LIMIT :limit
        """
    )
    suspend fun getDueCards(nowMs: Long, nextRolloverMs: Long, limit: Int): List<CardEntity>

    @Query(
        """
        SELECT * FROM cards
        WHERE state = 0
        ORDER BY initial_rank ASC, due_at ASC, id ASC
        LIMIT :limit
        """
    )
    suspend fun getNextNewCards(limit: Int): List<CardEntity>

    @Query(
        """
        SELECT COUNT(*) FROM cards
        WHERE (state = 2 AND due_at < :nextRolloverMs)
           OR (state IN (1, 3) AND due_at <= :nowMs)
        """
    )
    suspend fun countDueCards(nowMs: Long, nextRolloverMs: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM cards
        WHERE (state = 2 AND due_at < :nextRolloverMs)
           OR (state IN (1, 3) AND due_at <= :nowMs)
           OR (state = 0 AND initial_rank = 0 AND due_at > 0 AND due_at <= :nowMs)
        """
    )
    fun observeDueCount(nowMs: Long, nextRolloverMs: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM cards WHERE state = 0")
    fun observeNewBacklogCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM cards")
    fun observeTotalCardsCount(): Flow<Int>

    @Query("SELECT COALESCE(MAX(initial_rank), 0) FROM cards")
    suspend fun getMaxInitialRank(): Int

    @Query(
        """
        SELECT COUNT(*) FROM (
            SELECT card_id FROM review_logs
            WHERE source IN ('gate', 'practice')
            GROUP BY card_id
            HAVING MIN(reviewed_at) >= :startOfDayMs
        )
        """
    )
    suspend fun countNewIntroducedToday(startOfDayMs: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM (
            SELECT card_id FROM review_logs
            WHERE source IN ('gate', 'practice')
            GROUP BY card_id
            HAVING MIN(reviewed_at) >= :startOfDayMs
        )
        """
    )
    fun observeNewIntroducedToday(startOfDayMs: Long): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM review_logs
        WHERE source = 'gate' AND reviewed_at >= :startOfDayMs
        """
    )
    suspend fun countGatedReviewsSince(startOfDayMs: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM review_logs
        WHERE source = 'gate' AND reviewed_at >= :startOfDayMs
        """
    )
    fun observeGatedReviewsSince(startOfDayMs: Long): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM review_logs
        WHERE source IN ('gate', 'practice') AND reviewed_at >= :startOfDayMs
        """
    )
    fun observeTotalReviewsSince(startOfDayMs: Long): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCardIgnore(card: CardEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCardsIgnore(cards: List<CardEntity>): List<Long>

    @Transaction
    suspend fun insertCardsBatch(cards: List<CardEntity>): Pair<Int, Int> {
        val rowIds = insertCardsIgnore(cards)
        val inserted = rowIds.count { it != -1L }
        val skipped = cards.size - inserted
        return inserted to skipped
    }

    @Update
    suspend fun updateCard(card: CardEntity)

    @Insert
    suspend fun insertReviewLog(log: ReviewLogEntity)

    @Query("SELECT * FROM review_logs ORDER BY reviewed_at ASC")
    suspend fun getAllReviewLogs(): List<ReviewLogEntity>

    @Query("SELECT COUNT(*) FROM cards WHERE state = 0")
    suspend fun countNewCards(): Int

    @Query("SELECT COUNT(*) FROM cards WHERE state IN (1, 3)")
    suspend fun countLearningCards(): Int

    @Query("SELECT COUNT(*) FROM cards WHERE state = 2 AND stability < 21.0")
    suspend fun countYoungCards(): Int

    @Query("SELECT COUNT(*) FROM cards WHERE state = 2 AND stability >= 21.0")
    suspend fun countMatureCards(): Int

    @Query("SELECT due_at FROM cards WHERE state = 2 AND due_at < :untilMs")
    suspend fun getUpcomingReviewDueTimestamps(untilMs: Long): List<Long>

    @Query(
        """
        SELECT * FROM cards
        WHERE direction = 'es_to_en'
          AND normalized_key IN (
              'es_to_en:' || :lowerWord,
              'es_to_en:el ' || :lowerWord,
              'es_to_en:la ' || :lowerWord,
              'es_to_en:los ' || :lowerWord,
              'es_to_en:las ' || :lowerWord
          )
        ORDER BY id ASC
        LIMIT 1
        """
    )
    suspend fun lookupBySpanishWord(lowerWord: String): CardEntity?

    @Query("UPDATE cards SET initial_rank = 0, due_at = :nowMs WHERE id = :cardId")
    suspend fun prioritizeCard(cardId: Long, nowMs: Long)
}
