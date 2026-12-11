package com.offline.reminder

import com.offline.reminder.data.ReminderDao
import com.offline.reminder.data.ReminderEntity
import kotlinx.coroutines.flow.Flow

class ReminderRepository(private val dao: ReminderDao) {
    fun observeAll(): Flow<List<ReminderEntity>> = dao.observeAll()
    suspend fun get(id: Long) = dao.getById(id)
    suspend fun save(reminder: ReminderEntity) { dao.insert(reminder) }
    suspend fun update(reminder: ReminderEntity) { dao.update(reminder) }
    suspend fun delete(reminder: ReminderEntity) = dao.delete(reminder)
    suspend fun complete(id: Long, completed: Boolean) = dao.setCompleted(id, completed, if (completed) System.currentTimeMillis() else null, System.currentTimeMillis())
    suspend fun completeOccurrence(id: Long) = dao.completeOccurrence(id, System.currentTimeMillis(), System.currentTimeMillis())
    suspend fun pause(id: Long, active: Boolean) = dao.setActive(id, active, System.currentTimeMillis())
    fun search(query: String, completedOnly: Int, completed: Boolean, from: Long, to: Long) = dao.search(query, completedOnly, completed, from, to)
}
