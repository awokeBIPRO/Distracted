package com.distracted.app.data.repository

import com.distracted.app.data.db.BlockRuleDao
import com.distracted.app.data.db.BlockRuleEntity
import com.distracted.app.data.model.BlockRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RuleRepository(private val dao: BlockRuleDao) {

    val rulesFlow: Flow<List<BlockRule>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun getAll(): List<BlockRule> = dao.getAll().map { it.toDomain() }

    suspend fun getById(id: Long): BlockRule? = dao.getById(id)?.toDomain()

    suspend fun upsert(rule: BlockRule): Long {
        val entity = BlockRuleEntity.fromDomain(rule)
        return if (rule.id == 0L) {
            dao.insert(entity)
        } else {
            dao.update(entity)
            rule.id
        }
    }

    suspend fun deleteById(id: Long) {
        dao.deleteById(id)
    }
}
