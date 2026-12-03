package com.example.domain

import com.example.data.DEFAULT_GITHUB_REPO_SLUG
import com.example.data.FeatureUpdateManager
import com.example.data.FeatureUpdateOutcome
import com.example.data.GitHubReleaseInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeatureUpdateManagerTest {
  @Test
  fun `normalizes valid github repo inputs to owner slash repo`() {
    assertEquals("aneesmalik/am-ai", FeatureUpdateManager.normalizeGithubRepoSlug("aneesmalik/am-ai"))
    assertEquals(
      "aneesmalik/am-ai",
      FeatureUpdateManager.normalizeGithubRepoSlug("https://github.com/aneesmalik/am-ai"),
    )
    assertEquals(
      "aneesmalik/am-ai",
      FeatureUpdateManager.normalizeGithubRepoSlug("https://github.com/aneesmalik/am-ai.git"),
    )
    assertEquals(
      "aneesmalik/am-ai",
      FeatureUpdateManager.normalizeGithubRepoSlug("https://github.com/aneesmalik/am-ai/releases"),
    )
    assertEquals("malikshah7421-code/AMY-Ai-IDEE", DEFAULT_GITHUB_REPO_SLUG)
    assertEquals(
      DEFAULT_GITHUB_REPO_SLUG,
      FeatureUpdateManager.normalizeGithubRepoSlug(DEFAULT_GITHUB_REPO_SLUG),
    )
  }

  @Test
  fun `rejects invalid or blank github repo slugs`() {
    assertNull(FeatureUpdateManager.normalizeGithubRepoSlug(""))
    assertNull(FeatureUpdateManager.normalizeGithubRepoSlug("   "))
    assertNull(FeatureUpdateManager.normalizeGithubRepoSlug("only-one-part"))
    assertNull(FeatureUpdateManager.normalizeGithubRepoSlug("bad user/repo"))
  }

  @Test
  fun `extracts ci build versionCode from release tag`() {
    assertEquals(15L, FeatureUpdateManager.extractBuildVersionCode("debug-apk-build-14-1"))
    assertEquals(2L, FeatureUpdateManager.extractBuildVersionCode("debug-apk-build-1"))
    assertNull(FeatureUpdateManager.extractBuildVersionCode("v1.0.0"))
  }

  @Test
  fun `formats display versions and compares semantic tuples`() {
    assertEquals("1.0.14", FeatureUpdateManager.formatReleaseDisplayVersion("debug-apk-build-14-1"))
    assertEquals("1.4.0", FeatureUpdateManager.formatReleaseDisplayVersion("v1.4.0"))
    assertTrue(FeatureUpdateManager.isVersionNewer("1.0.14", "1.0"))
    assertTrue(FeatureUpdateManager.isVersionNewer("1.4.0", "1.3.0"))
    assertFalse(FeatureUpdateManager.isVersionNewer("1.0.3", "1.0.3"))
  }

  @Test
  fun `extracts clean bullet points for update bottom sheet`() {
    val release =
      GitHubReleaseInfo(
        tagName = "debug-apk-build-7-1",
        title = "Build #7",
        notes = "## What's Changed\n- Clear voice engine improvements\n* Faster startup\nhttps://github.com/example",
        htmlUrl = "https://github.com/Aneesmalik1172/Am-Ai/releases/tag/debug-apk-build-7-1",
        apkDownloadUrl = "https://github.com/Aneesmalik1172/Am-Ai/releases/download/debug-apk-build-7-1/app-debug.apk",
        apkAssetName = "app-debug.apk",
      )
    val pack = FeatureUpdateOutcome(version = 4, releaseNotes = "Added offline command shortcuts", newRoutines = emptyList())
    val bullets =
      FeatureUpdateManager.buildChangelogBullets(
        release = release,
        pack = pack,
        hasPackUpdate = true,
        commit = null,
        build = null,
      )
    assertEquals(
      listOf("Clear voice engine improvements", "Faster startup", "Added offline command shortcuts"),
      bullets,
    )
  }

  @Test
  fun `extracts ci build versionCode from asset name fallback and filters metadata lines`() {
    assertEquals(16L, FeatureUpdateManager.extractBuildVersionCode("v1.0.15", "Am-Ai-debug-build-15.apk"))

    val release =
      GitHubReleaseInfo(
        tagName = "debug-apk-build-18-1",
        title = "Debug APK Build #18",
        notes =
          "Automatically generated debug APK built by GitHub Actions.\n" +
            "- APK SHA-256: abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789\n" +
            "- Fixed voice update\n" +
            "- Signing: Signed only with a temporary debug keystore",
        htmlUrl = "https://github.com/Aneesmalik1172/Am-Ai/releases/tag/debug-apk-build-18-1",
        apkDownloadUrl =
          "https://github.com/Aneesmalik1172/Am-Ai/releases/download/debug-apk-build-18-1/Am-Ai-debug-build-18.apk",
        apkAssetName = "Am-Ai-debug-build-18.apk",
        apkSizeBytes = 15_000_000L,
        apkSha256 = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
      )

    val bullets =
      FeatureUpdateManager.buildChangelogBullets(
        release = release,
        pack = null,
        hasPackUpdate = false,
        commit = null,
        build = null,
      )
    assertEquals(listOf("Fixed voice update"), bullets)
  }

  @Test
  fun `parses delta patch asset and sha metadata from github release json`() {
    val baseSha = "11".repeat(32)
    val apkSha = "22".repeat(32)
    val patchSha = "33".repeat(32)
    val json =
      """
      {
        "tag_name": "debug-apk-build-19-1",
        "name": "Debug APK Build #19",
        "html_url": "https://github.com/malikshah7421-code/AMY-Ai-IDEE/releases/tag/debug-apk-build-19-1",
        "body": "Automatically generated debug APK built by GitHub Actions.\n- Added smart delta updates\n- APK SHA-256: $apkSha\n- Signing: Signed with consistent project debug keystore\n- Delta Base Tag: debug-apk-build-18-1\n- Delta Base SHA-256: $baseSha\n- Delta Patch Asset: AMY-Ai-IDEE-delta-to-19.amypatch\n- Delta Patch Size: 2450000\n- Delta Patch SHA-256: $patchSha",
        "assets": [
          {
            "name": "AMY-Ai-IDEE-debug-build-19.apk",
            "size": 22500000,
            "browser_download_url": "https://github.com/malikshah7421-code/AMY-Ai-IDEE/releases/download/debug-apk-build-19-1/AMY-Ai-IDEE-debug-build-19.apk"
          },
          {
            "name": "AMY-Ai-IDEE-delta-to-19.amypatch",
            "size": 2450000,
            "browser_download_url": "https://github.com/malikshah7421-code/AMY-Ai-IDEE/releases/download/debug-apk-build-19-1/AMY-Ai-IDEE-delta-to-19.amypatch"
          }
        ]
      }
      """.trimIndent()

    val parsed = FeatureUpdateManager.parseGithubLatestRelease(json)!!
    assertEquals("AMY-Ai-IDEE-debug-build-19.apk", parsed.apkAssetName)
    assertEquals(22500000L, parsed.apkSizeBytes)
    assertEquals(apkSha, parsed.apkSha256)
    assertEquals("AMY-Ai-IDEE-delta-to-19.amypatch", parsed.patchAssetName)
    assertEquals(2450000L, parsed.patchSizeBytes)
    assertEquals(baseSha, parsed.patchBaseSha256)
    assertEquals(patchSha, parsed.patchSha256)

    val bullets =
      FeatureUpdateManager.buildChangelogBullets(
        release = parsed,
        pack = null,
        hasPackUpdate = false,
        commit = null,
        build = null,
      )
    assertEquals(listOf("Added smart delta updates"), bullets)
  }
}
