package com.spanishsrs.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "daily_articles")
data class DailyArticleEntity(
    @PrimaryKey
    @ColumnInfo(name = "study_date")
    val studyDate: String,
    val title: String,
    @ColumnInfo(name = "source_name")
    val sourceName: String,
    val url: String,
    val summary: String,
    @ColumnInfo(name = "body_text")
    val bodyText: String,
    @ColumnInfo(name = "word_count")
    val wordCount: Int,
    @ColumnInfo(name = "fetched_at")
    val fetchedAt: Long,
    @ColumnInfo(name = "read_at")
    val readAt: Long
) {
    val isRead: Boolean get() = readAt > 0L

    val estimatedMinutes: Int
        get() = ((wordCount + 149) / 150).coerceAtLeast(1)
}
