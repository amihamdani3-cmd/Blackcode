package com.example.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedCandleEntity::class,
        AnalysisHistoryEntity::class,
        PaperAccountEntity::class,
        PaperPositionEntity::class,
        PaperTradeEntity::class,
        JournalEntryEntity::class,
        BacktestRunEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun candleCacheDao(): CandleCacheDao
    abstract fun analysisHistoryDao(): AnalysisHistoryDao
    abstract fun paperTradingDao(): PaperTradingDao
    abstract fun journalDao(): JournalDao
    abstract fun backtestRunDao(): BacktestRunDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "blaakseek_terminal.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
