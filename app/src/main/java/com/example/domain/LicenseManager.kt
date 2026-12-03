package com.example.domain

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import com.example.data.AssistantPreferences
import java.security.MessageDigest
import java.util.UUID
import kotlin.random.Random

enum class LicenseDuration(val code: String, val label: String, val durationMs: Long) {
  TRIAL_7M("7MIN", "7 Minutes", 7L * 60_000L),
  HOUR_1("1HR", "1 Hour", 60L * 60_000L),
  DAY_1("1DAY", "1 Day", 24L * 60L * 60_000L),
  DAYS_7("7DAY", "7 Days", 7L * 24L * 60L * 60_000L),
  DAYS_30("30DY", "30 Days", 30L * 24L * 60L * 60_000L),
  YEAR_1("1YR", "1 Year", 365L * 24L * 60L * 60_000L),
  PERMANENT("LIFE", "Permanent", Long.MAX_VALUE),
}

sealed interface LicenseVerificationResult {
  data class Valid(
    val normalizedKey: String,
    val durationLabel: String,
    val expiresAtMs: Long,
  ) : LicenseVerificationResult

  data class Invalid(val reason: String) : LicenseVerificationResult
}

data class LicenseUiStatus(
  val isPermanent: Boolean,
  val isLicensedActive: Boolean,
  val isTrialActive: Boolean,
  val trialRemainingSeconds: Long,
  val bannerText: String,
  val badgeText: String,
)

object LicenseManager {
  const val SUPPORT_WHATSAPP_NUMBER = "03462455545"
  const val SUPPORT_WHATSAPP_E164 = "923462455545"
  const val SUPPORT_EMAIL = "aneesmalik1172@gmail.com"

  private const val SIGNING_SALT = "AM_AI_DEVICE_BIND_V2_94F3EB6D"
  private const val TRIAL_DURATION_MS = 1L * 60L * 60_000L

  // SHA-256 digests of normalized admin passcodes (whitespace stripped, lowercased)
  private val ADMIN_PASSCODE_DIGESTS =
    setOf(
      sha256Hex("aneesmalik1172"),
      sha256Hex("aneesmalik11721172"),
    )

  @SuppressLint("HardwareIds")
  fun computeDeviceUid(context: Context): String {
    val androidId =
      try {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
      } catch (_: Exception) {
        ""
      }
    val seed = androidId.ifBlank { UUID.randomUUID().toString() }
    val digest = sha256Hex("UID:$seed:${context.packageName}").uppercase()
    return "DEV-${digest.substring(0, 4)}-${digest.substring(4, 8)}-${digest.substring(8, 12)}"
  }

  fun verifyAdminPassword(rawInput: String): Boolean {
    val normalized = rawInput.replace(Regex("\\s+"), "").lowercase()
    if (normalized.isEmpty()) return false
    return sha256Hex(normalized) in ADMIN_PASSCODE_DIGESTS
  }

  fun generateDeviceBoundKey(
    targetDeviceId: String,
    duration: LicenseDuration,
  ): String {
    val cleanId = targetDeviceId.trim().uppercase()
    val nonce = Random.nextInt(0x1000, 0x10000).toString(16).uppercase()
    val sig = computeBoundSegment("$cleanId:${duration.code}:$nonce:$SIGNING_SALT", 6)
    return "AM-${duration.code}-$nonce-$sig"
  }

  fun verifyAndActivateKey(
    rawKey: String,
    thisDeviceUid: String,
    nowMs: Long = System.currentTimeMillis(),
  ): LicenseVerificationResult {
    val cleanKey = rawKey.trim().uppercase()
    val parts = cleanKey.split("-")
    if (parts.size != 4 || parts[0] != "AM") {
      return LicenseVerificationResult.Invalid("Invalid key format. Expected AM-XXXX-XXXX-XXXXXX.")
    }
    val durCode = parts[1]
    val nonce = parts[2]
    val sig = parts[3]

    val duration =
      LicenseDuration.entries.firstOrNull { it.code == durCode }
        ?: return LicenseVerificationResult.Invalid("Unrecognized license duration segment.")

    val cleanUid = thisDeviceUid.trim().uppercase()
    val expectedSig = computeBoundSegment("$cleanUid:${duration.code}:$nonce:$SIGNING_SALT", 6)
    if (sig != expectedSig) {
      return LicenseVerificationResult.Invalid(
        "This key is bound to another Device UID and cannot be used on this device.",
      )
    }

    val expiresAt =
      if (duration == LicenseDuration.PERMANENT) Long.MAX_VALUE
      else nowMs + duration.durationMs

    return LicenseVerificationResult.Valid(
      normalizedKey = cleanKey,
      durationLabel = duration.label,
      expiresAtMs = expiresAt,
    )
  }

  fun evaluateStatus(
    prefs: AssistantPreferences,
    nowMs: Long = System.currentTimeMillis(),
  ): LicenseUiStatus {
    val hasKey = prefs.activatedLicenseKey.isNotBlank()
    val isPerm = hasKey && prefs.licenseExpiresAtMs == Long.MAX_VALUE
    val isTimedActive = hasKey && prefs.licenseExpiresAtMs > nowMs && !isPerm
    if (isPerm) {
      return LicenseUiStatus(
        isPermanent = true,
        isLicensedActive = true,
        isTrialActive = false,
        trialRemainingSeconds = 0L,
        bannerText = "Lifetime License Active · ${prefs.deviceUid}",
        badgeText = "PRO · Lifetime",
      )
    }
    if (isTimedActive) {
      val remSec = ((prefs.licenseExpiresAtMs - nowMs) / 1000L).coerceAtLeast(0L)
      val formatted = formatDurationRemaining(remSec)
      return LicenseUiStatus(
        isPermanent = false,
        isLicensedActive = true,
        isTrialActive = false,
        trialRemainingSeconds = remSec,
        bannerText = "${prefs.licenseDurationLabel} License Active · $formatted left",
        badgeText = "Active · $formatted",
      )
    }

    val trialStart = if (prefs.trialStartedAtMs > 0L) prefs.trialStartedAtMs else nowMs
    val trialEnd = trialStart + TRIAL_DURATION_MS
    val remSec = ((trialEnd - nowMs) / 1000L).coerceAtLeast(0L)
    val hours = remSec / 3600L
    val mins = (remSec % 3600L) / 60L
    val secs = remSec % 60L
    val timer = "%02d:%02d:%02d".format(hours, mins, secs)
    val badgeTimer = if (hours > 0L) "${hours}h ${mins}m" else "%02d:%02d".format(mins, secs)
    val banner =
      if (remSec > 0L) "1-Hour Free Trial: $timer remaining · Tap to Activate"
      else "1-Hour Trial Expired · Purchase Premium License Key"

    return LicenseUiStatus(
      isPermanent = false,
      isLicensedActive = false,
      isTrialActive = remSec > 0L,
      trialRemainingSeconds = remSec,
      bannerText = banner,
      badgeText = if (remSec > 0L) "Trial $badgeTimer" else "Activation Required",
    )
  }

  private fun formatDurationRemaining(seconds: Long): String {
    val days = seconds / 86400L
    val hours = (seconds % 86400L) / 3600L
    val mins = (seconds % 3600L) / 60L
    return when {
      days > 0 -> "${days}d ${hours}h"
      hours > 0 -> "${hours}h ${mins}m"
      else -> "%02d:%02d".format(mins, seconds % 60L)
    }
  }

  private fun computeBoundSegment(payload: String, length: Int): String {
    return sha256Hex(payload).uppercase().take(length)
  }

  private fun sha256Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
  }
}
