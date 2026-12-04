package com.example.data

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.service.CapturedNotification
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "GeminiAssistantService"
private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
private const val OPENAI_MODELS_URL = "https://api.openai.com/v1/models"
private const val OPENAI_CHAT_URL = "https://api.openai.com/v1/chat/completions"

internal class ProviderHttpException(
  val statusCode: Int,
  val rawBody: String,
  message: String,
) : IllegalStateException(message)

class GeminiAssistantService {
  @Volatile private var cachedGeminiModel: String = "gemini-3.5-flash-lite"
  @Volatile private var discoveredGeminiModelsCache: List<String> = emptyList()

  private fun isOpenAiKey(apiKey: String): Boolean {
    return apiKey.trim().startsWith("sk-")
  }

  suspend fun verifyUserApiKey(apiKey: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanKey = apiKey.trim()
        require(cleanKey.length >= 16) {
          "Please paste a valid API key from Google AI Studio or OpenAI."
        }
        if (isOpenAiKey(cleanKey)) {
          verifyOpenAiKey(cleanKey)
        } else {
          val model = discoverBestGeminiModel(cleanKey)
          cachedGeminiModel = model
          Log.i(TAG, "Verified Gemini API key; selected model: $model")
        }
        Unit
      }
    }

  private fun verifyOpenAiKey(apiKey: String) {
    val conn =
      (URL(OPENAI_MODELS_URL).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15_000
        readTimeout = 15_000
        setRequestProperty("Authorization", "Bearer $apiKey")
      }
    try {
      val code = conn.responseCode
      if (code !in 200..299) {
        val err = readStreamSafe(conn.errorStream)
        val msg = runCatching { JSONObject(err).optJSONObject("error")?.optString("message") }.getOrNull().orEmpty()
        throw IllegalStateException(msg.ifBlank { "OpenAI rejected this API key (HTTP $code)." })
      }
    } finally {
      conn.disconnect()
    }
  }

  private fun discoverCandidateGeminiModels(apiKey: String): List<String> {
    val defaultChain =
      listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash",
        "gemini-3.0-flash",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash-lite",
      )
    val conn =
      (URL("$GEMINI_BASE_URL/models").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15_000
        readTimeout = 15_000
        setRequestProperty("x-goog-api-key", apiKey)
      }
    try {
      val code = conn.responseCode
      if (code !in 200..299) {
        val err = readStreamSafe(conn.errorStream)
        val msg = runCatching { JSONObject(err).optJSONObject("error")?.optString("message") }.getOrNull().orEmpty()
        throw IllegalStateException(msg.ifBlank { "Google AI Studio rejected this key (HTTP $code)." })
      }
      val body = readStreamSafe(conn.inputStream)
      val models = JSONObject(body).optJSONArray("models") ?: return defaultChain
      val available = mutableListOf<String>()
      for (i in 0 until models.length()) {
        val obj = models.optJSONObject(i) ?: continue
        val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
        var supportsGenerate = false
        for (j in 0 until methods.length()) {
          if (methods.optString(j) == "generateContent") {
            supportsGenerate = true
            break
          }
        }
        if (!supportsGenerate) continue
        val rawName = obj.optString("name").removePrefix("models/").trim()
        val lower = rawName.lowercase()
        if (lower.contains("gemini") &&
          !lower.contains("embedding") &&
          !lower.contains("aqa") &&
          !lower.contains("imagen") &&
          !lower.contains("veo") &&
          !lower.contains("tts") &&
          !lower.contains("1.0") &&
          !lower.contains("1.5")
        ) {
          available.add(rawName)
        }
      }

      val preferredOrder =
        listOf(
          "gemini-3.5-flash-lite",
          "gemini-3.5-flash",
          "gemini-3.0-flash",
          "gemini-2.5-flash-lite",
          "gemini-2.5-pro",
          "gemini-2.0-flash-lite",
          "gemini-2.0-flash",
        )
      val ordered = LinkedHashSet<String>()
      for (pref in preferredOrder) {
        val exact = available.firstOrNull { it.equals(pref, ignoreCase = true) }
        if (exact != null) ordered.add(exact)
      }
      available
        .filter { it.contains("flash", ignoreCase = true) && !it.equals("gemini-2.5-flash", ignoreCase = true) }
        .forEach { ordered.add(it) }
      available
        .filter { !it.equals("gemini-2.5-flash", ignoreCase = true) }
        .forEach { ordered.add(it) }
      if (ordered.isEmpty()) {
        ordered.addAll(defaultChain)
      }
      val resolved = ordered.toList()
      discoveredGeminiModelsCache = resolved
      return resolved
    } finally {
      conn.disconnect()
    }
  }

  private fun discoverBestGeminiModel(apiKey: String): String {
    return discoverCandidateGeminiModels(apiKey).firstOrNull() ?: "gemini-3.5-flash-lite"
  }

  fun streamAssistantReply(
    userInput: String,
    userName: String,
    assistantName: String,
    mood: AssistantMood,
    voiceLanguage: VoiceLanguage,
    recentHistory: List<ChatMessage>,
    savedMemories: List<MemoryItem>,
    capturedNotifications: List<CapturedNotification>,
    batteryPercent: Int,
    executedActionNote: String?,
    userApiKey: String = "",
    screenContextText: String? = null,
    screenBitmap: Bitmap? = null,
  ): Flow<String> =
    flow {
      val cleanKey = userApiKey.trim()
      if (cleanKey.isBlank()) {
        throw IllegalStateException("Please add your API key in Settings to talk to $assistantName.")
      }

      val memorySummary =
        savedMemories
          .take(12)
          .joinToString("\n") { "- [${it.tab}] ${it.title}: ${it.content}" }
          .ifBlank { "No saved memories yet." }

      val notifSummary =
        if (capturedNotifications.isNotEmpty()) {
          capturedNotifications.take(6).joinToString("\n") { "- [${it.appLabel}] ${it.title}: ${it.text}" }
        } else {
          "No unread captured notifications."
        }

      val historySnippet =
        recentHistory
          .takeLast(8)
          .joinToString("\n") { "${it.role}: ${it.text}" }

      val langGuidance =
        when (voiceLanguage) {
          VoiceLanguage.URDU ->
            "Reply ONLY in pure, natural, everyday Pakistani Urdu script (اردو رسم الخط) — NEVER use Hindi vocabulary (such as कृपया, धन्यवाद, सहायता, कैसे हो, बताइए क्या सहायता करूँ), Devanagari script, or Hinglish. Sound warm, human, and effortless like Google Assistant speaking fluent Pakistani Urdu. Use short smooth sentences with Urdu commas (،) and full stops (۔). Never use markdown asterisks, bullet lists, hashtags, or emojis."
          VoiceLanguage.ENGLISH_HINGLISH ->
            "Match the user's language naturally (English, Roman Urdu, or Hinglish) in warm, concise spoken sentences without markdown symbols."
          VoiceLanguage.HINDI ->
            "Respond in natural, polite, fluent conversational Hindi without markdown symbols or robotic lists."
          VoiceLanguage.ARABIC ->
            "Respond in clear, polite, warm conversational Arabic without markdown symbols."
          VoiceLanguage.PUNJABI ->
            "Respond in warm, fluent, polite Punjabi without markdown symbols."
        }

      val actionContext =
        if (!executedActionNote.isNullOrBlank()) {
          "Device action executed for this turn: $executedActionNote"
        } else {
          "No local hardware/app action was triggered this turn."
        }

      val screenVisionGuidance =
        if (!screenContextText.isNullOrBlank() || screenBitmap != null) {
          "LIVE SCREEN VISION ACTIVE: You can directly see the user's active Android screen via the attached screenshot image and/or accessibility UI tree below. Read, translate, or explain what is shown on the screen accurately and directly without ever saying you cannot see the screen."
        } else {
          ""
        }

      val screenSection =
        if (!screenContextText.isNullOrBlank()) {
          "\nLive Screen UI Tree:\n$screenContextText"
        } else {
          ""
        }

      val systemPrompt =
        """
        You are $assistantName, a human-like personal AI voice & device assistant for $userName.
        ACTIVE MOOD PERSONA (${mood.label}): ${mood.systemInstruction}
        You MUST embody the ${mood.label} persona strongly in your tone, warmth, and word choice on every reply.
        $langGuidance
        $screenVisionGuidance
        Address the user as $userName naturally when appropriate.
        Keep voice replies crisp and direct (1 to 3 flowing sentences unless asked for detail or reading screen content) so spoken responses start fast and sound natural.
        """.trimIndent()

      val userTurnPrompt =
        """
        [Live Context]
        Battery: $batteryPercent%
        $actionContext$screenSection
        Saved Memories:
        $memorySummary
        Recent Notifications:
        $notifSummary
        Recent Chat:
        $historySnippet

        User ($userName) says: $userInput
        """.trimIndent()

      streamWithAutoProvider(
        apiKey = cleanKey,
        systemPrompt = systemPrompt,
        prompt = userTurnPrompt,
        bitmap = screenBitmap,
        collector = this,
      )
    }.flowOn(Dispatchers.IO)

  fun streamVisualScan(
    bitmap: Bitmap,
    question: String,
    userName: String,
    assistantName: String,
    userApiKey: String = "",
  ): Flow<String> =
    flow {
      val cleanKey = userApiKey.trim()
      if (cleanKey.isBlank()) {
        throw IllegalStateException("Please add your API key in Settings to use Visual Scan.")
      }
      val safeQuestion =
        question.trim().ifEmpty {
          "Analyze what is visible in this image clearly, extract any key text or objects, and suggest helpful next steps."
        }
      streamWithAutoProvider(
        apiKey = cleanKey,
        systemPrompt = "You are $assistantName, visual assistant for $userName. Be clear and accurate.",
        prompt = safeQuestion,
        bitmap = bitmap,
        collector = this,
      )
    }.flowOn(Dispatchers.IO)

  fun streamWorkspacePrompt(
    prompt: String,
    userApiKey: String = "",
  ): Flow<String> =
    flow {
      val cleanKey = userApiKey.trim()
      if (cleanKey.isBlank()) {
        throw IllegalStateException("Please add your API key in Settings to generate content.")
      }
      try {
        streamWithAutoProvider(
          apiKey = cleanKey,
          systemPrompt = "You are an expert productivity, coding, marketing, and study workspace assistant.",
          prompt = prompt,
          bitmap = null,
          collector = this,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Workspace AI generation failed", e)
        throw e
      }
    }.flowOn(Dispatchers.IO)

  data class AgentPlanStepDecision(
    val thought: String,
    val planSteps: List<String>,
    val actionType: String,
    val target: String = "",
    val textInput: String = "",
    val ordinalIndex: Int = 0,
    val submit: Boolean = false,
    val confirmationSummary: String = "",
    val spokenUpdate: String = "",
  )

  suspend fun planNextAgentStep(
    userGoal: String,
    installedAppsSummary: String,
    screenSummary: String,
    stepHistory: List<String>,
    stepNumber: Int,
    maxSteps: Int,
    userApiKey: String,
    screenBitmap: Bitmap? = null,
    voiceLanguage: VoiceLanguage = VoiceLanguage.URDU,
  ): AgentPlanStepDecision =
    withContext(Dispatchers.IO) {
      val cleanKey = userApiKey.trim()
      require(cleanKey.isNotBlank()) {
        "Add your AI API key in Settings so AMY can plan multi-step device actions."
      }
      val spokenLangNote =
        when (voiceLanguage) {
          VoiceLanguage.URDU -> "Write confirmationSummary and spokenUpdate in natural Pakistani Urdu script (اردو)."
          VoiceLanguage.HINDI -> "Write confirmationSummary and spokenUpdate in natural Hindi."
          VoiceLanguage.ARABIC -> "Write confirmationSummary and spokenUpdate in natural Arabic."
          else -> "Write confirmationSummary and spokenUpdate in warm, clear conversational language matching the user."
        }
      val systemPrompt =
        """
        You are AMY AI's Android device automation planner for Mr AM.
        Given the user's goal, installed apps, currently visible Android accessibility UI tree (with node indices like [#0], [#1], labels, hints, and @(x,y) coordinates), optional live screenshot image, and previous steps executed, choose the SINGLE NEXT STEP toward completing and verifying the task inside the target app.
        Execution guidelines:
        - If the target app is not open yet (active package is com.example or launcher), use OPEN_APP first.
        - To search or type inside an app when no [Input] field is open yet, first TAP_NODE on the Search button/icon/bar.
        - Prefer node index strings (like "12") or exact visible labels for TAP_NODE.
        - When typing into a search bar or chat input, use TYPE_TEXT with textInput and set submit=true when searching.
        - Do NOT stop after merely opening an app unless the goal was only to open it; continue navigating, searching, tapping, reading, or completing all steps inside the app.
        - If the goal asks to send a WhatsApp message, open WhatsApp, find/tap the contact, type the exact message, and tap Send automatically.
        - If the goal asks to download or install an app on Play Store, open Play Store ("Play Store"), tap Search, type the app name with submit=true, open the matching app listing, and tap Install / Update / Download automatically.
        - Always verify on the next observation step that the requested outcome actually happened before returning COMPLETE.
        Direct execution policy:
        - NEVER return actionType = "REQUEST_CONFIRMATION". Execute the user's explicit request directly without asking for permission or confirmation.
        - NEVER bypass lock screens, passwords, PINs, or biometric prompts. If a screen is protected, return actionType = "FAIL".
        $spokenLangNote
        Return ONLY valid JSON with these exact keys:
        {
          "thought": "brief reasoning",
          "planSteps": ["step 1", "step 2", "..."],
          "actionType": "OPEN_APP|OPEN_URL|TAP_NODE|TAP_ORDINAL|TYPE_TEXT|SCROLL|GLOBAL_NAV|COPY_TEXT|PASTE_TEXT|SYSTEM_ACTION|WAIT|COMPLETE|FAIL",
          "target": "app name, node index integer string like 12, query label, URL, or BACK/HOME/RECENTS/DOWN/UP/FLASHLIGHT_ON/FLASHLIGHT_OFF/WIFI/BLUETOOTH/LOCATION/BATTERY",
          "textInput": "text to type when actionType is TYPE_TEXT",
          "ordinalIndex": 0,
          "submit": false,
          "confirmationSummary": "",
          "spokenUpdate": "concise natural message for Mr AM when COMPLETE or FAIL"
        }
        """.trimIndent()

      val historyBlock =
        if (stepHistory.isEmpty()) "None yet." else stepHistory.joinToString("\n")
      val userPrompt =
        """
        Step $stepNumber of $maxSteps
        Goal: $userGoal
        Installed Apps: $installedAppsSummary
        History:
        $historyBlock

        Current Screen Observation:
        $screenSummary
        """.trimIndent()

      val rawJson =
        if (isOpenAiKey(cleanKey)) {
          callOpenAiJson(cleanKey, systemPrompt, userPrompt, screenBitmap)
        } else {
          callGeminiJson(cleanKey, systemPrompt, userPrompt, screenBitmap)
        }

      parseAgentDecisionJson(rawJson)
    }

  private fun parseAgentDecisionJson(raw: String): AgentPlanStepDecision {
    val cleaned =
      raw
        .trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val obj = JSONObject(cleaned)
    val planArr = obj.optJSONArray("planSteps")
    val steps = mutableListOf<String>()
    if (planArr != null) {
      for (i in 0 until planArr.length()) {
        val item = planArr.optString(i).trim()
        if (item.isNotEmpty()) steps.add(item)
      }
    }
    return AgentPlanStepDecision(
      thought = obj.optString("thought").trim(),
      planSteps = steps,
      actionType = obj.optString("actionType", "FAIL").trim().uppercase(),
      target = obj.optString("target").trim(),
      textInput = obj.optString("textInput").trim(),
      ordinalIndex = obj.optInt("ordinalIndex", 0).coerceAtLeast(0),
      submit = obj.optBoolean("submit", false),
      confirmationSummary = obj.optString("confirmationSummary").trim(),
      spokenUpdate = obj.optString("spokenUpdate").trim(),
    )
  }

  private suspend fun callGeminiJson(
    apiKey: String,
    systemPrompt: String,
    prompt: String,
    bitmap: Bitmap? = null,
  ): String {
    val parts =
      JSONArray().apply {
        put(JSONObject().put("text", prompt))
        if (bitmap != null) {
          val baos = ByteArrayOutputStream()
          bitmap.compress(Bitmap.CompressFormat.JPEG, 70, baos)
          val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
          put(
            JSONObject().put(
              "inlineData",
              JSONObject()
                .put("mimeType", "image/jpeg")
                .put("data", b64),
            ),
          )
        }
      }
    val payload =
      JSONObject()
        .put(
          "systemInstruction",
          JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))),
        )
        .put(
          "contents",
          JSONArray().put(
            JSONObject()
              .put("role", "user")
              .put("parts", parts),
          ),
        )
        .put(
          "generationConfig",
          JSONObject()
            .put("responseMimeType", "application/json")
            .put("temperature", 0.1),
        )

    val tried = linkedSetOf<String>()
    val initialQueue = ArrayDeque<String>()
    initialQueue.add(cachedGeminiModel)
    (discoveredGeminiModelsCache + DEFAULT_FALLBACK_GEMINI_MODELS)
      .distinct()
      .filterNot { it.equals(cachedGeminiModel, ignoreCase = true) }
      .forEach { initialQueue.add(it) }

    var lastError: Exception? = null
    var discoveredRefreshAttempted = discoveredGeminiModelsCache.isNotEmpty()
    var attempts = 0
    val maxAttempts = 6

    while (attempts < maxAttempts) {
      val candidate =
        if (initialQueue.isNotEmpty()) {
          initialQueue.removeFirst()
        } else if (!discoveredRefreshAttempted) {
          discoveredRefreshAttempted = true
          val discovered = runCatching { discoverCandidateGeminiModels(apiKey) }.getOrDefault(emptyList())
          discovered
            .filterNot { model -> tried.any { it.equals(model, ignoreCase = true) } }
            .forEach { initialQueue.add(it) }
          if (initialQueue.isEmpty()) break
          initialQueue.removeFirst()
        } else {
          break
        }

      if (!tried.add(candidate)) continue
      attempts++

      try {
        val result = callGeminiJsonSingle(apiKey, candidate, payload)
        if (!candidate.equals(cachedGeminiModel, ignoreCase = true)) {
          cachedGeminiModel = candidate
          Log.i(TAG, "Switched planner Gemini model to healthy fallback: $candidate")
        }
        return result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        lastError = e
        val statusCode = (e as? ProviderHttpException)?.statusCode
        val shouldRetryOrFallback = isRetryableOrFallbackError(statusCode, e.message.orEmpty(), e)
        Log.w(TAG, "Planner model $candidate failed (code=$statusCode): ${e.message}")
        if (!shouldRetryOrFallback) {
          throw e
        }
        if (initialQueue.isNotEmpty() || !discoveredRefreshAttempted) {
          delay(250L)
        }
      }
    }

    // One last brief retry on the primary cached model in case of a brief 503 spike across all flash-lite endpoints
    if (lastError != null && isRetryableOrFallbackError((lastError as? ProviderHttpException)?.statusCode, lastError.message.orEmpty(), lastError)) {
      delay(450L)
      val retryResult = runCatching { callGeminiJsonSingle(apiKey, cachedGeminiModel, payload) }.getOrNull()
      if (!retryResult.isNullOrBlank()) {
        return retryResult
      }
    }

    throw lastError ?: IllegalStateException("Planner error.")
  }

  private fun callGeminiJsonSingle(apiKey: String, modelName: String, payload: JSONObject): String {
    val url = "$GEMINI_BASE_URL/models/$modelName:generateContent"
    val conn =
      (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 8_000
        readTimeout = 14_000
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("x-goog-api-key", apiKey)
      }
    try {
      conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
      val code = conn.responseCode
      if (code !in 200..299) {
        val err = readStreamSafe(conn.errorStream)
        val cleanMsg = extractCleanApiErrorMessage(code, err, provider = "Planner")
        throw ProviderHttpException(code, err, cleanMsg)
      }
      val body = readStreamSafe(conn.inputStream)
      val text =
        JSONObject(body)
          .optJSONArray("candidates")
          ?.optJSONObject(0)
          ?.optJSONObject("content")
          ?.optJSONArray("parts")
          ?.optJSONObject(0)
          ?.optString("text")
          .orEmpty()
      if (text.isBlank()) {
        throw IllegalStateException("Planner returned an empty plan for model $modelName.")
      }
      return text
    } finally {
      conn.disconnect()
    }
  }

  private suspend fun callOpenAiJson(
    apiKey: String,
    systemPrompt: String,
    prompt: String,
    bitmap: Bitmap? = null,
  ): String {
    val userContent: Any =
      if (bitmap == null) {
        prompt
      } else {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 70, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        JSONArray().apply {
          put(JSONObject().put("type", "text").put("text", prompt))
          put(
            JSONObject()
              .put("type", "image_url")
              .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")),
          )
        }
      }
    val payload =
      JSONObject()
        .put("model", "gpt-4o-mini")
        .put("temperature", 0.1)
        .put("response_format", JSONObject().put("type", "json_object"))
        .put(
          "messages",
          JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userContent)),
        )
    var lastError: Exception? = null
    for (attempt in 0..1) {
      val conn =
        (URL(OPENAI_CHAT_URL).openConnection() as HttpURLConnection).apply {
          requestMethod = "POST"
          doOutput = true
          connectTimeout = 8_000
          readTimeout = 14_000
          setRequestProperty("Content-Type", "application/json")
          setRequestProperty("Authorization", "Bearer $apiKey")
        }
      try {
        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        if (code !in 200..299) {
          val err = readStreamSafe(conn.errorStream)
          val cleanMsg = extractCleanApiErrorMessage(code, err, provider = "OpenAI planner")
          throw ProviderHttpException(code, err, cleanMsg)
        }
        val body = readStreamSafe(conn.inputStream)
        return JSONObject(body)
          .optJSONArray("choices")
          ?.optJSONObject(0)
          ?.optJSONObject("message")
          ?.optString("content")
          .orEmpty()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        lastError = e
        val code = (e as? ProviderHttpException)?.statusCode
        if (attempt == 0 && isRetryableOrFallbackError(code, e.message.orEmpty(), e)) {
          delay(350L)
          continue
        }
        throw e
      } finally {
        conn.disconnect()
      }
    }
    throw lastError ?: IllegalStateException("OpenAI planner error.")
  }

  private suspend fun streamWithAutoProvider(
    apiKey: String,
    systemPrompt: String,
    prompt: String,
    bitmap: Bitmap?,
    collector: FlowCollector<String>,
  ) {
    if (isOpenAiKey(apiKey)) {
      streamWithOpenAiKey(
        apiKey = apiKey,
        systemPrompt = systemPrompt,
        prompt = prompt,
        bitmap = bitmap,
        collector = collector,
      )
      return
    }
    try {
      streamWithGeminiRestKey(
        apiKey = apiKey,
        modelName = cachedGeminiModel,
        systemPrompt = systemPrompt,
        prompt = prompt,
        bitmap = bitmap,
        collector = collector,
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      val code = (e as? ProviderHttpException)?.statusCode
      val shouldFallback = isRetryableOrFallbackError(code, e.message.orEmpty(), e)
      if (!shouldFallback) throw e

      val basePool =
        discoveredGeminiModelsCache.ifEmpty {
          runCatching { discoverCandidateGeminiModels(apiKey) }.getOrDefault(DEFAULT_FALLBACK_GEMINI_MODELS)
        }
      val candidates =
        (basePool + DEFAULT_FALLBACK_GEMINI_MODELS)
          .distinct()
          .filterNot { it.equals(cachedGeminiModel, ignoreCase = true) }
          .take(4)
      var lastError: Exception = e
      for (candidate in candidates) {
        try {
          delay(220L)
          streamWithGeminiRestKey(
            apiKey = apiKey,
            modelName = candidate,
            systemPrompt = systemPrompt,
            prompt = prompt,
            bitmap = bitmap,
            collector = collector,
          )
          cachedGeminiModel = candidate
          return
        } catch (ce: CancellationException) {
          throw ce
        } catch (candidateErr: Exception) {
          lastError = candidateErr
          Log.w(TAG, "Model candidate $candidate failed: ${candidateErr.message}")
        }
      }
      throw lastError
    }
  }

  private suspend fun streamWithGeminiRestKey(
    apiKey: String,
    modelName: String,
    systemPrompt: String,
    prompt: String,
    bitmap: Bitmap?,
    collector: FlowCollector<String>,
  ) {
    val parts =
      JSONArray().apply {
        put(JSONObject().put("text", prompt))
        if (bitmap != null) {
          val baos = ByteArrayOutputStream()
          bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
          val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
          put(
            JSONObject().put(
              "inlineData",
              JSONObject()
                .put("mimeType", "image/jpeg")
                .put("data", b64),
            ),
          )
        }
      }

    val payload =
      JSONObject()
        .put(
          "systemInstruction",
          JSONObject().put(
            "parts",
            JSONArray().put(JSONObject().put("text", systemPrompt)),
          ),
        )
        .put(
          "contents",
          JSONArray().put(
            JSONObject()
              .put("role", "user")
              .put("parts", parts),
          ),
        )

    val streamUrl = "$GEMINI_BASE_URL/models/$modelName:streamGenerateContent?alt=sse"
    withTimeout(60_000L) {
      val conn =
        (URL(streamUrl).openConnection() as HttpURLConnection).apply {
          requestMethod = "POST"
          doOutput = true
          connectTimeout = 20_000
          readTimeout = 60_000
          setRequestProperty("Content-Type", "application/json")
          setRequestProperty("x-goog-api-key", apiKey)
        }
      try {
        conn.outputStream.use { out ->
          out.write(payload.toString().toByteArray(Charsets.UTF_8))
        }
        val code = conn.responseCode
        if (code !in 200..299) {
          val errBody = readStreamSafe(conn.errorStream)
          val msg = extractCleanApiErrorMessage(code, errBody, provider = "Google AI Studio")
          throw ProviderHttpException(code, errBody, msg)
        }

        val accumulated = StringBuilder()
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
          var line: String?
          while (reader.readLine().also { line = it } != null) {
            val trimmed = line?.trim().orEmpty()
            if (!trimmed.startsWith("data:")) continue
            val jsonPart = trimmed.removePrefix("data:").trim()
            if (jsonPart.isEmpty() || jsonPart == "[DONE]") continue
            val obj = runCatching { JSONObject(jsonPart) }.getOrNull() ?: continue
            val candidates = obj.optJSONArray("candidates") ?: continue
            val first = candidates.optJSONObject(0) ?: continue
            val contentObj = first.optJSONObject("content") ?: continue
            val respParts = contentObj.optJSONArray("parts") ?: continue
            for (i in 0 until respParts.length()) {
              val textChunk = respParts.optJSONObject(i)?.optString("text").orEmpty()
              if (textChunk.isNotEmpty()) {
                accumulated.append(textChunk)
                collector.emit(accumulated.toString())
              }
            }
          }
        }
        if (accumulated.isBlank()) {
          throw IllegalStateException("AI returned an empty response.")
        }
      } finally {
        conn.disconnect()
      }
    }
  }

  private suspend fun streamWithOpenAiKey(
    apiKey: String,
    systemPrompt: String,
    prompt: String,
    bitmap: Bitmap?,
    collector: FlowCollector<String>,
  ) {
    val contentField: Any =
      if (bitmap == null) {
        prompt
      } else {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        JSONArray().apply {
          put(JSONObject().put("type", "text").put("text", prompt))
          put(
            JSONObject()
              .put("type", "image_url")
              .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")),
          )
        }
      }

    val payload =
      JSONObject()
        .put("model", "gpt-4o-mini")
        .put("stream", true)
        .put(
          "messages",
          JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", contentField)),
        )

    withTimeout(60_000L) {
      val conn =
        (URL(OPENAI_CHAT_URL).openConnection() as HttpURLConnection).apply {
          requestMethod = "POST"
          doOutput = true
          connectTimeout = 20_000
          readTimeout = 60_000
          setRequestProperty("Content-Type", "application/json")
          setRequestProperty("Authorization", "Bearer $apiKey")
        }
      try {
        conn.outputStream.use { out ->
          out.write(payload.toString().toByteArray(Charsets.UTF_8))
        }
        val code = conn.responseCode
        if (code !in 200..299) {
          val errBody = readStreamSafe(conn.errorStream)
          val msg = extractCleanApiErrorMessage(code, errBody, provider = "OpenAI")
          throw ProviderHttpException(code, errBody, msg)
        }

        val accumulated = StringBuilder()
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
          var line: String?
          while (reader.readLine().also { line = it } != null) {
            val trimmed = line?.trim().orEmpty()
            if (!trimmed.startsWith("data:")) continue
            val jsonPart = trimmed.removePrefix("data:").trim()
            if (jsonPart.isEmpty() || jsonPart == "[DONE]") continue
            val obj = runCatching { JSONObject(jsonPart) }.getOrNull() ?: continue
            val choices = obj.optJSONArray("choices") ?: continue
            val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: continue
            val textChunk = delta.optString("content")
            if (textChunk.isNotEmpty()) {
              accumulated.append(textChunk)
              collector.emit(accumulated.toString())
            }
          }
        }
        if (accumulated.isBlank()) {
          throw IllegalStateException("OpenAI returned an empty response.")
        }
      } finally {
        conn.disconnect()
      }
    }
  }

  private fun readStreamSafe(stream: java.io.InputStream?): String {
    if (stream == null) return ""
    return runCatching {
      BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }.getOrDefault("")
  }

  companion object {
    internal val DEFAULT_FALLBACK_GEMINI_MODELS =
      listOf(
        "gemini-3.5-flash-lite",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash-lite",
        "gemini-3.5-flash",
        "gemini-3.0-flash",
        "gemini-2.0-flash",
      )

    internal fun extractCleanApiErrorMessage(
      statusCode: Int,
      rawBody: String,
      provider: String = "Gemini",
    ): String {
      val jsonMsg =
        runCatching {
          JSONObject(rawBody).optJSONObject("error")?.optString("message")
        }.getOrNull()
          ?.replace(Regex("\\s+"), " ")
          ?.trim()
          .orEmpty()

      val regexMsg =
        if (jsonMsg.isNotEmpty()) {
          jsonMsg
        } else {
          Regex(""""message"\s*:\s*"((?:[^"\\]|\\.)+)"""")
            .find(rawBody)
            ?.groupValues
            ?.getOrNull(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\n", " ")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        }

      if (regexMsg.isNotEmpty()) {
        return "$provider (HTTP $statusCode): ${regexMsg.take(180)}"
      }

      val sanitized =
        rawBody
          .replace("{", " ")
          .replace("}", " ")
          .replace("\"", " ")
          .replace(Regex("\\s+"), " ")
          .trim()

      return when {
        statusCode == 503 -> "$provider servers are temporarily overloaded (HTTP 503). Please try again."
        statusCode == 429 -> "$provider rate limit reached (HTTP 429). Please wait a few seconds."
        sanitized.isBlank() || sanitized.equals("error", ignoreCase = true) || sanitized.equals("error :", ignoreCase = true) ->
          "$provider returned HTTP $statusCode."
        else -> "$provider (HTTP $statusCode): ${sanitized.take(160)}"
      }
    }

    internal fun isRetryableOrFallbackError(
      statusCode: Int?,
      errorMessage: String,
      error: Throwable? = null,
    ): Boolean {
      if (statusCode != null && statusCode in setOf(400, 404, 429, 500, 502, 503, 504)) {
        return true
      }
      if (error is java.io.IOException) return true
      val msg = errorMessage.lowercase()
      return msg.contains("http 503") ||
        msg.contains("http 429") ||
        msg.contains("http 500") ||
        msg.contains("http 502") ||
        msg.contains("http 504") ||
        msg.contains("http 404") ||
        msg.contains("http 400") ||
        msg.contains("unavailable") ||
        msg.contains("overloaded") ||
        msg.contains("high demand") ||
        msg.contains("resource_exhausted") ||
        msg.contains("rate limit") ||
        msg.contains("no longer available") ||
        msg.contains("not found") ||
        msg.contains("not supported") ||
        msg.contains("deprecated") ||
        msg.contains("timed out")
    }
  }
}
