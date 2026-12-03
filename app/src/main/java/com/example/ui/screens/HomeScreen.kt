package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AssistantMood
import com.example.data.AssistantPreferences
import com.example.data.BatteryStatus
import com.example.data.VoiceLanguage
import com.example.domain.AgentTaskState
import com.example.ui.components.AmAiOrbVisualizer
import com.example.ui.theme.AmberTrial
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SkyCyan
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
  preferences: AssistantPreferences,
  batteryStatus: BatteryStatus,
  isListening: Boolean,
  isSpeaking: Boolean,
  isGenerating: Boolean,
  voiceAmplitude: Float,
  partialTranscript: String,
  statusBanner: String?,
  aiError: String?,
  onOrbTap: () -> Unit,
  onQuickCommand: (String) -> Unit,
  onSelectMood: (AssistantMood) -> Unit,
  onSelectLanguage: (VoiceLanguage) -> Unit,
  onNavigateToRoutines: () -> Unit,
  onNavigateToStudy: () -> Unit,
  agentTaskState: AgentTaskState = AgentTaskState(),
  voiceFallbackPrompt: String? = null,
  onConfirmPendingAction: () -> Unit = {},
  onCancelPendingAction: () -> Unit = {},
  onStopAgentTask: () -> Unit = {},
  onApproveDeviceVoice: () -> Unit = {},
  onRetryElevenLabs: () -> Unit = {},
  onOpenVoiceSettings: () -> Unit = {},
  onDismissFallbackPrompt: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var commandInput by remember { mutableStateOf("") }
  var moodDialogOpen by remember { mutableStateOf(false) }
  var langMenuOpen by remember { mutableStateOf(false) }

  val greetingPrefix =
    remember {
      val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
      when {
        hour < 12 -> "Good morning,"
        hour < 17 -> "Good afternoon,"
        else -> "Good evening,"
      }
    }

  val dayNum = remember { SimpleDateFormat("dd", Locale.getDefault()).format(Date()) }
  val daySub = remember { SimpleDateFormat("EEE, MMM", Locale.getDefault()).format(Date()) }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(ObsidianBg)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Greeting + Live Battery Card
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = greetingPrefix,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = preferences.userName,
          style = MaterialTheme.typography.displaySmall,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = SkyCyan,
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text =
              when {
                agentTaskState.isRunning -> "Running Step ${agentTaskState.currentStepNumber}/${agentTaskState.maxSteps}"
                isListening -> "${preferences.assistantName} is listening…"
                isSpeaking -> "${preferences.assistantName} is speaking (ElevenLabs)…"
                isGenerating -> "${preferences.assistantName} is thinking…"
                preferences.handsFreeAutoListen -> "${preferences.assistantName} · Hands-Free (${preferences.voiceLanguage.label})"
                else -> "${preferences.assistantName} is ready · ${preferences.voiceLanguage.label}"
              },
            style = MaterialTheme.typography.bodySmall,
            color = SkyCyan,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.clickable { onQuickCommand("Check battery") }.testTag("home_battery_pill"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector =
              if (batteryStatus.charging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
            contentDescription = "Battery level",
            tint = if (batteryStatus.charging) EmeraldAccent else SkyCyan,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Column {
            Text(
              text = "${batteryStatus.percent}%",
              style = MaterialTheme.typography.titleSmall,
              color = Color.White,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = if (batteryStatus.charging) "Charging" else "Battery",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (!voiceFallbackPrompt.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(10.dp))
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, AmberTrial.copy(alpha = 0.75f)),
        modifier = Modifier.fillMaxWidth().testTag("elevenlabs_unavailable_card"),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = AmberTrial, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "ElevenLabs Voice Unavailable",
                style = MaterialTheme.typography.titleSmall,
                color = AmberTrial,
                fontWeight = FontWeight.Bold,
              )
            }
            IconButton(
              onClick = onDismissFallbackPrompt,
              modifier = Modifier.size(32.dp),
            ) {
              Icon(Icons.Filled.Close, contentDescription = "Dismiss prompt", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
            }
          }
          Text(
            text = voiceFallbackPrompt,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.9f),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
              onClick = onRetryElevenLabs,
              colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
              modifier = Modifier.weight(1f).testTag("elevenlabs_retry_button"),
            ) {
              Text("Retry", fontSize = 12.sp)
            }
            OutlinedButton(
              onClick = onOpenVoiceSettings,
              border = BorderStroke(1.dp, SkyCyan),
              modifier = Modifier.weight(1f).testTag("elevenlabs_settings_button"),
            ) {
              Text("Settings", color = SkyCyan, fontSize = 12.sp)
            }
          }
          OutlinedButton(
            onClick = onApproveDeviceVoice,
            border = BorderStroke(1.dp, AmberTrial.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth().testTag("approve_device_voice_button"),
          ) {
            Text("Use Temporary Device Voice Until Restored", color = AmberTrial, fontSize = 12.sp)
          }
        }
      }
    }

    val pendingConfirm = agentTaskState.pendingConfirmation
    if (pendingConfirm != null) {
      Spacer(modifier = Modifier.height(10.dp))
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.75f)),
        modifier = Modifier.fillMaxWidth().testTag("safety_confirmation_card"),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = pendingConfirm.title,
              style = MaterialTheme.typography.titleSmall,
              color = NeonCyan,
              fontWeight = FontWeight.Bold,
            )
          }
          Text(
            text = pendingConfirm.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
              onClick = onCancelPendingAction,
              border = BorderStroke(1.dp, CrimsonAlert),
              modifier = Modifier.weight(1f).height(48.dp).testTag("safety_cancel_button"),
            ) {
              Text("Cancel", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
            }
            Button(
              onClick = onConfirmPendingAction,
              colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent),
              modifier = Modifier.weight(1f).height(48.dp).testTag("safety_confirm_button"),
            ) {
              Text("Confirm & Run", color = Color.Black, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }

    if (agentTaskState.isRunning) {
      Spacer(modifier = Modifier.height(10.dp))
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth().testTag("agent_task_card"),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "AUTONOMOUS TASK · STEP ${agentTaskState.currentStepNumber}/${agentTaskState.maxSteps}",
              style = MaterialTheme.typography.labelSmall,
              color = SkyCyan,
              fontWeight = FontWeight.Bold,
            )
            TextButton(
              onClick = onStopAgentTask,
              modifier = Modifier.testTag("agent_task_stop_button"),
            ) {
              Text("Stop", color = CrimsonAlert, fontWeight = FontWeight.Bold)
            }
          }
          Text(
            text = agentTaskState.goal,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          LinearProgressIndicator(
            progress = {
              (agentTaskState.currentStepNumber.toFloat() / agentTaskState.maxSteps.coerceAtLeast(1).toFloat())
                .coerceIn(0.08f, 1f)
            },
            color = NeonCyan,
            trackColor = ObsidianBg,
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)),
          )
          if (agentTaskState.statusMessage.isNotBlank()) {
            Text(
              text = agentTaskState.statusMessage,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (!statusBanner.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(8.dp))
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = statusBanner,
          style = MaterialTheme.typography.labelMedium,
          color = NeonCyan,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }
    }

    if (!aiError.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(8.dp))
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = aiError,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(8.dp))

    // Central Animated AI Orb
    AmAiOrbVisualizer(
      assistantName = preferences.assistantName,
      isListening = isListening,
      isSpeaking = isSpeaking,
      isThinking = isGenerating || agentTaskState.isRunning,
      amplitude = voiceAmplitude,
      onOrbTap = onOrbTap,
      modifier = Modifier.testTag("home_ai_orb"),
    )

    if (partialTranscript.isNotBlank() && (isListening || isGenerating)) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, SkyCyan.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
      ) {
        Text(
          text = "\"$partialTranscript\"",
          style = MaterialTheme.typography.bodyMedium,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
      }
    }

    // Quick-Action Chips Row
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      QuickActionPill(
        icon = Icons.Filled.Layers,
        label = "Background Mode",
        onClick = { onQuickCommand("Background mein jao") },
        testTag = "chip_background_mode",
      )
      QuickActionPill(
        icon = Icons.Filled.ChatBubbleOutline,
        label = "Open WhatsApp",
        onClick = { onQuickCommand("Open WhatsApp") },
        testTag = "chip_open_whatsapp",
      )
      QuickActionPill(
        icon = Icons.Filled.CameraAlt,
        label = "Camera",
        onClick = { onQuickCommand("Open camera") },
        testTag = "chip_open_camera",
      )
      QuickActionPill(
        icon = Icons.Filled.Search,
        label = "Google Search",
        onClick = { onQuickCommand("Google open karke latest AI news search karo") },
        testTag = "chip_search_web",
      )
      QuickActionPill(
        icon = Icons.Filled.Alarm,
        label = "Set Alarm",
        onClick = { onQuickCommand("Set alarm for 7:00 AM") },
        testTag = "chip_set_alarm",
      )
      QuickActionPill(
        icon = Icons.Filled.FlashlightOn,
        label = "Flashlight",
        onClick = { onQuickCommand("Turn flashlight on") },
        testTag = "chip_flashlight",
      )
      QuickActionPill(
        icon = Icons.Filled.WbSunny,
        label = "Morning Routine",
        onClick = onNavigateToRoutines,
        testTag = "chip_routines",
      )
      QuickActionPill(
        icon = Icons.Filled.MenuBook,
        label = "Study",
        onClick = onNavigateToStudy,
        testTag = "chip_study",
      )
    }

    Spacer(modifier = Modifier.height(14.dp))

    // 3 Info Cards Row (Today, Voice, Mood)
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.weight(1f).height(94.dp),
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              Icons.Filled.CalendarToday,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text("Today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Text(
            text = dayNum,
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = daySub,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Box(modifier = Modifier.weight(1f)) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = ObsidianSurface,
          border = BorderStroke(1.dp, ObsidianOutline),
          modifier =
            Modifier
              .fillMaxWidth()
              .height(94.dp)
              .clickable { langMenuOpen = true }
              .testTag("home_voice_card"),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                Icons.Filled.GraphicEq,
                contentDescription = null,
                tint = SkyCyan,
                modifier = Modifier.size(13.dp),
              )
              Spacer(modifier = Modifier.width(5.dp))
              Text("Voice", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
              text =
                when (preferences.voiceLanguage) {
                  VoiceLanguage.URDU -> "اردو"
                  VoiceLanguage.ENGLISH_HINGLISH -> "EN · Mix"
                  VoiceLanguage.HINDI -> "हिन्दी"
                  VoiceLanguage.ARABIC -> "العربية"
                  VoiceLanguage.PUNJABI -> "پنجابی"
                },
              style = MaterialTheme.typography.titleMedium,
              color = NeonCyan,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Tap to switch",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        DropdownMenu(
          expanded = langMenuOpen,
          onDismissRequest = { langMenuOpen = false },
          modifier = Modifier.background(ObsidianSurfaceElevated),
        ) {
          VoiceLanguage.entries.forEach { lang ->
            DropdownMenuItem(
              text = { Text(lang.label, color = Color.White) },
              onClick = {
                onSelectLanguage(lang)
                langMenuOpen = false
              },
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier =
          Modifier
            .weight(1f)
            .height(94.dp)
            .clickable { moodDialogOpen = true }
            .testTag("home_mood_card"),
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              Icons.Filled.FavoriteBorder,
              contentDescription = null,
              tint = NeonPurple,
              modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text("Mood (22+)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Text(
            text = preferences.mood.label,
            style = MaterialTheme.typography.titleMedium,
            color = SkyCyan,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = preferences.mood.subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Text Command Input Bar
    Surface(
      shape = RoundedCornerShape(28.dp),
      color = ObsidianSurface,
      border = BorderStroke(1.dp, ObsidianOutline),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          value = commandInput,
          onValueChange = { commandInput = it },
          placeholder = {
            Text(
              "Type a command or ask ${preferences.assistantName}…",
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              fontSize = 14.sp,
            )
          },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
          keyboardActions =
            KeyboardActions(
              onSend = {
                val query = commandInput.trim()
                if (query.isNotEmpty()) {
                  commandInput = ""
                  onQuickCommand(query)
                }
              },
            ),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = Color.Transparent,
              unfocusedBorderColor = Color.Transparent,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
          modifier = Modifier.weight(1f).testTag("home_command_input"),
        )
        Surface(
          shape = CircleShape,
          color = ElectricBlue,
          modifier = Modifier.size(48.dp),
        ) {
          IconButton(
            onClick = {
              val query = commandInput.trim()
              if (query.isNotEmpty()) {
                commandInput = ""
                onQuickCommand(query)
              }
            },
            modifier = Modifier.testTag("home_command_send"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.Send,
              contentDescription = "Send command",
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
  }

  if (moodDialogOpen) {
    MoodPickerDialog(
      currentMood = preferences.mood,
      onSelect = { mood ->
        onSelectMood(mood)
        moodDialogOpen = false
      },
      onDismiss = { moodDialogOpen = false },
    )
  }
}

@Composable
fun MoodPickerDialog(
  currentMood: AssistantMood,
  onSelect: (AssistantMood) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianSurface,
    title = {
      Column {
        Text("Choose AI Mood (${AssistantMood.entries.size} Modes)", color = Color.White)
        Text(
          text = "Default: Assistant · Pick any persona anytime",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AssistantMood.entries.forEach { mood ->
          val selected = mood == currentMood
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (selected) ObsidianSurfaceElevated else ObsidianBg,
            border = BorderStroke(1.dp, if (selected) NeonCyan else ObsidianOutline),
            modifier = Modifier.fillMaxWidth().clickable { onSelect(mood) },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = mood.label + if (mood == AssistantMood.ASSISTANT) " (Default)" else "",
                  style = MaterialTheme.typography.titleSmall,
                  color = if (selected) NeonCyan else Color.White,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = mood.subtitle,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (selected) {
                Icon(Icons.Filled.Check, contentDescription = "Selected mood", tint = NeonCyan, modifier = Modifier.size(18.dp))
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Close", color = SkyCyan) }
    },
  )
}

@Composable
private fun QuickActionPill(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  testTag: String,
) {
  Surface(
    shape = RoundedCornerShape(50),
    color = ObsidianSurface,
    border = BorderStroke(1.dp, ObsidianOutline),
    modifier = Modifier.height(48.dp).clickable(onClick = onClick).testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = SkyCyan,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = Color.White,
      )
    }
  }
}
