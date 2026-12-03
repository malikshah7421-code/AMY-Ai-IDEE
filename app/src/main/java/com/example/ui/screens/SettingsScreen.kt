package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.data.ApkVerificationResult
import com.example.data.AssistantMood
import com.example.data.AssistantPreferences
import com.example.data.PermissionStatusSnapshot
import com.example.data.TtsVoiceStyle
import com.example.data.VoiceLanguage
import com.example.data.VoiceProvider
import com.example.service.ActiveVoiceEngineMode
import com.example.service.CloudVoiceService
import com.example.service.VoiceEngineStatus
import com.example.ui.AppUpdateUiState
import com.example.ui.AvailableUpdateSummary
import com.example.ui.UpdateSheetData
import com.example.ui.components.AmAiBrandBadge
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  preferences: AssistantPreferences,
  permissions: PermissionStatusSnapshot,
  usingGoogleTts: Boolean,
  voiceEngineStatus: VoiceEngineStatus,
  appUpdateState: AppUpdateUiState,
  availableUpdateSummary: AvailableUpdateSummary? = null,
  onSaveIdentity: (String, String) -> Unit,
  onVerifyAndSaveApiKey: (String, (Boolean, String?) -> Unit) -> Unit,
  onSaveElevenLabsSettings: (String, Boolean, String, (Boolean, String) -> Unit) -> Unit,
  onConfirmCustomVoiceKey: (VoiceProvider, String, String, (Boolean, String) -> Unit) -> Unit,
  onRetryElevenLabs: () -> Unit,
  onApproveDeviceFallbackVoice: () -> Unit,
  onSelectMood: (AssistantMood) -> Unit,
  onUpdateVoiceLanguage: (VoiceLanguage) -> Unit,
  onUpdateTts: (Boolean, Float, Float, TtsVoiceStyle) -> Unit,
  onTestVoice: (String) -> Unit,
  onInstallGoogleUrduVoice: () -> Unit,
  onToggleHandsFreeAutoListen: (Boolean) -> Unit,
  onToggleBackgroundService: (Boolean) -> Unit,
  onToggleFloatingOverlay: (Boolean) -> Unit,
  onToggleWakePhrase: (Boolean) -> Unit,
  onUpdateWakePhrase: (String) -> Unit,
  onCheckUpdates: () -> Unit,
  onOpenAvailableUpdate: () -> Unit = onCheckUpdates,
  onStartUpdateInstall: () -> Unit,
  onCancelApkDownload: () -> Unit,
  onInstallDownloadedApk: () -> Unit,
  onOpenUnknownSourcesSettings: () -> Unit,
  onCompleteReadyInstall: () -> Unit,
  onDismissUpdateSheet: () -> Unit,
  onSaveGithubRepo: (String, (Boolean, String) -> Unit) -> Unit,
  onRefreshPermissions: () -> Unit,
  onReopenSetupWizard: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var userName by remember(preferences.userName) { mutableStateOf(preferences.userName) }
  var assistantName by remember(preferences.assistantName) { mutableStateOf(preferences.assistantName) }
  var wakePhraseInput by remember(preferences.wakePhrase) { mutableStateOf(preferences.wakePhrase) }
  var speed by remember(preferences.ttsSpeed) { mutableFloatStateOf(preferences.ttsSpeed) }
  var pitch by remember(preferences.ttsPitch) { mutableFloatStateOf(preferences.ttsPitch) }

  var apiKeyInput by remember(preferences.userApiKey) { mutableStateOf(preferences.userApiKey) }
  var apiKeyBusy by remember { mutableStateOf(false) }
  var apiKeyStatus by remember { mutableStateOf<String?>(null) }

  var elevenLabsKeyInput by remember { mutableStateOf("") }
  var useCustomVoiceId by remember(preferences.useCustomVoiceId) { mutableStateOf(preferences.useCustomVoiceId) }
  var customVoiceIdInput by remember(preferences.customVoiceId) { mutableStateOf(preferences.customVoiceId) }
  var showOtherProviders by remember { mutableStateOf(false) }
  var otherProvider by remember(preferences.voiceProvider) {
    mutableStateOf(
      if (preferences.voiceProvider == VoiceProvider.OPENAI_TTS || preferences.voiceProvider == VoiceProvider.GOOGLE_CLOUD_TTS) {
        preferences.voiceProvider
      } else {
        VoiceProvider.OPENAI_TTS
      },
    )
  }
  var otherProviderKeyInput by remember { mutableStateOf("") }
  var voiceKeyBusy by remember { mutableStateOf(false) }
  var voiceKeyFeedback by remember { mutableStateOf<String?>(null) }
  var voiceKeySuccess by remember { mutableStateOf(false) }

  var moodDialogOpen by remember { mutableStateOf(false) }

  var githubConfigExpanded by remember { mutableStateOf(false) }
  var githubRepoInput by remember(preferences.githubRepoSlug) { mutableStateOf(preferences.githubRepoSlug) }
  var githubFeedback by remember { mutableStateOf<String?>(null) }

  DisposableEffect(lifecycleOwner) {
    val observer =
      LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) onRefreshPermissions()
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(ObsidianBg)
        .verticalScroll(rememberScrollState())
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Text(
      text = "Settings & Permissions",
      style = MaterialTheme.typography.headlineSmall,
      color = Color.White,
      fontWeight = FontWeight.Bold,
    )

    SettingsSectionCard(title = "BACKGROUND & HANDS-FREE VOICE") {
      SettingsToggleRow(
        icon = Icons.Filled.Hearing,
        title = "Continuous Hands-Free Loop",
        subtitle = "Automatically listen after AMY finishes speaking (say \"Chup ho jao\" to pause)",
        checked = preferences.handsFreeAutoListen,
        onCheckedChange = onToggleHandsFreeAutoListen,
        testTag = "settings_handsfree_switch",
      )
      SettingsToggleRow(
        icon = Icons.Filled.NotificationsActive,
        title = "Background Agent Service",
        subtitle = "Keep AMY AI active in the foreground notification tray across apps",
        checked = preferences.backgroundServiceEnabled,
        onCheckedChange = onToggleBackgroundService,
        testTag = "settings_bg_service_switch",
      )
      SettingsToggleRow(
        icon = Icons.Filled.Layers,
        title = "Floating Overlay Bubble",
        subtitle =
          if (permissions.overlayGranted) "Show movable AMY orb over other apps"
          else "Tap to grant Display over other apps first",
        checked = preferences.floatingOverlayEnabled && permissions.overlayGranted,
        onCheckedChange = { enable ->
          if (enable && !permissions.overlayGranted) {
            context.startActivity(
              Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
            )
          } else {
            onToggleFloatingOverlay(enable)
          }
        },
        testTag = "settings_overlay_switch",
      )
      SettingsToggleRow(
        icon = Icons.Filled.Mic,
        title = "Wake Word Trigger (\"${preferences.wakePhrase}\")",
        subtitle = "Respond to customizable wake phrase hands-free and via Quick Tile",
        checked = preferences.wakePhraseEnabled,
        onCheckedChange = onToggleWakePhrase,
        testTag = "settings_wake_switch",
      )
      if (preferences.wakePhraseEnabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          OutlinedTextField(
            value = wakePhraseInput,
            onValueChange = { wakePhraseInput = it },
            label = { Text("Custom Wake Phrase") },
            placeholder = { Text("Hey AMY") },
            singleLine = true,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = NeonCyan,
                unfocusedBorderColor = ObsidianOutline,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
              ),
            modifier = Modifier.weight(1f).testTag("settings_wake_phrase_input"),
          )
          Button(
            onClick = { onUpdateWakePhrase(wakePhraseInput) },
            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
            modifier = Modifier.height(52.dp).testTag("settings_save_wake_phrase_button"),
          ) {
            Text("Save")
          }
        }
      }
    }

    SettingsSectionCard(title = "VOICE ENGINE & ELEVENLABS CONFIGURATION") {
      val statusColor =
        when (voiceEngineStatus.mode) {
          ActiveVoiceEngineMode.ELEVENLABS_PRIMARY,
          ActiveVoiceEngineMode.ELEVENLABS_CUSTOM,
          ActiveVoiceEngineMode.CLOUD_CUSTOM -> EmeraldAccent
          ActiveVoiceEngineMode.LOCAL_TTS_APPROVED -> AmberTrial
          ActiveVoiceEngineMode.UNAVAILABLE -> CrimsonAlert
        }
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianBg,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth().testTag("voice_engine_status_card"),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text =
                when (voiceEngineStatus.mode) {
                  ActiveVoiceEngineMode.ELEVENLABS_PRIMARY -> "ElevenLabs Primary Voice Active"
                  ActiveVoiceEngineMode.ELEVENLABS_CUSTOM -> "ElevenLabs Custom Voice Active"
                  ActiveVoiceEngineMode.CLOUD_CUSTOM -> "Active: ${voiceEngineStatus.configuredProvider.label}"
                  ActiveVoiceEngineMode.LOCAL_TTS_APPROVED -> "Temporary Device Voice (Approved)"
                  ActiveVoiceEngineMode.UNAVAILABLE -> "ElevenLabs Voice Unavailable"
                },
              style = MaterialTheme.typography.titleSmall,
              color = statusColor,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = if (voiceEngineStatus.networkAvailable) "Online" else "Offline",
              style = MaterialTheme.typography.labelSmall,
              color = if (voiceEngineStatus.networkAvailable) EmeraldAccent else CrimsonAlert,
              fontWeight = FontWeight.SemiBold,
            )
          }
          Text(
            text = "Voice ID: ${voiceEngineStatus.activeVoiceId}",
            style = MaterialTheme.typography.labelSmall,
            color = SkyCyan,
          )
          Text(
            text =
              voiceEngineStatus.fallbackReason
                ?: "Default ElevenLabs female neural voice (${CloudVoiceService.DEFAULT_ELEVENLABS_VOICE_ID}) is active for all spoken responses.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = elevenLabsKeyInput,
          onValueChange = {
            elevenLabsKeyInput = it
            voiceKeyFeedback = null
          },
          label = { Text("ElevenLabs API Key") },
          placeholder = {
            Text(
              if (voiceEngineStatus.elevenLabsConfigured) "Configured securely (enter new key to replace)"
              else "Paste ElevenLabs API key (sk_...)",
            )
          },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = ObsidianOutline,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
          modifier = Modifier.weight(1f).testTag("settings_custom_voice_key_input"),
        )
        OutlinedButton(
          onClick = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val pasted = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            if (pasted.isNotEmpty()) {
              elevenLabsKeyInput = pasted
            }
          },
          border = BorderStroke(1.dp, ObsidianOutline),
          modifier = Modifier.testTag("settings_custom_voice_key_paste"),
        ) {
          Icon(Icons.Filled.ContentPaste, contentDescription = "Paste ElevenLabs API key", tint = SkyCyan, modifier = Modifier.size(18.dp))
        }
      }

      SettingsToggleRow(
        icon = Icons.Filled.GraphicEq,
        title = "Use Custom ElevenLabs Voice ID",
        subtitle =
          if (useCustomVoiceId) "Override default Voice ID (${CloudVoiceService.DEFAULT_ELEVENLABS_VOICE_ID})"
          else "Locked to Mr AM Default Voice ID (${CloudVoiceService.DEFAULT_ELEVENLABS_VOICE_ID})",
        checked = useCustomVoiceId,
        onCheckedChange = { enabled ->
          useCustomVoiceId = enabled
          voiceKeyFeedback = null
        },
        testTag = "settings_use_custom_voice_switch",
      )

      if (useCustomVoiceId) {
        OutlinedTextField(
          value = customVoiceIdInput,
          onValueChange = {
            customVoiceIdInput = it
            voiceKeyFeedback = null
          },
          label = { Text("Custom ElevenLabs Voice ID") },
          placeholder = { Text("Enter custom ElevenLabs Voice ID") },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = ObsidianOutline,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
          modifier = Modifier.fillMaxWidth().testTag("settings_custom_voice_id_input"),
        )
      }

      if (!voiceKeyFeedback.isNullOrBlank()) {
        Text(
          text = voiceKeyFeedback.orEmpty(),
          style = MaterialTheme.typography.bodySmall,
          color = if (voiceKeySuccess) EmeraldAccent else CrimsonAlert,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
          enabled = !voiceKeyBusy,
          onClick = {
            voiceKeyBusy = true
            voiceKeyFeedback = "Verifying ElevenLabs voice…"
            onSaveElevenLabsSettings(elevenLabsKeyInput, useCustomVoiceId, customVoiceIdInput) { ok, msg ->
              voiceKeyBusy = false
              voiceKeySuccess = ok
              voiceKeyFeedback = msg
              if (ok) elevenLabsKeyInput = ""
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
          modifier = Modifier.weight(1f).testTag("settings_confirm_voice_key_button"),
        ) {
          if (voiceKeyBusy) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
          } else {
            Text("Verify & Save")
          }
        }
        OutlinedButton(
          enabled = !voiceKeyBusy,
          onClick = {
            onRetryElevenLabs()
            voiceKeyFeedback = "Retrying ElevenLabs voice connection…"
            voiceKeySuccess = true
          },
          border = BorderStroke(1.dp, SkyCyan),
          modifier = Modifier.testTag("settings_retry_elevenlabs_button"),
        ) {
          Text("Retry", color = SkyCyan)
        }
      }

      if (voiceEngineStatus.mode == ActiveVoiceEngineMode.UNAVAILABLE) {
        OutlinedButton(
          onClick = onApproveDeviceFallbackVoice,
          border = BorderStroke(1.dp, AmberTrial.copy(alpha = 0.7f)),
          modifier = Modifier.fillMaxWidth().testTag("settings_approve_device_voice_button"),
        ) {
          Text("Approve Temporary Device Voice (Only While Offline/Unavailable)", color = AmberTrial, fontSize = 12.sp)
        }
      }

      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clickable { showOtherProviders = !showOtherProviders }
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Optional Alternative Cloud Voice Provider", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (showOtherProviders) "Hide" else "Show", style = MaterialTheme.typography.labelSmall, color = SkyCyan)
      }

      if (showOtherProviders) {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf(VoiceProvider.OPENAI_TTS, VoiceProvider.GOOGLE_CLOUD_TTS).forEach { provider ->
            val selected = otherProvider == provider
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (selected) ElectricBlue else ObsidianBg,
              border = BorderStroke(1.dp, if (selected) NeonCyan else ObsidianOutline),
              modifier = Modifier.clickable { otherProvider = provider },
            ) {
              Text(
                text = provider.label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              )
            }
          }
        }
        OutlinedTextField(
          value = otherProviderKeyInput,
          onValueChange = { otherProviderKeyInput = it },
          label = { Text("${otherProvider.label} API Key") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = ObsidianOutline,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
          enabled = !voiceKeyBusy && otherProviderKeyInput.isNotBlank(),
          onClick = {
            voiceKeyBusy = true
            onConfirmCustomVoiceKey(otherProvider, otherProviderKeyInput, "") { ok, msg ->
              voiceKeyBusy = false
              voiceKeySuccess = ok
              voiceKeyFeedback = msg
            }
          },
          border = BorderStroke(1.dp, SkyCyan),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Activate ${otherProvider.label}", color = SkyCyan)
        }
      }
    }

    SettingsSectionCard(title = "VOICE & SPEECH (SPEED, PITCH & TEST)") {
      SettingsToggleRow(
        icon = Icons.AutoMirrored.Filled.VolumeUp,
        title = "Voice Replies Spoken Aloud",
        subtitle = if (preferences.ttsMuted) "Muted (text-only mode)" else "ElevenLabs neural speech active",
        checked = !preferences.ttsMuted,
        onCheckedChange = { speak ->
          onUpdateTts(!speak, speed, pitch, preferences.ttsVoiceStyle)
        },
        testTag = "settings_tts_switch",
      )

      Text("Speech Speed (${"%.2fx".format(speed)})", style = MaterialTheme.typography.labelMedium, color = SkyCyan)
      Slider(
        value = speed,
        onValueChange = { speed = it },
        onValueChangeFinished = { onUpdateTts(preferences.ttsMuted, speed, pitch, preferences.ttsVoiceStyle) },
        valueRange = 0.7f..1.3f,
        colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = ElectricBlue),
      )

      Text("Voice Pitch (${"%.2fx".format(pitch)})", style = MaterialTheme.typography.labelMedium, color = SkyCyan)
      Slider(
        value = pitch,
        onValueChange = { pitch = it },
        onValueChangeFinished = { onUpdateTts(preferences.ttsMuted, speed, pitch, preferences.ttsVoiceStyle) },
        valueRange = 0.7f..1.4f,
        colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = ElectricBlue),
      )

      OutlinedButton(
        onClick = {
          onTestVoice(
            if (preferences.voiceLanguage == VoiceLanguage.URDU) {
              "السلام علیکم ${preferences.userName}! میں ${preferences.assistantName} ہوں، آپ کی مدد کے لیے بالکل تیار ہوں۔"
            } else {
              "Hello ${preferences.userName}, ${preferences.assistantName} is ready to help you."
            },
          )
        },
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, SkyCyan),
        modifier = Modifier.fillMaxWidth().testTag("settings_preview_voice_button"),
      ) {
        Text("Preview AMY Voice", color = SkyCyan)
      }

      if (voiceEngineStatus.mode == ActiveVoiceEngineMode.LOCAL_TTS_APPROVED) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = ObsidianBg,
          border = BorderStroke(1.dp, AmberTrial.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text =
                if (usingGoogleTts) "Approved Temporary Fallback: Google TTS Active"
                else "Approved Temporary Fallback: System TTS Active",
              style = MaterialTheme.typography.labelMedium,
              color = AmberTrial,
            )
            OutlinedButton(
              onClick = onInstallGoogleUrduVoice,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, ObsidianOutline),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("System TTS Voice Data Settings", color = Color.White)
            }
          }
        }
      }
    }

    SettingsSectionCard(title = "AI PERSONA (22+ MOODS) & LANGUAGE") {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianBg,
        border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().clickable { moodDialogOpen = true }.testTag("settings_mood_selector"),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.FavoriteBorder, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text("Active Mood: ${preferences.mood.label}", color = Color.White, style = MaterialTheme.typography.titleSmall)
              Text(preferences.mood.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
          }
          Text("Change", color = SkyCyan, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
      }

      Text("Recognition & Reply Language", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      VoiceLanguage.entries.forEach { lang ->
        val selected = preferences.voiceLanguage == lang
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (selected) ObsidianSurfaceElevated else ObsidianBg,
          border = BorderStroke(1.dp, if (selected) NeonCyan else ObsidianOutline),
          modifier = Modifier.fillMaxWidth().clickable { onUpdateVoiceLanguage(lang) },
        ) {
          Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = if (selected) NeonCyan else Color.Gray, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(lang.label, color = Color.White, style = MaterialTheme.typography.bodyMedium)
          }
        }
      }
    }

    SettingsSectionCard(title = "AI BRAIN API KEY (GEMINI / OPENAI)") {
      Text(
        text =
          if (preferences.userApiKey.isNotBlank()) "Personal Gemini / OpenAI API key active."
          else "No AI API key saved yet. Tap Get Key or paste your API key below.",
        style = MaterialTheme.typography.bodySmall,
        color = if (preferences.userApiKey.isNotBlank()) EmeraldAccent else AmberTrial,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = apiKeyInput,
          onValueChange = {
            apiKeyInput = it
            apiKeyStatus = null
          },
          placeholder = { Text("Paste Gemini or OpenAI key") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = ObsidianOutline,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
          modifier = Modifier.weight(1f),
        )
        OutlinedButton(
          onClick = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val pasted = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            if (pasted.isNotEmpty()) apiKeyInput = pasted
          },
          border = BorderStroke(1.dp, ObsidianOutline),
        ) {
          Icon(Icons.Filled.ContentPaste, contentDescription = "Paste API key", tint = SkyCyan, modifier = Modifier.size(18.dp))
        }
      }
      if (!apiKeyStatus.isNullOrBlank()) {
        Text(apiKeyStatus.orEmpty(), style = MaterialTheme.typography.bodySmall, color = SkyCyan)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
          onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
          },
          border = BorderStroke(1.dp, SkyCyan),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Get Key", color = SkyCyan)
        }
        Button(
          enabled = !apiKeyBusy,
          onClick = {
            apiKeyBusy = true
            apiKeyStatus = "Verifying…"
            onVerifyAndSaveApiKey(apiKeyInput) { _, msg ->
              apiKeyBusy = false
              apiKeyStatus = msg
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
          modifier = Modifier.weight(1f),
        ) {
          if (apiKeyBusy) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
          } else {
            Text("Save Key")
          }
        }
      }
    }

    SettingsSectionCard(title = "PERSONAL IDENTITY") {
      OutlinedTextField(
        value = userName,
        onValueChange = { userName = it },
        label = { Text("Your Name") },
        singleLine = true,
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = NeonCyan,
            unfocusedBorderColor = ObsidianOutline,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
          ),
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = assistantName,
        onValueChange = { assistantName = it },
        label = { Text("Assistant Name") },
        singleLine = true,
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = NeonCyan,
            unfocusedBorderColor = ObsidianOutline,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
          ),
        modifier = Modifier.fillMaxWidth(),
      )
      Button(
        onClick = { onSaveIdentity(userName, assistantName) },
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text("Save Identity")
      }
    }

    SettingsSectionCard(title = "SPECIAL SYSTEM ACCESS & PERMISSIONS") {
      PermissionActionLine("Accessibility Service (Tap, Type & Read Screen)", permissions.accessibilityEnabled) {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
      }
      PermissionActionLine("Notification Access (WhatsApp & Alerts)", permissions.notificationAccessEnabled) {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
      }
      PermissionActionLine("Display Over Other Apps (Floating Orb)", permissions.overlayGranted) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
      }
      PermissionActionLine("Modify System Settings (Brightness)", permissions.writeSettingsGranted) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
      }
      PermissionActionLine("Do Not Disturb Access", permissions.dndAccessGranted) {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
      }
      PermissionActionLine("Battery Unoptimized", permissions.batteryOptimizationIgnored) {
        context.startActivity(
          Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
        )
      }
      PermissionBadgeLine("Microphone (Voice STT)", permissions.microphoneGranted)
      PermissionBadgeLine("Phone Calls (Direct Calling)", permissions.phoneCallsGranted)
      PermissionBadgeLine("SMS (Read & Send)", permissions.smsGranted)
      PermissionBadgeLine("Contacts & Camera", permissions.contactsGranted && permissions.cameraGranted)

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
          onClick = onReopenSetupWizard,
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, SkyCyan),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Filled.Refresh, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Setup Wizard", color = SkyCyan)
        }
        OutlinedButton(
          onClick = {
            context.startActivity(
              Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
            )
          },
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, ObsidianOutline),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Filled.Security, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("App Info", color = Color.White)
        }
      }
    }

    Surface(
      shape = RoundedCornerShape(18.dp),
      color = ObsidianSurface,
      border = BorderStroke(1.dp, ObsidianOutline),
      modifier = Modifier.fillMaxWidth().testTag("settings_software_update_card"),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = SkyCyan,
            modifier = Modifier.size(22.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "SOFTWARE UPDATE",
              style = MaterialTheme.typography.labelLarge,
              color = SkyCyan,
              fontWeight = FontWeight.Bold,
              letterSpacing = 0.8.sp,
            )
            Text(
              text = "Version ${BuildConfig.VERSION_NAME} (Production)",
              style = MaterialTheme.typography.bodySmall,
              color = Color.White,
              fontWeight = FontWeight.Medium,
            )
          }
        }

        Text(
          text = "AMY AI delivers direct over-the-air updates from GitHub and installs directly inside the app.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (availableUpdateSummary != null) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = ObsidianBg,
            border =
              BorderStroke(
                1.dp,
                if (availableUpdateSummary.buildInProgress) AmberTrial.copy(alpha = 0.65f) else SkyCyan.copy(alpha = 0.65f),
              ),
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable(enabled = !availableUpdateSummary.buildInProgress, onClick = onOpenAvailableUpdate),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text =
                    if (availableUpdateSummary.buildInProgress) {
                      "New GitHub build #${availableUpdateSummary.buildRunNumber} compiling…"
                    } else {
                      "Update Available: v${availableUpdateSummary.sheet.targetVersionLabel}"
                    },
                  style = MaterialTheme.typography.titleSmall,
                  color = if (availableUpdateSummary.buildInProgress) AmberTrial else SkyCyan,
                  fontWeight = FontWeight.Bold,
                )
                val preview = availableUpdateSummary.sheet.changelogBullets.firstOrNull().orEmpty()
                if (preview.isNotBlank()) {
                  Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.88f),
                  )
                }
              }
              if (!availableUpdateSummary.buildInProgress) {
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = ElectricBlue,
                  modifier = Modifier.clickable(onClick = onOpenAvailableUpdate).testTag("settings_update_now_chip"),
                ) {
                  Text(
                    text = "UPDATE NOW",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                  )
                }
              }
            }
          }
        }

        when (appUpdateState) {
          is AppUpdateUiState.UpToDate -> {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EmeraldAccent, modifier = Modifier.size(16.dp))
              Text(
                text = appUpdateState.message,
                style = MaterialTheme.typography.bodySmall,
                color = EmeraldAccent,
              )
            }
          }
          is AppUpdateUiState.Error -> {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = CrimsonAlert, modifier = Modifier.size(16.dp))
              Text(
                text = appUpdateState.message,
                style = MaterialTheme.typography.bodySmall,
                color = CrimsonAlert,
              )
            }
          }
          else -> Unit
        }

        val isChecking = appUpdateState is AppUpdateUiState.Checking
        val isUpdating = appUpdateState is AppUpdateUiState.Updating
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = Color.Transparent,
          border = BorderStroke(1.dp, SkyCyan.copy(alpha = 0.45f)),
          modifier =
            Modifier
              .fillMaxWidth()
              .height(48.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(
                Brush.horizontalGradient(
                  listOf(
                    ObsidianSurfaceElevated,
                    ElectricBlue.copy(alpha = if (isChecking) 0.36f else 0.24f),
                    ObsidianSurfaceElevated,
                  ),
                ),
              )
              .clickable(enabled = !isChecking && !isUpdating, onClick = onCheckUpdates)
              .testTag("settings_check_updates_button"),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (isChecking) {
                CircularProgressIndicator(
                  color = SkyCyan,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(16.dp),
                )
              }
              Text(
                text =
                  when {
                    isChecking -> "CHECKING..."
                    isUpdating -> "DOWNLOADING APK..."
                    else -> "CHECK FOR UPDATES"
                  },
                style = MaterialTheme.typography.labelLarge,
                color = SkyCyan,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
              )
            }
          }
        }

        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clickable { githubConfigExpanded = !githubConfigExpanded }
              .padding(top = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Source: ${preferences.githubRepoSlug}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
          )
          Text(
            text = if (githubConfigExpanded) "Hide" else "Edit",
            style = MaterialTheme.typography.labelSmall,
            color = SkyCyan.copy(alpha = 0.85f),
          )
        }

        if (githubConfigExpanded) {
          OutlinedTextField(
            value = githubRepoInput,
            onValueChange = {
              githubRepoInput = it
              githubFeedback = null
            },
            label = { Text("GitHub username/repo") },
            placeholder = { Text("e.g. Aneesmalik1172/Am-Ai") },
            singleLine = true,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = NeonCyan,
                unfocusedBorderColor = ObsidianOutline,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
              ),
            modifier = Modifier.fillMaxWidth(),
          )
          if (!githubFeedback.isNullOrBlank()) {
            Text(githubFeedback.orEmpty(), style = MaterialTheme.typography.bodySmall, color = SkyCyan)
          }
          OutlinedButton(
            onClick = {
              onSaveGithubRepo(githubRepoInput) { _, msg -> githubFeedback = msg }
            },
            border = BorderStroke(1.dp, SkyCyan),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Save Source & Check", color = SkyCyan)
          }
        }
      }
    }
  }

  val sheetVisible =
    appUpdateState is AppUpdateUiState.UpdateAvailable ||
      appUpdateState is AppUpdateUiState.Updating ||
      appUpdateState is AppUpdateUiState.ReadyToInstall

  if (sheetVisible) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = {
        if (appUpdateState !is AppUpdateUiState.Updating) {
          onDismissUpdateSheet()
        }
      },
      sheetState = sheetState,
      containerColor = ObsidianSurface,
      contentColor = Color.White,
      shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
      when (appUpdateState) {
        is AppUpdateUiState.UpdateAvailable -> {
          UpdateAvailableBottomSheetContent(
            sheet = appUpdateState.sheet,
            progress = null,
            downloadedBytes = 0L,
            totalBytes = 0L,
            statusLabel = null,
            isUpdating = false,
            isReady = false,
            verification = null,
            installerMessage = null,
            needsUnknownSourcesPermission = false,
            onLater = onDismissUpdateSheet,
            onCancelDownload = {},
            onOpenUnknownSources = {},
            onPrimaryAction = onStartUpdateInstall,
          )
        }
        is AppUpdateUiState.Updating -> {
          UpdateAvailableBottomSheetContent(
            sheet = appUpdateState.sheet,
            progress = appUpdateState.progress,
            downloadedBytes = appUpdateState.downloadedBytes,
            totalBytes = appUpdateState.totalBytes,
            statusLabel = appUpdateState.statusLabel,
            isUpdating = true,
            isReady = false,
            verification = null,
            installerMessage = null,
            needsUnknownSourcesPermission = false,
            onLater = onDismissUpdateSheet,
            onCancelDownload = onCancelApkDownload,
            onOpenUnknownSources = {},
            onPrimaryAction = {},
          )
        }
        is AppUpdateUiState.ReadyToInstall -> {
          UpdateAvailableBottomSheetContent(
            sheet = appUpdateState.sheet,
            progress = 100,
            downloadedBytes = appUpdateState.verification?.fileSizeBytes ?: 0L,
            totalBytes = appUpdateState.verification?.fileSizeBytes ?: 0L,
            statusLabel = "Download complete",
            isUpdating = false,
            isReady = true,
            verification = appUpdateState.verification,
            installerMessage = appUpdateState.installerMessage,
            needsUnknownSourcesPermission = appUpdateState.needsUnknownSourcesPermission,
            onLater = onDismissUpdateSheet,
            onCancelDownload = {},
            onOpenUnknownSources = onOpenUnknownSourcesSettings,
            onPrimaryAction = {
              if (appUpdateState.verification != null) {
                onInstallDownloadedApk()
              } else {
                onCompleteReadyInstall()
              }
            },
          )
        }
      }
    }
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
private fun UpdateAvailableBottomSheetContent(
  sheet: UpdateSheetData,
  progress: Int?,
  downloadedBytes: Long,
  totalBytes: Long,
  statusLabel: String?,
  isUpdating: Boolean,
  isReady: Boolean,
  verification: ApkVerificationResult?,
  installerMessage: String?,
  needsUnknownSourcesPermission: Boolean,
  onLater: () -> Unit,
  onCancelDownload: () -> Unit,
  onOpenUnknownSources: () -> Unit,
  onPrimaryAction: () -> Unit,
) {
  val currentDisplay =
    if (sheet.currentVersionLabel.startsWith("v", ignoreCase = true) ||
      sheet.currentVersionLabel.startsWith("Pack", ignoreCase = true)
    ) {
      sheet.currentVersionLabel
    } else {
      "v${sheet.currentVersionLabel}"
    }
  val targetDisplay =
    if (sheet.targetVersionLabel.startsWith("v", ignoreCase = true) ||
      sheet.targetVersionLabel.startsWith("Pack", ignoreCase = true)
    ) {
      sheet.targetVersionLabel
    } else {
      "v${sheet.targetVersionLabel}"
    }

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .padding(horizontal = 22.dp)
        .padding(bottom = 24.dp)
        .navigationBarsPadding(),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      AmAiBrandBadge(size = 50.dp)
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "Update Available",
          style = MaterialTheme.typography.titleLarge,
          color = Color.White,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "$currentDisplay → $targetDisplay",
          style = MaterialTheme.typography.bodyMedium,
          color = SkyCyan,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        text = "WHAT'S NEW",
        style = MaterialTheme.typography.labelSmall,
        color = SkyCyan,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
      )
      sheet.changelogBullets.forEach { bullet ->
        Text(
          text = "•  $bullet",
          style = MaterialTheme.typography.bodySmall,
          color = Color.White.copy(alpha = 0.92f),
          lineHeight = 19.sp,
        )
      }
    }

    if (progress != null) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = statusLabel ?: if (isReady) "Verified & Ready" else "Downloading update…",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
          )
          Text(
            text = "$progress%",
            style = MaterialTheme.typography.labelLarge,
            color = SkyCyan,
            fontWeight = FontWeight.Bold,
          )
        }
        LinearProgressIndicator(
          progress = { progress / 100f },
          color = NeonCyan,
          trackColor = ObsidianBg,
          modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
        )
        val byteSummary =
          when {
            totalBytes > 0L ->
              "%.1f MB / %.1f MB".format(downloadedBytes / (1024f * 1024f), totalBytes / (1024f * 1024f))
            sheet.sizeLabel.isNotBlank() -> sheet.sizeLabel
            else -> ""
          }
        if (byteSummary.isNotBlank()) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text(
              text = byteSummary,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (verification != null) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianBg,
        border = BorderStroke(1.dp, if (verification.signingMatch) EmeraldAccent.copy(alpha = 0.6f) else AmberTrial),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            Icons.Filled.VerifiedUser,
            contentDescription = null,
            tint = if (verification.signingMatch) EmeraldAccent else AmberTrial,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = installerMessage ?: verification.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White,
          )
        }
      }
    } else if (!installerMessage.isNullOrBlank()) {
      Text(installerMessage, style = MaterialTheme.typography.bodySmall, color = AmberTrial)
    }

    if (needsUnknownSourcesPermission) {
      OutlinedButton(
        onClick = onOpenUnknownSources,
        border = BorderStroke(1.dp, AmberTrial),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("allow_unknown_sources_button"),
      ) {
        Text("Allow \"Install Unknown Apps\" Permission", color = AmberTrial, fontWeight = FontWeight.SemiBold)
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      TextButton(
        onClick = { if (isUpdating) onCancelDownload() else onLater() },
        modifier = Modifier.weight(1f).height(48.dp).testTag("update_sheet_later_button"),
      ) {
        Text(
          text = if (isUpdating) "CANCEL" else "LATER",
          style = MaterialTheme.typography.labelLarge,
          color = if (isUpdating) CrimsonAlert else Color.White.copy(alpha = 0.78f),
          fontWeight = FontWeight.SemiBold,
        )
      }
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .weight(1.45f)
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
              Brush.horizontalGradient(
                listOf(SkyCyan, ElectricBlue, NeonPurple),
              ),
            )
            .clickable(enabled = !isUpdating, onClick = onPrimaryAction)
            .testTag(if (isReady && verification != null) "install_new_version_button" else "update_sheet_primary_button"),
      ) {
        Text(
          text =
            when {
              isUpdating -> "DOWNLOADING"
              isReady && verification != null -> "INSTALL NEW VERSION"
              isReady -> "DONE"
              else -> "UPDATE NOW"
            },
          style = MaterialTheme.typography.labelLarge,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          letterSpacing = 0.7.sp,
        )
      }
    }
  }
}

@Composable
private fun SettingsSectionCard(
  title: String,
  content: @Composable () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      fontWeight = FontWeight.Bold,
    )
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = ObsidianSurface,
      border = BorderStroke(1.dp, ObsidianOutline),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        content()
      }
    }
  }
}

@Composable
private fun SettingsToggleRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(22.dp))
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = ElectricBlue),
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun PermissionActionLine(
  label: String,
  granted: Boolean,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = Color.White, modifier = Modifier.weight(1f))
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = if (granted) "Enabled" else "Tap to Enable",
      style = MaterialTheme.typography.labelSmall,
      color = if (granted) EmeraldAccent else AmberTrial,
      fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
private fun PermissionBadgeLine(label: String, granted: Boolean) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = Color.White)
    Text(
      text = if (granted) "Granted" else "Pending",
      style = MaterialTheme.typography.labelSmall,
      color = if (granted) EmeraldAccent else SkyCyan,
      fontWeight = FontWeight.Bold,
    )
  }
}
