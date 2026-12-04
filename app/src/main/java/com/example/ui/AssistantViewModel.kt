package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.widget.Toast
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.ApkInstallLaunchResult
import com.example.data.ApkUpdateManager
import com.example.data.ApkVerificationResult
import com.example.data.AssistantMood
import com.example.data.AssistantPreferences
import com.example.data.AssistantRepository
import com.example.data.BatteryStatus
import com.example.data.ChatMessage
import com.example.data.FeatureUpdateManager
import com.example.data.FeatureUpdateOutcome
import com.example.data.GeminiAssistantService
import com.example.data.GitHubCommitInfo
import com.example.data.GitHubReleaseInfo
import com.example.data.GitHubWorkflowBuildInfo
import com.example.data.MemoryItem
import com.example.data.MemoryTab
import com.example.data.MessageRole
import com.example.data.PermissionStatusSnapshot
import com.example.data.PreferencesRepository
import com.example.data.RoutineCommandType
import com.example.data.TtsVoiceStyle
import com.example.data.VoiceLanguage
import com.example.data.VoiceProvider
import com.example.data.VoiceRoutine
import com.example.domain.AgentTaskEngine
import com.example.domain.AgentTaskState
import com.example.domain.DeviceAction
import com.example.domain.DeviceCommandParser
import com.example.domain.CustomLicenseDuration
import com.example.domain.LicenseManager
import com.example.domain.LicenseUiStatus
import com.example.domain.LicenseVerificationResult
import com.example.domain.SystemPanelType
import com.example.service.AmAccessibilityService
import com.example.service.ApkInstallEvent
import com.example.service.ApkInstallReceiver
import com.example.service.AssistantForegroundService
import com.example.service.CloudVoiceService
import com.example.service.DeviceCommandExecutor
import com.example.service.OrbBackgroundPhase
import com.example.service.VoiceController
import com.example.service.VoiceEngineStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AssistantViewModel"

private data class VoiceConfigTuple(
  val provider: VoiceProvider,
  val apiKey: String,
  val customVoiceId: String,
  val useCustomVoiceId: Boolean,
)

data class UpdateSheetData(
  val currentVersionLabel: String,
  val targetVersionLabel: String,
  val changelogBullets: List<String>,
  val sizeLabel: String,
  val packUpdate: FeatureUpdateOutcome? = null,
  val hasPackUpdate: Boolean = false,
  val latestRelease: GitHubReleaseInfo? = null,
  val latestCommit: GitHubCommitInfo? = null,
  val latestBuild: GitHubWorkflowBuildInfo? = null,
  val repoSlug: String = "",
  val isDeltaUpdate: Boolean = false,
  val deltaDownloadBytes: Long = 0L,
  val fullApkSizeBytes: Long = 0L,
)

data class AvailableUpdateSummary(
  val sheet: UpdateSheetData,
  val buildInProgress: Boolean = false,
  val buildRunNumber: Int = 0,
)

sealed interface AppUpdateUiState {
  data object Idle : AppUpdateUiState

  data object Checking : AppUpdateUiState

  data class UpdateAvailable(val sheet: UpdateSheetData) : AppUpdateUiState

  data class Updating(
    val sheet: UpdateSheetData,
    val progress: Int,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val statusLabel: String = "Downloading update...",
  ) : AppUpdateUiState

  data class ReadyToInstall(
    val sheet: UpdateSheetData,
    val verification: ApkVerificationResult? = null,
    val installerMessage: String? = null,
    val needsUnknownSourcesPermission: Boolean = false,
    val hasSignatureConflict: Boolean = false,
    val savedDownloadsPath: String? = null,
  ) : AppUpdateUiState

  data class UpToDate(
    val message: String,
    val justInstalled: Boolean = false,
  ) : AppUpdateUiState

  data class Error(
    val message: String,
    val hasSignatureConflict: Boolean = false,
    val releaseHtmlUrl: String = "",
    val savedDownloadsPath: String? = null,
  ) : AppUpdateUiState
}

class AssistantViewModel(application: Application) : AndroidViewModel(application) {
  private val appContext = application.applicationContext
  private val repository = AssistantRepository(appContext)
  private val prefsRepository = PreferencesRepository(appContext)
  private val geminiService = GeminiAssistantService()
  private val commandExecutor = DeviceCommandExecutor(appContext)
  val voiceController = VoiceController(appContext)
  private val agentTaskEngine = AgentTaskEngine(appContext, commandExecutor, geminiService)

  val preferences: StateFlow<AssistantPreferences> =
    prefsRepository.preferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = AssistantPreferences(),
    )

  val messages: StateFlow<List<ChatMessage>> =
    repository.observeMessages().stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = emptyList(),
    )

  val memories: StateFlow<List<MemoryItem>> =
    repository.observeMemories().stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = emptyList(),
    )

  val routines: StateFlow<List<VoiceRoutine>> =
    repository.observeRoutines().stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = emptyList(),
    )

  val isListening: StateFlow<Boolean> = voiceController.isListening
  val isSpeaking: StateFlow<Boolean> = voiceController.isSpeaking
  val partialTranscript: StateFlow<String> = voiceController.partialTranscript
  val voiceAmplitude: StateFlow<Float> = voiceController.voiceAmplitude
  val usingGoogleTts: StateFlow<Boolean> = voiceController.usingGoogleTts
  val voiceEngineStatus: StateFlow<VoiceEngineStatus> = voiceController.engineStatus
  val agentTaskState: StateFlow<AgentTaskState> = agentTaskEngine.state
  val apkInstallEvents: StateFlow<ApkInstallEvent> = ApkInstallReceiver.installEvents
  val capturedNotifications = com.example.service.AmNotificationListenerService.notifications
  val accessibilityConnected = com.example.service.AmAccessibilityService.isConnected

  fun openGoogleUrduVoiceInstaller() {
    voiceController.openGoogleUrduVoiceInstaller()
  }

  private val _batteryStatus = MutableStateFlow(commandExecutor.readBatteryStatus())
  val batteryStatus: StateFlow<BatteryStatus> = _batteryStatus.asStateFlow()

  private val _permissions = MutableStateFlow(commandExecutor.readPermissionSnapshot())
  val permissions: StateFlow<PermissionStatusSnapshot> = _permissions.asStateFlow()

  private val _streamingReply = MutableStateFlow<String?>(null)
  val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

  private val _isGenerating = MutableStateFlow(false)
  val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

  private val _aiError = MutableStateFlow<String?>(null)
  val aiError: StateFlow<String?> = _aiError.asStateFlow()

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

  private val _voiceFallbackPrompt = MutableStateFlow<String?>(null)
  val voiceFallbackPrompt: StateFlow<String?> = _voiceFallbackPrompt.asStateFlow()

  private val _standbyMode = MutableStateFlow(false)
  val standbyMode: StateFlow<Boolean> = _standbyMode.asStateFlow()

  private val _scanStreamingText = MutableStateFlow("")
  val scanStreamingText: StateFlow<String> = _scanStreamingText.asStateFlow()

  private val _scanLoading = MutableStateFlow(false)
  val scanLoading: StateFlow<Boolean> = _scanLoading.asStateFlow()

  private val _scanError = MutableStateFlow<String?>(null)
  val scanError: StateFlow<String?> = _scanError.asStateFlow()

  private val _workspaceOutput = MutableStateFlow("")
  val workspaceOutput: StateFlow<String> = _workspaceOutput.asStateFlow()

  private val _workspaceLoading = MutableStateFlow(false)
  val workspaceLoading: StateFlow<Boolean> = _workspaceLoading.asStateFlow()

  private val _workspaceError = MutableStateFlow<String?>(null)
  val workspaceError: StateFlow<String?> = _workspaceError.asStateFlow()

  private val _appUpdateState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
  val appUpdateState: StateFlow<AppUpdateUiState> = _appUpdateState.asStateFlow()

  private val _availableUpdateSummary = MutableStateFlow<AvailableUpdateSummary?>(null)
  val availableUpdateSummary: StateFlow<AvailableUpdateSummary?> = _availableUpdateSummary.asStateFlow()

  private val _moveToBackgroundSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
  val moveToBackgroundSignal: SharedFlow<Unit> = _moveToBackgroundSignal.asSharedFlow()

  private val _nowMsFlow = MutableStateFlow(System.currentTimeMillis())

  val licenseStatus: StateFlow<LicenseUiStatus> =
    combine(preferences, _nowMsFlow) { prefs, now ->
      LicenseManager.evaluateStatus(prefs, now)
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = LicenseManager.evaluateStatus(AssistantPreferences(), System.currentTimeMillis()),
    )

  private val _showLicensePopup = MutableStateFlow(false)
  val showLicensePopup: StateFlow<Boolean> = _showLicensePopup.asStateFlow()

  private var apkDownloadJob: Job? = null
  private var updatePollingJob: Job? = null
  @Volatile private var lastVerifiedApkForRecovery: ApkVerificationResult? = null
  @Volatile private var lastAutoUpdateCheckMs = 0L
  @Volatile private var awaitingUnknownAppsPermission = false
  @Volatile private var handsFreeSessionActive = false
  @Volatile private var sessionGreetingPlayed = false
  @Volatile private var consecutiveIdleRetries = 0
  @Volatile private var expiryPopupAutoShown = false

  init {
    viewModelScope.launch {
      val uid = LicenseManager.computeDeviceUid(appContext)
      prefsRepository.ensureDeviceUidAndTrial(uid = uid, nowMs = System.currentTimeMillis())
      try {
        repository.seedDefaultRoutinesIfEmpty()
      } catch (e: Exception) {
        Log.e(TAG, "Failed to seed default routines on startup", e)
      }
      refreshDeviceStatus()
    }

    viewModelScope.launch {
      while (true) {
        delay(1_000L)
        _nowMsFlow.value = System.currentTimeMillis()
      }
    }

    viewModelScope.launch {
      combine(preferences, _nowMsFlow) { prefs, now ->
        prefs to LicenseManager.evaluateStatus(prefs, now)
      }.collect { (prefs, status) ->
        if (!prefs.onboardingCompleted) return@collect
        if (status.isLicensedActive || status.isTrialActive) {
          expiryPopupAutoShown = false
        } else if (!expiryPopupAutoShown) {
          expiryPopupAutoShown = true
          handsFreeSessionActive = false
          voiceController.stopListening()
          _showLicensePopup.value = true
        }
      }
    }

    voiceController.setOnVoiceUnavailableListener { reason, keyMissingOrAuthError ->
      if (keyMissingOrAuthError) {
        _statusBanner.value = reason
      }
    }

    viewModelScope.launch {
      prefsRepository.preferences
        .map { VoiceConfigTuple(it.voiceProvider, it.customVoiceApiKey, it.customVoiceId, it.useCustomVoiceId) }
        .distinctUntilChanged()
        .collect { cfg ->
          voiceController.updateCustomVoiceConfig(
            provider = cfg.provider,
            apiKey = cfg.apiKey,
            customVoiceId = cfg.customVoiceId,
            useCustomVoiceId = cfg.useCustomVoiceId,
          )
        }
    }

    viewModelScope.launch {
      ApkInstallReceiver.installEvents.collect { evt ->
        val current = _appUpdateState.value
        when (evt) {
          is ApkInstallEvent.PendingUserConfirmation,
          is ApkInstallEvent.ConfirmationLaunched,
          -> {
            if (current is AppUpdateUiState.ReadyToInstall) {
              _appUpdateState.value =
                current.copy(
                  needsUnknownSourcesPermission = false,
                  installerMessage = "Android installer opened — tap Update to install.",
                )
            }
          }
          is ApkInstallEvent.Succeeded -> {
            val tag = (current as? AppUpdateUiState.ReadyToInstall)?.sheet?.latestRelease?.tagName
            if (!tag.isNullOrBlank()) prefsRepository.saveSeenReleaseTag(tag)
            ApkUpdateManager.clearOldApks(appContext)
            _availableUpdateSummary.value = null
            _appUpdateState.value =
              AppUpdateUiState.UpToDate(
                message = "AMY AI updated to the latest version.",
                justInstalled = true,
              )
          }
          is ApkInstallEvent.Failed -> {
            val conflict =
              evt.isSignatureConflict || ApkUpdateManager.isSignatureConflictMessage(evt.message)
            if (current is AppUpdateUiState.ReadyToInstall) {
              _appUpdateState.value =
                current.copy(
                  installerMessage = evt.message,
                  hasSignatureConflict = conflict || current.hasSignatureConflict,
                )
            } else {
              _appUpdateState.value =
                AppUpdateUiState.Error(
                  message = evt.message,
                  hasSignatureConflict = conflict,
                  releaseHtmlUrl = _availableUpdateSummary.value?.sheet?.latestRelease?.htmlUrl.orEmpty(),
                )
            }
            if (conflict) {
              backupRecoveryApkToDownloadsIfNeeded()
            }
          }
          is ApkInstallEvent.Idle -> Unit
        }
      }
    }

    AssistantForegroundService.registerInteractionCallbacks(
      onToggleListen = { handleBackgroundOrbToggle() },
      onOpenApp = {
        runCatching {
          val launch =
            Intent(appContext, com.example.MainActivity::class.java).apply {
              addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
          appContext.startActivity(launch)
        }
      },
    )

    viewModelScope.launch {
      combine(
        voiceController.isListening,
        voiceController.isSpeaking,
        _isGenerating,
        agentTaskEngine.state,
      ) { listening, speaking, generating, taskState ->
        when {
          listening -> OrbBackgroundPhase.LISTENING to "Listening · Speak anytime"
          speaking -> OrbBackgroundPhase.SPEAKING to "AMY AI is speaking…"
          taskState.isRunning ->
            OrbBackgroundPhase.WORKING to
              "Step ${taskState.currentStepNumber}/${taskState.maxSteps}: ${taskState.statusMessage}"
          generating -> OrbBackgroundPhase.WORKING to "Thinking…"
          else -> OrbBackgroundPhase.IDLE to "Listening & ready in background"
        }
      }.distinctUntilChanged().collect { (phase, statusText) ->
        if (preferences.value.backgroundServiceEnabled && _permissions.value.microphoneGranted) {
          AssistantForegroundService.updatePhase(appContext, phase, statusText)
        }
      }
    }
    viewModelScope.launch(Dispatchers.IO) {
      commandExecutor.warmUpAppCache()
    }
  }

  private fun handleBackgroundOrbToggle() {
    refreshDeviceStatus()
    if (!_permissions.value.microphoneGranted) {
      runCatching {
        val launch =
          Intent(appContext, com.example.MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(AssistantForegroundService.EXTRA_START_LISTENING, true)
          }
        appContext.startActivity(launch)
      }
      return
    }
    if (voiceController.isListening.value) {
      stopVoiceCapture()
      _statusBanner.value = "Mic paused"
    } else {
      voiceController.stopSpeaking()
      handsFreeSessionActive = preferences.value.handsFreeAutoListen
      startVoiceCapture(resetRetries = true)
    }
  }

  fun refreshDeviceStatus() {
    try {
      _batteryStatus.value = commandExecutor.readBatteryStatus()
      _permissions.value = commandExecutor.readPermissionSnapshot()
      val prefs = preferences.value
      if (prefs.backgroundServiceEnabled && _permissions.value.microphoneGranted) {
        AssistantForegroundService.syncService(
          context = appContext,
          enabled = true,
          showOverlay = prefs.floatingOverlayEnabled && _permissions.value.overlayGranted,
        )
      }
    } catch (e: Exception) {
      Log.w(TAG, "refreshDeviceStatus warning: ${e.message}")
    }
  }

  fun clearCapturedNotifications() {
    com.example.service.AmNotificationListenerService.clearCaptured()
  }

  fun approveTemporaryDeviceVoice() {
    revertToDefaultVoice()
  }

  fun revertToDefaultVoice() {
    viewModelScope.launch {
      prefsRepository.revertToLocalVoice()
      voiceController.updateCustomVoiceConfig(
        provider = VoiceProvider.LOCAL_DEFAULT,
        apiKey = "",
        customVoiceId = "",
        useCustomVoiceId = false,
      )
      _voiceFallbackPrompt.value = null
      _statusBanner.value = "Switched to Default Realistic Voice."
    }
  }

  fun dismissVoiceFallbackPrompt() {
    _voiceFallbackPrompt.value = null
  }

  fun retryElevenLabsVoice() {
    _voiceFallbackPrompt.value = null
    val ok = voiceController.retryPrimaryVoice()
    if (!ok) {
      _statusBanner.value =
        voiceEngineStatus.value.fallbackReason
          ?: "Custom cloud voice unavailable right now — using Default Realistic Voice."
    } else {
      _statusBanner.value = "Custom cloud voice restored."
    }
  }

  fun openLicensePopup() {
    _showLicensePopup.value = true
  }

  fun dismissLicensePopup() {
    _showLicensePopup.value = false
  }

  fun verifyAdminPasscode(passcode: String): Boolean = LicenseManager.verifyAdminPassword(passcode)

  fun generateLicenseKeyForDevice(targetUid: String, duration: CustomLicenseDuration): String =
    LicenseManager.generateDeviceBoundKey(targetUid, duration)

  fun activateLicenseKey(rawKey: String, onResult: (Boolean, String) -> Unit) {
    viewModelScope.launch {
      val nowMs = System.currentTimeMillis()
      val current = prefsRepository.preferences.first()
      val deviceUid = current.deviceUid.ifBlank { LicenseManager.computeDeviceUid(appContext) }
      if (current.deviceUid.isBlank() || current.trialStartedAtMs == 0L) {
        prefsRepository.ensureDeviceUidAndTrial(deviceUid, nowMs)
      }
      val freshPrefs = prefsRepository.preferences.first()
      when (val res = LicenseManager.verifyAndActivateKey(rawKey, deviceUid, freshPrefs, nowMs)) {
        is LicenseVerificationResult.Valid -> {
          val storedLabel = if (res.stacked) "Premium" else res.durationLabel
          prefsRepository.saveActivatedLicense(
            key = res.normalizedKey,
            keyDigest = res.keyDigest,
            durationLabel = storedLabel,
            expiresAtMs = res.expiresAtMs,
          )
          expiryPopupAutoShown = false
          _showLicensePopup.value = false
          val msg =
            if (res.stacked) {
              val totalFmt = LicenseManager.formatDurationRemaining(res.totalRemainingMs / 1000L)
              "Added +${res.durationLabel} to remaining time ($totalFmt total left). Thank you!"
            } else {
              "Premium license activated (${res.durationLabel}). Thank you!"
            }
          _statusBanner.value = msg
          onResult(true, msg)
        }
        is LicenseVerificationResult.Invalid -> {
          onResult(false, res.reason)
        }
      }
    }
  }

  private fun ensureAppUnlocked(speakNotice: Boolean = true): Boolean {
    val st = LicenseManager.evaluateStatus(preferences.value, System.currentTimeMillis())
    if (st.isLicensedActive || st.isTrialActive) return true
    handsFreeSessionActive = false
    voiceController.stopListening()
    _showLicensePopup.value = true
    val prefs = preferences.value
    val msg =
      if (prefs.voiceLanguage == VoiceLanguage.URDU) {
        "آپ کا 20 منٹ کا فری ٹرائل ختم ہو چکا ہے۔ جاری رکھنے کے لیے پریمیم لائسنس کی خریدیں۔"
      } else {
        "Your 20-minute free trial has expired. Please purchase a premium license key to continue using AMY AI."
      }
    _statusBanner.value = msg
    if (speakNotice) {
      voiceController.speak(
        text = msg,
        language = prefs.voiceLanguage,
        speed = prefs.ttsSpeed,
        pitch = prefs.ttsPitch,
        voiceStyle = prefs.ttsVoiceStyle,
        muted = prefs.ttsMuted,
      )
    }
    return false
  }

  fun deleteCustomVoiceConfig() {
    viewModelScope.launch {
      prefsRepository.clearCustomVoiceConfig()
      voiceController.updateCustomVoiceConfig(
        provider = VoiceProvider.LOCAL_DEFAULT,
        apiKey = "",
        customVoiceId = "",
        useCustomVoiceId = false,
      )
      _voiceFallbackPrompt.value = null
      _statusBanner.value = "Custom voice deleted. Default Realistic Voice active."
    }
  }

  fun startVoiceCapture(resetRetries: Boolean = true) {
    if (!ensureAppUnlocked(speakNotice = resetRetries)) return
    refreshDeviceStatus()
    if (!_permissions.value.microphoneGranted) {
      _aiError.value = "Please grant Microphone permission first to speak with ${preferences.value.assistantName}."
      return
    }
    if (resetRetries) {
      consecutiveIdleRetries = 0
    }
    _aiError.value = null
    val prefs = preferences.value
    handsFreeSessionActive = prefs.handsFreeAutoListen
    voiceController.startListening(
      language = prefs.voiceLanguage,
      onResult = { transcript ->
        consecutiveIdleRetries = 0
        if (transcript.isNotBlank()) {
          handleVoiceTranscript(transcript)
        }
      },
      onError = { msg, retryable ->
        if (retryable && handsFreeSessionActive && _permissions.value.microphoneGranted) {
          consecutiveIdleRetries++
          val backoffMs = if (consecutiveIdleRetries <= 3) 400L else 1200L
          viewModelScope.launch {
            delay(backoffMs)
            if (handsFreeSessionActive && !_isGenerating.value && !voiceController.isSpeaking.value) {
              startVoiceCapture(resetRetries = false)
            }
          }
        } else {
          handsFreeSessionActive = false
          if (!retryable) {
            _statusBanner.value = msg
          }
        }
      },
    )
  }

  private fun handleVoiceTranscript(rawTranscript: String) {
    val prefs = preferences.value
    val (accepted, cleaned) = extractAfterWakePhrase(rawTranscript, prefs)
    if (!accepted) {
      if (handsFreeSessionActive && _permissions.value.microphoneGranted) {
        startVoiceCapture(resetRetries = false)
      }
      return
    }

    if (cleaned.isEmpty()) {
      // User spoke wake phrase alone ("Hey AMY") -> acknowledge gently and stay listening
      val ack =
        when (prefs.voiceLanguage) {
          VoiceLanguage.URDU -> "جی ${prefs.userName}، فرمائیں؟"
          VoiceLanguage.HINDI -> "जी ${prefs.userName}, बताइए?"
          else -> "Yes ${prefs.userName}, I'm listening."
        }
      _statusBanner.value = "Wake trigger detected · Listening"
      voiceController.speak(
        text = ack,
        language = prefs.voiceLanguage,
        speed = prefs.ttsSpeed,
        pitch = prefs.ttsPitch,
        voiceStyle = prefs.ttsVoiceStyle,
        muted = prefs.ttsMuted,
        onDone = {
          if (handsFreeSessionActive && _permissions.value.microphoneGranted) {
            startVoiceCapture(resetRetries = true)
          }
        },
        onBargeIn = {
          if (handsFreeSessionActive && _permissions.value.microphoneGranted) {
            startVoiceCapture(resetRetries = true)
          }
        },
      )
      return
    }

    submitCommandOrChat(cleaned, fromVoice = true)
  }

  private fun extractAfterWakePhrase(rawTranscript: String, prefs: AssistantPreferences): Pair<Boolean, String> {
    val trimmed = rawTranscript.trim()
    if (!prefs.wakePhraseEnabled) return true to trimmed

    val configured = prefs.wakePhrase.trim().ifBlank { "Hey AMY" }
    val candidates =
      listOf(
        configured,
        "hey amy",
        "ok amy",
        "hi amy",
        "amy",
        "ارے ایمی",
        "ہیلو ایمی",
        "اے ایم وائی",
      ).distinct()
    val lower = trimmed.lowercase()

    val prefixMatch = candidates.firstOrNull { lower.startsWith(it.lowercase()) }
    if (prefixMatch != null) {
      _standbyMode.value = false
      val remainder =
        trimmed
          .substring(prefixMatch.length)
          .trimStart(',', ' ', ':', '.', '!', '-', '،')
          .trim()
      return true to remainder
    }

    if (_standbyMode.value) {
      val inlineMatch = candidates.firstOrNull { lower.contains(it.lowercase()) }
      if (inlineMatch != null) {
        _standbyMode.value = false
        val idx = lower.indexOf(inlineMatch.lowercase())
        val remainder =
          trimmed
            .substring((idx + inlineMatch.length).coerceAtMost(trimmed.length))
            .trimStart(',', ' ', ':', '.', '!', '-', '،')
            .trim()
        return true to remainder
      }
      return false to ""
    }

    return true to trimmed
  }

  fun resumeHandsFreeIfNeeded() {
    refreshDeviceStatus()
    val prefs = preferences.value
    val st = LicenseManager.evaluateStatus(prefs, System.currentTimeMillis())
    if (!st.isLicensedActive && !st.isTrialActive) return
    if (
      prefs.onboardingCompleted &&
        prefs.handsFreeAutoListen &&
        sessionGreetingPlayed &&
        _permissions.value.microphoneGranted &&
        !voiceController.isListening.value &&
        !voiceController.isSpeaking.value &&
        !_isGenerating.value
    ) {
      handsFreeSessionActive = true
      startVoiceCapture(resetRetries = true)
    }
  }

  fun stopVoiceCapture() {
    handsFreeSessionActive = false
    voiceController.stopListening()
  }

  fun stopSpeaking() {
    handsFreeSessionActive = false
    voiceController.stopSpeaking()
  }

  fun triggerAutoStartGreetingIfNeeded() {
    if (sessionGreetingPlayed) return
    sessionGreetingPlayed = true
    viewModelScope.launch {
      val prefs = prefsRepository.preferences.first()
      refreshDeviceStatus()
      if (!ensureAppUnlocked(speakNotice = true)) return@launch
      handsFreeSessionActive = prefs.handsFreeAutoListen && _permissions.value.microphoneGranted
      val greeting =
        when (prefs.voiceLanguage) {
          VoiceLanguage.URDU ->
            "السلام علیکم ${prefs.userName}۔ میں آپ کی اے آئی اسسٹنٹ ${prefs.assistantName} ہوں۔ بتائیں، میں آپ کے لیے کیا کروں؟"
          VoiceLanguage.HINDI ->
            "नमस्ते ${prefs.userName}। मैं आपकी एआई असिस्टेंट ${prefs.assistantName} हूँ। बताइए मैं आपकी क्या मदद करूँ?"
          VoiceLanguage.ARABIC ->
            "السلام عليكم ${prefs.userName}. أنا مساعدتك الذكية ${prefs.assistantName}. كيف يمكنني مساعدتك الآن؟"
          VoiceLanguage.PUNJABI ->
            "السلام علیکم ${prefs.userName}۔ میں تہاڈی اے آئی اسسٹنٹ ${prefs.assistantName} آں، دسو میں کی مدد کراں؟"
          VoiceLanguage.ENGLISH_HINGLISH ->
            "Assalam o Alaikum ${prefs.userName}. I am ${prefs.assistantName}, ready to help you."
        }
      _statusBanner.value = "${prefs.assistantName} ready · Speak anytime"
      voiceController.speak(
        text = greeting,
        language = prefs.voiceLanguage,
        speed = prefs.ttsSpeed,
        pitch = prefs.ttsPitch,
        voiceStyle = prefs.ttsVoiceStyle,
        muted = prefs.ttsMuted,
        onDone = {
          if (handsFreeSessionActive && _permissions.value.microphoneGranted) {
            startVoiceCapture()
          }
        },
        onBargeIn = {
          if (handsFreeSessionActive && _permissions.value.microphoneGranted) {
            startVoiceCapture()
          }
        },
      )
    }
  }

  fun speakText(text: String) {
    val prefs = preferences.value
    voiceController.speak(
      text = text,
      language = prefs.voiceLanguage,
      speed = prefs.ttsSpeed,
      pitch = prefs.ttsPitch,
      voiceStyle = prefs.ttsVoiceStyle,
      muted = false,
    )
  }

  fun speakGuideText(text: String) {
    val prefs = preferences.value
    voiceController.speak(
      text = text,
      language = prefs.voiceLanguage,
      speed = prefs.ttsSpeed,
      pitch = prefs.ttsPitch,
      voiceStyle = prefs.ttsVoiceStyle,
      muted = false,
    )
  }

  fun clearBanner() {
    _statusBanner.value = null
  }

  fun clearAiError() {
    _aiError.value = null
  }

  fun confirmPendingAction() {
    val prefs = preferences.value
    agentTaskEngine.confirmPending { action, result ->
      viewModelScope.launch {
        repository.addMessage(
          role = MessageRole.ASSISTANT,
          text = result.assistantNote,
          actionLabel = result.actionLabel,
        )
        _statusBanner.value = result.actionLabel
        voiceController.speak(
          text = result.assistantNote,
          language = prefs.voiceLanguage,
          speed = prefs.ttsSpeed,
          pitch = prefs.ttsPitch,
          voiceStyle = prefs.ttsVoiceStyle,
          muted = prefs.ttsMuted,
          onDone = {
            if (handsFreeSessionActive && _permissions.value.microphoneGranted) {
              startVoiceCapture()
            }
          },
          onBargeIn = {
            if (handsFreeSessionActive && _permissions.value.microphoneGranted) {
              startVoiceCapture()
            }
          },
        )
      }
    }
  }

  fun cancelPendingAction() {
    val prefs = preferences.value
    val msg = agentTaskEngine.cancelPendingOrRunning()
    _statusBanner.value = msg
    viewModelScope.launch {
      repository.addMessage(role = MessageRole.ASSISTANT, text = msg, actionLabel = "Cancelled")
      voiceController.speak(
        text = msg,
        language = prefs.voiceLanguage,
        speed = prefs.ttsSpeed,
        pitch = prefs.ttsPitch,
        voiceStyle = prefs.ttsVoiceStyle,
        muted = prefs.ttsMuted,
        onDone = {
          if (handsFreeSessionActive && _permissions.value.microphoneGranted) {
            startVoiceCapture()
          }
        },
      )
    }
  }

  fun stopAgentTask() {
    val msg = agentTaskEngine.cancelPendingOrRunning()
    _statusBanner.value = msg
  }

  fun submitCommandOrChat(rawText: String, fromVoice: Boolean = false) {
    val input = rawText.trim()
    if (input.isEmpty()) return
    if (!ensureAppUnlocked()) return

    val prefs = preferences.value

    // 1. Resolve active confirmation gate first (voice or text confirmation)
    if (agentTaskState.value.pendingConfirmation != null) {
      if (DeviceCommandParser.isConfirmationAffirmative(input)) {
        viewModelScope.launch {
          repository.addMessage(role = MessageRole.USER, text = input, actionLabel = "")
        }
        confirmPendingAction()
        return
      }
      if (DeviceCommandParser.isConfirmationNegative(input)) {
        viewModelScope.launch {
          repository.addMessage(role = MessageRole.USER, text = input, actionLabel = "")
        }
        cancelPendingAction()
        return
      }
    }

    // 2. Allow stopping active background task cleanly at any moment
    if (agentTaskState.value.isRunning && DeviceCommandParser.isConfirmationNegative(input)) {
      stopAgentTask()
      return
    }

    if (_isGenerating.value) return

    viewModelScope.launch {
      _aiError.value = null
      _isGenerating.value = true
      _streamingReply.value = ""

      val labelList = mutableListOf<String>()
      val noteList = mutableListOf<String>()
      var shouldMoveToBackground = false
      var launchedExternalActivity = false
      var shouldPauseHandsFree = false
      var screenContextText: String? = null
      var screenBitmap: Bitmap? = null

      val matchedRoutine =
        routines.value.firstOrNull { r ->
          r.enabled &&
            (input.equals(r.triggerPhrase, ignoreCase = true) ||
              input.lowercase().contains(r.triggerPhrase.lowercase()))
        }

      if (matchedRoutine != null) {
        val result = executeRoutineInternal(matchedRoutine)
        labelList.add(result.first)
        noteList.add(result.second)
      } else {
        val parsedActions = DeviceCommandParser.parseAll(input)
        val hasGoToBackground = parsedActions.any { it is DeviceAction.GoToBackground }
        val nonBgActions = parsedActions.filterNot { it is DeviceAction.GoToBackground }
        val singleOpenOnly = nonBgActions.singleOrNull() is DeviceAction.OpenApp
        val singleWhatsappWithAccess =
          nonBgActions.singleOrNull() is DeviceAction.SendWhatsAppDraft &&
            AmAccessibilityService.instance != null
        val routeToAgentEngine =
          ((nonBgActions.isEmpty() || singleOpenOnly) &&
            agentTaskEngine.looksLikeAutomationGoal(input)) ||
            singleWhatsappWithAccess

        if (routeToAgentEngine) {
          if (hasGoToBackground) {
            prefsRepository.setBackgroundServiceEnabled(true)
            if (_permissions.value.overlayGranted) {
              prefsRepository.setFloatingOverlayEnabled(true)
            }
            AssistantForegroundService.syncService(
              context = appContext,
              enabled = true,
              showOverlay = _permissions.value.overlayGranted,
            )
            _moveToBackgroundSignal.tryEmit(Unit)
          } else if (prefs.backgroundServiceEnabled && _permissions.value.microphoneGranted) {
            AssistantForegroundService.syncService(
              context = appContext,
              enabled = true,
              showOverlay = prefs.floatingOverlayEnabled && _permissions.value.overlayGranted,
            )
          }

          repository.addMessage(role = MessageRole.USER, text = input, actionLabel = "")
          _streamingReply.value = null
          _isGenerating.value = false
          _statusBanner.value = "Running automation: $input"
          agentTaskEngine.startGoal(
            scope = viewModelScope,
            goal = input,
            userApiKey = prefs.userApiKey,
            voiceLanguage = prefs.voiceLanguage,
            onSpeak = { prompt ->
              voiceController.speak(
                text = prompt,
                language = prefs.voiceLanguage,
                speed = prefs.ttsSpeed,
                pitch = prefs.ttsPitch,
                voiceStyle = prefs.ttsVoiceStyle,
                muted = prefs.ttsMuted,
                onDone = {
                  if ((fromVoice || handsFreeSessionActive) && prefs.handsFreeAutoListen && _permissions.value.microphoneGranted) {
                    startVoiceCapture()
                  }
                },
              )
            },
            onFinished = { _, summary, success ->
              viewModelScope.launch {
                repository.addMessage(
                  role = MessageRole.ASSISTANT,
                  text = summary,
                  actionLabel = if (success) "Task Completed" else "Automation Stopped",
                )
                _statusBanner.value = summary.take(80)
                voiceController.speak(
                  text = summary,
                  language = prefs.voiceLanguage,
                  speed = prefs.ttsSpeed,
                  pitch = prefs.ttsPitch,
                  voiceStyle = prefs.ttsVoiceStyle,
                  muted = prefs.ttsMuted,
                  onDone = {
                    if ((fromVoice || handsFreeSessionActive) && prefs.handsFreeAutoListen && _permissions.value.microphoneGranted) {
                      startVoiceCapture()
                    }
                  },
                  onBargeIn = {
                    if ((fromVoice || handsFreeSessionActive) && prefs.handsFreeAutoListen && _permissions.value.microphoneGranted) {
                      startVoiceCapture()
                    }
                  },
                )
              }
            },
          )
          return@launch
        }

        val wantsScreenVision =
          parsedActions.any { it is DeviceAction.ReadScreen } ||
            DeviceCommandParser.mentionsScreenContext(input)

        if (wantsScreenVision) {
          val svc = AmAccessibilityService.instance
          if (svc != null) {
            val snapshot = withContext(Dispatchers.Main) { svc.captureScreenSnapshot(maxNodes = 150) }
            if (snapshot?.isProtected == true) {
              screenContextText = "PROTECTED SCREEN (lock screen, password field, or biometric prompt)."
            } else {
              screenContextText = snapshot?.toPromptText()
              screenBitmap = runCatching { svc.captureScreenScreenshotBitmap(maxDimension = 960) }.getOrNull()
            }
            labelList.add("Screen Vision")
            noteList.add("Captured live screen UI tree and visual screenshot.")
          }
        }

        for (parsedAction in parsedActions) {
          if (parsedAction is DeviceAction.ReadScreen && AmAccessibilityService.instance != null) {
            continue
          }
          when (parsedAction) {
            is DeviceAction.RememberFact -> {
              repository.addMemory(
                tab = MemoryTab.FACT,
                category = "Personal",
                title = parsedAction.factText.take(48),
                content = parsedAction.factText,
              )
            }
            is DeviceAction.CreateNote -> {
              repository.addMemory(
                tab = MemoryTab.NOTE,
                category = "Voice Note",
                title = parsedAction.title,
                content = parsedAction.content,
              )
            }
            is DeviceAction.GoToBackground -> {
              shouldMoveToBackground = true
              prefsRepository.setBackgroundServiceEnabled(true)
              if (_permissions.value.overlayGranted) {
                prefsRepository.setFloatingOverlayEnabled(true)
              }
              AssistantForegroundService.syncService(
                context = appContext,
                enabled = true,
                showOverlay = _permissions.value.overlayGranted,
              )
            }
            is DeviceAction.StopHandsFree -> {
              shouldPauseHandsFree = true
              handsFreeSessionActive = false
            }
            is DeviceAction.OpenApp,
            is DeviceAction.SendWhatsAppDraft,
            is DeviceAction.SendSmsDraft,
            is DeviceAction.CallContact,
            is DeviceAction.WebSearch,
            is DeviceAction.OpenSystemPanel,
            is DeviceAction.OpenCamera,
            is DeviceAction.OpenCalculator,
            is DeviceAction.OpenDialer,
            is DeviceAction.OpenLocationSettings,
            is DeviceAction.OpenBatterySettings,
            is DeviceAction.OpenAppSettings,
            is DeviceAction.SetAlarm,
            is DeviceAction.SetTimer,
            is DeviceAction.AddCalendarEvent, -> {
              launchedExternalActivity = true
              if (prefs.backgroundServiceEnabled && _permissions.value.microphoneGranted) {
                AssistantForegroundService.syncService(
                  context = appContext,
                  enabled = true,
                  showOverlay = prefs.floatingOverlayEnabled && _permissions.value.overlayGranted,
                )
              }
            }
            else -> Unit
          }
          val exec = commandExecutor.execute(parsedAction)
          if (exec.actionLabel.isNotBlank()) labelList.add(exec.actionLabel)
          if (exec.assistantNote.isNotBlank()) noteList.add(exec.assistantNote)
        }
        if (labelList.isNotEmpty()) {
          _statusBanner.value = labelList.joinToString(" · ")
        }
      }

      if (shouldPauseHandsFree) {
        handsFreeSessionActive = false
      }

      val actionLabel = labelList.joinToString(" · ")
      val actionNote = noteList.joinToString(" ").ifBlank { null }

      repository.addMessage(role = MessageRole.USER, text = input, actionLabel = "")

      val continueListening =
        (fromVoice || handsFreeSessionActive) && prefs.handsFreeAutoListen && !shouldPauseHandsFree
      voiceController.beginStreamingSpeech(
        language = prefs.voiceLanguage,
        speed = prefs.ttsSpeed,
        pitch = prefs.ttsPitch,
        voiceStyle = prefs.ttsVoiceStyle,
        muted = prefs.ttsMuted,
        onBargeIn = {
          if (prefs.handsFreeAutoListen && _permissions.value.microphoneGranted) {
            startVoiceCapture()
          }
        },
      )

      val buffer = StringBuilder()
      try {
        geminiService
          .streamAssistantReply(
            userInput = input,
            userName = prefs.userName,
            assistantName = prefs.assistantName,
            mood = prefs.mood,
            voiceLanguage = prefs.voiceLanguage,
            recentHistory = messages.value,
            savedMemories = memories.value,
            capturedNotifications = capturedNotifications.value,
            batteryPercent = batteryStatus.value.percent,
            executedActionNote = actionNote,
            userApiKey = prefs.userApiKey,
            screenContextText = screenContextText,
            screenBitmap = screenBitmap,
          )
          .collect { accumulated ->
            buffer.clear()
            buffer.append(accumulated)
            _streamingReply.value = accumulated
          }

        val finalReply = buffer.toString().trim()
        if (finalReply.isNotEmpty()) {
          repository.addMessage(
            role = MessageRole.ASSISTANT,
            text = finalReply,
            actionLabel = actionLabel,
          )
          voiceController.finishStreamingSpeech(fallbackFullText = finalReply) {
            if (shouldMoveToBackground && !launchedExternalActivity) {
              _moveToBackgroundSignal.tryEmit(Unit)
            }
            if (continueListening && handsFreeSessionActive && _permissions.value.microphoneGranted) {
              startVoiceCapture()
            }
          }
        } else {
          voiceController.finishStreamingSpeech(fallbackFullText = "")
          _aiError.value = "Assistant returned an empty response."
          if (continueListening && _permissions.value.microphoneGranted) {
            delay(800L)
            if (handsFreeSessionActive && !voiceController.isSpeaking.value) startVoiceCapture()
          }
        }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "AI streaming timed out", e)
        voiceController.finishStreamingSpeech(fallbackFullText = "")
        _aiError.value = "Request timed out after 60 seconds. Please try again."
        if (continueListening && _permissions.value.microphoneGranted) {
          delay(1200L)
          if (handsFreeSessionActive) startVoiceCapture()
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "AI assistant error", e)
        voiceController.finishStreamingSpeech(fallbackFullText = "")
        _aiError.value = e.localizedMessage ?: "Assistant failed to generate a reply."
        if (continueListening && _permissions.value.microphoneGranted) {
          delay(1200L)
          if (handsFreeSessionActive) startVoiceCapture()
        }
      } finally {
        screenBitmap?.recycle()
        _streamingReply.value = null
        _isGenerating.value = false
        refreshDeviceStatus()
      }
    }
  }

  private fun executeRoutineInternal(routine: VoiceRoutine): Pair<String, String> {
    return when (routine.commandType) {
      RoutineCommandType.OPEN_APP.name -> {
        val res = commandExecutor.execute(DeviceAction.OpenApp(routine.targetValue.ifBlank { routine.name }))
        res.actionLabel to res.assistantNote
      }
      RoutineCommandType.SYSTEM_PANEL.name -> {
        val res = commandExecutor.execute(DeviceAction.OpenSystemPanel(SystemPanelType.WIFI))
        res.actionLabel to res.assistantNote
      }
      RoutineCommandType.WEB_SEARCH.name -> {
        val res = commandExecutor.execute(DeviceAction.WebSearch(routine.targetValue.ifBlank { routine.name }))
        res.actionLabel to res.assistantNote
      }
      RoutineCommandType.MORNING_ROUTINE.name -> {
        val bat = commandExecutor.readBatteryStatus()
        "Morning Routine · ${bat.percent}% Battery" to
          "Running ${routine.name}. Device battery is ${bat.percent}%. Summarize a clear morning brief for ${preferences.value.userName}."
      }
      RoutineCommandType.DRIVING_MODE.name -> {
        "Driving Mode Active" to
          "Driving Mode activated. Keep responses ultra-brief and voice-friendly."
      }
      else -> {
        "Routine: ${routine.name}" to
          "Executed routine '${routine.name}': ${routine.stepsSummary}. Prompt context: ${routine.targetValue}"
      }
    }
  }

  fun runRoutine(routine: VoiceRoutine) {
    if (!ensureAppUnlocked()) return
    val prompt = routine.targetValue.ifBlank { routine.triggerPhrase }
    submitCommandOrChat(prompt)
  }

  fun analyzeVisualImage(bitmap: Bitmap, question: String) {
    if (!ensureAppUnlocked()) return
    if (_scanLoading.value) return
    viewModelScope.launch {
      _scanLoading.value = true
      _scanError.value = null
      _scanStreamingText.value = ""
      val prefs = preferences.value
      try {
        geminiService
          .streamVisualScan(
            bitmap = bitmap,
            question = question,
            userName = prefs.userName,
            assistantName = prefs.assistantName,
            userApiKey = prefs.userApiKey,
          )
          .collect { accumulated ->
            _scanStreamingText.value = accumulated
          }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Visual scan timed out", e)
        _scanError.value = "Visual analysis timed out after 60 seconds."
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Visual scan failed", e)
        _scanError.value = e.localizedMessage ?: "Failed to analyze image."
      } finally {
        _scanLoading.value = false
      }
    }
  }

  fun runWorkspaceGeneration(prompt: String) {
    if (!ensureAppUnlocked()) return
    if (_workspaceLoading.value || prompt.isBlank()) return
    val prefs = preferences.value
    viewModelScope.launch {
      _workspaceLoading.value = true
      _workspaceError.value = null
      _workspaceOutput.value = ""
      try {
        geminiService.streamWorkspacePrompt(prompt, userApiKey = prefs.userApiKey).collect { accumulated ->
          _workspaceOutput.value = accumulated
        }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Workspace generation timed out", e)
        _workspaceError.value = "Generation timed out after 60 seconds."
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Workspace generation failed", e)
        _workspaceError.value = e.localizedMessage ?: "Workspace generation failed."
      } finally {
        _workspaceLoading.value = false
      }
    }
  }

  fun clearWorkspaceOutput() {
    _workspaceOutput.value = ""
    _workspaceError.value = null
  }

  fun addMemory(tab: MemoryTab, category: String, title: String, content: String) {
    viewModelScope.launch {
      repository.addMemory(tab = tab, category = category, title = title, content = content)
    }
  }

  fun toggleMemoryPinned(item: MemoryItem) {
    viewModelScope.launch { repository.toggleMemoryPinned(item) }
  }

  fun toggleTaskCompleted(item: MemoryItem) {
    viewModelScope.launch { repository.toggleTaskCompleted(item) }
  }

  fun deleteMemory(id: String) {
    viewModelScope.launch { repository.deleteMemory(id) }
  }

  fun clearAllMemories() {
    viewModelScope.launch { repository.clearMemories() }
  }

  fun clearChatHistory() {
    viewModelScope.launch { repository.clearChatHistory() }
  }

  fun addRoutine(
    name: String,
    triggerPhrase: String,
    stepsSummary: String,
    commandType: RoutineCommandType,
    targetValue: String,
  ) {
    viewModelScope.launch {
      repository.addRoutine(name, triggerPhrase, stepsSummary, commandType, targetValue)
    }
  }

  fun toggleRoutineEnabled(routine: VoiceRoutine) {
    viewModelScope.launch { repository.toggleRoutineEnabled(routine) }
  }

  fun deleteRoutine(routineId: String) {
    viewModelScope.launch { repository.deleteRoutine(routineId) }
  }

  fun updateIdentity(userName: String, assistantName: String) {
    viewModelScope.launch { prefsRepository.updateIdentity(userName, assistantName) }
  }

  fun verifyAndSaveUserApiKey(apiKey: String, onResult: (Boolean, String?) -> Unit) {
    val clean = apiKey.trim()
    if (clean.isEmpty()) {
      onResult(false, "Please paste your Google AI Studio or OpenAI API key first.")
      return
    }
    viewModelScope.launch {
      val result = geminiService.verifyUserApiKey(clean)
      if (result.isSuccess) {
        prefsRepository.updateUserApiKey(clean)
        onResult(true, "API key verified and saved.")
      } else {
        onResult(false, result.exceptionOrNull()?.localizedMessage ?: "API key verification failed.")
      }
    }
  }

  fun updateMood(mood: AssistantMood) {
    viewModelScope.launch {
      prefsRepository.updateMood(mood)
      _statusBanner.value = "Mood: ${mood.label} (${mood.subtitle})"
    }
  }

  fun updateVoiceLanguage(language: VoiceLanguage) {
    viewModelScope.launch {
      prefsRepository.updateVoiceLanguage(language)
      _statusBanner.value = "Language: ${language.label}"
    }
  }

  fun updateTtsSettings(muted: Boolean, speed: Float, pitch: Float, style: TtsVoiceStyle) {
    viewModelScope.launch { prefsRepository.updateTtsSettings(muted, speed, pitch, style) }
  }

  fun saveElevenLabsSettings(
    apiKey: String,
    useCustomVoiceId: Boolean,
    customVoiceId: String,
    onResult: (Boolean, String) -> Unit,
  ) {
    val existingSaved =
      if (preferences.value.voiceProvider == VoiceProvider.ELEVENLABS) {
        CloudVoiceService.sanitizeConfiguredKey(preferences.value.customVoiceApiKey)
      } else {
        ""
      }
    val effectiveKey = CloudVoiceService.sanitizeConfiguredKey(apiKey).ifBlank { existingSaved }
    val cleanVoiceId = customVoiceId.trim()
    if (useCustomVoiceId && cleanVoiceId.isEmpty()) {
      onResult(false, "Enter your custom ElevenLabs Voice ID or turn off the Custom Voice ID toggle.")
      return
    }
    if (effectiveKey.isBlank()) {
      onResult(false, "Please enter a valid ElevenLabs API key.")
      return
    }

    val probeVoiceId = if (useCustomVoiceId) cleanVoiceId else CloudVoiceService.DEFAULT_ELEVENLABS_VOICE_ID
    viewModelScope.launch {
      val result =
        CloudVoiceService.verifyVoiceApiKey(
          context = appContext,
          provider = VoiceProvider.ELEVENLABS,
          apiKey = effectiveKey,
          customVoiceId = probeVoiceId,
        )
      if (result.isSuccess) {
        prefsRepository.updateElevenLabsConfig(
          apiKey = effectiveKey,
          useCustomVoiceId = useCustomVoiceId,
          customVoiceId = cleanVoiceId,
        )
        voiceController.updateCustomVoiceConfig(
          provider = VoiceProvider.ELEVENLABS,
          apiKey = effectiveKey,
          customVoiceId = cleanVoiceId,
          useCustomVoiceId = useCustomVoiceId,
        )
        voiceController.retryPrimaryVoice()
        _voiceFallbackPrompt.value = null
        val msg = result.getOrDefault("ElevenLabs voice activated (Voice ID: $probeVoiceId).")
        _statusBanner.value = msg
        onResult(true, msg)
      } else {
        val err = result.exceptionOrNull()?.localizedMessage ?: "ElevenLabs verification failed."
        onResult(false, err)
      }
    }
  }

  fun confirmCustomVoiceApiKey(
    provider: VoiceProvider,
    apiKey: String,
    customVoiceId: String = "",
    onResult: (Boolean, String) -> Unit,
  ) {
    if (provider == VoiceProvider.LOCAL_DEFAULT) {
      revertToDefaultVoice()
      onResult(true, "Switched to Default Realistic Voice.")
      return
    }
    if (provider == VoiceProvider.ELEVENLABS) {
      saveElevenLabsSettings(
        apiKey = apiKey,
        useCustomVoiceId = customVoiceId.isNotBlank(),
        customVoiceId = customVoiceId,
        onResult = onResult,
      )
      return
    }
    val cleanKey = CloudVoiceService.sanitizeConfiguredKey(apiKey)
    val cleanVoiceId = customVoiceId.trim()
    if (cleanKey.isEmpty()) {
      onResult(false, "Please enter a valid ${provider.label} API key first.")
      return
    }
    viewModelScope.launch {
      val result =
        CloudVoiceService.verifyVoiceApiKey(
          context = appContext,
          provider = provider,
          apiKey = cleanKey,
          customVoiceId = cleanVoiceId,
        )
      if (result.isSuccess) {
        val msg = result.getOrDefault("${provider.label} voice activated.")
        prefsRepository.updateCustomVoiceConfig(
          provider = provider,
          apiKey = cleanKey,
          voiceId = cleanVoiceId,
          useCustomVoiceId = cleanVoiceId.isNotBlank(),
        )
        voiceController.updateCustomVoiceConfig(
          provider = provider,
          apiKey = cleanKey,
          customVoiceId = cleanVoiceId,
          useCustomVoiceId = cleanVoiceId.isNotBlank(),
        )
        _voiceFallbackPrompt.value = null
        _statusBanner.value = msg
        onResult(true, msg)
      } else {
        val err = result.exceptionOrNull()?.localizedMessage ?: "${provider.label} API key verification failed."
        onResult(false, err)
      }
    }
  }

  fun toggleTtsMuted() {
    viewModelScope.launch {
      val next = !preferences.value.ttsMuted
      prefsRepository.setTtsMuted(next)
      if (next) {
        handsFreeSessionActive = false
        voiceController.stopSpeaking()
      }
    }
  }

  fun setHandsFreeAutoListen(enabled: Boolean) {
    viewModelScope.launch {
      prefsRepository.setHandsFreeAutoListen(enabled)
      if (!enabled) handsFreeSessionActive = false
    }
  }

  fun setBackgroundServiceEnabled(enabled: Boolean) {
    viewModelScope.launch {
      prefsRepository.setBackgroundServiceEnabled(enabled)
      val overlay = enabled && preferences.value.floatingOverlayEnabled && _permissions.value.overlayGranted
      AssistantForegroundService.syncService(appContext, enabled = enabled, showOverlay = overlay)
    }
  }

  fun setFloatingOverlayEnabled(enabled: Boolean) {
    viewModelScope.launch {
      prefsRepository.setFloatingOverlayEnabled(enabled)
      val bgEnabled = preferences.value.backgroundServiceEnabled || enabled
      if (enabled && !preferences.value.backgroundServiceEnabled) {
        prefsRepository.setBackgroundServiceEnabled(true)
      }
      AssistantForegroundService.syncService(
        context = appContext,
        enabled = bgEnabled,
        showOverlay = enabled && _permissions.value.overlayGranted,
      )
    }
  }

  fun setWakePhraseEnabled(enabled: Boolean) {
    viewModelScope.launch { prefsRepository.setWakePhraseEnabled(enabled) }
  }

  fun updateWakePhrase(phrase: String) {
    viewModelScope.launch {
      prefsRepository.updateWakePhrase(phrase)
      _statusBanner.value = "Wake phrase updated: \"${phrase.trim().ifBlank { "Hey AMY" }}\""
    }
  }

  private fun readInstalledVersionCode(): Long {
    return runCatching {
      val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
      PackageInfoCompat.getLongVersionCode(info)
    }.getOrDefault(1L)
  }

  fun dismissUpdateSheet() {
    val current = _appUpdateState.value
    if (current is AppUpdateUiState.Updating) return
    val sheet =
      when (current) {
        is AppUpdateUiState.UpdateAvailable -> current.sheet
        is AppUpdateUiState.ReadyToInstall -> current.sheet
        else -> null
      }
    _appUpdateState.value = AppUpdateUiState.Idle
    if (sheet != null) {
      viewModelScope.launch {
        sheet.latestCommit?.sha?.let { sha ->
          if (sha.isNotBlank()) prefsRepository.saveSeenCommitSha(sha)
        }
      }
    }
  }

  fun saveGithubRepoSlug(rawInput: String, onResult: (Boolean, String) -> Unit) {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) {
      viewModelScope.launch {
        prefsRepository.setGithubRepoSlug("")
        onResult(true, "Reset to default GitHub repository.")
      }
      return
    }
    val normalized = FeatureUpdateManager.normalizeGithubRepoSlug(trimmed)
    if (normalized == null) {
      onResult(false, "Enter a valid GitHub repo like username/repo or https://github.com/username/repo.")
      return
    }
    viewModelScope.launch {
      prefsRepository.setGithubRepoSlug(normalized)
      onResult(true, "Connected to github.com/$normalized.")
      checkForUpdates()
    }
  }

  private fun evaluateRemoteUpdate(
    prefs: AssistantPreferences,
    checked: com.example.data.UpdateCheckResult,
    existingTriggers: Set<String>,
    installedApkSha256: String,
  ): AvailableUpdateSummary? {
    val pack = checked.packOutcome
    val currentPackVersion = prefs.featurePackVersion
    val pendingRoutines =
      pack.newRoutines.filter { it.triggerPhrase.lowercase() !in existingTriggers }
    val hasPackUpdate = pack.version > currentPackVersion || pendingRoutines.isNotEmpty()

    val release = checked.latestRelease
    val hasApkAsset = release != null && release.apkDownloadUrl.startsWith("https://")
    val installedCode = readInstalledVersionCode()
    val installedName = BuildConfig.VERSION_NAME
    val releaseCode =
      release?.let {
        FeatureUpdateManager.extractBuildVersionCode(it.tagName, it.apkAssetName)
      }
    val releaseDisplayVer =
      release?.let { FeatureUpdateManager.formatReleaseDisplayVersion(it.tagName, it.title) }
    val isNewerRelease =
      if (release == null || !hasApkAsset) {
        false
      } else if (releaseCode != null) {
        releaseCode > installedCode
      } else if (releaseDisplayVer != null &&
        FeatureUpdateManager.parseSemanticVersionTuple(releaseDisplayVer) != null
      ) {
        FeatureUpdateManager.isVersionNewer(releaseDisplayVer, installedName) ||
          (release.tagName != prefs.lastSeenReleaseTag && releaseDisplayVer != installedName)
      } else {
        release.tagName != prefs.lastSeenReleaseTag
      }

    val commit = checked.latestCommit
    val build = checked.latestBuild
    val hasPendingBuild =
      !isNewerRelease &&
        build != null &&
        (build.status == "in_progress" || build.status == "queued")

    if (!isNewerRelease && !hasPackUpdate && !hasPendingBuild) {
      return null
    }

    val isDeltaUpdate =
      isNewerRelease &&
        release != null &&
        release.patchDownloadUrl.startsWith("https://") &&
        release.patchSizeBytes > 0L &&
        release.patchBaseSha256.isNotBlank() &&
        installedApkSha256.isNotBlank() &&
        release.patchBaseSha256.equals(installedApkSha256, ignoreCase = true)

    val currentLabel =
      when {
        isNewerRelease -> installedName
        hasPackUpdate -> "Pack v$currentPackVersion"
        else -> installedName
      }
    val targetLabel =
      when {
        isNewerRelease -> releaseDisplayVer ?: release!!.tagName
        hasPackUpdate -> "Pack v${pack.version}"
        build != null -> "1.0.${build.runNumber}"
        else -> commit?.shortSha ?: "Latest"
      }
    val fullApkBytes = if (isNewerRelease) release?.apkSizeBytes ?: 0L else 0L
    val deltaBytes = if (isDeltaUpdate) release.patchSizeBytes else 0L
    val sizeLabel =
      when {
        isDeltaUpdate && fullApkBytes > 0L ->
          "Delta %.1f MB (full %.1f MB)".format(deltaBytes / (1024f * 1024f), fullApkBytes / (1024f * 1024f))
        isDeltaUpdate ->
          "Delta %.1f MB".format(deltaBytes / (1024f * 1024f))
        isNewerRelease && fullApkBytes > 0L ->
          "%.1f MB".format(fullApkBytes / (1024f * 1024f))
        hasPackUpdate -> "Feature Pack v${pack.version}"
        else -> ""
      }
    val bullets =
      FeatureUpdateManager.buildChangelogBullets(
        release = if (isNewerRelease) release else null,
        pack = pack,
        hasPackUpdate = hasPackUpdate,
        commit = commit,
        build = build,
      )
    val sheet =
      UpdateSheetData(
        currentVersionLabel = currentLabel,
        targetVersionLabel = targetLabel,
        changelogBullets = bullets,
        sizeLabel = sizeLabel,
        packUpdate = pack,
        hasPackUpdate = hasPackUpdate,
        latestRelease = if (isNewerRelease) release else null,
        latestCommit = commit,
        latestBuild = build,
        repoSlug = prefs.githubRepoSlug,
        isDeltaUpdate = isDeltaUpdate,
        deltaDownloadBytes = deltaBytes,
        fullApkSizeBytes = fullApkBytes,
      )
    return AvailableUpdateSummary(
      sheet = sheet,
      buildInProgress = hasPendingBuild,
      buildRunNumber = build?.runNumber ?: 0,
    )
  }

  private fun schedulePendingBuildPoll() {
    if (updatePollingJob?.isActive == true) return
    updatePollingJob =
      viewModelScope.launch {
        repeat(8) {
          delay(18_000L)
          val prefs = prefsRepository.preferences.first()
          val outcome =
            FeatureUpdateManager.checkForUpdates(
              manifestUrl = prefs.remoteManifestUrl,
              githubRepoSlug = prefs.githubRepoSlug,
            )
          if (outcome.isSuccess) {
            val existingTriggers =
              repository.observeRoutines().first().map { it.triggerPhrase.lowercase() }.toSet()
            val installedSha = ApkUpdateManager.getInstalledApkSha256(appContext)
            val summary = evaluateRemoteUpdate(prefs, outcome.getOrThrow(), existingTriggers, installedSha)
            _availableUpdateSummary.value = summary
            if (summary != null && !summary.buildInProgress) {
              _statusBanner.value = "New AMY AI update v${summary.sheet.targetVersionLabel} is ready in Settings."
              return@launch
            }
            if (summary == null || !summary.buildInProgress) {
              return@launch
            }
          }
        }
      }
  }

  fun autoCheckForUpdatesIfNeeded(force: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!force && now - lastAutoUpdateCheckMs < 10 * 60_000L) return
    lastAutoUpdateCheckMs = now
    viewModelScope.launch {
      val prefs = prefsRepository.preferences.first()
      val outcome =
        FeatureUpdateManager.checkForUpdates(
          manifestUrl = prefs.remoteManifestUrl,
          githubRepoSlug = prefs.githubRepoSlug,
        )
      if (outcome.isSuccess) {
        val existingTriggers =
          repository.observeRoutines().first().map { it.triggerPhrase.lowercase() }.toSet()
        val installedSha = ApkUpdateManager.getInstalledApkSha256(appContext)
        val summary = evaluateRemoteUpdate(prefs, outcome.getOrThrow(), existingTriggers, installedSha)
        _availableUpdateSummary.value = summary
        if (summary != null && summary.buildInProgress) {
          schedulePendingBuildPoll()
        }
      }
    }
  }

  fun openAvailableUpdateSheet() {
    val summary = _availableUpdateSummary.value
    if (summary != null && !summary.buildInProgress) {
      _appUpdateState.value = AppUpdateUiState.UpdateAvailable(summary.sheet)
    } else {
      checkForUpdates()
    }
  }

  fun checkForUpdates() {
    val currentState = _appUpdateState.value
    if (currentState is AppUpdateUiState.Checking || currentState is AppUpdateUiState.Updating) return

    viewModelScope.launch {
      _appUpdateState.value = AppUpdateUiState.Checking
      lastAutoUpdateCheckMs = System.currentTimeMillis()
      val prefs = prefsRepository.preferences.first()
      val outcome =
        FeatureUpdateManager.checkForUpdates(
          manifestUrl = prefs.remoteManifestUrl,
          githubRepoSlug = prefs.githubRepoSlug,
        )
      if (outcome.isSuccess) {
        val checked = outcome.getOrThrow()
        val existingTriggers =
          repository.observeRoutines().first().map { it.triggerPhrase.lowercase() }.toSet()
        val installedSha = ApkUpdateManager.getInstalledApkSha256(appContext)
        val summary = evaluateRemoteUpdate(prefs, checked, existingTriggers, installedSha)
        _availableUpdateSummary.value = summary

        if (summary != null && !summary.buildInProgress) {
          _appUpdateState.value = AppUpdateUiState.UpdateAvailable(summary.sheet)
        } else if (summary != null && summary.buildInProgress) {
          schedulePendingBuildPoll()
          _appUpdateState.value =
            AppUpdateUiState.UpToDate(
              message = "Build #${summary.buildRunNumber} is currently compiling on GitHub Actions. Check again in a moment to download inside AMY AI.",
              justInstalled = false,
            )
        } else {
          delay(280L)
          _appUpdateState.value =
            AppUpdateUiState.UpToDate(
              message = "You are on the latest version (v${BuildConfig.VERSION_NAME} · Pack v${prefs.featurePackVersion}).",
              justInstalled = false,
            )
        }
      } else {
        _appUpdateState.value =
          AppUpdateUiState.Error(
            outcome.exceptionOrNull()?.localizedMessage ?: "Unable to check for updates right now.",
          )
      }
    }
  }

  fun cancelApkDownload() {
    apkDownloadJob?.cancel()
    apkDownloadJob = null
    val current = _appUpdateState.value
    if (current is AppUpdateUiState.Updating) {
      _appUpdateState.value = AppUpdateUiState.UpdateAvailable(current.sheet)
    }
  }

  fun startUpdateSheetInstall() {
    val sheet =
      when (val current = _appUpdateState.value) {
        is AppUpdateUiState.UpdateAvailable -> current.sheet
        else -> _availableUpdateSummary.value?.takeIf { !it.buildInProgress }?.sheet
      } ?: return
    apkDownloadJob?.cancel()
    apkDownloadJob =
      viewModelScope.launch {
        try {
          val prefs = prefsRepository.preferences.first()
          val pack = sheet.packUpdate
          if (sheet.hasPackUpdate && pack != null) {
            val existingTriggers = repository.observeRoutines().first().map { it.triggerPhrase.lowercase() }.toSet()
            val pendingRoutines =
              pack.newRoutines.filter { it.triggerPhrase.lowercase() !in existingTriggers }
            pendingRoutines.forEach { routine ->
              repository.addRoutine(
                name = routine.name,
                triggerPhrase = routine.triggerPhrase,
                stepsSummary = routine.stepsSummary,
                commandType = routine.commandType,
                targetValue = routine.targetValue,
              )
            }
            prefsRepository.updateFeaturePack(prefs.remoteManifestUrl, pack.version, pack.releaseNotes)
            _statusBanner.value = "Updated to Pack v${pack.version}"
          }

          val apkUrl = sheet.latestRelease?.apkDownloadUrl.orEmpty()
          if (apkUrl.startsWith("https://")) {
            val release = sheet.latestRelease!!
            val targetFileName = release.apkAssetName.ifBlank { "amy-ai-${release.tagName}.apk" }
            var downloadedFile: java.io.File? = null

            if (sheet.isDeltaUpdate && release.patchDownloadUrl.startsWith("https://")) {
              var patchFile: java.io.File? = null
              try {
                _appUpdateState.value =
                  AppUpdateUiState.Updating(
                    sheet = sheet,
                    progress = 0,
                    downloadedBytes = 0L,
                    totalBytes = release.patchSizeBytes,
                    statusLabel = "Downloading delta patch...",
                  )
                patchFile =
                  ApkUpdateManager.downloadApk(
                    context = appContext,
                    apkUrl = release.patchDownloadUrl,
                    fileName = release.patchAssetName.ifBlank { "amy-ai-${release.tagName}.amypatch" },
                    expectedSizeBytes = release.patchSizeBytes,
                  ) { downloaded, total, pct ->
                    _appUpdateState.value =
                      AppUpdateUiState.Updating(
                        sheet = sheet,
                        progress = pct,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        statusLabel = "Downloading delta patch...",
                      )
                  }
                val patchHashOk = ApkUpdateManager.verifyFileSha256(patchFile, release.patchSha256)
                require(patchHashOk) { "Delta patch checksum mismatch." }

                _appUpdateState.value =
                  AppUpdateUiState.Updating(
                    sheet = sheet,
                    progress = 0,
                    downloadedBytes = patchFile.length(),
                    totalBytes = patchFile.length(),
                    statusLabel = "Applying delta patch...",
                  )
                val downloadedPatch = patchFile
                downloadedFile =
                  ApkUpdateManager.applyDeltaPatch(
                    context = appContext,
                    patchFile = downloadedPatch,
                    outputApkName = targetFileName,
                    expectedBaseSha256 = release.patchBaseSha256,
                    expectedTargetSha256 = release.apkSha256,
                  ) { patchPct ->
                    _appUpdateState.value =
                      AppUpdateUiState.Updating(
                        sheet = sheet,
                        progress = patchPct,
                        downloadedBytes = downloadedPatch.length(),
                        totalBytes = downloadedPatch.length(),
                        statusLabel = "Building updated APK from delta...",
                      )
                  }
                patchFile.delete()
              } catch (e: CancellationException) {
                patchFile?.delete()
                throw e
              } catch (deltaErr: Throwable) {
                patchFile?.delete()
                downloadedFile?.delete()
                downloadedFile = null
                Log.w(TAG, "Delta patch failed, falling back to full APK: ${deltaErr.message}")
              }
            }

            if (downloadedFile == null) {
              _appUpdateState.value =
                AppUpdateUiState.Updating(
                  sheet = sheet,
                  progress = 0,
                  downloadedBytes = 0L,
                  totalBytes = release.apkSizeBytes,
                  statusLabel = "Downloading update...",
                )
              downloadedFile =
                ApkUpdateManager.downloadApk(
                  context = appContext,
                  apkUrl = apkUrl,
                  fileName = targetFileName,
                  expectedSizeBytes = release.apkSizeBytes,
                ) { downloaded, total, pct ->
                  _appUpdateState.value =
                    AppUpdateUiState.Updating(
                      sheet = sheet,
                      progress = pct,
                      downloadedBytes = downloaded,
                      totalBytes = total,
                      statusLabel = "Downloading update...",
                    )
                }
            }

            _appUpdateState.value =
              AppUpdateUiState.Updating(
                sheet = sheet,
                progress = 100,
                downloadedBytes = downloadedFile.length(),
                totalBytes = downloadedFile.length(),
                statusLabel = "Verifying package...",
              )
            val verification = ApkUpdateManager.verifyApk(appContext, downloadedFile, release.apkSha256)
            if (!verification.valid) {
              downloadedFile.delete()
              _appUpdateState.value = AppUpdateUiState.Error(verification.statusMessage)
              return@launch
            }
            lastVerifiedApkForRecovery = verification
            val conflictDetected = !verification.signingMatch
            val savedPath =
              if (conflictDetected) {
                ApkUpdateManager.saveApkToPublicDownloads(
                  context = appContext,
                  apkFile = downloadedFile,
                  versionName = verification.versionName,
                )
              } else {
                null
              }
            _appUpdateState.value =
              AppUpdateUiState.ReadyToInstall(
                sheet = sheet,
                verification = verification,
                installerMessage = verification.statusMessage,
                hasSignatureConflict = conflictDetected,
                savedDownloadsPath = savedPath,
              )
          } else if (sheet.hasPackUpdate && pack != null) {
            _availableUpdateSummary.value = null
            _appUpdateState.value =
              AppUpdateUiState.UpToDate(
                message = "Updated to Pack v${pack.version}.",
                justInstalled = true,
              )
          } else {
            _appUpdateState.value =
              AppUpdateUiState.Error("No downloadable APK asset found on this GitHub release yet.")
          }
        } catch (e: CancellationException) {
          throw e
        } catch (t: Throwable) {
          Log.w(TAG, "Update download failed: ${t.message}")
          _appUpdateState.value =
            AppUpdateUiState.Error(t.localizedMessage ?: "Failed to download APK update.")
        }
      }
  }

  fun installDownloadedUpdate() {
    val current = _appUpdateState.value as? AppUpdateUiState.ReadyToInstall ?: return
    val verification = current.verification ?: return
    viewModelScope.launch {
      when (val launch = ApkUpdateManager.installVerifiedApk(appContext, verification.file)) {
        is ApkInstallLaunchResult.NeedsUnknownSourcesPermission -> {
          awaitingUnknownAppsPermission = true
          _appUpdateState.value =
            current.copy(
              needsUnknownSourcesPermission = true,
              installerMessage = "Allow installation permission in Settings to complete the update.",
            )
          Toast
            .makeText(
              appContext,
              "Allow installation permission in Settings to complete the update",
              Toast.LENGTH_LONG,
            )
            .show()
          ApkUpdateManager.openUnknownAppSourcesSettings(appContext)
        }
        is ApkInstallLaunchResult.InstallerLaunched -> {
          awaitingUnknownAppsPermission = false
          current.sheet.latestRelease?.tagName?.let { tag ->
            if (tag.isNotBlank()) prefsRepository.saveSeenReleaseTag(tag)
          }
          current.sheet.latestCommit?.sha?.let { sha ->
            if (sha.isNotBlank()) prefsRepository.saveSeenCommitSha(sha)
          }
          _appUpdateState.value =
            current.copy(
              needsUnknownSourcesPermission = false,
              installerMessage = "Starting Android installer for v${verification.versionName}…",
            )
        }
        is ApkInstallLaunchResult.Error -> {
          val conflict =
            current.hasSignatureConflict || ApkUpdateManager.isSignatureConflictMessage(launch.message)
          _appUpdateState.value =
            current.copy(
              installerMessage = launch.message,
              hasSignatureConflict = conflict,
            )
          if (conflict) {
            backupRecoveryApkToDownloadsIfNeeded()
          }
        }
      }
    }
  }

  private fun backupRecoveryApkToDownloadsIfNeeded() {
    viewModelScope.launch {
      saveRecoveryApkToDownloadsSuspend()
    }
  }

  private suspend fun saveRecoveryApkToDownloadsSuspend(): String? {
    val current = _appUpdateState.value
    val existingSaved =
      when (current) {
        is AppUpdateUiState.ReadyToInstall -> current.savedDownloadsPath
        is AppUpdateUiState.Error -> current.savedDownloadsPath
        else -> null
      }
    if (!existingSaved.isNullOrBlank()) return existingSaved

    val verification =
      (current as? AppUpdateUiState.ReadyToInstall)?.verification ?: lastVerifiedApkForRecovery
        ?: return null
    val saved =
      ApkUpdateManager.saveApkToPublicDownloads(
        context = appContext,
        apkFile = verification.file,
        versionName = verification.versionName,
      ) ?: return null

    when (val nowState = _appUpdateState.value) {
      is AppUpdateUiState.ReadyToInstall -> {
        _appUpdateState.value = nowState.copy(savedDownloadsPath = saved)
      }
      is AppUpdateUiState.Error -> {
        _appUpdateState.value = nowState.copy(savedDownloadsPath = saved)
      }
      else -> Unit
    }
    return saved
  }

  fun acknowledgePendingInstallConfirmation() {
    ApkInstallReceiver.acknowledgePendingConfirmation()
  }

  fun refreshUnknownSourcesPermissionOnResume() {
    if (!awaitingUnknownAppsPermission) return
    val current = _appUpdateState.value as? AppUpdateUiState.ReadyToInstall ?: return
    if (ApkUpdateManager.canInstallPackages(appContext)) {
      awaitingUnknownAppsPermission = false
      _appUpdateState.value =
        current.copy(
          needsUnknownSourcesPermission = false,
          installerMessage = "Permission enabled — tap Install New Version to update.",
        )
    }
  }

  fun openUnknownSourcesPermission() {
    awaitingUnknownAppsPermission = true
    ApkUpdateManager.openUnknownAppSourcesSettings(appContext)
  }

  fun uninstallOldAppForUpdate() {
    viewModelScope.launch {
      val savedPath = saveRecoveryApkToDownloadsSuspend()
      if (!savedPath.isNullOrBlank()) {
        Toast
          .makeText(
            appContext,
            "Update saved in $savedPath. After uninstalling, open Downloads and tap the APK to install.",
            Toast.LENGTH_LONG,
          )
          .show()
      }
      ApkUpdateManager.openUninstallAppPrompt(
        context = appContext,
        openDownloadsUnderneath = !savedPath.isNullOrBlank(),
      )
    }
  }

  fun openDownloadsForUpdate() {
    ApkUpdateManager.openDownloadsFolder(appContext)
  }

  fun openAppInfoForUpdate() {
    ApkUpdateManager.openAppInfoSettings(appContext)
  }

  fun openReleasePageForUpdate(url: String = "") {
    val target =
      url.ifBlank {
        val current = _appUpdateState.value
        when (current) {
          is AppUpdateUiState.ReadyToInstall -> current.sheet.latestRelease?.htmlUrl.orEmpty()
          is AppUpdateUiState.UpdateAvailable -> current.sheet.latestRelease?.htmlUrl.orEmpty()
          is AppUpdateUiState.Error -> current.releaseHtmlUrl
          else -> _availableUpdateSummary.value?.sheet?.latestRelease?.htmlUrl.orEmpty()
        }
      }
    ApkUpdateManager.openUrlInBrowser(appContext, target)
  }

  fun completeReadyInstall() {
    val current = _appUpdateState.value as? AppUpdateUiState.ReadyToInstall ?: return
    if (current.verification != null) {
      installDownloadedUpdate()
      return
    }
    _appUpdateState.value =
      AppUpdateUiState.UpToDate(
        message = "App updated to ${current.sheet.targetVersionLabel}.",
        justInstalled = true,
      )
  }

  fun completeOnboarding(startGreeting: Boolean = true) {
    sessionGreetingPlayed = false
    viewModelScope.launch {
      prefsRepository.setOnboardingCompleted(true)
      if (startGreeting) {
        triggerAutoStartGreetingIfNeeded()
      }
    }
  }

  fun reopenOnboarding() {
    viewModelScope.launch { prefsRepository.setOnboardingCompleted(false) }
  }

  override fun onCleared() {
    AssistantForegroundService.unregisterInteractionCallbacks()
    apkDownloadJob?.cancel()
    updatePollingJob?.cancel()
    voiceController.release()
    super.onCleared()
  }

  class Factory(private val application: Application) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return AssistantViewModel(application) as T
    }
  }
}
