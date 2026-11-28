package com.spanishsrs.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyArticleDao {
    @Query("SELECT * FROM daily_articles WHERE study_date = :studyDate LIMIT 1")
    fun observeArticleForDate(studyDate: String): Flow<DailyArticleEntity?>

    @Query("SELECT * FROM daily_articles WHERE study_date = :studyDate LIMIT 1")
    suspend fun getArticleForDate(studyDate: String): DailyArticleEntity?

    @Query("SELECT url FROM daily_articles")
    suspend fun getSeenUrls(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticle(article: DailyArticleEntity)

    @Query("UPDATE daily_articles SET read_at = :readAtMs WHERE study_date = :studyDate")
    suspend fun updateReadAt(studyDate: String, readAtMs: Long)

    @Query("SELECT study_date FROM daily_articles WHERE read_at > 0 ORDER BY study_date ASC")
    suspend fun getReadStudyDates(): List<String>
}
