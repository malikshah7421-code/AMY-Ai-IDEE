package com.example.data

import android.content.Context
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AssistantRepository(context: Context) {
  private val dao = AmAiDatabase.getInstance(context).amAiDao()

  fun observeMessages(): Flow<List<ChatMessage>> =
    dao.observeMessages().map { list ->
      list.map { e ->
        ChatMessage(
          id = e.id,
          role = e.role,
          text = e.text,
          actionLabel = e.actionLabel,
          createdAt = Date(e.createdAtMs),
        )
      }
    }

  fun observeMemories(): Flow<List<MemoryItem>> =
    dao.observeMemories().map { list ->
      list.map { e ->
        MemoryItem(
          id = e.id,
          tab = e.tab,
          category = e.category,
          title = e.title,
          content = e.content,
          pinned = e.pinned,
          completed = e.completed,
          createdAt = Date(e.createdAtMs),
        )
      }
    }

  fun observeRoutines(): Flow<List<VoiceRoutine>> =
    dao.observeRoutines().map { list ->
      list.map { e ->
        VoiceRoutine(
          id = e.id,
          name = e.name,
          triggerPhrase = e.triggerPhrase,
          stepsSummary = e.stepsSummary,
          commandType = e.commandType,
          targetValue = e.targetValue,
          enabled = e.enabled,
          createdAt = Date(e.createdAtMs),
        )
      }
    }

  suspend fun addMessage(
    role: MessageRole,
    text: String,
    actionLabel: String = "",
  ): String {
    val id = UUID.randomUUID().toString()
    dao.insertMessage(
      ChatMessageEntity(
        id = id,
        role = role.name,
        text = text.trim().take(20000).ifEmpty { "(empty)" },
        actionLabel = actionLabel.trim().take(160),
        createdAtMs = System.currentTimeMillis(),
      ),
    )
    return id
  }

  suspend fun clearChatHistory() {
    dao.clearAllMessages()
  }

  suspend fun addMemory(
    tab: MemoryTab,
    category: String,
    title: String,
    content: String,
    pinned: Boolean = false,
  ): String {
    val id = UUID.randomUUID().toString()
    dao.insertMemory(
      MemoryEntity(
        id = id,
        tab = tab.name,
        category = category.trim().take(40).ifEmpty { "Personal" },
        title = title.trim().take(160).ifEmpty { "Memory" },
        content = content.trim().take(4000),
        pinned = pinned,
        completed = false,
        createdAtMs = System.currentTimeMillis(),
      ),
    )
    return id
  }

  suspend fun toggleMemoryPinned(memory: MemoryItem) {
    dao.updateMemoryPinned(memory.id, !memory.pinned)
  }

  suspend fun toggleTaskCompleted(memory: MemoryItem) {
    dao.updateTaskCompleted(memory.id, !memory.completed)
  }

  suspend fun deleteMemory(memoryId: String) {
    dao.deleteMemoryById(memoryId)
  }

  suspend fun clearMemories() {
    dao.clearAllMemories()
  }

  suspend fun addRoutine(
    name: String,
    triggerPhrase: String,
    stepsSummary: String,
    commandType: RoutineCommandType,
    targetValue: String,
  ): String {
    val id = UUID.randomUUID().toString()
    dao.insertRoutine(
      VoiceRoutineEntity(
        id = id,
        name = name.trim().take(80).ifEmpty { "Custom Routine" },
        triggerPhrase = triggerPhrase.trim().take(120).ifEmpty { "Run routine" },
        stepsSummary = stepsSummary.trim().take(500).ifEmpty { "Execute custom assistant workflow" },
        commandType = commandType.name,
        targetValue = targetValue.trim().take(300),
        enabled = true,
        createdAtMs = System.currentTimeMillis(),
      ),
    )
    return id
  }

  suspend fun toggleRoutineEnabled(routine: VoiceRoutine) {
    dao.updateRoutineEnabled(routine.id, !routine.enabled)
  }

  suspend fun deleteRoutine(routineId: String) {
    dao.deleteRoutineById(routineId)
  }

  suspend fun seedDefaultRoutinesIfEmpty() {
    if (dao.countRoutines() > 0) return
    val defaults =
      listOf(
        Triple(
          "Morning Routine",
          "Good morning AM",
          Triple(
            "Battery check, morning briefing, and today's top focus plan",
            RoutineCommandType.MORNING_ROUTINE,
            "Give me a concise, energizing morning briefing with focus priorities.",
          ),
        ),
        Triple(
          "Driving Mode",
          "Start driving mode",
          Triple(
            "Hands-free voice readiness and quick audio summary",
            RoutineCommandType.DRIVING_MODE,
            "I am driving now. Keep replies ultra-short and hands-free.",
          ),
        ),
        Triple(
          "Open WhatsApp",
          "Open WhatsApp",
          Triple(
            "Launch WhatsApp immediately by voice or tap",
            RoutineCommandType.OPEN_APP,
            "WhatsApp",
          ),
        ),
        Triple(
          "Focus Study Coach",
          "Study session",
          Triple(
            "Set a 25-minute Pomodoro timer and open study guidance",
            RoutineCommandType.AI_PROMPT,
            "Start a 25-minute focus study session plan for me.",
          ),
        ),
      )

    defaults.forEach { (name, trigger, rest) ->
      addRoutine(
        name = name,
        triggerPhrase = trigger,
        stepsSummary = rest.first,
        commandType = rest.second,
        targetValue = rest.third,
      )
    }
  }
}
