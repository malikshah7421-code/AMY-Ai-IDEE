package com.example.domain

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import com.example.data.AssistantPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class CustomLicenseDuration(
  val minutes: Int = 0,
  val hours: Int = 0,
  val days: Int = 0,
  val months: Int = 0,
  val years: Int = 0,
) {
  val totalMinutes: Long
    get() =
      minutes.coerceIn(0, 99_999).toLong() +
        hours.coerceIn(0, 99_999).toLong() * 60L +
        days.coerceIn(0, 99_999).toLong() * 1_440L +
        months.coerceIn(0, 9_999).toLong() * 43_200L +
        years.coerceIn(0, 999).toLong() * 525_600L

  val durationMs: Long
    get() = totalMinutes * 60_000L

  val isValid: Boolean
    get() = totalMinutes > 0L

  fun formatLabel(): String {
    if (totalMinutes <= 0L) return "None"
    val parts = mutableListOf<String>()
    if (years > 0) parts += if (years == 1) "1 Year" else "$years Years"
    if (months > 0) parts += if (months == 1) "1 Month" else "$months Months"
    if (days > 0) parts += if (days == 1) "1 Day" else "$days Days"
    if (hours > 0) parts += if (hours == 1) "1 Hour" else "$hours Hours"
    if (minutes > 0) parts += if (minutes == 1) "1 Min" else "$minutes Min"
    return parts.joinToString(" ")
  }
}

sealed interface LicenseVerificationResult {
  data class Valid(
    val normalizedKey: String,
    val keyDigest: String,
    val durationLabel: String,
    val addedDurationMs: Long,
    val expiresAtMs: Long,
    val totalRemainingMs: Long,
    val stacked: Boolean,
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

  const val TRIAL_DURATION_MS = 20L * 60_000L
  private const val MINUTES_PER_HOUR = 60L
  private const val MINUTES_PER_DAY = 1_440L
  private const val MINUTES_PER_MONTH = 43_200L
  private const val MINUTES_PER_YEAR = 525_600L
  private const val MAX_LICENSE_MINUTES = 100L * MINUTES_PER_YEAR

  private val HEX_NONCE_REGEX = Regex("^[0-9A-F]{8}$")
  private val HEX_MAC_REGEX = Regex("^[0-9A-F]{16}$")
  private val SECURE_RANDOM = SecureRandom()

  // Derived internal HMAC secret segments so keys cannot be reversed or forged by inspecting key strings.
  private val HMAC_SECRET_BYTES: ByteArray by lazy {
    val parts =
      listOf(
        "AM_AI_KEYFORGE_V2",
        "8D4B2F91C6A03E75",
        "SIGMA_HMAC_GUARD_7719",
      )
    MessageDigest.getInstance("SHA-256").digest(parts.joinToString(":").toByteArray(Charsets.UTF_8))
  }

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
    duration: CustomLicenseDuration,
  ): String {
    val cleanId = targetDeviceId.trim().uppercase()
    val totalMinutes = duration.totalMinutes
    if (cleanId.isEmpty() || totalMinutes <= 0L || totalMinutes > MAX_LICENSE_MINUTES) {
      return ""
    }
    val durToken = totalMinutes.toString(36).uppercase()
    val nonceBytes = ByteArray(4).also { SECURE_RANDOM.nextBytes(it) }
    val nonce = nonceBytes.joinToString("") { "%02X".format(it) }
    val sig = hmacSha256Hex("AM2|$cleanId|$durToken|$nonce").take(16)
    return "AM2-$durToken-$nonce-$sig"
  }

  fun verifyAndActivateKey(
    rawKey: String,
    thisDeviceUid: String,
    currentPrefs: AssistantPreferences = AssistantPreferences(),
    nowMs: Long = System.currentTimeMillis(),
  ): LicenseVerificationResult {
    val cleanKey = rawKey.trim().uppercase()
    if (cleanKey.isEmpty()) {
      return LicenseVerificationResult.Invalid("Please enter a valid license key.")
    }

    val keyDigest = sha256Hex(cleanKey)
    val alreadyUsed =
      keyDigest in currentPrefs.usedLicenseKeys ||
        cleanKey in currentPrefs.usedLicenseKeys ||
        cleanKey == currentPrefs.activatedLicenseKey.trim().uppercase()
    if (alreadyUsed) {
      return LicenseVerificationResult.Invalid("This license key has already been used and expired.")
    }

    val parts = cleanKey.split("-")
    if (parts.size == 4 && parts[0] == "AM") {
      return LicenseVerificationResult.Invalid(
        "Legacy key format is no longer accepted. Please request a new v2 license key.",
      )
    }
    if (parts.size != 4 || parts[0] != "AM2") {
      return LicenseVerificationResult.Invalid(
        "Invalid key format. Expected AM2-XXXX-XXXXXXXX-XXXXXXXXXXXXXXXX.",
      )
    }

    val durToken = parts[1]
    val nonce = parts[2]
    val sig = parts[3]

    if (!HEX_NONCE_REGEX.matches(nonce) || !HEX_MAC_REGEX.matches(sig)) {
      return LicenseVerificationResult.Invalid("Malformed or tampered license key.")
    }

    val totalMinutes = durToken.toLongOrNull(36)
    if (totalMinutes == null ||
      totalMinutes <= 0L ||
      totalMinutes > MAX_LICENSE_MINUTES ||
      totalMinutes.toString(36).uppercase() != durToken
    ) {
      return LicenseVerificationResult.Invalid("Unrecognized license duration segment.")
    }

    val cleanUid = thisDeviceUid.trim().uppercase()
    if (cleanUid.isEmpty()) {
      return LicenseVerificationResult.Invalid("Device UID is not ready yet. Please try again.")
    }

    val expectedSig = hmacSha256Hex("AM2|$cleanUid|$durToken|$nonce").take(16)
    val matches =
      MessageDigest.isEqual(
        sig.toByteArray(Charsets.US_ASCII),
        expectedSig.toByteArray(Charsets.US_ASCII),
      )
    if (!matches) {
      return LicenseVerificationResult.Invalid(
        "Invalid key or this key is bound to another Device UID.",
      )
    }

    val addedMs = totalMinutes * 60_000L
    val effectiveTrialStart =
      if (currentPrefs.trialStartedAtMs > 0L) currentPrefs.trialStartedAtMs else nowMs
    val trialEndMs = effectiveTrialStart + TRIAL_DURATION_MS
    val existingLicenseEndMs =
      if (currentPrefs.activatedLicenseKey.isNotBlank() && currentPrefs.licenseExpiresAtMs > 0L) {
        currentPrefs.licenseExpiresAtMs
      } else {
        0L
      }

    val baseEndMs = maxOf(nowMs, existingLicenseEndMs, trialEndMs)
    val newExpiresAtMs =
      if (existingLicenseEndMs == Long.MAX_VALUE) Long.MAX_VALUE else baseEndMs + addedMs
    val totalRemainingMs =
      if (newExpiresAtMs == Long.MAX_VALUE) Long.MAX_VALUE
      else (newExpiresAtMs - nowMs).coerceAtLeast(addedMs)

    return LicenseVerificationResult.Valid(
      normalizedKey = cleanKey,
      keyDigest = keyDigest,
      durationLabel = formatMinutesLabel(totalMinutes),
      addedDurationMs = addedMs,
      expiresAtMs = newExpiresAtMs,
      totalRemainingMs = totalRemainingMs,
      stacked = baseEndMs > nowMs,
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
      val label = prefs.licenseDurationLabel.ifBlank { "Premium" }
      return LicenseUiStatus(
        isPermanent = false,
        isLicensedActive = true,
        isTrialActive = false,
        trialRemainingSeconds = remSec,
        bannerText = "$label License Active · $formatted left",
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
      if (remSec > 0L) "20-Min Free Trial: $timer remaining · Tap to Activate"
      else "20-Min Trial Expired · Purchase Premium License Key"

    return LicenseUiStatus(
      isPermanent = false,
      isLicensedActive = false,
      isTrialActive = remSec > 0L,
      trialRemainingSeconds = remSec,
      bannerText = banner,
      badgeText = if (remSec > 0L) "Trial $badgeTimer" else "Activation Required",
    )
  }

  fun formatMinutesLabel(totalMinutes: Long): String {
    if (totalMinutes <= 0L) return "None"
    var rem = totalMinutes
    val years = rem / MINUTES_PER_YEAR
    rem %= MINUTES_PER_YEAR
    val months = rem / MINUTES_PER_MONTH
    rem %= MINUTES_PER_MONTH
    val days = rem / MINUTES_PER_DAY
    rem %= MINUTES_PER_DAY
    val hours = rem / MINUTES_PER_HOUR
    val mins = rem % MINUTES_PER_HOUR

    val parts = mutableListOf<String>()
    if (years > 0L) parts += if (years == 1L) "1 Year" else "$years Years"
    if (months > 0L) parts += if (months == 1L) "1 Month" else "$months Months"
    if (days > 0L) parts += if (days == 1L) "1 Day" else "$days Days"
    if (hours > 0L) parts += if (hours == 1L) "1 Hour" else "$hours Hours"
    if (mins > 0L) parts += if (mins == 1L) "1 Min" else "$mins Min"
    return parts.joinToString(" ")
  }

  fun formatDurationRemaining(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val days = safe / 86400L
    val hours = (safe % 86400L) / 3600L
    val mins = (safe % 3600L) / 60L
    return when {
      days > 0L -> "${days}d ${hours}h"
      hours > 0L -> "${hours}h ${mins}m"
      else -> "%02d:%02d".format(mins, safe % 60L)
    }
  }

  private fun hmacSha256Hex(payload: String): String {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(HMAC_SECRET_BYTES, "HmacSHA256"))
    val bytes = mac.doFinal(payload.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02X".format(it) }
  }

  fun sha256Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
  }
}
