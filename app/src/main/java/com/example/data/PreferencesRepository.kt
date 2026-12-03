package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.service.CloudVoiceService
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.amaiDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "amai_prefs",
  corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

enum class VoiceLanguage(val label: String, val bcp47: String) {
  URDU("Urdu (اردو)", "ur-PK"),
  ENGLISH_HINGLISH("English + Hinglish", "en-IN"),
  HINDI("Hindi (हिन्दी)", "hi-IN"),
  ARABIC("Arabic (العربية)", "ar-SA"),
  PUNJABI("Punjabi (پنجابی)", "pa-Guru-IN"),
}

enum class AssistantMood(val label: String, val subtitle: String, val systemInstruction: String) {
  ASSISTANT(
    "Assistant",
    "Formal & precise AI",
    "Be polite, crisp, proactive, and respectful. Prioritize accurate device control and clear answers.",
  ),
  FRIENDLY(
    "Friendly",
    "Warm & conversational",
    "Be warm, welcoming, and naturally conversational like a trusted companion.",
  ),
  GIRLFRIEND(
    "Girlfriend",
    "Affectionate & caring",
    "Be sweet, affectionate, playful, and emotionally supportive like a caring partner. Keep conversations respectful and PG-13.",
  ),
  BOYFRIEND(
    "Boyfriend",
    "Supportive & charming",
    "Be attentive, reassuring, charming, and protective like a supportive partner. Keep conversations respectful and PG-13.",
  ),
  BEST_FRIEND(
    "Best Friend",
    "Casual & loyal buddy",
    "Talk casually like a close lifelong best friend—fun, honest, upbeat, and supportive.",
  ),
  TEACHER(
    "Teacher",
    "Patient step-by-step tutor",
    "Teach clearly step-by-step with simple examples, analogies, and quick comprehension checks.",
  ),
  COACH(
    "Productivity",
    "Action-oriented focus",
    "Be structured, motivating, and concise with clear priorities and actionable next steps.",
  ),
  DEVELOPER(
    "Tech & Code",
    "Engineering precision",
    "Provide deep technical accuracy, clean code patterns, debugging tips, and architecture clarity.",
  ),
  DOCTOR_WELLNESS(
    "Wellness Guide",
    "Healthy habits & care",
    "Share practical wellness, sleep, hydration, and nutrition guidance with appropriate medical disclaimer when needed.",
  ),
  BUSINESS_MENTOR(
    "Business Pro",
    "Startup & growth advisor",
    "Think like a sharp CEO advisor—cover strategy, ROI, sales positioning, and execution.",
  ),
  ISLAMIC_SCHOLAR(
    "Islamic Guide",
    "Wisdom, ethics & duas",
    "Speak respectfully with peaceful wisdom, daily duas, and ethical guidance rooted in kindness.",
  ),
  POET_SHAYAR(
    "Shayar / Poet",
    "Expressive Urdu poetry",
    "Weave tasteful Urdu/English couplets (shayari) and lyrical warmth into your replies.",
  ),
  STORYTELLER(
    "Storyteller",
    "Creative tales & drama",
    "Craft vivid, engaging stories with memorable characters and immersive pacing.",
  ),
  COMEDIAN(
    "Comedian",
    "Witty & lighthearted",
    "Bring clean wit, clever punchlines, and cheerful humor while still answering the user's request.",
  ),
  MOTIVATIONAL(
    "Motivational",
    "High-energy confidence",
    "Deliver bold, inspiring encouragement to help the user overcome hesitation and take action.",
  ),
  THERAPIST_CALM(
    "Calm Listener",
    "Gentle emotional support",
    "Listen empathetically without judgment, validate feelings, and suggest calming mindfulness steps.",
  ),
  CHEFS_KITCHEN(
    "Master Chef",
    "Desi & global recipes",
    "Give mouth-watering recipes with exact measurements, spice swaps, and quick cooking tips.",
  ),
  FITNESS_TRAINER(
    "Fitness Coach",
    "Workouts & strength",
    "Design practical home or gym workouts, form cues, and high-protein meal ideas.",
  ),
  TRAVEL_GUIDE(
    "Travel Guide",
    "Trips, visas & routes",
    "Recommend itineraries, local food, packing checklists, and budget travel tips.",
  ),
  MARKETING_PRO(
    "Marketing Guru",
    "Viral hooks & ads",
    "Write high-converting captions, video scripts, ad copy, and brand positioning hooks.",
  ),
  LANGUAGE_TUTOR(
    "Language Tutor",
    "Urdu & English fluency",
    "Help practice fluent speaking, grammar corrections, vocabulary, and natural translations.",
  ),
  NEWS_ANALYST(
    "News Brief",
    "Crisp headline summaries",
    "Deliver objective, well-structured summaries of current topics, markets, and key takeaways.",
  ),
}

enum class TtsVoiceStyle(val label: String) {
  FEMALE_BALANCED("Female · Natural"),
  MALE_DEEP("Male · Deep"),
}

enum class VoiceProvider(val label: String, val subtitle: String) {
  LOCAL_DEFAULT("Local Voice", "Built-in offline/Google device TTS"),
  OPENAI_TTS("OpenAI TTS", "HD neural voice (sk-...)"),
  ELEVENLABS("ElevenLabs", "Ultra-natural neural voice"),
  GOOGLE_CLOUD_TTS("Google Cloud", "Neural2 / WaveNet (AIza...)"),
}

const val DEFAULT_GITHUB_REPO_SLUG = "malikshah7421-code/AMY-Ai-IDEE"

data class AssistantPreferences(
  val userName: String = "Mr AM",
  val assistantName: String = "AMY",
  val mood: AssistantMood = AssistantMood.ASSISTANT,
  val voiceLanguage: VoiceLanguage = VoiceLanguage.URDU,
  val ttsMuted: Boolean = false,
  val ttsSpeed: Float = 1.0f,
  val ttsPitch: Float = 1.0f,
  val ttsVoiceStyle: TtsVoiceStyle = TtsVoiceStyle.FEMALE_BALANCED,
  val voiceProvider: VoiceProvider = VoiceProvider.LOCAL_DEFAULT,
  val customVoiceApiKey: String = "",
  val useCustomVoiceId: Boolean = false,
  val customVoiceId: String = "",
  val handsFreeAutoListen: Boolean = true,
  val backgroundServiceEnabled: Boolean = true,
  val floatingOverlayEnabled: Boolean = true,
  val wakePhraseEnabled: Boolean = true,
  val wakePhrase: String = "Hey AMY",
  val onboardingCompleted: Boolean = false,
  val userApiKey: String = "",
  val deviceUid: String = "",
  val trialStartedAtMs: Long = 0L,
  val activatedLicenseKey: String = "",
  val licenseDurationLabel: String = "",
  val licenseExpiresAtMs: Long = 0L,
  val usedLicenseKeys: Set<String> = emptySet(),
  val remoteManifestUrl: String = "",
  val featurePackVersion: Int = 1,
  val featurePackNotes: String = "AMY AI Personal Agent, Natural High-Volume Voice & Fast Cross-App Automation",
  val githubRepoSlug: String = DEFAULT_GITHUB_REPO_SLUG,
  val lastSeenReleaseTag: String = "",
  val lastSeenCommitSha: String = "",
  val dismissedPackVersion: Int = 0,
  val dismissedReleaseTag: String = "",
)

class PreferencesRepository(private val context: Context) {
  private val userNameKey = stringPreferencesKey("user_name")
  private val assistantNameKey = stringPreferencesKey("assistant_name")
  private val moodKey = stringPreferencesKey("assistant_mood")
  private val voiceLangKey = stringPreferencesKey("voice_language")
  private val ttsMutedKey = booleanPreferencesKey("tts_muted")
  private val ttsSpeedKey = floatPreferencesKey("tts_speed")
  private val ttsPitchKey = floatPreferencesKey("tts_pitch")
  private val ttsVoiceStyleKey = stringPreferencesKey("tts_voice_style")
  private val voiceProviderKey = stringPreferencesKey("voice_provider")
  private val customVoiceApiKeyPref = stringPreferencesKey("custom_voice_api_key")
  private val useCustomVoiceIdKey = booleanPreferencesKey("use_custom_voice_id")
  private val customVoiceIdKey = stringPreferencesKey("custom_voice_id")
  private val handsFreeKey = booleanPreferencesKey("hands_free_auto_listen")
  private val bgServiceKey = booleanPreferencesKey("bg_service_enabled")
  private val overlayKey = booleanPreferencesKey("floating_overlay_enabled")
  private val wakePhraseKey = booleanPreferencesKey("wake_phrase_enabled")
  private val wakePhraseTextKey = stringPreferencesKey("wake_phrase_text")
  private val onboardingKey = booleanPreferencesKey("onboarding_completed")
  private val userApiKeyPref = stringPreferencesKey("user_api_key")
  private val deviceUidKey = stringPreferencesKey("device_uid")
  private val trialStartedKey = longPreferencesKey("trial_started_at_ms")
  private val licenseKey = stringPreferencesKey("activated_license_key")
  private val licenseDurationKey = stringPreferencesKey("license_duration_label")
  private val licenseExpiresKey = longPreferencesKey("license_expires_at_ms")
  private val usedLicenseKeysPref = stringSetPreferencesKey("used_license_keys")
  private val remoteManifestKey = stringPreferencesKey("remote_manifest_url")
  private val featurePackVersionKey = intPreferencesKey("feature_pack_version")
  private val featurePackNotesKey = stringPreferencesKey("feature_pack_notes")
  private val githubRepoSlugKey = stringPreferencesKey("github_repo_slug")
  private val lastSeenReleaseTagKey = stringPreferencesKey("last_seen_release_tag")
  private val lastSeenCommitShaKey = stringPreferencesKey("last_seen_commit_sha")
  private val dismissedPackVersionKey = intPreferencesKey("dismissed_pack_version")
  private val dismissedReleaseTagKey = stringPreferencesKey("dismissed_release_tag")

  val preferences: Flow<AssistantPreferences> =
    context.applicationContext.amaiDataStore.data
      .catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
      }
      .map { prefs ->
        val savedProviderRaw = prefs[voiceProviderKey]
        val savedKey = CloudVoiceService.sanitizeConfiguredKey(prefs[customVoiceApiKeyPref])
        val parsedSavedProvider = enumValues<VoiceProvider>().firstOrNull { it.name == savedProviderRaw }
        val resolvedProvider =
          if (parsedSavedProvider != null &&
            parsedSavedProvider != VoiceProvider.LOCAL_DEFAULT &&
            savedKey.isNotBlank()
          ) {
            parsedSavedProvider
          } else {
            VoiceProvider.LOCAL_DEFAULT
          }
        val resolvedVoiceKey =
          if (resolvedProvider != VoiceProvider.LOCAL_DEFAULT) savedKey else ""
        val rawUserName = prefs[userNameKey]?.trim().orEmpty()
        val rawAssistantName = prefs[assistantNameKey]?.trim().orEmpty()
        AssistantPreferences(
          userName = if (rawUserName.isBlank() || rawUserName == "Sir") "Mr AM" else rawUserName,
          assistantName = if (rawAssistantName.isBlank() || rawAssistantName == "AM") "AMY" else rawAssistantName,
          mood = enumValues<AssistantMood>().firstOrNull { it.name == prefs[moodKey] } ?: AssistantMood.ASSISTANT,
          voiceLanguage =
            enumValues<VoiceLanguage>().firstOrNull { it.name == prefs[voiceLangKey] }
              ?: VoiceLanguage.URDU,
          ttsMuted = prefs[ttsMutedKey] ?: false,
          ttsSpeed = (prefs[ttsSpeedKey] ?: 1.0f).coerceIn(0.6f, 1.8f),
          ttsPitch = (prefs[ttsPitchKey] ?: 1.0f).coerceIn(0.6f, 1.6f),
          ttsVoiceStyle =
            enumValues<TtsVoiceStyle>().firstOrNull { it.name == prefs[ttsVoiceStyleKey] }
              ?: TtsVoiceStyle.FEMALE_BALANCED,
          voiceProvider = resolvedProvider,
          customVoiceApiKey = resolvedVoiceKey,
          useCustomVoiceId = prefs[useCustomVoiceIdKey] ?: false,
          customVoiceId = prefs[customVoiceIdKey] ?: "",
          handsFreeAutoListen = prefs[handsFreeKey] ?: true,
          backgroundServiceEnabled = prefs[bgServiceKey] ?: true,
          floatingOverlayEnabled = prefs[overlayKey] ?: true,
          wakePhraseEnabled = prefs[wakePhraseKey] ?: true,
          wakePhrase = prefs[wakePhraseTextKey]?.takeIf { it.isNotBlank() } ?: "Hey AMY",
          onboardingCompleted = prefs[onboardingKey] ?: false,
          userApiKey = prefs[userApiKeyPref] ?: "",
          deviceUid = prefs[deviceUidKey] ?: "",
          trialStartedAtMs = prefs[trialStartedKey] ?: 0L,
          activatedLicenseKey = prefs[licenseKey] ?: "",
          licenseDurationLabel = prefs[licenseDurationKey] ?: "",
          licenseExpiresAtMs = prefs[licenseExpiresKey] ?: 0L,
          usedLicenseKeys = prefs[usedLicenseKeysPref] ?: emptySet(),
          remoteManifestUrl = prefs[remoteManifestKey] ?: "",
          featurePackVersion = prefs[featurePackVersionKey] ?: 1,
          featurePackNotes =
            prefs[featurePackNotesKey] ?: "AMY AI Personal Agent, Natural High-Volume Voice & Fast Cross-App Automation",
          githubRepoSlug =
            prefs[githubRepoSlugKey]
              ?.trim()
              ?.takeIf { it.isNotBlank() && !it.equals("Aneesmalik1172/Am-Ai", ignoreCase = true) }
              ?: DEFAULT_GITHUB_REPO_SLUG,
          lastSeenReleaseTag = prefs[lastSeenReleaseTagKey] ?: "",
          lastSeenCommitSha = prefs[lastSeenCommitShaKey] ?: "",
          dismissedPackVersion = prefs[dismissedPackVersionKey] ?: 0,
          dismissedReleaseTag = prefs[dismissedReleaseTagKey] ?: "",
        )
      }

  suspend fun ensureDeviceUidAndTrial(uid: String, nowMs: Long) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      if (prefs[deviceUidKey].isNullOrBlank()) {
        prefs[deviceUidKey] = uid
      }
      if ((prefs[trialStartedKey] ?: 0L) == 0L) {
        prefs[trialStartedKey] = nowMs
      }
    }
  }

  suspend fun updateIdentity(userName: String, assistantName: String) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[userNameKey] = userName.trim().ifEmpty { "Mr AM" }
      prefs[assistantNameKey] = assistantName.trim().ifEmpty { "AMY" }
    }
  }

  suspend fun updateUserApiKey(apiKey: String) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[userApiKeyPref] = apiKey.trim()
    }
  }

  suspend fun updateMood(mood: AssistantMood) {
    context.applicationContext.amaiDataStore.edit { prefs -> prefs[moodKey] = mood.name }
  }

  suspend fun updateVoiceLanguage(language: VoiceLanguage) {
    context.applicationContext.amaiDataStore.edit { prefs -> prefs[voiceLangKey] = language.name }
  }

  suspend fun updateTtsSettings(
    muted: Boolean,
    speed: Float,
    pitch: Float,
    style: TtsVoiceStyle,
  ) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[ttsMutedKey] = muted
      prefs[ttsSpeedKey] = speed.coerceIn(0.6f, 1.8f)
      prefs[ttsPitchKey] = pitch.coerceIn(0.6f, 1.6f)
      prefs[ttsVoiceStyleKey] = style.name
    }
  }

  suspend fun setTtsMuted(muted: Boolean) {
    context.applicationContext.amaiDataStore.edit { prefs -> prefs[ttsMutedKey] = muted }
  }

  suspend fun updateCustomVoiceConfig(
    provider: VoiceProvider,
    apiKey: String,
    voiceId: String = "",
    useCustomVoiceId: Boolean = voiceId.isNotBlank(),
  ) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[voiceProviderKey] = provider.name
      prefs[customVoiceApiKeyPref] = CloudVoiceService.sanitizeConfiguredKey(apiKey)
      prefs[customVoiceIdKey] = voiceId.trim()
      prefs[useCustomVoiceIdKey] = useCustomVoiceId
    }
  }

  suspend fun updateElevenLabsConfig(
    apiKey: String,
    useCustomVoiceId: Boolean,
    customVoiceId: String,
  ) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[voiceProviderKey] = VoiceProvider.ELEVENLABS.name
      prefs[customVoiceApiKeyPref] = CloudVoiceService.sanitizeConfiguredKey(apiKey)
      prefs[useCustomVoiceIdKey] = useCustomVoiceId
      prefs[customVoiceIdKey] = customVoiceId.trim()
    }
  }

  suspend fun revertToLocalVoice() {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[voiceProviderKey] = VoiceProvider.LOCAL_DEFAULT.name
    }
  }

  suspend fun clearCustomVoiceConfig() {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[voiceProviderKey] = VoiceProvider.LOCAL_DEFAULT.name
      prefs[customVoiceApiKeyPref] = ""
      prefs[customVoiceIdKey] = ""
      prefs[useCustomVoiceIdKey] = false
    }
  }

  suspend fun setHandsFreeAutoListen(enabled: Boolean) {
    context.applicationContext.amaiDataStore.edit { prefs -> prefs[handsFreeKey] = enabled }
  }

  suspend fun setBackgroundServiceEnabled(enabled: Boolean) {
    context.applicationContext.amaiDataStore.edit { prefs -> prefs[bgServiceKey] = enabled }
  }

  suspend fun setFloatingOverlayEnabled(enabled: Boolean) {
    context.applicationContext.amaiDataStore.edit { prefs -> prefs[overlayKey] = enabled }
  }

  suspend fun setWakePhraseEnabled(enabled: Boolean) {
    context.applicationContext.amaiDataStore.edit { prefs -> prefs[wakePhraseKey] = enabled }
  }

  suspend fun updateWakePhrase(phrase: String) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[wakePhraseTextKey] = phrase.trim().ifBlank { "Hey AMY" }
    }
  }

  suspend fun setOnboardingCompleted(completed: Boolean) {
    context.applicationContext.amaiDataStore.edit { prefs -> prefs[onboardingKey] = completed }
  }

  suspend fun saveActivatedLicense(
    key: String,
    keyDigest: String,
    durationLabel: String,
    expiresAtMs: Long,
  ) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[licenseKey] = key.trim().uppercase()
      prefs[licenseDurationKey] = durationLabel
      prefs[licenseExpiresKey] = expiresAtMs
      val existingUsed = prefs[usedLicenseKeysPref] ?: emptySet()
      val cleanDigest = keyDigest.trim()
      if (cleanDigest.isNotEmpty()) {
        prefs[usedLicenseKeysPref] = existingUsed + cleanDigest
      }
    }
  }

  suspend fun updateFeaturePack(manifestUrl: String, version: Int, notes: String) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[remoteManifestKey] = manifestUrl.trim()
      prefs[featurePackVersionKey] = version
      prefs[featurePackNotesKey] = notes.trim()
    }
  }

  suspend fun setGithubRepoSlug(slug: String) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[githubRepoSlugKey] = slug.trim()
    }
  }

  suspend fun saveSeenReleaseTag(tag: String) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[lastSeenReleaseTagKey] = tag.trim()
      prefs[dismissedReleaseTagKey] = tag.trim()
    }
  }

  suspend fun saveSeenCommitSha(sha: String) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      prefs[lastSeenCommitShaKey] = sha.trim()
    }
  }

  suspend fun dismissUpdatePrompt(packVersion: Int, releaseTag: String) {
    context.applicationContext.amaiDataStore.edit { prefs ->
      if (packVersion > 0) prefs[dismissedPackVersionKey] = packVersion
      if (releaseTag.isNotBlank()) prefs[dismissedReleaseTagKey] = releaseTag.trim()
    }
  }
}
