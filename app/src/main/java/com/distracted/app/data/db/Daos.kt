package com.distracted.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BlockRuleDao {
    @Query("SELECT * FROM block_rules ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<BlockRuleEntity>>

    @Query("SELECT * FROM block_rules ORDER BY createdAtMillis DESC")
    suspend fun getAll(): List<BlockRuleEntity>

    @Query("SELECT * FROM block_rules WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BlockRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BlockRuleEntity): Long

    @Update
    suspend fun update(entity: BlockRuleEntity)

    @Query("DELETE FROM block_rules WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PendingChangeDao {
    @Query("SELECT * FROM pending_changes ORDER BY createdAtWallMillis DESC")
    fun observeAll(): Flow<List<PendingChangeEntity>>

    @Query("SELECT * FROM pending_changes ORDER BY createdAtWallMillis DESC")
    suspend fun getAll(): List<PendingChangeEntity>

    @Query("SELECT * FROM pending_changes WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PendingChangeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PendingChangeEntity): Long

    @Query("DELETE FROM pending_changes WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface FailureLogDao {
    @Query("SELECT * FROM failure_logs ORDER BY timestampMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<FailureLogEntity>>

    @Query("SELECT COUNT(*) FROM failure_logs WHERE dateIso = :dateIso")
    fun observeCountForDate(dateIso: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FailureLogEntity): Long
}

@Dao
interface DailyUsageFloorDao {
    @Query("SELECT * FROM daily_usage_floor WHERE dateIso = :dateIso")
    suspend fun getForDate(dateIso: String): List<DailyUsageFloorEntity>

    @Query("SELECT confirmedMillis FROM daily_usage_floor WHERE dateIso = :dateIso AND packageName = :packageName LIMIT 1")
    suspend fun getFloorMillis(dateIso: String, packageName: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DailyUsageFloorEntity)

    @Query("DELETE FROM daily_usage_floor WHERE dateIso < :keepFromDateIso")
    suspend fun pruneOlderThan(keepFromDateIso: String)
}
