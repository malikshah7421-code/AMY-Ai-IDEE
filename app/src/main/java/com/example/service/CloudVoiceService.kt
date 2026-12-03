package com.example.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import com.example.BuildConfig
import com.example.data.TtsVoiceStyle
import com.example.data.VoiceLanguage
import com.example.data.VoiceProvider
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

class CloudVoiceException(
  val httpCode: Int? = null,
  val isAuthOrExpired: Boolean = false,
  val isConnectivityIssue: Boolean = false,
  message: String,
  cause: Throwable? = null,
) : Exception(message, cause)

object CloudVoiceService {
  private const val OPENAI_MODELS_URL = "https://api.openai.com/v1/models"
  private const val OPENAI_TTS_URL = "https://api.openai.com/v1/audio/speech"
  private const val ELEVENLABS_VOICES_URL = "https://api.elevenlabs.io/v1/voices"
  private const val ELEVENLABS_TTS_BASE = "https://api.elevenlabs.io/v1/text-to-speech"
  private const val GOOGLE_VOICES_URL = "https://texttospeech.googleapis.com/v1/voices"
  private const val GOOGLE_SYNTHESIZE_URL = "https://texttospeech.googleapis.com/v1/text:synthesize"

  const val DEFAULT_ELEVENLABS_VOICE_ID = "Rcmg1zp5qDXiFDjD2zzR"

  fun sanitizeConfiguredKey(raw: String?): String {
    val clean = raw?.trim().orEmpty()
    if (
      clean.isEmpty() ||
        clean.equals("your_elevenlabs_api_key_here", ignoreCase = true) ||
        clean.equals("ELEVENLABS_API_KEY_DEFAULT_VALUE", ignoreCase = true) ||
        clean.equals("your_api_key_here", ignoreCase = true)
    ) {
      return ""
    }
    return clean
  }

  fun redactKey(message: String, apiKey: String): String {
    val cleanKey = apiKey.trim()
    if (cleanKey.length < 6) return message
    return message.replace(cleanKey, "[REDACTED]")
  }

  fun resolveDefaultBuildVoiceConfig(): Pair<VoiceProvider, String> {
    val elevenKey = sanitizeConfiguredKey(BuildConfig.ELEVENLABS_API_KEY)
    return VoiceProvider.ELEVENLABS to elevenKey
  }

  fun inferProviderFromKey(rawKey: String): VoiceProvider? {
    val clean = sanitizeConfiguredKey(rawKey)
    return when {
      clean.startsWith("sk-") && !clean.startsWith("sk_") -> VoiceProvider.OPENAI_TTS
      clean.startsWith("sk_") -> VoiceProvider.ELEVENLABS
      clean.startsWith("AIza") -> VoiceProvider.GOOGLE_CLOUD_TTS
      else -> null
    }
  }

  fun hasActiveNetwork(context: Context): Boolean {
    return try {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true
      val network = cm.activeNetwork ?: return false
      val caps = cm.getNetworkCapabilities(network) ?: return false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (_: Throwable) {
      // If system service query fails, allow HTTP attempt and let try-catch handle failure.
      true
    }
  }

  suspend fun verifyVoiceApiKey(
    context: Context,
    provider: VoiceProvider,
    apiKey: String,
    customVoiceId: String = "",
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (provider == VoiceProvider.LOCAL_DEFAULT) {
          return@runCatching "Device fallback voice active."
        }
        val cleanKey = sanitizeConfiguredKey(apiKey)
        require(cleanKey.length >= 12) {
          "Please enter a valid API key for ${provider.label}."
        }
        if (!hasActiveNetwork(context)) {
          throw CloudVoiceException(
            isConnectivityIssue = true,
            message = "No active internet connection to verify ${provider.label} key.",
          )
        }

        withTimeout(15_000L) {
          when (provider) {
            VoiceProvider.OPENAI_TTS -> verifyOpenAiVoiceKey(cleanKey)
            VoiceProvider.ELEVENLABS -> verifyElevenLabsKey(cleanKey, customVoiceId)
            VoiceProvider.GOOGLE_CLOUD_TTS -> verifyGoogleCloudTtsKey(cleanKey)
            VoiceProvider.LOCAL_DEFAULT -> "Device fallback voice active."
          }
        }
      }.recoverCatching { err ->
        val safeMsg = redactKey(err.message ?: "Voice key verification failed.", apiKey)
        if (err is CloudVoiceException) {
          throw CloudVoiceException(
            httpCode = err.httpCode,
            isAuthOrExpired = err.isAuthOrExpired,
            isConnectivityIssue = err.isConnectivityIssue,
            message = safeMsg,
          )
        }
        throw IllegalStateException(safeMsg)
      }
    }

  suspend fun synthesizeToAudioFile(
    context: Context,
    provider: VoiceProvider,
    apiKey: String,
    text: String,
    language: VoiceLanguage,
    speed: Float,
    voiceStyle: TtsVoiceStyle,
    customVoiceId: String = "",
  ): File =
    withContext(Dispatchers.IO) {
      val cleanKey = sanitizeConfiguredKey(apiKey)
      if (provider == VoiceProvider.LOCAL_DEFAULT || cleanKey.isBlank()) {
        throw CloudVoiceException(
          isAuthOrExpired = true,
          message = "ElevenLabs API key is not configured.",
        )
      }
      if (!hasActiveNetwork(context)) {
        throw CloudVoiceException(
          isConnectivityIssue = true,
          message = "Internet connection unavailable for ElevenLabs voice.",
        )
      }

      val cacheDir = File(context.cacheDir, "cloud_voice_cache").apply { mkdirs() }
      val outFile = File.createTempFile("amy_tts_", ".mp3", cacheDir)

      try {
        withTimeout(22_000L) {
          when (provider) {
            VoiceProvider.OPENAI_TTS ->
              synthesizeOpenAi(cleanKey, text, speed, voiceStyle, customVoiceId, outFile)
            VoiceProvider.ELEVENLABS ->
              synthesizeElevenLabs(cleanKey, text, speed, customVoiceId, outFile)
            VoiceProvider.GOOGLE_CLOUD_TTS ->
              synthesizeGoogleCloud(cleanKey, text, language, speed, voiceStyle, customVoiceId, outFile)
            VoiceProvider.LOCAL_DEFAULT ->
              throw CloudVoiceException(message = "Local device fallback selected.")
          }
        }
        if (!outFile.exists() || outFile.length() < 128L) {
          throw CloudVoiceException(message = "ElevenLabs returned an empty audio stream.")
        }
        outFile
      } catch (t: Throwable) {
        outFile.delete()
        val safeMsg = redactKey(t.localizedMessage ?: "Voice synthesis failed.", cleanKey)
        if (t is CloudVoiceException) {
          throw CloudVoiceException(
            httpCode = t.httpCode,
            isAuthOrExpired = t.isAuthOrExpired,
            isConnectivityIssue = t.isConnectivityIssue,
            message = redactKey(t.message ?: safeMsg, cleanKey),
          )
        }
        throw CloudVoiceException(
          isConnectivityIssue = t is IOException,
          message = safeMsg,
        )
      }
    }

  private fun verifyOpenAiVoiceKey(apiKey: String): String {
    val conn =
      (URL(OPENAI_MODELS_URL).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 10_000
        readTimeout = 12_000
        setRequestProperty("Authorization", "Bearer $apiKey")
      }
    try {
      val code = conn.responseCode
      if (code !in 200..299) {
        val err = readStreamSafe(conn.errorStream)
        val msg = parseJsonError(err).ifBlank { "OpenAI rejected voice API key (HTTP $code)." }
        throw CloudVoiceException(
          httpCode = code,
          isAuthOrExpired = isAuthHttpCode(code),
          message = msg,
        )
      }
      return "OpenAI HD Voice (tts-1) verified and activated."
    } finally {
      conn.disconnect()
    }
  }

  private fun verifyElevenLabsKey(apiKey: String, customVoiceId: String): String {
    val conn =
      (URL(ELEVENLABS_VOICES_URL).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 10_000
        readTimeout = 12_000
        setRequestProperty("xi-api-key", apiKey)
        setRequestProperty("Accept", "application/json")
      }
    var voicesReadMissingPerm = false
    var errMsg = ""
    var code = 0
    try {
      code = conn.responseCode
      if (code in 200..299) {
        val voiceNote = if (customVoiceId.isNotBlank()) " (Voice ID: ${customVoiceId.take(10)}…)" else ""
        return "ElevenLabs Neural Voice verified and activated$voiceNote."
      }
      val err = readStreamSafe(conn.errorStream)
      errMsg = parseJsonError(err).ifBlank { "ElevenLabs rejected API key (HTTP $code)." }
      voicesReadMissingPerm =
        (code == 401 || code == 403) &&
          (err.contains("missing_permissions", ignoreCase = true) ||
            err.contains("permission", ignoreCase = true))
    } finally {
      conn.disconnect()
    }

    if (voicesReadMissingPerm) {
      // Key may be scoped strictly to text-to-speech; verify directly with a lightweight synthesis probe.
      val probeFile = File.createTempFile("amy_probe_", ".mp3")
      return try {
        synthesizeElevenLabsWithVoice(
          apiKey = apiKey,
          text = "Hi",
          speed = 1.0f,
          voiceId = customVoiceId.trim().ifBlank { DEFAULT_ELEVENLABS_VOICE_ID },
          outFile = probeFile,
        )
        val usedId = customVoiceId.trim().ifBlank { DEFAULT_ELEVENLABS_VOICE_ID }
        "ElevenLabs Neural Voice verified and activated (Voice ID: $usedId)."
      } finally {
        probeFile.delete()
      }
    }

    throw CloudVoiceException(
      httpCode = code,
      isAuthOrExpired = isAuthHttpCode(code),
      message = errMsg,
    )
  }

  private fun verifyGoogleCloudTtsKey(apiKey: String): String {
    val conn =
      (URL("$GOOGLE_VOICES_URL?languageCode=en-US&key=$apiKey").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 10_000
        readTimeout = 12_000
        setRequestProperty("Accept", "application/json")
      }
    try {
      val code = conn.responseCode
      if (code !in 200..299) {
        val err = readStreamSafe(conn.errorStream)
        val msg = parseJsonError(err).ifBlank { "Google Cloud TTS rejected API key (HTTP $code)." }
        throw CloudVoiceException(
          httpCode = code,
          isAuthOrExpired = isAuthHttpCode(code),
          message = msg,
        )
      }
      return "Google Cloud TTS verified and activated."
    } finally {
      conn.disconnect()
    }
  }

  private fun synthesizeOpenAi(
    apiKey: String,
    text: String,
    speed: Float,
    voiceStyle: TtsVoiceStyle,
    customVoiceId: String,
    outFile: File,
  ) {
    val voice =
      customVoiceId.trim().ifBlank {
        if (voiceStyle == TtsVoiceStyle.MALE_DEEP) "onyx" else "nova"
      }
    val payload =
      JSONObject()
        .put("model", "tts-1")
        .put("input", text)
        .put("voice", voice)
        .put("speed", speed.coerceIn(0.5f, 2.0f).toDouble())
        .put("response_format", "mp3")

    val conn =
      (URL(OPENAI_TTS_URL).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 10_000
        readTimeout = 20_000
        setRequestProperty("Authorization", "Bearer $apiKey")
        setRequestProperty("Content-Type", "application/json")
      }
    try {
      conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
      val code = conn.responseCode
      if (code !in 200..299) {
        val err = readStreamSafe(conn.errorStream)
        throw CloudVoiceException(
          httpCode = code,
          isAuthOrExpired = isAuthHttpCode(code),
          message = parseJsonError(err).ifBlank { "OpenAI TTS error (HTTP $code)" },
        )
      }
      writeStreamToFile(conn, outFile)
    } finally {
      conn.disconnect()
    }
  }

  private fun synthesizeElevenLabs(
    apiKey: String,
    text: String,
    speed: Float,
    customVoiceId: String,
    outFile: File,
  ) {
    val primaryVoiceId = customVoiceId.trim().ifBlank { DEFAULT_ELEVENLABS_VOICE_ID }
    synthesizeElevenLabsWithVoice(apiKey, text, speed, primaryVoiceId, outFile)
  }

  private fun synthesizeElevenLabsWithVoice(
    apiKey: String,
    text: String,
    speed: Float,
    voiceId: String,
    outFile: File,
  ) {
    val payload =
      JSONObject()
        .put("text", text)
        .put("model_id", "eleven_multilingual_v2")
        .put(
          "voice_settings",
          JSONObject()
            .put("stability", 0.42)
            .put("similarity_boost", 0.80)
            .put("style", 0.35)
            .put("use_speaker_boost", true)
            .put("speed", speed.coerceIn(0.7f, 1.2f).toDouble()),
        )

    val conn =
      (URL("$ELEVENLABS_TTS_BASE/$voiceId").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 10_000
        readTimeout = 20_000
        setRequestProperty("xi-api-key", apiKey)
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Accept", "audio/mpeg")
      }
    try {
      conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
      val code = conn.responseCode
      if (code !in 200..299) {
        val err = readStreamSafe(conn.errorStream)
        throw CloudVoiceException(
          httpCode = code,
          isAuthOrExpired = isAuthHttpCode(code),
          message = parseJsonError(err).ifBlank { "ElevenLabs TTS error (HTTP $code)" },
        )
      }
      writeStreamToFile(conn, outFile)
    } finally {
      conn.disconnect()
    }
  }

  private fun synthesizeGoogleCloud(
    apiKey: String,
    text: String,
    language: VoiceLanguage,
    speed: Float,
    voiceStyle: TtsVoiceStyle,
    customVoiceId: String,
    outFile: File,
  ) {
    val langCode =
      when (language) {
        VoiceLanguage.URDU -> "ur-IN"
        VoiceLanguage.ENGLISH_HINGLISH -> "en-US"
        VoiceLanguage.HINDI -> "hi-IN"
        VoiceLanguage.ARABIC -> "ar-XA"
        VoiceLanguage.PUNJABI -> "pa-IN"
      }
    val ssmlGender = if (voiceStyle == TtsVoiceStyle.MALE_DEEP) "MALE" else "FEMALE"
    val voiceObj =
      JSONObject()
        .put("languageCode", langCode)
        .put("ssmlGender", ssmlGender)
    if (customVoiceId.isNotBlank()) {
      voiceObj.put("name", customVoiceId.trim())
    }

    val payload =
      JSONObject()
        .put("input", JSONObject().put("text", text))
        .put("voice", voiceObj)
        .put(
          "audioConfig",
          JSONObject()
            .put("audioEncoding", "MP3")
            .put("speakingRate", speed.coerceIn(0.5f, 2.0f).toDouble()),
        )

    val conn =
      (URL("$GOOGLE_SYNTHESIZE_URL?key=$apiKey").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 10_000
        readTimeout = 20_000
        setRequestProperty("Content-Type", "application/json")
      }
    try {
      conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
      val code = conn.responseCode
      if (code !in 200..299) {
        val err = readStreamSafe(conn.errorStream)
        throw CloudVoiceException(
          httpCode = code,
          isAuthOrExpired = isAuthHttpCode(code),
          message = parseJsonError(err).ifBlank { "Google Cloud TTS error (HTTP $code)" },
        )
      }
      val body = readStreamSafe(conn.inputStream)
      val audioBase64 = JSONObject(body).optString("audioContent")
      if (audioBase64.isBlank()) {
        throw CloudVoiceException(message = "Google Cloud TTS returned empty audio.")
      }
      val bytes = Base64.decode(audioBase64, Base64.DEFAULT)
      FileOutputStream(outFile).use { it.write(bytes) }
    } finally {
      conn.disconnect()
    }
  }

  private fun writeStreamToFile(conn: HttpURLConnection, outFile: File) {
    BufferedInputStream(conn.inputStream).use { input ->
      FileOutputStream(outFile).use { output ->
        input.copyTo(output, bufferSize = 8192)
      }
    }
  }

  private fun isAuthHttpCode(code: Int): Boolean = code == 401 || code == 402 || code == 403

  private fun readStreamSafe(stream: java.io.InputStream?): String {
    if (stream == null) return ""
    return runCatching {
      BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }.getOrDefault("")
  }

  private fun parseJsonError(raw: String): String {
    if (raw.isBlank()) return ""
    return runCatching {
      val root = JSONObject(raw)
      root.optJSONObject("error")?.optString("message")
        ?: root.optJSONObject("detail")?.optString("message")
        ?: root.optString("detail")
        ?: root.optString("message")
    }.getOrNull().orEmpty().trim()
  }
}
