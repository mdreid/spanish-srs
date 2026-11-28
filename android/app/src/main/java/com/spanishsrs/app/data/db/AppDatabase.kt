package com.spanishsrs.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CardEntity::class, ReviewLogEntity::class, DailyArticleEntity::class],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao
    abstract fun dailyArticleDao(): DailyArticleDao

    companion object {
        private const val DB_NAME = "spanish_srs.db"
        private const val ASSET_PATH = "databases/spanish_srs.db"

        /**
         * Non-destructive migration from v1 to v2: adds normalized_key with a
         * UNIQUE index so user-added and CSV-imported cards use INSERT OR IGNORE
         * without touching existing SRS review history.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `cards` ADD COLUMN `normalized_key` TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    UPDATE `cards`
                    SET `normalized_key` = CASE
                        WHEN `direction` = 'en_to_es' THEN 'en_to_es:' || LOWER(TRIM(`answer`))
                        ELSE 'es_to_en:' || LOWER(TRIM(`prompt`))
                    END
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    UPDATE `cards`
                    SET `normalized_key` = `normalized_key` || '#' || `id`
                    WHERE `id` NOT IN (
                        SELECT MIN(`id`) FROM `cards` GROUP BY `normalized_key`
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_cards_normalized_key` ON `cards` (`normalized_key`)"
                )
            }
        }

        /**
         * Non-destructive migration from v2 to v3: adds daily_articles table for
         * the daily Mexican Spanish reading habit.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_articles` (
                        `study_date` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `source_name` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `body_text` TEXT NOT NULL,
                        `word_count` INTEGER NOT NULL,
                        `fetched_at` INTEGER NOT NULL,
                        `read_at` INTEGER NOT NULL,
                        PRIMARY KEY(`study_date`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    .createFromAsset(ASSET_PATH)
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
