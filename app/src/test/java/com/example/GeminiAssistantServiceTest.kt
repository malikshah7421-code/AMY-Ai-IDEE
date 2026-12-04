package com.example

import com.example.data.GeminiAssistantService
import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiAssistantServiceTest {
  @Test
  fun `extracts clean error message from HTTP 503 JSON without raw braces`() {
    val body =
      """
      {
        "error": {
          "code": 503,
          "message": "This model is currently experiencing high demand. Spikes in demand are usually temporary.",
          "status": "UNAVAILABLE"
        }
      }
      """.trimIndent()

    val clean = GeminiAssistantService.extractCleanApiErrorMessage(503, body, provider = "Planner")
    assertTrue(clean.contains("HTTP 503"))
    assertTrue(clean.contains("experiencing high demand"))
    assertFalse(clean.contains("{"))
    assertFalse(clean.contains("\n"))
  }

  @Test
  fun `handles truncated or empty 503 body gracefully without JSON syntax noise`() {
    val cleanTruncated =
      GeminiAssistantService.extractCleanApiErrorMessage(503, "{\n  \"error\": {", provider = "Planner")
    assertEquals(
      "Planner servers are temporarily overloaded (HTTP 503). Please try again.",
      cleanTruncated,
    )
    assertFalse(cleanTruncated.contains("{"))
  }

  @Test
  fun `classifies 503, 429, 500, 404 and IO timeouts as retryable or fallback eligible`() {
    assertTrue(GeminiAssistantService.isRetryableOrFallbackError(503, "Service Unavailable"))
    assertTrue(GeminiAssistantService.isRetryableOrFallbackError(429, "Quota exceeded"))
    assertTrue(GeminiAssistantService.isRetryableOrFallbackError(500, "Internal error"))
    assertTrue(GeminiAssistantService.isRetryableOrFallbackError(502, "Bad gateway"))
    assertTrue(GeminiAssistantService.isRetryableOrFallbackError(504, "Gateway timeout"))
    assertTrue(GeminiAssistantService.isRetryableOrFallbackError(404, "Model not found"))
    assertTrue(
      GeminiAssistantService.isRetryableOrFallbackError(
        null,
        "connect failed",
        SocketTimeoutException("Read timed out"),
      ),
    )
    assertTrue(
      GeminiAssistantService.isRetryableOrFallbackError(
        null,
        "stream reset",
        IOException("Connection reset"),
      ),
    )
    assertTrue(
      GeminiAssistantService.isRetryableOrFallbackError(null, "Model is currently UNAVAILABLE"),
    )

    assertFalse(GeminiAssistantService.isRetryableOrFallbackError(401, "API key not valid"))
    assertFalse(GeminiAssistantService.isRetryableOrFallbackError(403, "Permission denied"))
  }
}
