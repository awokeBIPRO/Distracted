package com.distracted.app.data.repository

import com.distracted.app.data.db.PendingChangeDao
import com.distracted.app.data.db.PendingChangeEntity
import com.distracted.app.data.model.PendingChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PendingChangeRepository(private val dao: PendingChangeDao) {

    val pendingChangesFlow: Flow<List<PendingChange>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getAll(): List<PendingChange> = dao.getAll().map { it.toDomain() }

    suspend fun getById(id: Long): PendingChange? = dao.getById(id)?.toDomain()

    suspend fun insert(change: PendingChange): Long =
        dao.insert(PendingChangeEntity.fromDomain(change))

    suspend fun deleteById(id: Long) {
        dao.deleteById(id)
    }
}
