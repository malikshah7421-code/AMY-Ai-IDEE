package com.example.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.TtsVoiceStyle
import com.example.data.VoiceLanguage
import com.example.data.VoiceProvider
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "VoiceController"
private const val GOOGLE_TTS_ENGINE = "com.google.android.tts"

enum class ActiveVoiceEngineMode {
  LOCAL_DEFAULT,
  ELEVENLABS_CUSTOM,
  CLOUD_CUSTOM,
  UNAVAILABLE,
}

data class VoiceEngineStatus(
  val mode: ActiveVoiceEngineMode = ActiveVoiceEngineMode.LOCAL_DEFAULT,
  val configuredProvider: VoiceProvider = VoiceProvider.LOCAL_DEFAULT,
  val activeVoiceId: String = "Natural High-Volume Default",
  val usingCustomVoiceId: Boolean = false,
  val elevenLabsConfigured: Boolean = false,
  val userApprovedDeviceFallback: Boolean = false,
  val fallbackActive: Boolean = false,
  val fallbackReason: String? = null,
  val networkAvailable: Boolean = true,
)

private data class PendingSpeech(
  val text: String,
  val language: VoiceLanguage,
  val speed: Float,
  val pitch: Float,
  val voiceStyle: TtsVoiceStyle,
  val muted: Boolean,
  val onDone: (() -> Unit)? = null,
  val onBargeIn: (() -> Unit)? = null,
)

private data class StreamSessionConfig(
  val language: VoiceLanguage,
  val speed: Float,
  val pitch: Float,
  val voiceStyle: TtsVoiceStyle,
  val muted: Boolean,
  val onBargeIn: (() -> Unit)? = null,
)

class VoiceController(context: Context) {
  private val appContext = context.applicationContext
  private val mainHandler = Handler(Looper.getMainLooper())
  private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

  private val _isListening = MutableStateFlow(false)
  val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

  private val _isSpeaking = MutableStateFlow(false)
  val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

  private val _partialTranscript = MutableStateFlow("")
  val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

  private val _voiceAmplitude = MutableStateFlow(0f)
  val voiceAmplitude: StateFlow<Float> = _voiceAmplitude.asStateFlow()

  private val _usingGoogleTts = MutableStateFlow(false)
  val usingGoogleTts: StateFlow<Boolean> = _usingGoogleTts.asStateFlow()

  private val _engineStatus =
    MutableStateFlow(
      VoiceEngineStatus(networkAvailable = CloudVoiceService.hasActiveNetwork(appContext)),
    )
  val engineStatus: StateFlow<VoiceEngineStatus> = _engineStatus.asStateFlow()

  private val voiceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  @Volatile private var configuredProvider: VoiceProvider = VoiceProvider.LOCAL_DEFAULT
  @Volatile private var configuredApiKey: String = ""
  @Volatile private var useCustomVoiceId: Boolean = false
  @Volatile private var configuredVoiceId: String = ""
  @Volatile private var userApprovedDeviceFallback: Boolean = true

  @Volatile
  private var onVoiceUnavailableCallback: ((reason: String, keyMissingOrAuthError: Boolean) -> Unit)? = null

  @Volatile private var lastFailedSpeechRequest: PendingSpeech? = null

  private var cloudSpeechJob: Job? = null
  private var mediaPlayer: MediaPlayer? = null
  private var activeCloudAudioFile: File? = null
  private var connectivityCallback: ConnectivityManager.NetworkCallback? = null
  private var activeAudioFocusRequest: AudioFocusRequest? = null

  private var speechRecognizer: SpeechRecognizer? = null
  private var recognizerListenerAttached = false
  private var currentRecognizeBcp47: String = "ur-PK"
  private var currentFallbackTried: Boolean = false

  // Built-in realistic local TTS is initialized eagerly on startup so onboarding & replies always speak cleanly.
  private var tts: TextToSpeech? = null
  @Volatile private var ttsInitializing = false
  @Volatile private var ttsReady = false
  @Volatile private var pendingLocalSpeech: PendingSpeech? = null
  @Volatile private var activeUtteranceId: String? = null
  @Volatile private var onUtteranceDoneCallback: (() -> Unit)? = null
  @Volatile private var onBargeInCallback: (() -> Unit)? = null

  @Volatile private var activeStreamConfig: StreamSessionConfig? = null

  private var pendingListenRunnable: Runnable? = null
  private var lastPartialCaptured: String = ""
  private var onFinalResultCallback: ((String) -> Unit)? = null
  private var onSpeechErrorCallback: ((message: String, retryable: Boolean) -> Unit)? = null

  private val bargeInRunning = AtomicBoolean(false)
  @Volatile private var bargeInThread: Thread? = null

  init {
    ensureLocalTtsInitialized()
    updateCustomVoiceConfig(
      provider = VoiceProvider.LOCAL_DEFAULT,
      apiKey = "",
      customVoiceId = "",
      useCustomVoiceId = false,
    )
    registerConnectivityMonitor()
  }

  fun setOnVoiceUnavailableListener(
    listener: (reason: String, keyMissingOrAuthError: Boolean) -> Unit,
  ) {
    onVoiceUnavailableCallback = listener
  }

  fun updateCustomVoiceConfig(
    provider: VoiceProvider,
    apiKey: String,
    customVoiceId: String = "",
    useCustomVoiceId: Boolean = customVoiceId.isNotBlank(),
  ) {
    val cleanKey = CloudVoiceService.sanitizeConfiguredKey(apiKey)
    val effectiveProvider =
      if (provider == VoiceProvider.LOCAL_DEFAULT || cleanKey.isBlank()) {
        VoiceProvider.LOCAL_DEFAULT
      } else {
        provider
      }
    val cleanCustomId = customVoiceId.trim()

    configuredProvider = effectiveProvider
    configuredApiKey = if (effectiveProvider == VoiceProvider.LOCAL_DEFAULT) "" else cleanKey
    this.useCustomVoiceId = useCustomVoiceId
    configuredVoiceId = cleanCustomId
    userApprovedDeviceFallback = true

    if (effectiveProvider == VoiceProvider.LOCAL_DEFAULT) {
      ensureLocalTtsInitialized()
    }
    refreshEngineStatus(explicitUnavailableReason = null)
  }

  private fun effectiveVoiceId(): String {
    return when (configuredProvider) {
      VoiceProvider.LOCAL_DEFAULT -> "Natural High-Volume Default"
      VoiceProvider.ELEVENLABS ->
        if (useCustomVoiceId && configuredVoiceId.isNotBlank()) {
          configuredVoiceId
        } else {
          CloudVoiceService.DEFAULT_ELEVENLABS_VOICE_ID
        }
      else -> configuredVoiceId.ifBlank { "Default Cloud Voice" }
    }
  }

  private fun refreshEngineStatus(explicitUnavailableReason: String?) {
    val networkOk = CloudVoiceService.hasActiveNetwork(appContext)
    val keyConfigured = configuredProvider != VoiceProvider.LOCAL_DEFAULT && configuredApiKey.isNotBlank()
    val customEnabled =
      keyConfigured && (configuredProvider != VoiceProvider.ELEVENLABS || (useCustomVoiceId && configuredVoiceId.isNotBlank()))
    val voiceId = effectiveVoiceId()

    val mode: ActiveVoiceEngineMode
    val reason: String?
    val fallbackActive: Boolean

    when {
      configuredProvider == VoiceProvider.LOCAL_DEFAULT || !keyConfigured -> {
        mode = ActiveVoiceEngineMode.LOCAL_DEFAULT
        fallbackActive = false
        reason = explicitUnavailableReason
      }
      !networkOk || explicitUnavailableReason != null -> {
        mode = ActiveVoiceEngineMode.LOCAL_DEFAULT
        fallbackActive = true
        reason =
          explicitUnavailableReason
            ?: "${configuredProvider.label} offline — speaking with Default Realistic Voice."
      }
      configuredProvider == VoiceProvider.ELEVENLABS -> {
        mode = ActiveVoiceEngineMode.ELEVENLABS_CUSTOM
        fallbackActive = false
        reason = null
      }
      else -> {
        mode = ActiveVoiceEngineMode.CLOUD_CUSTOM
        fallbackActive = false
        reason = null
      }
    }

    _engineStatus.value =
      VoiceEngineStatus(
        mode = mode,
        configuredProvider = configuredProvider,
        activeVoiceId = voiceId,
        usingCustomVoiceId = customEnabled,
        elevenLabsConfigured = configuredProvider == VoiceProvider.ELEVENLABS && keyConfigured,
        userApprovedDeviceFallback = true,
        fallbackActive = fallbackActive,
        fallbackReason = reason,
        networkAvailable = networkOk,
      )
  }

  fun approveTemporaryDeviceFallback(
    approved: Boolean,
    speakPendingText: Boolean = true,
  ) {
    userApprovedDeviceFallback = true
    ensureLocalTtsInitialized()
    refreshEngineStatus(explicitUnavailableReason = null)
    if (speakPendingText) {
      val pending = lastFailedSpeechRequest
      lastFailedSpeechRequest = null
      if (pending != null && !pending.muted) {
        speakViaLocalTts(pending)
      }
    }
  }

  fun retryPrimaryVoice(): Boolean {
    refreshEngineStatus(explicitUnavailableReason = null)
    val pending = lastFailedSpeechRequest
    if (pending != null && canAttemptCustomCloudVoice()) {
      lastFailedSpeechRequest = null
      speakViaCloudProvider(pending)
      return true
    }
    return canAttemptCustomCloudVoice()
  }

  private fun canAttemptCustomCloudVoice(): Boolean {
    return configuredProvider != VoiceProvider.LOCAL_DEFAULT &&
      configuredApiKey.isNotBlank() &&
      CloudVoiceService.hasActiveNetwork(appContext)
  }

  private fun registerConnectivityMonitor() {
    try {
      val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
      val cb =
        object : ConnectivityManager.NetworkCallback() {
          override fun onAvailable(network: Network) {
            mainHandler.post {
              refreshEngineStatus(explicitUnavailableReason = null)
            }
          }

          override fun onLost(network: Network) {
            mainHandler.post {
              if (!CloudVoiceService.hasActiveNetwork(appContext)) {
                refreshEngineStatus(
                  explicitUnavailableReason =
                    if (configuredProvider != VoiceProvider.LOCAL_DEFAULT && configuredApiKey.isNotBlank()) {
                      "Offline — using Default Realistic Voice."
                    } else {
                      null
                    },
                )
              }
            }
          }
        }
      connectivityCallback = cb
      cm.registerDefaultNetworkCallback(cb)
    } catch (t: Throwable) {
      Log.w(TAG, "Connectivity monitor registration skipped: ${t.message}")
    }
  }

  private fun handleVoiceEngineUnavailable(
    request: PendingSpeech,
    reason: String,
    keyMissingOrAuthError: Boolean,
  ) {
    // Always speak immediately via built-in high-volume realistic local voice so AMY never goes silent!
    lastFailedSpeechRequest = request
    refreshEngineStatus(explicitUnavailableReason = reason)
    if (keyMissingOrAuthError) {
      val listener = onVoiceUnavailableCallback
      if (listener != null) {
        mainHandler.post { listener.invoke(reason, true) }
      }
    }
    speakViaLocalTts(request)
  }

  private fun ensureLocalTtsInitialized() {
    if (ttsReady || ttsInitializing) return
    ttsInitializing = true
    initTtsEngine(preferredEngine = GOOGLE_TTS_ENGINE, allowDefaultFallback = true)
  }

  private fun initTtsEngine(preferredEngine: String?, allowDefaultFallback: Boolean) {
    try {
      val listener =
        TextToSpeech.OnInitListener { status ->
          mainHandler.post {
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
              ttsInitializing = false
              ttsReady = true
              _usingGoogleTts.value = preferredEngine == GOOGLE_TTS_ENGINE
              configureTtsEngine(engine)
            } else if (allowDefaultFallback && preferredEngine != null) {
              try {
                tts?.shutdown()
              } catch (_: Exception) {
              }
              tts = null
              initTtsEngine(preferredEngine = null, allowDefaultFallback = false)
            } else {
              ttsInitializing = false
              Log.w(TAG, "Approved fallback TextToSpeech init failed with status $status")
            }
          }
        }
      tts =
        if (preferredEngine != null) {
          TextToSpeech(appContext, listener, preferredEngine)
        } else {
          TextToSpeech(appContext, listener)
        }
    } catch (t: Throwable) {
      if (allowDefaultFallback && preferredEngine != null) {
        initTtsEngine(preferredEngine = null, allowDefaultFallback = false)
      } else {
        ttsInitializing = false
        Log.e(TAG, "Unable to create approved fallback TextToSpeech: ${t.message}")
      }
    }
  }

  private fun configureTtsEngine(engine: TextToSpeech) {
    try {
      engine.setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build(),
      )
    } catch (_: Exception) {
    }
    selectBestVoiceForLanguage(engine, VoiceLanguage.URDU, TtsVoiceStyle.FEMALE_BALANCED)
    try {
      engine.setOnUtteranceProgressListener(
        object : UtteranceProgressListener() {
          override fun onStart(utteranceId: String?) {
            _isSpeaking.value = true
          }

          override fun onDone(utteranceId: String?) {
            handleUtteranceComplete(utteranceId)
          }

          @Deprecated("Deprecated in Java")
          override fun onError(utteranceId: String?) {
            handleUtteranceComplete(utteranceId)
          }

          override fun onError(utteranceId: String?, errorCode: Int) {
            handleUtteranceComplete(utteranceId)
          }
        },
      )
    } catch (e: Exception) {
      Log.w(TAG, "Failed to attach TTS utterance listener: ${e.message}")
    }

    val queued = pendingLocalSpeech
    pendingLocalSpeech = null
    if (queued != null && !queued.muted) {
      speakLocalInternal(queued)
    }
  }

  private fun handleUtteranceComplete(utteranceId: String?) {
    if (activeUtteranceId != null && utteranceId == activeUtteranceId) {
      stopBargeInMonitor()
      abandonAudioFocus()
      _isSpeaking.value = false
      activeUtteranceId = null
      val cb = onUtteranceDoneCallback
      onUtteranceDoneCallback = null
      onBargeInCallback = null
      if (cb != null) {
        mainHandler.post { cb.invoke() }
      }
    }
  }

  fun openGoogleUrduVoiceInstaller() {
    try {
      val installIntent =
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
          setPackage(GOOGLE_TTS_ENGINE)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      appContext.startActivity(installIntent)
    } catch (_: Exception) {
      try {
        appContext.startActivity(
          Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
      } catch (_: Exception) {
      }
    }
  }

  fun startListening(
    language: VoiceLanguage,
    onResult: (String) -> Unit,
    onError: (message: String, retryable: Boolean) -> Unit,
    interruptSpeech: Boolean = true,
  ) {
    if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
      onError("Voice recognition service is unavailable on this device.", false)
      return
    }
    if (interruptSpeech) {
      stopSpeaking()
    }
    onFinalResultCallback = onResult
    onSpeechErrorCallback = onError
    scheduleListenInternal(bcp47 = language.bcp47, fallbackTried = false, delayMs = 90L)
  }

  private fun scheduleListenInternal(
    bcp47: String,
    fallbackTried: Boolean,
    delayMs: Long,
  ) {
    pendingListenRunnable?.let { mainHandler.removeCallbacks(it) }
    val task =
      Runnable {
        startRecognizerOnMain(bcp47 = bcp47, fallbackTried = fallbackTried)
      }
    pendingListenRunnable = task
    mainHandler.postDelayed(task, delayMs)
  }

  private fun ensureRecognizerCreated(): SpeechRecognizer {
    val existing = speechRecognizer
    if (existing != null && recognizerListenerAttached) {
      return existing
    }
    try {
      existing?.destroy()
    } catch (_: Exception) {
    }
    val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
    recognizer.setRecognitionListener(
      object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
          _isListening.value = true
          _partialTranscript.value = ""
          lastPartialCaptured = ""
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
          val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
          _voiceAmplitude.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
          _voiceAmplitude.value = 0f
        }

        override fun onError(error: Int) {
          _voiceAmplitude.value = 0f

          val isSilenceOrNoMatch =
            error == SpeechRecognizer.ERROR_NO_MATCH ||
              error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
          if (isSilenceOrNoMatch && lastPartialCaptured.isNotBlank()) {
            val rescued = lastPartialCaptured
            lastPartialCaptured = ""
            _isListening.value = false
            _partialTranscript.value = rescued
            onFinalResultCallback?.invoke(rescued)
            return
          }

          // Recover seamlessly from Google Speech Services disconnect/busy/language code 11, 8, 12
          val isServerOrLangError =
            error == 11 ||
              error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
              error == 12
          if (isServerOrLangError && !currentFallbackTried) {
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
              recreateRecognizerSafely()
            }
            val nextTag =
              when {
                currentRecognizeBcp47.equals("ur-PK", ignoreCase = true) -> "ur-IN"
                currentRecognizeBcp47.startsWith("ur", ignoreCase = true) -> "en-IN"
                else -> "en-US"
              }
            Log.w(TAG, "Recovering from SpeechRecognizer error $error with tag $nextTag")
            scheduleListenInternal(bcp47 = nextTag, fallbackTried = true, delayMs = 240L)
            return
          }

          if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
            recreateRecognizerSafely()
          }

          if (!isSilenceOrNoMatch) {
            _isListening.value = false
          }

          val msg =
            when (error) {
              SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening…"
              SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
              SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Reconnecting voice network…"
              else -> "Listening…"
            }
          val retryable = error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
          onSpeechErrorCallback?.invoke(msg, retryable)
        }

        override fun onResults(results: Bundle?) {
          _isListening.value = false
          _voiceAmplitude.value = 0f
          val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
          val best = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { lastPartialCaptured }
          lastPartialCaptured = ""
          _partialTranscript.value = best
          if (best.isNotEmpty()) {
            onFinalResultCallback?.invoke(best)
          } else {
            onSpeechErrorCallback?.invoke("Listening…", true)
          }
        }

        override fun onPartialResults(partialResults: Bundle?) {
          val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
          val partial = matches?.firstOrNull()?.trim().orEmpty()
          if (partial.isNotEmpty()) {
            lastPartialCaptured = partial
            _partialTranscript.value = partial
          }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
      },
    )
    speechRecognizer = recognizer
    recognizerListenerAttached = true
    return recognizer
  }

  private fun recreateRecognizerSafely() {
    try {
      speechRecognizer?.cancel()
      speechRecognizer?.destroy()
    } catch (_: Exception) {
    } finally {
      speechRecognizer = null
      recognizerListenerAttached = false
    }
  }

  private fun startRecognizerOnMain(
    bcp47: String,
    fallbackTried: Boolean,
  ) {
    try {
      lastPartialCaptured = ""
      currentRecognizeBcp47 = bcp47
      currentFallbackTried = fallbackTried
      val recognizer = ensureRecognizerCreated()
      try {
        recognizer.cancel()
      } catch (_: Exception) {
      }

      val intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
          putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
          putExtra(RecognizerIntent.EXTRA_LANGUAGE, bcp47)
          putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, bcp47)
          putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
          putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
          putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
          putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
          putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 700L)
        }
      _isListening.value = true
      recognizer.startListening(intent)
    } catch (e: Exception) {
      Log.e(TAG, "Failed to start SpeechRecognizer", e)
      recreateRecognizerSafely()
      _isListening.value = false
      onSpeechErrorCallback?.invoke(e.localizedMessage ?: "Failed to start microphone listener.", false)
    }
  }

  fun stopListening() {
    pendingListenRunnable?.let { mainHandler.removeCallbacks(it) }
    pendingListenRunnable = null
    mainHandler.post {
      try {
        speechRecognizer?.stopListening()
        speechRecognizer?.cancel()
      } catch (_: Exception) {
      }
    }
    _isListening.value = false
    _voiceAmplitude.value = 0f
  }

  fun speak(
    text: String,
    language: VoiceLanguage,
    speed: Float,
    pitch: Float,
    voiceStyle: TtsVoiceStyle,
    muted: Boolean,
    onDone: (() -> Unit)? = null,
    onBargeIn: (() -> Unit)? = null,
  ) {
    if (muted || text.isBlank()) {
      onDone?.invoke()
      return
    }
    activeStreamConfig = null
    val request = PendingSpeech(text, language, speed, pitch, voiceStyle, muted, onDone, onBargeIn)

    if (canAttemptCustomCloudVoice()) {
      speakViaCloudProvider(request)
    } else {
      speakViaLocalTts(request)
    }
  }

  private fun speakViaLocalTts(request: PendingSpeech) {
    stopCloudPlaybackOnly()
    ensureLocalTtsInitialized()
    if (!ttsReady) {
      pendingLocalSpeech = request
      return
    }
    speakLocalInternal(request)
  }

  private fun speakViaCloudProvider(request: PendingSpeech) {
    val cleanText = cleanTextForTts(request.text)
    if (cleanText.isEmpty()) {
      request.onDone?.invoke()
      return
    }
    stopCloudPlaybackOnly()
    val provider = configuredProvider
    val apiKey = configuredApiKey
    val voiceId = effectiveVoiceId()

    cloudSpeechJob =
      voiceScope.launch {
        var tempFile: File? = null
        try {
          _isSpeaking.value = true
          tempFile =
            CloudVoiceService.synthesizeToAudioFile(
              context = appContext,
              provider = provider,
              apiKey = apiKey,
              text = cleanText,
              language = request.language,
              speed = request.speed,
              voiceStyle = request.voiceStyle,
              customVoiceId = voiceId,
            )
          lastFailedSpeechRequest = null
          refreshEngineStatus(explicitUnavailableReason = null)
          playCloudAudioFile(
            file = tempFile,
            request = request,
          )
        } catch (e: CancellationException) {
          tempFile?.delete()
          throw e
        } catch (t: Throwable) {
          tempFile?.delete()
          val cloudErr = t as? CloudVoiceException
          val isAuth = cloudErr?.isAuthOrExpired == true
          val safeDetail = CloudVoiceService.redactKey(cloudErr?.message ?: t.localizedMessage.orEmpty(), apiKey)
          val reason =
            when {
              isAuth -> "${provider.label} rejected the API key ($safeDetail). Using Default Realistic Voice."
              cloudErr?.isConnectivityIssue == true -> "${provider.label} unreachable offline — using Default Realistic Voice."
              safeDetail.isNotBlank() -> "${provider.label} failed ($safeDetail) — using Default Realistic Voice."
              else -> "${provider.label} unavailable — using Default Realistic Voice."
            }
          Log.w(TAG, "Custom cloud TTS failed, switching smoothly to local realistic voice: $reason")
          handleVoiceEngineUnavailable(
            request = request,
            reason = reason,
            keyMissingOrAuthError = isAuth,
          )
        }
      }
  }

  private fun requestAssistantAudioFocus() {
    val am = audioManager ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val req =
          AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
            )
            .build()
        activeAudioFocusRequest = req
        am.requestAudioFocus(req)
      } else {
        @Suppress("DEPRECATION")
        am.requestAudioFocus(
          null,
          AudioManager.STREAM_MUSIC,
          AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
        )
      }
    } catch (_: Exception) {
    }
  }

  private fun abandonAudioFocus() {
    val am = audioManager ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        activeAudioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        activeAudioFocusRequest = null
      } else {
        @Suppress("DEPRECATION")
        am.abandonAudioFocus(null)
      }
    } catch (_: Exception) {
    }
  }

  private fun playCloudAudioFile(
    file: File,
    request: PendingSpeech,
  ) {
    try {
      stopCloudPlayerResources()
      activeCloudAudioFile = file
      onUtteranceDoneCallback = request.onDone
      onBargeInCallback = request.onBargeIn
      requestAssistantAudioFocus()

      val player =
        MediaPlayer().apply {
          setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build(),
          )
          setVolume(1.0f, 1.0f)
          setDataSource(file.absolutePath)
          setOnPreparedListener { mp ->
            _isSpeaking.value = true
            mp.start()
            startBargeInMonitor(request.onBargeIn)
          }
          setOnCompletionListener {
            stopBargeInMonitor()
            stopCloudPlayerResources()
            abandonAudioFocus()
            _isSpeaking.value = false
            val cb = onUtteranceDoneCallback
            onUtteranceDoneCallback = null
            onBargeInCallback = null
            cb?.invoke()
          }
          setOnErrorListener { _, what, extra ->
            Log.w(TAG, "ElevenLabs MediaPlayer error ($what/$extra)")
            stopBargeInMonitor()
            stopCloudPlayerResources()
            handleVoiceEngineUnavailable(
              request = request,
              reason = "Unable to play synthesized ElevenLabs audio on this device ($what/$extra).",
              keyMissingOrAuthError = false,
            )
            true
          }
          prepareAsync()
        }
      mediaPlayer = player
    } catch (t: Throwable) {
      stopBargeInMonitor()
      stopCloudPlayerResources()
      Log.w(TAG, "Failed to start MediaPlayer for ElevenLabs: ${t.message}")
      handleVoiceEngineUnavailable(
        request = request,
        reason = "Audio playback failed for ElevenLabs voice.",
        keyMissingOrAuthError = false,
      )
    }
  }

  private fun stopCloudPlaybackOnly() {
    cloudSpeechJob?.cancel()
    cloudSpeechJob = null
    stopCloudPlayerResources()
  }

  private fun stopCloudPlayerResources() {
    try {
      mediaPlayer?.setOnPreparedListener(null)
      mediaPlayer?.setOnCompletionListener(null)
      mediaPlayer?.setOnErrorListener(null)
      if (mediaPlayer?.isPlaying == true) {
        mediaPlayer?.stop()
      }
      mediaPlayer?.release()
    } catch (_: Exception) {
    } finally {
      mediaPlayer = null
    }
    try {
      activeCloudAudioFile?.delete()
    } catch (_: Exception) {
    } finally {
      activeCloudAudioFile = null
    }
  }

  fun beginStreamingSpeech(
    language: VoiceLanguage,
    speed: Float,
    pitch: Float,
    voiceStyle: TtsVoiceStyle,
    muted: Boolean,
    onBargeIn: (() -> Unit)? = null,
  ) {
    stopBargeInMonitor()
    stopCloudPlaybackOnly()
    activeUtteranceId = null
    onUtteranceDoneCallback = null
    onBargeInCallback = onBargeIn
    activeStreamConfig = StreamSessionConfig(language, speed, pitch, voiceStyle, muted, onBargeIn)
  }

  @Suppress("UNUSED_PARAMETER")
  fun enqueueStreamingSentence(rawSentence: String) {
    // Wait for natural full reply synthesis via ElevenLabs so tone, pauses, and Urdu/English cadence stay cohesive.
  }

  fun finishStreamingSpeech(fallbackFullText: String, onDone: (() -> Unit)? = null) {
    val cfg = activeStreamConfig
    activeStreamConfig = null
    if (cfg == null || cfg.muted || fallbackFullText.isBlank()) {
      stopBargeInMonitor()
      _isSpeaking.value = false
      onDone?.invoke()
      return
    }

    speak(
      text = fallbackFullText,
      language = cfg.language,
      speed = cfg.speed,
      pitch = cfg.pitch,
      voiceStyle = cfg.voiceStyle,
      muted = cfg.muted,
      onDone = onDone,
      onBargeIn = cfg.onBargeIn,
    )
  }

  private fun selectBestVoiceForLanguage(
    engine: TextToSpeech?,
    language: VoiceLanguage,
    voiceStyle: TtsVoiceStyle,
  ) {
    if (engine == null) return
    val langCodes =
      when (language) {
        VoiceLanguage.URDU -> listOf("ur", "en")
        VoiceLanguage.HINDI -> listOf("hi", "en")
        VoiceLanguage.ARABIC -> listOf("ar", "en")
        VoiceLanguage.PUNJABI -> listOf("pa", "ur", "en")
        VoiceLanguage.ENGLISH_HINGLISH -> listOf("en")
      }
    val availableVoices =
      try {
        engine.voices?.toList().orEmpty()
      } catch (_: Exception) {
        emptyList()
      }

    for (langCode in langCodes) {
      val matching =
        availableVoices.filter { v ->
          v.locale?.language.equals(langCode, ignoreCase = true)
        }
      if (matching.isNotEmpty()) {
        val wantMale = voiceStyle == TtsVoiceStyle.MALE_DEEP
        val bestVoice =
          matching.maxByOrNull { v ->
            var score = v.quality
            val nameLower = v.name.lowercase()
            if (v.quality >= Voice.QUALITY_VERY_HIGH) score += 600
            else if (v.quality >= Voice.QUALITY_HIGH) score += 380
            else if (v.quality >= Voice.QUALITY_NORMAL) score += 160
            if (nameLower.contains("wavenet") || nameLower.contains("neural") || nameLower.contains("natural") || nameLower.contains("studio")) score += 260
            if (!v.isNetworkConnectionRequired) score += 90
            if (v.locale?.country.equals("PK", ignoreCase = true) && langCode == "ur") score += 260
            if (langCode == "en" && (v.locale?.country.equals("US", true) || v.locale?.country.equals("IN", true) || v.locale?.country.equals("GB", true))) score += 120
            val looksFemale =
              nameLower.contains("female") ||
                nameLower.contains("-f-") ||
                nameLower.contains("sfg") ||
                nameLower.contains("tpf") ||
                nameLower.contains("cfn") ||
                nameLower.contains("urf") ||
                nameLower.contains("hia") ||
                nameLower.contains("hic") ||
                nameLower.contains("iob") ||
                nameLower.contains("iog")
            val looksMale =
              nameLower.contains("male") ||
                nameLower.contains("-m-") ||
                nameLower.contains("iom") ||
                nameLower.contains("iol") ||
                nameLower.contains("urm") ||
                nameLower.contains("hid") ||
                nameLower.contains("hie")
            if (!wantMale && looksFemale) score += 120
            if (wantMale && looksMale) score += 120
            if (v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true) score -= 5000
            score
          }
        if (bestVoice != null &&
          bestVoice.quality >= Voice.QUALITY_LOW &&
          bestVoice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
        ) {
          val res =
            try {
              engine.setVoice(bestVoice)
            } catch (_: Exception) {
              TextToSpeech.ERROR
            }
          if (res == TextToSpeech.SUCCESS) return
        }
      }
    }

    val fallbackLocales =
      when (language) {
        VoiceLanguage.URDU ->
          listOf(Locale.forLanguageTag("ur-PK"), Locale.forLanguageTag("ur-IN"), Locale.US)
        VoiceLanguage.HINDI -> listOf(Locale.forLanguageTag("hi-IN"), Locale.US)
        VoiceLanguage.ARABIC -> listOf(Locale.forLanguageTag("ar-SA"), Locale.US)
        VoiceLanguage.PUNJABI -> listOf(Locale.forLanguageTag("pa-Guru-IN"), Locale.US)
        VoiceLanguage.ENGLISH_HINGLISH -> listOf(Locale.forLanguageTag("en-IN"), Locale.US)
      }
    for (loc in fallbackLocales) {
      val res =
        try {
          engine.setLanguage(loc)
        } catch (_: Exception) {
          TextToSpeech.LANG_NOT_SUPPORTED
        }
      if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
        return
      }
    }
  }

  private fun applyTtsCadence(
    engine: TextToSpeech,
    speed: Float,
    pitch: Float,
    voiceStyle: TtsVoiceStyle,
  ) {
    val adjustedPitch =
      when (voiceStyle) {
        TtsVoiceStyle.MALE_DEEP -> (pitch * 0.90f).coerceIn(0.65f, 1.35f)
        TtsVoiceStyle.FEMALE_BALANCED -> (pitch * 1.04f).coerceIn(0.70f, 1.48f)
      }
    engine.setSpeechRate((speed * 1.00f).coerceIn(0.75f, 1.50f))
    engine.setPitch(adjustedPitch)
  }

  private fun cleanTextForTts(raw: String): String {
    return raw
      .replace(Regex("""https?://\S+"""), "")
      .replace(Regex("""[*_`#>•·|]"""), " ")
      .replace(Regex("""\s*-\s+"""), ", ")
      .replace(Regex("""\n+"""), ". ")
      .replace(Regex("""\s+"""), " ")
      .trim()
      .take(1800)
  }

  private fun splitIntoNaturalSentences(text: String): List<String> {
    val chunks =
      text
        .split(Regex("""(?<=[.!?۔\n])\s+"""))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    return if (chunks.isEmpty()) listOf(text) else chunks
  }

  private fun speakLocalInternal(req: PendingSpeech) {
    try {
      val engine = tts ?: run {
        req.onDone?.invoke()
        return
      }
      selectBestVoiceForLanguage(engine, req.language, req.voiceStyle)
      applyTtsCadence(engine, req.speed, req.pitch, req.voiceStyle)

      val cleanText = cleanTextForTts(req.text)
      if (cleanText.isEmpty()) {
        req.onDone?.invoke()
        return
      }

      requestAssistantAudioFocus()
      val sentences = splitIntoNaturalSentences(cleanText)
      val finalUtteranceId = "amy_voice_${System.nanoTime()}"
      activeUtteranceId = finalUtteranceId
      onUtteranceDoneCallback = req.onDone
      onBargeInCallback = req.onBargeIn
      _isSpeaking.value = true

      val ttsParams =
        Bundle().apply {
          putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
          putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        }

      var allOk = true
      sentences.forEachIndexed { idx, chunk ->
        val isLast = idx == sentences.lastIndex
        val uttId = if (isLast) finalUtteranceId else "amy_seg_${idx}_${System.nanoTime()}"
        val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val res = engine.speak(chunk, mode, ttsParams, uttId)
        if (res != TextToSpeech.SUCCESS) {
          allOk = false
        } else if (!isLast) {
          engine.playSilentUtterance(110L, TextToSpeech.QUEUE_ADD, "amy_pause_${idx}_${System.nanoTime()}")
        }
      }

      if (!allOk) {
        abandonAudioFocus()
        _isSpeaking.value = false
        onUtteranceDoneCallback = null
        onBargeInCallback = null
        req.onDone?.invoke()
      } else {
        startBargeInMonitor(req.onBargeIn)
      }
    } catch (e: Exception) {
      stopBargeInMonitor()
      abandonAudioFocus()
      _isSpeaking.value = false
      onUtteranceDoneCallback = null
      onBargeInCallback = null
      Log.w(TAG, "Local realistic TTS error: ${e.message}")
      req.onDone?.invoke()
    }
  }

  private fun startBargeInMonitor(onBargeIn: (() -> Unit)?) {
    if (onBargeIn == null) return
    val hasMic =
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasMic) return

    stopBargeInMonitor()
    if (!bargeInRunning.compareAndSet(false, true)) return

    val thread =
      Thread {
        var recorder: AudioRecord? = null
        var aec: AcousticEchoCanceler? = null
        var ns: NoiseSuppressor? = null
        try {
          val sampleRate = 16_000
          val minBuf =
            AudioRecord.getMinBufferSize(
              sampleRate,
              AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT,
            )
          if (minBuf <= 0) return@Thread
          val frameSamples = 640
          recorder =
            AudioRecord(
              MediaRecorder.AudioSource.VOICE_COMMUNICATION,
              sampleRate,
              AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT,
              maxOf(minBuf, frameSamples * 4),
            )
          if (recorder.state != AudioRecord.STATE_INITIALIZED) return@Thread

          if (AcousticEchoCanceler.isAvailable()) {
            aec = runCatching { AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true } }.getOrNull()
          }
          if (NoiseSuppressor.isAvailable()) {
            ns = runCatching { NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true } }.getOrNull()
          }

          val buffer = ShortArray(frameSamples)
          val startAtMs = System.currentTimeMillis()
          var loudFrames = 0
          recorder.startRecording()

          while (bargeInRunning.get() && _isSpeaking.value) {
            val read = recorder.read(buffer, 0, frameSamples)
            if (read <= 0) continue
            if (System.currentTimeMillis() - startAtMs < 480L) continue

            var sumSq = 0.0
            for (i in 0 until read) {
              val s = buffer[i].toDouble()
              sumSq += s * s
            }
            val rms = sqrt(sumSq / read)
            if (rms > 2400.0) {
              loudFrames++
              if (loudFrames >= 3) {
                bargeInRunning.set(false)
                mainHandler.post {
                  if (_isSpeaking.value) {
                    val cb = onBargeInCallback
                    stopSpeaking()
                    cb?.invoke()
                  }
                }
                break
              }
            } else {
              loudFrames = 0
            }
          }
        } catch (t: Throwable) {
          Log.d(TAG, "Barge-in monitor skipped: ${t.message}")
        } finally {
          bargeInRunning.set(false)
          try {
            recorder?.stop()
          } catch (_: Exception) {
          }
          try {
            aec?.release()
            ns?.release()
            recorder?.release()
          } catch (_: Exception) {
          }
        }
      }.apply {
        name = "AmyAiBargeInMonitor"
        isDaemon = true
      }
    bargeInThread = thread
    thread.start()
  }

  private fun stopBargeInMonitor() {
    bargeInRunning.set(false)
    bargeInThread = null
  }

  fun stopSpeaking() {
    stopBargeInMonitor()
    stopCloudPlaybackOnly()
    abandonAudioFocus()
    pendingLocalSpeech = null
    activeStreamConfig = null
    activeUtteranceId = null
    onUtteranceDoneCallback = null
    onBargeInCallback = null
    try {
      tts?.stop()
    } catch (_: Exception) {
    }
    _isSpeaking.value = false
  }

  fun release() {
    stopBargeInMonitor()
    stopCloudPlaybackOnly()
    abandonAudioFocus()
    pendingListenRunnable?.let { mainHandler.removeCallbacks(it) }
    pendingListenRunnable = null
    pendingLocalSpeech = null
    lastFailedSpeechRequest = null
    activeStreamConfig = null
    onUtteranceDoneCallback = null
    onBargeInCallback = null
    onVoiceUnavailableCallback = null
    try {
      connectivityCallback?.let { cb ->
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        cm?.unregisterNetworkCallback(cb)
      }
      connectivityCallback = null
    } catch (_: Exception) {
    }
    voiceScope.cancel()
    recreateRecognizerSafely()
    try {
      tts?.stop()
      tts?.shutdown()
      tts = null
    } catch (_: Exception) {
    }
  }
}
