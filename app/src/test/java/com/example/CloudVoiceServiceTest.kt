package com.example.service

import com.example.data.VoiceProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CloudVoiceServiceTest {
  @Test
  fun `infers voice provider from common api key prefixes`() {
    assertEquals(VoiceProvider.OPENAI_TTS, CloudVoiceService.inferProviderFromKey("sk-proj-1234567890abcdef"))
    assertEquals(VoiceProvider.ELEVENLABS, CloudVoiceService.inferProviderFromKey("sk_1234567890abcdef"))
    assertEquals(VoiceProvider.GOOGLE_CLOUD_TTS, CloudVoiceService.inferProviderFromKey("AIzaSyDummyTestKey12345"))
    assertNull(CloudVoiceService.inferProviderFromKey("unknown-key-format"))
    assertNull(CloudVoiceService.inferProviderFromKey("   "))
  }

  @Test
  fun `sanitizes placeholder secret strings to empty`() {
    assertEquals("", CloudVoiceService.sanitizeConfiguredKey(null))
    assertEquals("", CloudVoiceService.sanitizeConfiguredKey("  "))
    assertEquals("", CloudVoiceService.sanitizeConfiguredKey("your_elevenlabs_api_key_here"))
    assertEquals("", CloudVoiceService.sanitizeConfiguredKey("ELEVENLABS_API_KEY_DEFAULT_VALUE"))
    assertEquals("sk_custom_test_123", CloudVoiceService.sanitizeConfiguredKey("  sk_custom_test_123  "))
  }

  @Test
  fun `default voice engine status uses ElevenLabs primary voice without silent fallback`() {
    val status = VoiceEngineStatus()
    assertEquals(ActiveVoiceEngineMode.ELEVENLABS_PRIMARY, status.mode)
    assertEquals(VoiceProvider.ELEVENLABS, status.configuredProvider)
    assertEquals(CloudVoiceService.DEFAULT_ELEVENLABS_VOICE_ID, status.activeVoiceId)
    assertEquals("Rcmg1zp5qDXiFDjD2zzR", status.activeVoiceId)
    assertFalse(status.fallbackActive)
    assertFalse(status.userApprovedDeviceFallback)
    assertNull(status.fallbackReason)
  }

  @Test
  fun `redacts api key secrets from error messages`() {
    val sanitized = CloudVoiceService.redactKey("Failed with key sk_secret_123456", "sk_secret_123456")
    assertEquals("Failed with key [REDACTED]", sanitized)
  }
}
