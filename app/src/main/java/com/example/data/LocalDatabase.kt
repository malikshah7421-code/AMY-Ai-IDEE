package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
  @PrimaryKey val id: String,
  val role: String,
  val text: String,
  val actionLabel: String,
  val createdAtMs: Long,
)

@Entity(tableName = "memories")
data class MemoryEntity(
  @PrimaryKey val id: String,
  val tab: String,
  val category: String,
  val title: String,
  val content: String,
  val pinned: Boolean,
  val completed: Boolean,
  val createdAtMs: Long,
)

@Entity(tableName = "voice_routines")
data class VoiceRoutineEntity(
  @PrimaryKey val id: String,
  val name: String,
  val triggerPhrase: String,
  val stepsSummary: String,
  val commandType: String,
  val targetValue: String,
  val enabled: Boolean,
  val createdAtMs: Long,
)

@Dao
interface AmAiDao {
  @Query("SELECT * FROM chat_messages ORDER BY createdAtMs ASC")
  fun observeMessages(): Flow<List<ChatMessageEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMessage(item: ChatMessageEntity)

  @Query("DELETE FROM chat_messages")
  suspend fun clearAllMessages()

  @Query("SELECT * FROM memories ORDER BY createdAtMs DESC")
  fun observeMemories(): Flow<List<MemoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMemory(item: MemoryEntity)

  @Query("UPDATE memories SET pinned = :pinned WHERE id = :id")
  suspend fun updateMemoryPinned(id: String, pinned: Boolean)

  @Query("UPDATE memories SET completed = :completed WHERE id = :id")
  suspend fun updateTaskCompleted(id: String, completed: Boolean)

  @Query("DELETE FROM memories WHERE id = :id")
  suspend fun deleteMemoryById(id: String)

  @Query("DELETE FROM memories")
  suspend fun clearAllMemories()

  @Query("SELECT * FROM voice_routines ORDER BY createdAtMs ASC")
  fun observeRoutines(): Flow<List<VoiceRoutineEntity>>

  @Query("SELECT COUNT(*) FROM voice_routines")
  suspend fun countRoutines(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertRoutine(item: VoiceRoutineEntity)

  @Query("UPDATE voice_routines SET enabled = :enabled WHERE id = :id")
  suspend fun updateRoutineEnabled(id: String, enabled: Boolean)

  @Query("DELETE FROM voice_routines WHERE id = :id")
  suspend fun deleteRoutineById(id: String)
}

@Database(
  entities = [ChatMessageEntity::class, MemoryEntity::class, VoiceRoutineEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class AmAiDatabase : RoomDatabase() {
  abstract fun amAiDao(): AmAiDao

  companion object {
    @Volatile
    private var INSTANCE: AmAiDatabase? = null

    fun getInstance(context: Context): AmAiDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
              context.applicationContext,
              AmAiDatabase::class.java,
              "amai_local.db",
            )
              .fallbackToDestructiveMigration(true)
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
