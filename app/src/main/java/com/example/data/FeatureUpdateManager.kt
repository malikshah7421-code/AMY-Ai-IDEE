package com.example.data

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class FeaturePackRoutine(
  val name: String,
  val triggerPhrase: String,
  val stepsSummary: String,
  val commandType: RoutineCommandType,
  val targetValue: String,
)

data class FeatureUpdateOutcome(
  val version: Int,
  val releaseNotes: String,
  val newRoutines: List<FeaturePackRoutine>,
)

data class GitHubReleaseInfo(
  val tagName: String,
  val title: String,
  val notes: String,
  val htmlUrl: String,
  val apkDownloadUrl: String,
  val apkAssetName: String,
  val apkSizeBytes: Long = 0L,
  val publishedAt: String = "",
  val apkSha256: String = "",
  val patchDownloadUrl: String = "",
  val patchAssetName: String = "",
  val patchSizeBytes: Long = 0L,
  val patchBaseSha256: String = "",
  val patchSha256: String = "",
)

data class GitHubCommitInfo(
  val sha: String,
  val shortSha: String,
  val message: String,
  val htmlUrl: String,
  val dateIso: String,
)

data class GitHubWorkflowBuildInfo(
  val status: String,
  val conclusion: String,
  val htmlUrl: String,
  val runNumber: Int,
)

data class UpdateCheckResult(
  val packOutcome: FeatureUpdateOutcome,
  val latestRelease: GitHubReleaseInfo?,
  val latestCommit: GitHubCommitInfo? = null,
  val latestBuild: GitHubWorkflowBuildInfo? = null,
)

/**
 * Policy-compliant in-app feature & GitHub update manager.
 * - Syncs non-executable JSON feature packs (`am_updates.json` from GitHub main or built-in pack)
 *   directly inside the app with no APK reinstall required.
 * - Checks GitHub Releases API (`releases/latest`) for new APK builds and opens the release page
 *   in the system browser via zero-permission `Intent.ACTION_VIEW`.
 */
object FeatureUpdateManager {
  private val SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

  fun normalizeGithubRepoSlug(rawInput: String): String? {
    var cleaned = rawInput.trim()
    if (cleaned.isEmpty()) return null
    cleaned =
      cleaned
        .removePrefix("https://github.com/")
        .removePrefix("http://github.com/")
        .removePrefix("github.com/")
        .trim('/')
    val queryIdx = cleaned.indexOfAny(charArrayOf('?', '#'))
    if (queryIdx >= 0) cleaned = cleaned.substring(0, queryIdx).trim('/')
    val segments = cleaned.split('/').filter { it.isNotBlank() }
    if (segments.size < 2) return null
    val owner = segments[0]
    val repo = segments[1].removeSuffix(".git")
    val slug = "$owner/$repo"
    return if (SLUG_REGEX.matches(slug)) slug else null
  }

  suspend fun checkForUpdates(
    manifestUrl: String,
    githubRepoSlug: String,
  ): Result<UpdateCheckResult> =
    withContext(Dispatchers.IO) {
      runCatching {
        val builtIn = builtInLatestPack()
        val normalizedSlug = normalizeGithubRepoSlug(githubRepoSlug)

        var chosenPack = builtIn
        val cleanManifestUrl = manifestUrl.trim()
        if (cleanManifestUrl.isNotBlank()) {
          require(cleanManifestUrl.startsWith("https://")) {
            "Feature pack URL must use HTTPS."
          }
          val remote = fetchManifestFromUrl(cleanManifestUrl)
          if (remote.version >= chosenPack.version) chosenPack = remote
        } else if (normalizedSlug != null) {
          val mainManifest =
            tryFetchOptionalManifest("https://raw.githubusercontent.com/$normalizedSlug/main/am_updates.json")
              ?: tryFetchOptionalManifest("https://raw.githubusercontent.com/$normalizedSlug/master/am_updates.json")
          if (mainManifest != null && mainManifest.version >= chosenPack.version) {
            chosenPack = mainManifest
          }
        }

        val releaseInfo =
          if (normalizedSlug != null) {
            fetchLatestGithubRelease(normalizedSlug)
          } else {
            null
          }
        val commitInfo =
          if (normalizedSlug != null) {
            fetchLatestGithubCommit(normalizedSlug)
          } else {
            null
          }
        val buildInfo =
          if (normalizedSlug != null) {
            fetchLatestWorkflowRun(normalizedSlug)
          } else {
            null
          }

        UpdateCheckResult(
          packOutcome = chosenPack,
          latestRelease = releaseInfo,
          latestCommit = commitInfo,
          latestBuild = buildInfo,
        )
      }
    }

  suspend fun downloadFeaturePack(manifestUrl: String): Result<FeatureUpdateOutcome> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanUrl = manifestUrl.trim()
        if (cleanUrl.isBlank()) {
          builtInLatestPack()
        } else {
          require(cleanUrl.startsWith("https://")) {
            "Feature pack URL must use HTTPS."
          }
          fetchManifestFromUrl(cleanUrl)
        }
      }
    }

  private fun fetchManifestFromUrl(url: String): FeatureUpdateOutcome {
    val conn =
      (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 12_000
        readTimeout = 12_000
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Cache-Control", "no-cache")
      }
    try {
      val code = conn.responseCode
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val body =
        stream?.let {
          BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader -> reader.readText() }
        }.orEmpty()
      if (code !in 200..299) {
        throw IllegalStateException("Update server returned HTTP $code")
      }
      return parseManifestJson(body)
    } finally {
      conn.disconnect()
    }
  }

  private fun tryFetchOptionalManifest(url: String): FeatureUpdateOutcome? {
    return runCatching {
      val conn =
        (URL(url).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 10_000
          readTimeout = 10_000
          setRequestProperty("Accept", "application/json")
          setRequestProperty("Cache-Control", "no-cache")
        }
      try {
        val code = conn.responseCode
        if (code == HttpURLConnection.HTTP_NOT_FOUND) return@runCatching null
        if (code !in 200..299) return@runCatching null
        val body =
          BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
        parseManifestJson(body)
      } finally {
        conn.disconnect()
      }
    }.getOrNull()
  }

  fun extractBuildVersionCode(tagName: String, assetName: String = ""): Long? {
    val match = Regex("""debug-apk-build-(\d+)(?:-\d+)?""", RegexOption.IGNORE_CASE).find(tagName.trim())
    val runNum =
      match?.groupValues?.getOrNull(1)?.toLongOrNull()
        ?: Regex("""-debug-build-(\d+)\.apk$""", RegexOption.IGNORE_CASE)
          .find(assetName.trim())
          ?.groupValues
          ?.getOrNull(1)
          ?.toLongOrNull()
        ?: return null
    return runNum + 1L
  }

  fun formatReleaseDisplayVersion(tagName: String, title: String = ""): String {
    val buildMatch =
      Regex("""debug-apk-build-(\d+)(?:-\d+)?""", RegexOption.IGNORE_CASE).find(tagName.trim())
    if (buildMatch != null) {
      val runNum = buildMatch.groupValues[1]
      return "1.0.$runNum"
    }
    val cleanedTag = tagName.trim().removePrefix("v").removePrefix("V")
    if (cleanedTag.isNotBlank()) return cleanedTag
    return title.trim().removePrefix("v").removePrefix("V").ifBlank { "Latest" }
  }

  fun parseSemanticVersionTuple(raw: String): List<Int>? {
    val match = Regex("""(\d+)(?:\.(\d+))?(?:\.(\d+))?""").find(raw.trim()) ?: return null
    val parts = (1..3).mapNotNull { idx -> match.groupValues.getOrNull(idx)?.toIntOrNull() }
    return if (parts.isEmpty()) null else parts
  }

  fun isVersionNewer(candidate: String, current: String): Boolean {
    val c = parseSemanticVersionTuple(candidate) ?: return false
    val cur = parseSemanticVersionTuple(current) ?: return false
    val maxLen = maxOf(c.size, cur.size)
    for (i in 0 until maxLen) {
      val cv = c.getOrElse(i) { 0 }
      val curv = cur.getOrElse(i) { 0 }
      if (cv != curv) return cv > curv
    }
    return false
  }

  fun buildChangelogBullets(
    release: GitHubReleaseInfo?,
    pack: FeatureUpdateOutcome?,
    hasPackUpdate: Boolean,
    commit: GitHubCommitInfo?,
    build: GitHubWorkflowBuildInfo?,
  ): List<String> {
    val bullets = mutableListOf<String>()
    if (release != null && release.notes.isNotBlank()) {
      release.notes
        .lineSequence()
        .map { line ->
          line
            .trim()
            .removePrefix("- ")
            .removePrefix("* ")
            .removePrefix("• ")
            .trimStart('#', ' ')
            .trim()
        }
        .filter { line ->
          line.length >= 4 &&
            !line.startsWith("http://", ignoreCase = true) &&
            !line.startsWith("https://", ignoreCase = true) &&
            !line.equals("What's Changed", ignoreCase = true) &&
            !line.startsWith("Full Changelog", ignoreCase = true) &&
            !line.startsWith("APK SHA-256:", ignoreCase = true) &&
            !line.startsWith("Delta Base", ignoreCase = true) &&
            !line.startsWith("Delta Patch", ignoreCase = true) &&
            !line.startsWith("GitHub Actions Run Attempt:", ignoreCase = true) &&
            !line.startsWith("Signing: Signed", ignoreCase = true) &&
            !line.startsWith("Purpose: Intended for testing", ignoreCase = true) &&
            !line.equals("Automatically generated debug APK built by GitHub Actions.", ignoreCase = true)
        }
        .take(5)
        .forEach { bullets.add(it) }
    }
    if (hasPackUpdate && pack != null && pack.releaseNotes.isNotBlank()) {
      bullets.add(pack.releaseNotes.trim())
    }
    if (bullets.isEmpty() && commit != null && commit.message.isNotBlank()) {
      bullets.add("${commit.message} (${commit.shortSha})")
    }
    if (build != null && (build.status == "in_progress" || build.status == "queued")) {
      bullets.add("GitHub Actions build #${build.runNumber} is currently ${build.status.replace('_', ' ')}")
    }
    if (bullets.isEmpty()) {
      bullets.add("Latest improvements, voice enhancements, and stability updates from GitHub")
    }
    return bullets.distinct().take(6)
  }

  private fun fetchLatestGithubRelease(slug: String): GitHubReleaseInfo? {
    val latest = fetchGithubReleaseFromEndpoint("https://api.github.com/repos/$slug/releases/latest")
    if (latest != null && latest.apkDownloadUrl.startsWith("https://")) {
      return latest
    }
    val listBody = fetchGithubJsonOrNull("https://api.github.com/repos/$slug/releases?per_page=10")
    val parsedFromList = listBody?.let { parseLatestApkReleaseFromArray(it) }
    return parsedFromList ?: latest
  }

  fun parseLatestApkReleaseFromArray(jsonText: String): GitHubReleaseInfo? {
    val arr = runCatching { JSONArray(jsonText) }.getOrNull() ?: return null
    var firstNonDraft: GitHubReleaseInfo? = null
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      if (obj.optBoolean("draft", false)) continue
      val parsed = parseGithubLatestRelease(obj.toString()) ?: continue
      if (firstNonDraft == null) firstNonDraft = parsed
      if (parsed.apkDownloadUrl.startsWith("https://")) {
        return parsed
      }
    }
    return firstNonDraft
  }

  private fun fetchGithubReleaseFromEndpoint(apiUrl: String): GitHubReleaseInfo? {
    val conn =
      (URL(apiUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 12_000
        readTimeout = 12_000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "AMAI-Android-Updater")
        setRequestProperty("Cache-Control", "no-cache")
      }
    try {
      val code = conn.responseCode
      if (code == HttpURLConnection.HTTP_NOT_FOUND) {
        return null
      }
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val body =
        stream?.let {
          BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader -> reader.readText() }
        }.orEmpty()
      if (code !in 200..299) {
        throw IllegalStateException("GitHub Releases returned HTTP $code")
      }
      return parseGithubLatestRelease(body)
    } finally {
      conn.disconnect()
    }
  }

  private fun fetchLatestGithubCommit(slug: String): GitHubCommitInfo? {
    val body =
      fetchGithubJsonOrNull("https://api.github.com/repos/$slug/commits/main")
        ?: fetchGithubJsonOrNull("https://api.github.com/repos/$slug/commits/master")
        ?: return null
    return parseGithubLatestCommit(body)
  }

  private fun fetchLatestWorkflowRun(slug: String): GitHubWorkflowBuildInfo? {
    val body = fetchGithubJsonOrNull("https://api.github.com/repos/$slug/actions/runs?per_page=1") ?: return null
    val runs = runCatching { JSONObject(body).optJSONArray("workflow_runs") }.getOrNull() ?: return null
    val first = runs.optJSONObject(0) ?: return null
    val status = first.optString("status").trim()
    val conclusion = first.optString("conclusion").trim()
    val htmlUrl = first.optString("html_url").trim()
    val runNumber = first.optInt("run_number", 0)
    if (status.isEmpty() && htmlUrl.isEmpty()) return null
    return GitHubWorkflowBuildInfo(
      status = status,
      conclusion = conclusion,
      htmlUrl = htmlUrl,
      runNumber = runNumber,
    )
  }

  private fun fetchGithubJsonOrNull(apiUrl: String): String? {
    return runCatching {
      val conn =
        (URL(apiUrl).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 10_000
          readTimeout = 10_000
          setRequestProperty("Accept", "application/vnd.github+json")
          setRequestProperty("User-Agent", "AMAI-Android-Updater")
          setRequestProperty("Cache-Control", "no-cache")
        }
      try {
        if (conn.responseCode !in 200..299) return@runCatching null
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
      } finally {
        conn.disconnect()
      }
    }.getOrNull()
  }

  fun parseGithubLatestCommit(jsonText: String): GitHubCommitInfo? {
    val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
    val sha = root.optString("sha").trim()
    if (sha.isEmpty()) return null
    val commitObj = root.optJSONObject("commit")
    val message = commitObj?.optString("message")?.trim()?.lineSequence()?.firstOrNull().orEmpty()
    val dateIso = commitObj?.optJSONObject("committer")?.optString("date")?.trim().orEmpty()
    val htmlUrl = root.optString("html_url").trim()
    return GitHubCommitInfo(
      sha = sha,
      shortSha = sha.take(7),
      message = message.ifBlank { "Latest GitHub commit" },
      htmlUrl = htmlUrl,
      dateIso = dateIso,
    )
  }

  fun parseGithubLatestRelease(jsonText: String): GitHubReleaseInfo? {
    val root = JSONObject(jsonText)
    val tag = root.optString("tag_name").trim()
    if (tag.isEmpty()) return null
    val title = root.optString("name").trim().ifEmpty { tag }
    val notes = root.optString("body").trim()
    val htmlUrl = root.optString("html_url").trim()
    val publishedAt = root.optString("published_at").trim()
    val assets = root.optJSONArray("assets") ?: JSONArray()
    var apkUrl = ""
    var apkName = ""
    var apkSize = 0L
    var patchUrl = ""
    var patchName = ""
    var patchSize = 0L
    for (i in 0 until assets.length()) {
      val asset = assets.optJSONObject(i) ?: continue
      val name = asset.optString("name").trim()
      val dl = asset.optString("browser_download_url").trim()
      if (!dl.startsWith("https://")) continue
      if (apkUrl.isEmpty() && name.endsWith(".apk", ignoreCase = true)) {
        apkName = name
        apkUrl = dl
        apkSize = asset.optLong("size", 0L).coerceAtLeast(0L)
      } else if (patchUrl.isEmpty() && name.endsWith(".amypatch", ignoreCase = true)) {
        patchName = name
        patchUrl = dl
        patchSize = asset.optLong("size", 0L).coerceAtLeast(0L)
      }
    }
    val shaMatch = Regex("""APK\s+SHA-?256\s*[:=]\s*([A-Fa-f0-9]{64})""", RegexOption.IGNORE_CASE).find(notes)
      ?: Regex("""sha-?256\s*[:=]\s*([A-Fa-f0-9]{64})""", RegexOption.IGNORE_CASE).find(notes)
    val apkSha256 = shaMatch?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
    val baseShaMatch = Regex("""Delta\s+Base\s+SHA-?256\s*[:=]\s*([A-Fa-f0-9]{64})""", RegexOption.IGNORE_CASE).find(notes)
    val patchBaseSha256 = baseShaMatch?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
    val patchShaMatch = Regex("""Delta\s+Patch\s+SHA-?256\s*[:=]\s*([A-Fa-f0-9]{64})""", RegexOption.IGNORE_CASE).find(notes)
    val patchSha256 = patchShaMatch?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
    return GitHubReleaseInfo(
      tagName = tag,
      title = title,
      notes = notes,
      htmlUrl = htmlUrl,
      apkDownloadUrl = apkUrl,
      apkAssetName = apkName,
      apkSizeBytes = apkSize,
      publishedAt = publishedAt,
      apkSha256 = apkSha256,
      patchDownloadUrl = patchUrl,
      patchAssetName = patchName,
      patchSizeBytes = patchSize,
      patchBaseSha256 = patchBaseSha256,
      patchSha256 = patchSha256,
    )
  }

  fun parseManifestJson(jsonText: String): FeatureUpdateOutcome {
    val root = JSONObject(jsonText)
    val version = root.optInt("version", 3)
    val notes = root.optString("releaseNotes", "Synced latest AI voice routines & features.")
    val routinesArray = root.optJSONArray("routines") ?: JSONArray()
    val routines = mutableListOf<FeaturePackRoutine>()
    for (i in 0 until routinesArray.length()) {
      val obj = routinesArray.optJSONObject(i) ?: continue
      val name = obj.optString("name").trim()
      val trigger = obj.optString("triggerPhrase").trim()
      if (name.isBlank() || trigger.isBlank()) continue
      val cmdType =
        enumValues<RoutineCommandType>().firstOrNull {
          it.name == obj.optString("commandType").trim()
        } ?: RoutineCommandType.AI_PROMPT
      routines.add(
        FeaturePackRoutine(
          name = name,
          triggerPhrase = trigger,
          stepsSummary = obj.optString("stepsSummary", "Downloaded AI shortcut"),
          commandType = cmdType,
          targetValue = obj.optString("targetValue", trigger),
        ),
      )
    }
    return FeatureUpdateOutcome(
      version = version,
      releaseNotes = notes,
      newRoutines = routines,
    )
  }

  private fun builtInLatestPack(): FeatureUpdateOutcome {
    return FeatureUpdateOutcome(
      version = 3,
      releaseNotes =
        "Pack v3 Synced: Gemini 3.5 Flash-Lite AI engine, pure Pakistani Urdu Hey-Google voice & compound device commands.",
      newRoutines =
        listOf(
          FeaturePackRoutine(
            name = "Urdu Daily News & Weather",
            triggerPhrase = "Aaj ki khabrein sunao",
            stepsSummary = "Instant Urdu briefing on weather, top focus & daily schedule",
            commandType = RoutineCommandType.AI_PROMPT,
            targetValue = "Mujhe aaj ka mukhtasar Urdu briefing aur focus plan batayein.",
          ),
          FeaturePackRoutine(
            name = "Evening Dua & Relax",
            triggerPhrase = "Shaam ki dua",
            stepsSummary = "Switch to peaceful Islamic & calm evening guidance",
            commandType = RoutineCommandType.AI_PROMPT,
            targetValue = "Shaam ke liye ek khoobsurat dua aur sukoon bhari baat batayein.",
          ),
        ),
    )
  }
}
