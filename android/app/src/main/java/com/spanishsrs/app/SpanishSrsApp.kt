package com.spanishsrs.app

import android.app.Application
import com.spanishsrs.app.data.db.AppDatabase
import com.spanishsrs.app.data.prefs.GatePreferences
import com.spanishsrs.app.data.repository.SrsRepository
import com.spanishsrs.app.domain.srs.FsrsScheduler

class SpanishSrsApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val preferences: GatePreferences by lazy { GatePreferences(this) }
    val scheduler: FsrsScheduler by lazy { FsrsScheduler() }
    val repository: SrsRepository by lazy {
        SrsRepository(
            cardDao = database.cardDao(),
            dailyArticleDao = database.dailyArticleDao(),
            preferences = preferences,
            scheduler = scheduler
        )
    }
}
