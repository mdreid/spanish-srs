package com.spanishsrs.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "review_logs",
    foreignKeys = [
        ForeignKey(
            entity = CardEntity::class,
            parentColumns = ["id"],
            childColumns = ["card_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["card_id"]),
        Index(value = ["reviewed_at"])
    ]
)
data class ReviewLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "card_id")
    val cardId: Long,
    val rating: Int,
    @ColumnInfo(name = "reviewed_at")
    val reviewedAt: Long,
    val source: String,
    @ColumnInfo(name = "elapsed_ms")
    val elapsedMs: Long
)
