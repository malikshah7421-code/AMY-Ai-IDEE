package com.example.ui.screens

import android.Manifest
import android.app.StatusBarManager
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon as AndroidIcon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.AssistantPreferences
import com.example.data.PermissionStatusSnapshot
import com.example.service.AssistantTileService
import com.example.service.CloudVoiceService
import com.example.service.VoiceEngineStatus
import com.example.ui.components.AmAiBrandBadge
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberTrial
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SkyCyan

private const val AI_STUDIO_KEY_URL = "https://aistudio.google.com/apikey"

@Composable
fun OnboardingScreen(
  preferences: AssistantPreferences,
  permissions: PermissionStatusSnapshot,
  isSpeaking: Boolean,
  voiceEngineStatus: VoiceEngineStatus = VoiceEngineStatus(),
  onSpeakGuide: (String) -> Unit,
  onStopSpeaking: () -> Unit,
  onSaveIdentity: (String, String) -> Unit,
  onVerifyAndSaveApiKey: (String, (Boolean, String?) -> Unit) -> Unit,
  onSaveElevenLabsSettings: (String, Boolean, String, (Boolean, String) -> Unit) -> Unit = { _, _, _, cb -> cb(true, "") },
  onRefreshPermissions: () -> Unit,
  onEnableBackgroundService: (Boolean) -> Unit,
  onFinishOnboarding: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var step by remember { mutableIntStateOf(1) }
  var userName by remember(preferences.userName) {
    mutableStateOf(if (preferences.userName == "Mr AM") "" else preferences.userName)
  }
  var assistantName by remember(preferences.assistantName) {
    mutableStateOf(if (preferences.assistantName == "AMY") "" else preferences.assistantName)
  }
  var apiKeyInput by remember(preferences.userApiKey) { mutableStateOf(preferences.userApiKey) }
  var apiKeyBusy by remember { mutableStateOf(false) }
  var apiKeyStatus by remember { mutableStateOf<String?>(null) }
  var apiKeyIsError by remember { mutableStateOf(false) }

  var elevenLabsKeyInput by remember { mutableStateOf("") }
  var elevenLabsStatus by remember { mutableStateOf<String?>(null) }
  var elevenLabsIsError by remember { mutableStateOf(false) }
  var voiceMuted by remember { mutableStateOf(false) }

  val safeAssistant = assistantName.trim().ifEmpty { "AMY" }
  val elevenLabsAlreadyConfigured = voiceEngineStatus.elevenLabsConfigured

  fun guideSpeechForStep(currentStep: Int): String =
    when (currentStep) {
      1 ->
        "السلام علیکم مسٹر اے ایم، خوش آمدید! اوپر اپنا نام دیکھیں یا تبدیل کریں اور نیچے اسسٹنٹ کا نام ایمی رکھیں یا بدل دیں۔ اس کے بعد آگے بڑھیں۔"
      2 ->
        "اب اپنی گوگل اے آئی اسٹوڈیو یا اوپن اے آئی کی لگائیں، اور اگر الیون لیبز کی پہلے سے کنفیگر نہیں تو یہاں پیسٹ کر دیں۔"
      3 ->
        "اب مجھے فون استعمال کرنے کی اجازت دیں۔ مائیکروفون، نوٹیفکیشن، کیمرہ، کالز اور پیغامات کی اجازت کے لیے نیچے الاؤ آل کا بٹن دبائیں۔"
      else ->
        "آخری مرحلہ! تاکہ میں بیک گراؤنڈ میں بھی آپ کے ساتھ رہوں، بیٹری، اوورلے، نوٹیفکیشن اور ایکسیسیبلٹی آن کریں اور فنش دبا دیں۔"
    }

  BackHandler(enabled = step > 1) {
    step -= 1
  }

  DisposableEffect(lifecycleOwner) {
    val observer =
      LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
          onRefreshPermissions()
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      onStopSpeaking()
    }
  }

  val singlePermLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      onRefreshPermissions()
    }

  val multiPermLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      onRefreshPermissions()
    }

  LaunchedEffect(step) {
    onRefreshPermissions()
    if (!voiceMuted) {
      onSpeakGuide(guideSpeechForStep(step))
    }
  }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(ObsidianBg)
        .systemBarsPadding()
        .padding(horizontal = 20.dp, vertical = 14.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (step > 1) {
        IconButton(
          onClick = { step -= 1 },
          modifier = Modifier.testTag("onboarding_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Previous setup step",
            tint = Color.White,
          )
        }
      }
      AmAiBrandBadge(size = 40.dp)
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Set up AMY AI",
          style = MaterialTheme.typography.titleMedium,
          color = Color.White,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "Step $step of 4",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      OnboardingVoiceIndicator(
        isSpeaking = isSpeaking && !voiceMuted,
        isMuted = voiceMuted,
        onClick = {
          if (isSpeaking) {
            voiceMuted = true
            onStopSpeaking()
          } else {
            voiceMuted = false
            onSpeakGuide(guideSpeechForStep(step))
          }
        },
        modifier = Modifier.testTag("onboarding_voice_button"),
      )
    }

    Spacer(modifier = Modifier.height(12.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      for (i in 1..4) {
        Box(
          modifier =
            Modifier
              .weight(1f)
              .height(4.dp)
              .clip(RoundedCornerShape(50))
              .background(if (i <= step) NeonCyan else ObsidianSurfaceElevated),
        )
      }
    }

    Spacer(modifier = Modifier.height(20.dp))

    Column(
      modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      when (step) {
        1 -> {
          Text(
            text = "Set up your identity",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
          )
          Text(
            text = "Personal agent setup for your Android device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = "IDENTITY & PERSONA",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Text(
                text = "Your Name",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedTextField(
                value = userName,
                onValueChange = { userName = it },
                placeholder = { Text("Mr AM") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors =
                  OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = ObsidianOutline,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                  ),
                modifier = Modifier.fillMaxWidth().testTag("onboarding_user_name_input"),
              )

              Text(
                text = "Assistant Name",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedTextField(
                value = assistantName,
                onValueChange = { assistantName = it },
                placeholder = { Text("AMY") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors =
                  OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = ObsidianOutline,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                  ),
                modifier = Modifier.fillMaxWidth().testTag("onboarding_assistant_name_input"),
              )
            }
          }

          Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(10.dp))
              val safeUser = userName.trim().ifEmpty { "Mr AM" }
              Text(
                text = "Preview: Assalam-o-Alaikum, $safeUser · \"$safeAssistant\"",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
              )
            }
          }

          Text(
            text = "Stored locally on your device. Leave empty to use Mr AM and AMY.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        2 -> {
          Text(
            text = "Add your API keys",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
          )
          Text(
            text = "Connect your Google AI Studio (Gemini) or OpenAI API key, and verify your ElevenLabs voice key.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Key, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = "Quick setup (takes ~30 seconds)",
                  style = MaterialTheme.typography.titleSmall,
                  color = Color.White,
                  fontWeight = FontWeight.Bold,
                )
              }
              Text(
                text = "1. Tap \"Get a free key\" below to open Google AI Studio.\n2. Create & copy your API key (Gemini or OpenAI sk-...).\n3. Return here, tap \"Paste\", and tap \"Save & continue\".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedButton(
                onClick = {
                  val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AI_STUDIO_KEY_URL))
                  context.startActivity(intent)
                },
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, SkyCyan),
                modifier = Modifier.fillMaxWidth().testTag("onboarding_get_api_key_button"),
              ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Get a free key", color = SkyCyan, fontWeight = FontWeight.SemiBold)
              }
            }
          }

          Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = "GEMINI / OPENAI API KEY",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedTextField(
                  value = apiKeyInput,
                  onValueChange = {
                    apiKeyInput = it
                    apiKeyStatus = null
                  },
                  placeholder = { Text("Paste Gemini or OpenAI key here") },
                  singleLine = true,
                  visualTransformation = PasswordVisualTransformation(),
                  shape = RoundedCornerShape(14.dp),
                  colors =
                    OutlinedTextFieldDefaults.colors(
                      focusedBorderColor = NeonCyan,
                      unfocusedBorderColor = ObsidianOutline,
                      focusedTextColor = Color.White,
                      unfocusedTextColor = Color.White,
                    ),
                  modifier = Modifier.weight(1f).testTag("onboarding_api_key_input"),
                )
                OutlinedButton(
                  onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val pasted = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                    if (pasted.isNotEmpty()) {
                      apiKeyInput = pasted
                      apiKeyStatus = "Pasted key from clipboard. Tap Save & continue."
                      apiKeyIsError = false
                    } else {
                      apiKeyStatus = "Clipboard is empty."
                      apiKeyIsError = true
                    }
                  },
                  shape = RoundedCornerShape(14.dp),
                  border = BorderStroke(1.dp, ObsidianOutline),
                  modifier = Modifier.testTag("onboarding_paste_api_key_button"),
                ) {
                  Icon(Icons.Filled.ContentPaste, contentDescription = "Paste key", tint = SkyCyan, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Paste", color = Color.White)
                }
              }

              if (!apiKeyStatus.isNullOrBlank()) {
                Text(
                  text = apiKeyStatus.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = if (apiKeyIsError) CrimsonAlert else EmeraldAccent,
                )
              }
            }
          }

          Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, if (elevenLabsAlreadyConfigured) EmeraldAccent.copy(alpha = 0.5f) else AmberTrial.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  Icons.Filled.GraphicEq,
                  contentDescription = null,
                  tint = if (elevenLabsAlreadyConfigured) EmeraldAccent else AmberTrial,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = "ELEVENLABS VOICE (${CloudVoiceService.DEFAULT_ELEVENLABS_VOICE_ID})",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (elevenLabsAlreadyConfigured) EmeraldAccent else AmberTrial,
                  fontWeight = FontWeight.Bold,
                )
              }
              Text(
                text =
                  if (elevenLabsAlreadyConfigured) {
                    "ElevenLabs voice key is configured for Voice ID ${CloudVoiceService.DEFAULT_ELEVENLABS_VOICE_ID}. Enter a new key below only if you want to replace it."
                  } else {
                    "ElevenLabs API key was not injected from build Secrets yet. Paste your ElevenLabs API key below to activate AMY's primary voice."
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedTextField(
                  value = elevenLabsKeyInput,
                  onValueChange = {
                    elevenLabsKeyInput = it
                    elevenLabsStatus = null
                  },
                  placeholder = {
                    Text(
                      if (elevenLabsAlreadyConfigured) "Configured securely (optional override)"
                      else "Paste ElevenLabs key (sk_...)",
                    )
                  },
                  singleLine = true,
                  visualTransformation = PasswordVisualTransformation(),
                  shape = RoundedCornerShape(14.dp),
                  colors =
                    OutlinedTextFieldDefaults.colors(
                      focusedBorderColor = NeonCyan,
                      unfocusedBorderColor = ObsidianOutline,
                      focusedTextColor = Color.White,
                      unfocusedTextColor = Color.White,
                    ),
                  modifier = Modifier.weight(1f).testTag("onboarding_elevenlabs_key_input"),
                )
                OutlinedButton(
                  onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val pasted = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                    if (pasted.isNotEmpty()) {
                      elevenLabsKeyInput = pasted
                      elevenLabsStatus = "Pasted ElevenLabs key."
                      elevenLabsIsError = false
                    }
                  },
                  shape = RoundedCornerShape(14.dp),
                  border = BorderStroke(1.dp, ObsidianOutline),
                ) {
                  Icon(Icons.Filled.ContentPaste, contentDescription = "Paste ElevenLabs key", tint = SkyCyan, modifier = Modifier.size(18.dp))
                }
              }
              if (!elevenLabsStatus.isNullOrBlank()) {
                Text(
                  text = elevenLabsStatus.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = if (elevenLabsIsError) CrimsonAlert else EmeraldAccent,
                )
              }
            }
          }
        }

        3 -> {
          Text(
            text = "Let $safeAssistant use your phone",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
          )
          Text(
            text = "One tap — Android asks for each in turn. Microphone is required so you can talk hands-free immediately.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          PermissionRowCard(
            icon = Icons.Filled.Mic,
            title = "Microphone",
            subtitle = "So you can talk to $safeAssistant. Required.",
            granted = permissions.microphoneGranted,
            onClick = { singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            testTag = "perm_mic_card",
          )
          PermissionRowCard(
            icon = Icons.Filled.Notifications,
            title = "Notifications",
            subtitle = "$safeAssistant's own notification, which keeps it running in the background.",
            granted = permissions.notificationsGranted,
            onClick = {
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                singlePermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              }
            },
            testTag = "perm_notif_card",
          )
          PermissionRowCard(
            icon = Icons.Filled.CameraAlt,
            title = "Camera",
            subtitle = "So it can take a photo or look at what you point the phone at.",
            granted = permissions.cameraGranted,
            onClick = { singlePermLauncher.launch(Manifest.permission.CAMERA) },
            testTag = "perm_camera_card",
          )
          PermissionRowCard(
            icon = Icons.Filled.Call,
            title = "Phone calls",
            subtitle = "So it can place a call for you (always confirms first).",
            granted = permissions.phoneCallsGranted,
            onClick = { singlePermLauncher.launch(Manifest.permission.CALL_PHONE) },
            testTag = "perm_calls_card",
          )
          PermissionRowCard(
            icon = Icons.Filled.Contacts,
            title = "Contacts",
            subtitle = "So a name is enough — it looks up the number.",
            granted = permissions.contactsGranted,
            onClick = { singlePermLauncher.launch(Manifest.permission.READ_CONTACTS) },
            testTag = "perm_contacts_card",
          )
          PermissionRowCard(
            icon = Icons.Filled.Sms,
            title = "SMS",
            subtitle = "So it can announce and send text messages after your confirmation.",
            granted = permissions.smsGranted,
            onClick = {
              multiPermLauncher.launch(
                arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS),
              )
            },
            testTag = "perm_sms_card",
          )

          Button(
            onClick = {
              val toRequest = buildList {
                add(Manifest.permission.RECORD_AUDIO)
                add(Manifest.permission.CAMERA)
                add(Manifest.permission.CALL_PHONE)
                add(Manifest.permission.READ_CONTACTS)
                add(Manifest.permission.SEND_SMS)
                add(Manifest.permission.READ_SMS)
                add(Manifest.permission.RECEIVE_SMS)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                  add(Manifest.permission.POST_NOTIFICATIONS)
                }
              }
              multiPermLauncher.launch(toRequest.toTypedArray())
            },
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("allow_all_permissions_button"),
          ) {
            Icon(Icons.Filled.Check, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Allow all", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          }
        }

        4 -> {
          Text(
            text = "Keep $safeAssistant alive in the background",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
          )
          Text(
            text = "Battery is required — it keeps $safeAssistant responsive across apps. Accessibility unlocks full cross-app automation.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          PermissionRowCard(
            icon = Icons.Filled.BatteryChargingFull,
            title = "Battery — no optimisation",
            subtitle = "Required. Without it the phone kills $safeAssistant in the background. Tap, then choose Allow.",
            granted = permissions.batteryOptimizationIgnored,
            onClick = {
              try {
                context.startActivity(
                  Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                )
              } catch (_: Exception) {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
              }
            },
            testTag = "perm_battery_card",
          )

          PermissionRowCard(
            icon = Icons.Filled.Layers,
            title = "Display over other apps",
            subtitle = "So its orb can float on top of whatever you are doing.",
            granted = permissions.overlayGranted,
            onClick = {
              context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
              )
            },
            testTag = "perm_overlay_card",
          )

          PermissionRowCard(
            icon = Icons.Filled.NotificationsActive,
            title = "Notification access",
            subtitle = "To read WhatsApp messages and know who is calling. Turn on \"AMY AI\" in the list.",
            granted = permissions.notificationAccessEnabled,
            onClick = {
              context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            testTag = "perm_notif_access_card",
          )

          PermissionRowCard(
            icon = Icons.Filled.AccessibilityNew,
            title = "Accessibility service",
            subtitle = "So it can open apps, tap buttons, type messages, and read the screen. Turn on \"AMY AI\".",
            granted = permissions.accessibilityEnabled,
            onClick = {
              context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            testTag = "perm_accessibility_card",
          )

          PermissionRowCard(
            icon = Icons.Filled.BrightnessHigh,
            title = "Modify system settings",
            subtitle = "Lets $safeAssistant adjust screen brightness directly by voice.",
            granted = permissions.writeSettingsGranted,
            onClick = {
              context.startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")),
              )
            },
            testTag = "perm_write_settings_card",
          )

          PermissionRowCard(
            icon = Icons.Filled.DoNotDisturbOn,
            title = "Do Not Disturb access",
            subtitle = "Lets $safeAssistant toggle silent & Do Not Disturb mode.",
            granted = permissions.dndAccessGranted,
            onClick = {
              context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            },
            testTag = "perm_dnd_card",
          )

          PermissionRowCard(
            icon = Icons.Filled.HeadsetMic,
            title = "Default assistant",
            subtitle = "Long-press power or swipe from a corner to call $safeAssistant. Pick \"AMY AI\".",
            granted = false,
            statusLabel = "Configure",
            onClick = {
              try {
                context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
              } catch (_: Exception) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
              }
            },
            testTag = "perm_default_assistant_card",
          )

          PermissionRowCard(
            icon = Icons.Filled.Tune,
            title = "Quick Settings tile (optional)",
            subtitle = "Pin AMY AI next to Wi-Fi and Airplane Mode in your notification shade for instant 1-tap launch.",
            granted = true,
            statusLabel = "Pin Tile",
            onClick = {
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val sbm = context.getSystemService(StatusBarManager::class.java)
                sbm?.requestAddTileService(
                  ComponentName(context, AssistantTileService::class.java),
                  "AMY AI",
                  AndroidIcon.createWithResource(context, R.mipmap.ic_launcher),
                  context.mainExecutor,
                ) {}
              }
              onRefreshPermissions()
            },
            testTag = "perm_tile_card",
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    Button(
      enabled = !apiKeyBusy,
      onClick = {
        when (step) {
          1 -> {
            onSaveIdentity(userName, assistantName)
            step = 2
          }
          2 -> {
            val trimmed = apiKeyInput.trim()
            val cleanVoice = elevenLabsKeyInput.trim()
            if (trimmed.isEmpty()) {
              apiKeyStatus = "Please get a free API key and paste it above to continue."
              apiKeyIsError = true
              if (!voiceMuted) {
                onSpeakGuide("براہ کرم اوپر موجود بٹن سے اپنی اے پی آئی کی حاصل کر کے باکس میں پیسٹ کریں، پھر آگے بڑھیں۔")
              }
            } else {
              apiKeyBusy = true
              apiKeyStatus = "Verifying API keys…"
              apiKeyIsError = false
              onVerifyAndSaveApiKey(trimmed) { ok, msg ->
                if (!ok) {
                  apiKeyBusy = false
                  apiKeyStatus = msg ?: "Invalid API key"
                  apiKeyIsError = true
                } else if (cleanVoice.isNotBlank()) {
                  onSaveElevenLabsSettings(cleanVoice, false, "") { vOk, vMsg ->
                    apiKeyBusy = false
                    if (vOk) {
                      apiKeyStatus = msg
                      apiKeyIsError = false
                      elevenLabsStatus = vMsg
                      elevenLabsIsError = false
                      step = 3
                    } else {
                      elevenLabsStatus = vMsg
                      elevenLabsIsError = true
                    }
                  }
                } else {
                  apiKeyBusy = false
                  apiKeyStatus = msg
                  apiKeyIsError = false
                  step = 3
                }
              }
            }
          }
          3 -> step = 4
          4 -> {
            onStopSpeaking()
            if (permissions.notificationsGranted && permissions.microphoneGranted) {
              onEnableBackgroundService(true)
            }
            onFinishOnboarding()
          }
        }
      },
      shape = RoundedCornerShape(28.dp),
      colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
      modifier = Modifier.fillMaxWidth().height(54.dp).testTag("onboarding_next_button"),
    ) {
      if (apiKeyBusy) {
        CircularProgressIndicator(
          color = Color.White,
          strokeWidth = 2.dp,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text("Verifying…", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      } else if (step < 4) {
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Save & continue", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      } else {
        Icon(Icons.Filled.Check, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Finish", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      }
    }

    if (step == 4) {
      Text(
        text = "Tip: Turn off battery optimisation so $safeAssistant stays responsive in the background.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
      )
    }
  }
}

@Composable
private fun OnboardingVoiceIndicator(
  isSpeaking: Boolean,
  isMuted: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val transition = rememberInfiniteTransition(label = "onboarding_voice_bars")
  val anim1 by transition.animateFloat(
    initialValue = 0.35f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
    label = "bar1",
  )
  val anim2 by transition.animateFloat(
    initialValue = 0.9f,
    targetValue = 0.3f,
    animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
    label = "bar2",
  )
  val anim3 by transition.animateFloat(
    initialValue = 0.45f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(tween(380), RepeatMode.Reverse),
    label = "bar3",
  )
  val heights =
    if (isSpeaking) listOf(10f * anim1 + 4f, 18f * anim2 + 4f, 22f * anim3 + 4f, 16f * anim1 + 4f, 12f * anim2 + 4f)
    else listOf(8f, 14f, 18f, 14f, 8f)

  val activeColor = if (isMuted) MaterialTheme.colorScheme.onSurfaceVariant else SkyCyan

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier =
      modifier
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 6.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.5.dp),
      modifier = Modifier.height(24.dp),
    ) {
      heights.forEach { h ->
        Box(
          modifier =
            Modifier
              .width(3.dp)
              .height(h.dp)
              .clip(RoundedCornerShape(50))
              .background(activeColor),
        )
      }
    }
    Text(
      text =
        when {
          isSpeaking -> "Speaking"
          isMuted -> "Muted"
          else -> "Speak"
        },
      style = MaterialTheme.typography.labelLarge,
      color = activeColor,
      fontWeight = FontWeight.SemiBold,
    )
  }
}

@Composable
private fun PermissionRowCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  granted: Boolean,
  statusLabel: String? = null,
  onClick: () -> Unit,
  testTag: String,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = ObsidianSurface,
    border = BorderStroke(1.dp, if (granted) EmeraldAccent.copy(alpha = 0.45f) else ObsidianOutline),
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianSurfaceElevated,
        modifier = Modifier.size(42.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(imageVector = icon, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(20.dp))
        }
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          color = Color.White,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(modifier = Modifier.width(10.dp))
      Surface(
        shape = RoundedCornerShape(50),
        color = if (granted) EmeraldContainer else AmberContainer,
        border = BorderStroke(1.dp, if (granted) EmeraldAccent.copy(alpha = 0.6f) else AmberTrial.copy(alpha = 0.6f)),
      ) {
        Text(
          text = statusLabel ?: if (granted) "Allowed" else "Pending",
          style = MaterialTheme.typography.labelSmall,
          color = if (granted) EmeraldAccent else AmberTrial,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
      }
    }
  }
}
