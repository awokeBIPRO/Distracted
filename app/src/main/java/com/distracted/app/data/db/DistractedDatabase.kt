package com.distracted.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BlockRuleEntity::class,
        PendingChangeEntity::class,
        FailureLogEntity::class,
        DailyUsageFloorEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class DistractedDatabase : RoomDatabase() {
    abstract fun blockRuleDao(): BlockRuleDao
    abstract fun pendingChangeDao(): PendingChangeDao
    abstract fun failureLogDao(): FailureLogDao
    abstract fun dailyUsageFloorDao(): DailyUsageFloorDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `failure_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        `ruleName` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `timestampMillis` INTEGER NOT NULL,
                        `dateIso` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_usage_floor` (
                        `dateIso` TEXT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `confirmedMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`dateIso`, `packageName`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun build(context: Context): DistractedDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                DistractedDatabase::class.java,
                "distracted.db"
            )
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
