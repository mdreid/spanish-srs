package com.spanishsrs.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.spanishsrs.app.domain.srs.CardState
import com.spanishsrs.app.domain.srs.FsrsScheduler

@Entity(
    tableName = "cards",
    indices = [
        Index(value = ["state", "due_at"]),
        Index(value = ["state", "initial_rank"]),
        Index(value = ["note_id"]),
        Index(value = ["normalized_key"], unique = true)
    ]
)
data class CardEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "note_id")
    val noteId: Long,
    val direction: String,
    val prompt: String,
    val answer: String,
    @ColumnInfo(name = "pos_tag")
    val posTag: String,
    @ColumnInfo(name = "card_type")
    val cardType: String,
    @ColumnInfo(name = "initial_rank")
    val initialRank: Int,
    val state: Int,
    @ColumnInfo(name = "due_at")
    val dueAt: Long,
    val stability: Double,
    val difficulty: Double,
    val reps: Int,
    val lapses: Int,
    @ColumnInfo(name = "last_review_at")
    val lastReviewAt: Long,
    @ColumnInfo(name = "normalized_key", defaultValue = "")
    val normalizedKey: String
) {
    fun toMemory(): FsrsScheduler.CardMemory = FsrsScheduler.CardMemory(
        state = CardState.fromValue(state),
        stability = stability,
        difficulty = difficulty,
        reps = reps,
        lapses = lapses,
        lastReviewAtMs = lastReviewAt
    )
}
