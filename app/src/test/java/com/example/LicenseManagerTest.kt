package com.example.domain

import com.example.data.AssistantPreferences
import org.junit.Assert.assertFalse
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
    val key = LicenseManager.generateDeviceBoundKey(uidA, LicenseDuration.PERMANENT)

    val validRes = LicenseManager.verifyAndActivateKey(key, uidA, nowMs = 1_000L)
    assertTrue(validRes is LicenseVerificationResult.Valid)

    val invalidRes = LicenseManager.verifyAndActivateKey(key, uidB, nowMs = 1_000L)
    assertTrue(invalidRes is LicenseVerificationResult.Invalid)
  }

  @Test
  fun `free trial lasts 1 hour and expires afterwards`() {
    val startMs = 1_000_000L
    val prefs = AssistantPreferences(deviceUid = "DEV-12AB-34CD-56EF", trialStartedAtMs = startMs)

    val activeAt59m = LicenseManager.evaluateStatus(prefs, nowMs = startMs + 59L * 60_000L)
    assertTrue(activeAt59m.isTrialActive)

    val expiredAt1h = LicenseManager.evaluateStatus(prefs, nowMs = startMs + 60L * 60_000L + 1_000L)
    assertFalse(expiredAt1h.isTrialActive)
    assertTrue(expiredAt1h.bannerText.contains("Expired"))
    assertTrue(LicenseManager.SUPPORT_WHATSAPP_NUMBER == "03462455545")
    assertTrue(LicenseManager.SUPPORT_EMAIL == "aneesmalik1172@gmail.com")
  }

  @Test
  fun `all seven license durations generate and verify for matching uid`() {
    val uid = "DEV-AB12-CD34-EF56"
    assertTrue(LicenseDuration.entries.size == 7)
    LicenseDuration.entries.forEach { duration ->
      val key = LicenseManager.generateDeviceBoundKey(uid, duration)
      val res = LicenseManager.verifyAndActivateKey(key, uid, nowMs = 5_000L)
      assertTrue("Expected valid key for ${duration.name}", res is LicenseVerificationResult.Valid)
      val valid = res as LicenseVerificationResult.Valid
      assertTrue(valid.durationLabel == duration.label)
    }
  }
}
