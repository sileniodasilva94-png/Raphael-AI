package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "long_term_memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, // "PREFERENCIA", "INSTRUCAO", "PROJETO", "FATO"
    val title: String,
    val content: String,
    val importance: Int = 3,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "USER", "RAPHAEL", "SYSTEM"
    val content: String,
    val agentTag: String = "CÉREBRO CENTRAL",
    val providerTag: String = "LOCAL",
    val imageUrl: String? = null,
    val mediaStatus: String = "NONE", // "NONE", "REAL_IMAGE", "PROCESSING", "SCRIPT_ONLY", "DEMO_NOTICE"
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "agenda_events")
data class AgendaEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val location: String = "",
    val triggerAtMillis: Long,
    val notify5MinBefore: Boolean = true,
    val isAlarm: Boolean = false,
    val completed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    val dueDateMillis: Long? = null,
    val priority: Int = 2, // 1=Baixa, 2=Normal, 3=Alta
    val completed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "creation_items")
data class CreationItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // "IMAGEM", "ANALISE", "ROTEIRO", "MUSICA", "DOCUMENTO", "VIDEO_BRIEF"
    val prompt: String,
    val content: String,
    val imageUrl: String? = null,
    val statusLabel: String, // Explicit status: e.g., "Imagem gerada (Pollinations)", "Roteiro textual (requer motor de vídeo externo)"
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface MemoryDao {
    // Long-term persistent memory (independent of chat clear)
    @Query("SELECT * FROM long_term_memories ORDER BY importance DESC, updatedAt DESC")
    fun observeAllMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM long_term_memories ORDER BY importance DESC, updatedAt DESC")
    suspend fun getAllMemoriesOnce(): List<MemoryEntity>

    @Query("SELECT * FROM long_term_memories WHERE title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%' ORDER BY importance DESC, updatedAt DESC")
    fun searchMemories(query: String): Flow<List<MemoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryEntity): Long

    @Update
    suspend fun updateMemory(memory: MemoryEntity)

    @Delete
    suspend fun deleteMemory(memory: MemoryEntity)

    // Chat history
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun observeChatHistory(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentChatOnce(limit: Int = 12): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearVisualChatHistory()

    // Agenda events & alarms
    @Query("SELECT * FROM agenda_events ORDER BY completed ASC, triggerAtMillis ASC")
    fun observeAgendaEvents(): Flow<List<AgendaEventEntity>>

    @Query("SELECT * FROM agenda_events WHERE completed = 0 AND triggerAtMillis >= :nowMillis ORDER BY triggerAtMillis ASC")
    suspend fun getUpcomingEventsOnce(nowMillis: Long): List<AgendaEventEntity>

    @Query("SELECT * FROM agenda_events WHERE id = :id LIMIT 1")
    suspend fun getAgendaEventById(id: Long): AgendaEventEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgendaEvent(event: AgendaEventEntity): Long

    @Update
    suspend fun updateAgendaEvent(event: AgendaEventEntity)

    @Delete
    suspend fun deleteAgendaEvent(event: AgendaEventEntity)

    // Tasks
    @Query("SELECT * FROM tasks ORDER BY completed ASC, priority DESC, createdAt DESC")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE completed = 0 ORDER BY priority DESC, createdAt DESC")
    suspend fun getOpenTasksOnce(): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity): Long

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Delete
    suspend fun deleteTask(task: TaskEntity)

    // Multimedia creations
    @Query("SELECT * FROM creation_items ORDER BY createdAt DESC")
    fun observeCreations(): Flow<List<CreationItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCreation(item: CreationItemEntity): Long

    @Delete
    suspend fun deleteCreation(item: CreationItemEntity)
}

@Database(
    entities = [
        MemoryEntity::class,
        ChatMessageEntity::class,
        AgendaEventEntity::class,
        TaskEntity::class,
        CreationItemEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class RaphaelDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao

    companion object {
        @Volatile
        private var INSTANCE: RaphaelDatabase? = null

        fun getInstance(context: Context): RaphaelDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RaphaelDatabase::class.java,
                    "raphael_1988004.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class MemoryRepository(private val dao: MemoryDao) {
    val allMemories: Flow<List<MemoryEntity>> = dao.observeAllMemories()
    val chatHistory: Flow<List<ChatMessageEntity>> = dao.observeChatHistory()
    val agendaEvents: Flow<List<AgendaEventEntity>> = dao.observeAgendaEvents()
    val tasks: Flow<List<TaskEntity>> = dao.observeTasks()
    val creations: Flow<List<CreationItemEntity>> = dao.observeCreations()

    fun searchMemories(query: String): Flow<List<MemoryEntity>> =
        if (query.isBlank()) allMemories else dao.searchMemories(query)

    suspend fun getMemoriesSnapshot(): List<MemoryEntity> = dao.getAllMemoriesOnce()

    suspend fun saveMemory(
        category: String,
        title: String,
        content: String,
        importance: Int = 3
    ): Long {
        val now = System.currentTimeMillis()
        return dao.insertMemory(
            MemoryEntity(
                category = category.uppercase(),
                title = title.trim(),
                content = content.trim(),
                importance = importance.coerceIn(1, 5),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateMemory(memory: MemoryEntity) {
        dao.updateMemory(memory.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteMemory(memory: MemoryEntity) = dao.deleteMemory(memory)

    suspend fun addChatMessage(
        role: String,
        content: String,
        agentTag: String = "CÉREBRO CENTRAL",
        providerTag: String = "LOCAL",
        imageUrl: String? = null,
        mediaStatus: String = "NONE"
    ): Long {
        return dao.insertChatMessage(
            ChatMessageEntity(
                role = role,
                content = content,
                agentTag = agentTag,
                providerTag = providerTag,
                imageUrl = imageUrl,
                mediaStatus = mediaStatus
            )
        )
    }

    suspend fun getRecentChatSnapshot(limit: Int = 10): List<ChatMessageEntity> =
        dao.getRecentChatOnce(limit).reversed()

    // Clearing visual chat intentionally preserves long_term_memories
    suspend fun clearVisualChatOnly() = dao.clearVisualChatHistory()

    suspend fun upsertAgendaEvent(event: AgendaEventEntity): Long = dao.insertAgendaEvent(event)
    suspend fun updateAgendaEvent(event: AgendaEventEntity) = dao.updateAgendaEvent(event)
    suspend fun deleteAgendaEvent(event: AgendaEventEntity) = dao.deleteAgendaEvent(event)
    suspend fun getAgendaEventById(id: Long): AgendaEventEntity? = dao.getAgendaEventById(id)
    suspend fun getUpcomingEventsSnapshot(nowMillis: Long = System.currentTimeMillis()): List<AgendaEventEntity> =
        dao.getUpcomingEventsOnce(nowMillis)

    suspend fun upsertTask(task: TaskEntity): Long = dao.insertTask(task)
    suspend fun updateTask(task: TaskEntity) = dao.updateTask(task)
    suspend fun deleteTask(task: TaskEntity) = dao.deleteTask(task)
    suspend fun getOpenTasksSnapshot(): List<TaskEntity> = dao.getOpenTasksOnce()

    suspend fun saveCreation(item: CreationItemEntity): Long = dao.insertCreation(item)
    suspend fun deleteCreation(item: CreationItemEntity) = dao.deleteCreation(item)

    suspend fun ensureCreatorBaselineMemories() {
        val current = dao.getAllMemoriesOnce()
        if (current.isEmpty()) {
            saveMemory(
                category = "FATO",
                title = "Identidade do Criador",
                content = "Silenio da Silva é o criador e único proprietário intelectual do RAPHAEL AI 1988004 (Assinatura: Monarca das Sombras — Senhor dos Mistérios).",
                importance = 5
            )
            saveMemory(
                category = "PREFERENCIA",
                title = "Tratamento Preferido",
                content = "Tratar o utilizador com lealdade e elegância como Monarca das Sombras, Senhor dos Mistérios ou O Louco quando apropriado.",
                importance = 5
            )
            saveMemory(
                category = "INSTRUCAO",
                title = "Diretriz Vocal e Idioma",
                content = "Comunicar prioritariamente em português com precisão estilo JARVIS, respostas diretas sem rodeios, confirmando conclusão ou falha real.",
                importance = 4
            )
        }
    }
}
