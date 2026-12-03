package com.example.domain

import com.example.data.AssistantPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseManagerTest {
  @Test
  fun `verifies admin passcode case and whitespace insensitively`() {
    assertTrue(LicenseManager.verifyAdminPassword("AneesMalik1172"))
    assertTrue(LicenseManager.verifyAdminPassword(" anees malik 1172 "))
    assertTrue(LicenseManager.verifyAdminPassword("AneesMalik11721172"))
    assertFalse(LicenseManager.verifyAdminPassword("wrongpass"))
    assertFalse(LicenseManager.verifyAdminPassword(""))
  }

  @Test
  fun `generated key only activates on matching device uid`() {
    val uidA = "DEV-12AB-34CD-56EF"
    val uidB = "DEV-9999-8888-7777"
    val key = LicenseManager.generateDeviceBoundKey(uidA, CustomLicenseDuration(months = 1))
    assertTrue(key.startsWith("AM2-"))

    val validRes = LicenseManager.verifyAndActivateKey(key, uidA, nowMs = 1_000L)
    assertTrue(validRes is LicenseVerificationResult.Valid)

    val invalidRes = LicenseManager.verifyAndActivateKey(key, uidB, nowMs = 1_000L)
    assertTrue(invalidRes is LicenseVerificationResult.Invalid)
  }

  @Test
  fun `free trial lasts 20 minutes and expires afterwards`() {
    val startMs = 1_000_000L
    val prefs = AssistantPreferences(deviceUid = "DEV-12AB-34CD-56EF", trialStartedAtMs = startMs)

    val activeAt19m = LicenseManager.evaluateStatus(prefs, nowMs = startMs + 19L * 60_000L)
    assertTrue(activeAt19m.isTrialActive)
    assertTrue(activeAt19m.bannerText.contains("20-Min Free Trial"))

    val expiredAt20m = LicenseManager.evaluateStatus(prefs, nowMs = startMs + 20L * 60_000L + 1_000L)
    assertFalse(expiredAt20m.isTrialActive)
    assertTrue(expiredAt20m.bannerText.contains("Expired"))
    assertTrue(LicenseManager.SUPPORT_WHATSAPP_NUMBER == "03462455545")
    assertTrue(LicenseManager.SUPPORT_EMAIL == "aneesmalik1172@gmail.com")
  }

  @Test
  fun `custom durations work and zero duration returns empty key`() {
    val uid = "DEV-AB12-CD34-EF56"
    assertEquals("", LicenseManager.generateDeviceBoundKey(uid, CustomLicenseDuration()))

    val samples =
      listOf(
        CustomLicenseDuration(minutes = 7) to "7 Min",
        CustomLicenseDuration(hours = 2) to "2 Hours",
        CustomLicenseDuration(days = 5) to "5 Days",
        CustomLicenseDuration(months = 1) to "1 Month",
        CustomLicenseDuration(years = 1) to "1 Year",
        CustomLicenseDuration(months = 2, days = 3, hours = 4, minutes = 5) to "2 Months 3 Days 4 Hours 5 Min",
      )

    samples.forEach { (duration, expectedLabel) ->
      val key = LicenseManager.generateDeviceBoundKey(uid, duration)
      assertTrue("Expected key for $expectedLabel", key.startsWith("AM2-"))
      val res = LicenseManager.verifyAndActivateKey(key, uid, AssistantPreferences(trialStartedAtMs = 5_000L), nowMs = 5_000L)
      assertTrue("Expected valid key for $expectedLabel", res is LicenseVerificationResult.Valid)
      val valid = res as LicenseVerificationResult.Valid
      assertEquals(expectedLabel, valid.durationLabel)
    }
  }

  @Test
  fun `keys are unique unforgeable and tamper resistant`() {
    val uid = "DEV-AB12-CD34-EF56"
    val dur = CustomLicenseDuration(days = 7)
    val k1 = LicenseManager.generateDeviceBoundKey(uid, dur)
    val k2 = LicenseManager.generateDeviceBoundKey(uid, dur)
    assertNotEquals(k1, k2)

    val parts = k1.split("-").toMutableList()
    // Tamper duration segment
    val tamperedDur = "${parts[0]}-9999-${parts[2]}-${parts[3]}"
    assertTrue(LicenseManager.verifyAndActivateKey(tamperedDur, uid) is LicenseVerificationResult.Invalid)

    // Tamper last char of MAC signature
    val last = parts[3].last()
    val flippedLast = if (last == 'A') 'B' else 'A'
    val tamperedSig = "${parts[0]}-${parts[1]}-${parts[2]}-${parts[3].dropLast(1)}$flippedLast"
    assertTrue(LicenseManager.verifyAndActivateKey(tamperedSig, uid) is LicenseVerificationResult.Invalid)

    // Reject legacy AM- format
    assertTrue(
      LicenseManager.verifyAndActivateKey("AM-7MIN-1234-ABCDEF", uid) is LicenseVerificationResult.Invalid,
    )
  }

  @Test
  fun `activating keys stacks onto remaining trial and existing license and blocks reuse`() {
    val uid = "DEV-1234-5678-9ABC"
    val trialStartMs = 1_000_000L
    // 10 minutes into the 20-minute trial => 10 minutes remaining
    val firstActivateAtMs = trialStartMs + 10L * 60_000L
    val initialPrefs = AssistantPreferences(deviceUid = uid, trialStartedAtMs = trialStartMs)

    val key7Min = LicenseManager.generateDeviceBoundKey(uid, CustomLicenseDuration(minutes = 7))
    val res1 = LicenseManager.verifyAndActivateKey(key7Min, uid, initialPrefs, firstActivateAtMs)
    assertTrue(res1 is LicenseVerificationResult.Valid)
    val valid1 = res1 as LicenseVerificationResult.Valid
    assertTrue(valid1.stacked)
    // 10m remaining + 7m = 17m total remaining
    assertEquals(17L * 60_000L, valid1.totalRemainingMs)

    val prefsAfterFirst =
      initialPrefs.copy(
        activatedLicenseKey = valid1.normalizedKey,
        licenseDurationLabel = "Premium",
        licenseExpiresAtMs = valid1.expiresAtMs,
        usedLicenseKeys = setOf(valid1.keyDigest),
      )

    // Reusing the same 7-minute key must be rejected
    val reuseRes = LicenseManager.verifyAndActivateKey(key7Min, uid, prefsAfterFirst, firstActivateAtMs + 60_000L)
    assertTrue(reuseRes is LicenseVerificationResult.Invalid)
    assertTrue((reuseRes as LicenseVerificationResult.Invalid).reason.contains("already been used"))

    // Activate a 1-hour key 2 minutes later (15m remaining + 60m = 75m total)
    val secondActivateAtMs = firstActivateAtMs + 2L * 60_000L
    val key1Hour = LicenseManager.generateDeviceBoundKey(uid, CustomLicenseDuration(hours = 1))
    val res2 = LicenseManager.verifyAndActivateKey(key1Hour, uid, prefsAfterFirst, secondActivateAtMs)
    assertTrue(res2 is LicenseVerificationResult.Valid)
    val valid2 = res2 as LicenseVerificationResult.Valid
    assertTrue(valid2.stacked)
    assertEquals(75L * 60_000L, valid2.totalRemainingMs)
  }
}
