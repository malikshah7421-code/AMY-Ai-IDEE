package com.example.data

import java.util.Date

enum class MessageRole {
  USER,
  ASSISTANT,
}

enum class MemoryTab(val label: String) {
  FACT("Facts"),
  NOTE("Notes & Journal"),
  TASK("Tasks"),
}

enum class RoutineCommandType(val label: String) {
  MORNING_ROUTINE("Morning Brief"),
  DRIVING_MODE("Driving Mode"),
  OPEN_APP("Launch App"),
  SYSTEM_PANEL("System Settings"),
  WEB_SEARCH("Web Search"),
  AI_PROMPT("AI Prompt"),
  CUSTOM("Custom"),
}

data class ChatMessage(
  val id: String = "",
  val role: String = MessageRole.USER.name,
  val text: String = "",
  val actionLabel: String = "",
  val createdAt: Date? = null,
)

data class MemoryItem(
  val id: String = "",
  val tab: String = MemoryTab.FACT.name,
  val category: String = "Personal",
  val title: String = "",
  val content: String = "",
  val pinned: Boolean = false,
  val completed: Boolean = false,
  val createdAt: Date? = null,
)

data class VoiceRoutine(
  val id: String = "",
  val name: String = "",
  val triggerPhrase: String = "",
  val stepsSummary: String = "",
  val commandType: String = RoutineCommandType.CUSTOM.name,
  val targetValue: String = "",
  val enabled: Boolean = true,
  val createdAt: Date? = null,
)

data class BatteryStatus(
  val percent: Int = 100,
  val charging: Boolean = false,
)

data class PermissionStatusSnapshot(
  val microphoneGranted: Boolean = false,
  val notificationsGranted: Boolean = false,
  val cameraGranted: Boolean = false,
  val contactsGranted: Boolean = false,
  val phoneCallsGranted: Boolean = false,
  val smsGranted: Boolean = false,
  val overlayGranted: Boolean = false,
  val batteryOptimizationIgnored: Boolean = false,
  val accessibilityEnabled: Boolean = false,
  val notificationAccessEnabled: Boolean = false,
  val writeSettingsGranted: Boolean = false,
  val dndAccessGranted: Boolean = false,
)
