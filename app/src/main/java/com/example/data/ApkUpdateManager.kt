package com.example.data

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.service.ApkInstallReceiver
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class ApkVerificationResult(
  val valid: Boolean,
  val file: File,
  val packageName: String,
  val versionName: String,
  val versionCode: Long,
  val fileSizeBytes: Long,
  val fileSha256: String,
  val signingMatch: Boolean,
  val statusMessage: String,
)

sealed interface ApkInstallLaunchResult {
  data object InstallerLaunched : ApkInstallLaunchResult

  data object NeedsUnknownSourcesPermission : ApkInstallLaunchResult

  data class Error(val message: String) : ApkInstallLaunchResult
}

object ApkUpdateManager {
  private const val UPDATES_DIR = "apk_updates"
  private const val MAX_REDIRECTS = 6
  @Volatile private var cachedInstalledSha256: String? = null

  fun getUpdatesDir(context: Context): File {
    return File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
  }

  fun clearOldApks(context: Context) {
    runCatching {
      getUpdatesDir(context).listFiles()?.forEach { it.delete() }
    }
  }

  fun getInstalledApkFile(context: Context): File? {
    val path = context.applicationInfo?.sourceDir ?: return null
    val file = File(path)
    return if (file.exists() && file.isFile && file.canRead()) file else null
  }

  suspend fun getInstalledApkSha256(context: Context): String =
    withContext(Dispatchers.IO) {
      cachedInstalledSha256?.let { return@withContext it }
      val baseFile = getInstalledApkFile(context) ?: return@withContext ""
      val sha = runCatching { ApkDeltaPatcher.computeSha256Hex(baseFile) }.getOrDefault("")
      if (sha.isNotEmpty()) {
        cachedInstalledSha256 = sha
      }
      sha
    }

  suspend fun verifyFileSha256(file: File, expectedSha256: String): Boolean =
    withContext(Dispatchers.IO) {
      val cleanExpected = expectedSha256.trim().lowercase()
      if (cleanExpected.isEmpty()) return@withContext true
      if (!file.exists()) return@withContext false
      ApkDeltaPatcher.computeSha256Hex(file).equals(cleanExpected, ignoreCase = true)
    }

  suspend fun applyDeltaPatch(
    context: Context,
    patchFile: File,
    outputApkName: String,
    expectedBaseSha256: String,
    expectedTargetSha256: String,
    onProgress: (percent: Int) -> Unit,
  ): File {
    val baseFile =
      getInstalledApkFile(context)
        ?: throw IllegalStateException("Installed base APK is not accessible for delta patching.")
    val safeName =
      outputApkName
        .trim()
        .ifBlank { "amy-ai-patched.apk" }
        .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
    val outputFile = File(getUpdatesDir(context), safeName)
    return ApkDeltaPatcher.applyPatch(
      baseFile = baseFile,
      patchFile = patchFile,
      outputFile = outputFile,
      expectedBaseSha256 = expectedBaseSha256,
      expectedTargetSha256 = expectedTargetSha256,
      onProgress = onProgress,
    )
  }

  fun isSignatureConflictMessage(message: String?): Boolean {
    if (message.isNullOrBlank()) return false
    return message.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true) ||
      message.contains("signatures do not match", ignoreCase = true) ||
      message.contains("signature conflicts", ignoreCase = true) ||
      message.contains("different signing key", ignoreCase = true) ||
      message.contains("older temporary signature", ignoreCase = true)
  }

  suspend fun downloadApk(
    context: Context,
    apkUrl: String,
    fileName: String,
    expectedSizeBytes: Long = 0L,
    onProgress: (downloadedBytes: Long, totalBytes: Long, percent: Int) -> Unit,
  ): File =
    withContext(Dispatchers.IO) {
      val cleanUrl = apkUrl.trim()
      require(cleanUrl.startsWith("https://")) {
        "APK download URL must use HTTPS."
      }
      val dir = getUpdatesDir(context)
      clearOldApks(context)
      val safeName =
        fileName
          .trim()
          .ifBlank { "amy-ai-update.apk" }
          .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
      val partFile = File(dir, "$safeName.part")
      val finalFile = File(dir, safeName)

      var currentUrl = cleanUrl
      var conn: HttpURLConnection? = null
      try {
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
          ensureActive()
          val candidate =
            (URL(currentUrl).openConnection() as HttpURLConnection).apply {
              instanceFollowRedirects = false
              requestMethod = "GET"
              connectTimeout = 20_000
              readTimeout = 30_000
              setRequestProperty("User-Agent", "AMY-AI-Android-Updater")
              setRequestProperty("Accept", "application/vnd.android.package-archive,application/octet-stream")
            }
          val code = candidate.responseCode
          if (code in listOf(301, 302, 303, 307, 308)) {
            val nextLoc = candidate.getHeaderField("Location").orEmpty().trim()
            candidate.disconnect()
            require(nextLoc.startsWith("https://")) {
              "Redirected APK download location is invalid or insecure."
            }
            currentUrl = nextLoc
            redirects++
            continue
          }
          conn = candidate
          break
        }

        val activeConn = conn ?: throw IllegalStateException("Too many HTTP redirects while downloading APK.")
        val code = activeConn.responseCode
        if (code !in 200..299) {
          throw IllegalStateException("APK download failed with HTTP $code")
        }

        val headerLen = activeConn.contentLengthLong
        val totalBytes = if (headerLen > 0L) headerLen else expectedSizeBytes.coerceAtLeast(0L)
        var downloaded = 0L
        var lastReportedPct = -1

        BufferedInputStream(activeConn.inputStream, 32 * 1024).use { input ->
          FileOutputStream(partFile).use { output ->
            val buf = ByteArray(16 * 1024)
            while (true) {
              ensureActive()
              val read = input.read(buf)
              if (read == -1) break
              output.write(buf, 0, read)
              downloaded += read
              val pct =
                if (totalBytes > 0L) {
                  ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                } else {
                  0
                }
              if (pct != lastReportedPct || downloaded == totalBytes) {
                lastReportedPct = pct
                onProgress(downloaded, totalBytes, pct)
              }
            }
            output.flush()
          }
        }

        require(partFile.exists() && partFile.length() > 1024L) {
          "Downloaded APK file is empty or incomplete."
        }
        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
          partFile.copyTo(finalFile, overwrite = true)
          partFile.delete()
        }
        onProgress(finalFile.length(), finalFile.length(), 100)
        finalFile
      } catch (t: Throwable) {
        partFile.delete()
        throw t
      } finally {
        conn?.disconnect()
      }
    }

  suspend fun verifyApk(
    context: Context,
    apkFile: File,
    expectedSha256: String = "",
  ): ApkVerificationResult =
    withContext(Dispatchers.IO) {
      if (!apkFile.exists() || apkFile.length() < 1024L) {
        return@withContext ApkVerificationResult(
          valid = false,
          file = apkFile,
          packageName = "",
          versionName = "",
          versionCode = 0L,
          fileSizeBytes = apkFile.length(),
          fileSha256 = "",
          signingMatch = false,
          statusMessage = "Downloaded APK file is missing or incomplete.",
        )
      }

      // Check ZIP/APK magic bytes ("PK")
      val magicOk =
        runCatching {
          FileInputStream(apkFile).use { fis ->
            val header = ByteArray(2)
            fis.read(header) == 2 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
          }
        }.getOrDefault(false)

      if (!magicOk) {
        return@withContext ApkVerificationResult(
          valid = false,
          file = apkFile,
          packageName = "",
          versionName = "",
          versionCode = 0L,
          fileSizeBytes = apkFile.length(),
          fileSha256 = "",
          signingMatch = false,
          statusMessage = "Downloaded file is not a valid APK archive.",
        )
      }

      val actualSha256 = computeSha256(apkFile)
      val cleanExpected = expectedSha256.trim().lowercase()
      if (cleanExpected.isNotEmpty() && cleanExpected != actualSha256.lowercase()) {
        return@withContext ApkVerificationResult(
          valid = false,
          file = apkFile,
          packageName = "",
          versionName = "",
          versionCode = 0L,
          fileSizeBytes = apkFile.length(),
          fileSha256 = actualSha256,
          signingMatch = false,
          statusMessage = "SHA-256 checksum mismatch; APK integrity check failed.",
        )
      }

      val pm = context.packageManager
      val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
      if (archiveInfo == null) {
        return@withContext ApkVerificationResult(
          valid = false,
          file = apkFile,
          packageName = "",
          versionName = "",
          versionCode = 0L,
          fileSizeBytes = apkFile.length(),
          fileSha256 = actualSha256,
          signingMatch = false,
          statusMessage = "Android PackageManager could not parse this APK manifest.",
        )
      }

      val pkgName = archiveInfo.packageName.orEmpty()
      val verName = archiveInfo.versionName.orEmpty().ifBlank { "Unknown" }
      val verCode =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          archiveInfo.longVersionCode
        } else {
          @Suppress("DEPRECATION")
          archiveInfo.versionCode.toLong()
        }

      if (pkgName != context.packageName) {
        return@withContext ApkVerificationResult(
          valid = false,
          file = apkFile,
          packageName = pkgName,
          versionName = verName,
          versionCode = verCode,
          fileSizeBytes = apkFile.length(),
          fileSha256 = actualSha256,
          signingMatch = false,
          statusMessage = "Package mismatch ($pkgName vs ${context.packageName}). Refusing install.",
        )
      }

      val installedSigs = getSigningCertDigests(pm, context.packageName)
      val archiveSigs = extractSigningCertDigests(archiveInfo)
      val signingMatch =
        installedSigs.isEmpty() || archiveSigs.isEmpty() || installedSigs.any { it in archiveSigs }

      val statusMsg =
        if (signingMatch) {
          "Verified APK v$verName ($verCode) • SHA-256 ${actualSha256.take(12)}…"
        } else {
          "Signing key mismatch with older build. Your update APK is saved in Downloads so you can uninstall the old app without losing it or re-downloading."
        }

      ApkVerificationResult(
        valid = true,
        file = apkFile,
        packageName = pkgName,
        versionName = verName,
        versionCode = verCode,
        fileSizeBytes = apkFile.length(),
        fileSha256 = actualSha256,
        signingMatch = signingMatch,
        statusMessage = statusMsg,
      )
    }

  fun canInstallPackages(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()
  }

  fun openUnknownAppSourcesSettings(context: Context) {
    val intent =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
      } else {
        Intent(Settings.ACTION_SECURITY_SETTINGS)
      }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
  }

  fun openUninstallAppPrompt(context: Context, openDownloadsUnderneath: Boolean = false) {
    val uninstallIntent =
      Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (openDownloadsUnderneath) {
      val downloadsIntent =
        Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      val bothLaunched =
        runCatching {
          context.startActivity(downloadsIntent)
          context.startActivity(uninstallIntent)
        }.isSuccess
      if (bothLaunched) return
    }
    val launched = runCatching { context.startActivity(uninstallIntent) }.isSuccess
    if (!launched) {
      openAppInfoSettings(context)
    }
  }

  fun openAppInfoSettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
  }

  suspend fun saveApkToPublicDownloads(
    context: Context,
    apkFile: File,
    versionName: String,
  ): String? =
    withContext(Dispatchers.IO) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
      if (!apkFile.exists() || apkFile.length() < 1024L) return@withContext null
      val safeVersion =
        versionName
          .trim()
          .ifBlank { "latest" }
          .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
      val displayName = "AMY-AI-v$safeVersion.apk"
      val resolver = context.contentResolver
      runCatching {
        resolver.delete(
          MediaStore.Downloads.EXTERNAL_CONTENT_URI,
          "${MediaStore.Downloads.DISPLAY_NAME} = ?",
          arrayOf(displayName),
        )
      }
      val values =
        ContentValues().apply {
          put(MediaStore.Downloads.DISPLAY_NAME, displayName)
          put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
          put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
          put(MediaStore.Downloads.IS_PENDING, 1)
        }
      val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
      try {
        resolver.openOutputStream(uri)?.use { out ->
          FileInputStream(apkFile).use { input ->
            input.copyTo(out, bufferSize = 32 * 1024)
            out.flush()
          }
        } ?: throw IllegalStateException("Unable to open Downloads output stream")
        val doneValues =
          ContentValues().apply {
            put(MediaStore.Downloads.IS_PENDING, 0)
          }
        resolver.update(uri, doneValues, null, null)
        "Downloads/$displayName"
      } catch (_: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        null
      }
    }

  fun openDownloadsFolder(context: Context) {
    val intent =
      Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val launched = runCatching { context.startActivity(intent) }.isSuccess
    if (!launched) {
      openAppInfoSettings(context)
    }
  }

  fun openUrlInBrowser(context: Context, url: String) {
    val clean = url.trim()
    if (!clean.startsWith("https://")) return
    val intent =
      Intent(Intent.ACTION_VIEW, Uri.parse(clean))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
  }

  suspend fun installVerifiedApk(
    context: Context,
    apkFile: File,
  ): ApkInstallLaunchResult =
    withContext(Dispatchers.IO) {
      if (!canInstallPackages(context)) {
        return@withContext ApkInstallLaunchResult.NeedsUnknownSourcesPermission
      }
      if (!apkFile.exists()) {
        return@withContext ApkInstallLaunchResult.Error("Verified APK file is no longer present.")
      }

      try {
        ApkInstallReceiver.reset()
        val installer = context.packageManager.packageInstaller
        val params =
          PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
              setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
          }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
          FileInputStream(apkFile).use { input ->
            session.openWrite("amy_ai_update", 0L, apkFile.length()).use { output ->
              input.copyTo(output, bufferSize = 32 * 1024)
              session.fsync(output)
            }
          }
          val intent =
            Intent(context, ApkInstallReceiver::class.java).apply {
              action = "com.example.action.APK_INSTALL_STATUS"
            }
          val flags =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
              PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
              PendingIntent.FLAG_UPDATE_CURRENT
            }
          val pendingIntent =
            PendingIntent.getBroadcast(
              context,
              sessionId,
              intent,
              flags,
            )
          session.commit(pendingIntent.intentSender)
        }
        ApkInstallLaunchResult.InstallerLaunched
      } catch (e: Exception) {
        // Fallback to Android system package installer via FileProvider URI
        runCatching {
          val uri =
            FileProvider.getUriForFile(
              context,
              "${context.packageName}.fileprovider",
              apkFile,
            )
          val installIntent =
            Intent(Intent.ACTION_VIEW).apply {
              setDataAndType(uri, "application/vnd.android.package-archive")
              addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
          context.startActivity(installIntent)
          ApkInstallLaunchResult.InstallerLaunched
        }.getOrElse { fallbackErr ->
          ApkInstallLaunchResult.Error(
            fallbackErr.localizedMessage ?: e.localizedMessage ?: "Failed to launch Android APK installer.",
          )
        }
      }
    }

  private fun computeSha256(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { fis ->
      val buf = ByteArray(16 * 1024)
      while (true) {
        val n = fis.read(buf)
        if (n == -1) break
        md.update(buf, 0, n)
      }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
  }

  private fun getArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageArchiveInfo(
          apkPath,
          PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
        )
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        @Suppress("DEPRECATION")
        pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun getSigningCertDigests(pm: PackageManager, packageName: String): Set<String> {
    val pkgInfo =
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getPackageInfo(
            packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
          )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          @Suppress("DEPRECATION")
          pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
          @Suppress("DEPRECATION")
          pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        }
      } catch (_: Exception) {
        return emptySet()
      }
    return extractSigningCertDigests(pkgInfo)
  }

  private fun extractSigningCertDigests(pkgInfo: PackageInfo): Set<String> {
    val sigBytesList =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val signingInfo = pkgInfo.signingInfo
        val certs = signingInfo?.apkContentsSigners ?: signingInfo?.signingCertificateHistory
        certs?.map { it.toByteArray() }.orEmpty()
      } else {
        @Suppress("DEPRECATION")
        pkgInfo.signatures?.map { it.toByteArray() }.orEmpty()
      }

    return sigBytesList.mapNotNull { bytes ->
      runCatching {
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
      }.getOrNull()
    }.toSet()
  }
}
