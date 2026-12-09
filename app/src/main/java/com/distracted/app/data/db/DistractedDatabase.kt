package com.distracted.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [BlockRuleEntity::class, PendingChangeEntity::class],
    version = 1,
    exportSchema = false
)
abstract class DistractedDatabase : RoomDatabase() {
    abstract fun blockRuleDao(): BlockRuleDao
    abstract fun pendingChangeDao(): PendingChangeDao

    companion object {
        fun build(context: Context): DistractedDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                DistractedDatabase::class.java,
                "distracted.db"
            ).build()
    }
}
