package com.example.service

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.BatteryStatus
import com.example.data.PermissionStatusSnapshot
import com.example.domain.DeviceAction
import com.example.domain.GlobalNavAction
import com.example.domain.SystemPanelType
import com.example.domain.VolumeDirection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "DeviceCommandExecutor"

data class CommandExecutionResult(
  val handled: Boolean,
  val actionLabel: String,
  val assistantNote: String,
)

class DeviceCommandExecutor(private val context: Context) {
  private data class CachedLauncherApp(
    val label: String,
    val labelLower: String,
    val packageName: String,
  )

  @Volatile private var cachedLauncherApps: List<CachedLauncherApp> = emptyList()
  @Volatile private var cachedLauncherTimestampMs: Long = 0L

  private fun startActivityFast(intent: Intent) {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val a11yCtx = AmAccessibilityService.instance
    if (a11yCtx != null) {
      try {
        a11yCtx.startActivity(intent)
        return
      } catch (_: Exception) {
      }
    }
    context.startActivity(intent)
  }

  private fun getLauncherAppsCached(forceRefresh: Boolean = false): List<CachedLauncherApp> {
    val now = System.currentTimeMillis()
    val existing = cachedLauncherApps
    if (!forceRefresh && existing.isNotEmpty() && (now - cachedLauncherTimestampMs) < 60_000L) {
      return existing
    }
    val pm = context.packageManager
    val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
    val activities = pm.queryIntentActivities(mainIntent, 0)
    val built =
      activities
        .map { info ->
          val label = info.loadLabel(pm).toString().trim()
          CachedLauncherApp(
            label = label,
            labelLower = label.lowercase(),
            packageName = info.activityInfo.packageName,
          )
        }
        .distinctBy { it.packageName }
        .sortedBy { it.labelLower }
    cachedLauncherApps = built
    cachedLauncherTimestampMs = now
    return built
  }

  fun warmUpAppCache() {
    if (cachedLauncherApps.isEmpty()) {
      runCatching { getLauncherAppsCached() }
    }
  }

  fun readBatteryStatus(): BatteryStatus {
    val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 100
    val charging = bm?.isCharging ?: false
    return BatteryStatus(percent = pct, charging = charging)
  }

  fun readPermissionSnapshot(): PermissionStatusSnapshot {
    val mic =
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    val notif =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }
    val cam =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    val contacts =
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED
    val phoneCalls =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
        PackageManager.PERMISSION_GRANTED
    val sms =
      ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
        PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
        PackageManager.PERMISSION_GRANTED
    val overlay = Settings.canDrawOverlays(context)
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    val accessibility = AmAccessibilityService.isEnabledInSettings(context)
    val notifListener = AmNotificationListenerService.isEnabledInSettings(context)
    val writeSettings = Settings.System.canWrite(context)
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    val dndAccess = nm?.isNotificationPolicyAccessGranted ?: false

    return PermissionStatusSnapshot(
      microphoneGranted = mic,
      notificationsGranted = notif,
      cameraGranted = cam,
      contactsGranted = contacts,
      phoneCallsGranted = phoneCalls,
      smsGranted = sms,
      overlayGranted = overlay,
      batteryOptimizationIgnored = batteryIgnored,
      accessibilityEnabled = accessibility,
      notificationAccessEnabled = notifListener,
      writeSettingsGranted = writeSettings,
      dndAccessGranted = dndAccess,
    )
  }

  fun listInstalledAppSummaries(limit: Int = 90): String {
    return getLauncherAppsCached()
      .take(limit)
      .joinToString(", ") { "${it.label} (${it.packageName})" }
  }

  fun execute(action: DeviceAction): CommandExecutionResult {
    return when (action) {
      is DeviceAction.OpenApp -> launchInstalledApp(action.appQuery)
      is DeviceAction.CallContact -> placeCall(action.target)
      is DeviceAction.SendSmsDraft -> sendOrDraftSms(action.target, action.message)
      is DeviceAction.SendWhatsAppDraft -> openWhatsAppDraft(action.target, action.message)
      is DeviceAction.SetAlarm -> setAlarm(action.hour, action.minute, action.label)
      is DeviceAction.SetTimer -> setTimer(action.seconds, action.label)
      is DeviceAction.ToggleFlashlight -> toggleFlashlight(action.enable)
      is DeviceAction.CheckBattery -> {
        val status = readBatteryStatus()
        val state = if (status.charging) "charging" else "on battery"
        CommandExecutionResult(
          handled = true,
          actionLabel = "Battery ${status.percent}% ($state)",
          assistantNote = "Device battery is currently at ${status.percent}% ($state).",
        )
      }
      is DeviceAction.OpenSystemPanel -> openSystemPanel(action.panel)
      is DeviceAction.OpenCamera -> openCamera()
      is DeviceAction.OpenCalculator -> openCalculator()
      is DeviceAction.OpenDialer -> openDialer()
      is DeviceAction.OpenLocationSettings -> openLocationSettings()
      is DeviceAction.OpenBatterySettings -> openBatterySettings()
      is DeviceAction.OpenAppSettings -> openAppDetailsSettings(action.appQuery)
      is DeviceAction.TellDateTime -> tellCurrentDateTime()
      is DeviceAction.CreateNote ->
        CommandExecutionResult(
          handled = true,
          actionLabel = "Note Saved: ${action.title}",
          assistantNote = "Created note \"${action.content}\" in AMY AI Memories.",
        )
      is DeviceAction.AdjustVolume -> adjustVolume(action.direction)
      is DeviceAction.SetBrightness -> setScreenBrightness(action.percent)
      is DeviceAction.ToggleDnd -> toggleDoNotDisturb(action.enable)
      is DeviceAction.WebSearch -> openWebSearch(action.query, action.onYouTube)
      is DeviceAction.AddCalendarEvent -> openCalendarInsert(action.title)
      is DeviceAction.RememberFact ->
        CommandExecutionResult(
          handled = true,
          actionLabel = "Saved to Memories",
          assistantNote = "Saved personal fact to Memories: \"${action.factText}\".",
        )
      is DeviceAction.TriggerRoutine ->
        CommandExecutionResult(
          handled = true,
          actionLabel = "Routine: ${action.routineKey.replace('_', ' ')}",
          assistantNote = "Activated routine ${action.routineKey.replace('_', ' ')}.",
        )
      is DeviceAction.ReadNotifications -> readRecentNotifications()
      is DeviceAction.ReadSmsInbox -> readRecentSms()
      is DeviceAction.ReadScreen -> readActiveScreen()
      is DeviceAction.TapOnScreen -> tapOnActiveScreen(action.targetLabel)
      is DeviceAction.TypeOnScreen -> typeOnActiveScreen(action.text, action.autoSend)
      is DeviceAction.ScrollScreen -> scrollActiveScreen(action.forward)
      is DeviceAction.GlobalNav -> performGlobalNav(action.navAction)
      is DeviceAction.GoToBackground ->
        CommandExecutionResult(
          handled = true,
          actionLabel = "Background Mode Active",
          assistantNote = "Moved AMY AI to background mode with floating orb and foreground service enabled.",
        )
      is DeviceAction.StopHandsFree ->
        CommandExecutionResult(
          handled = true,
          actionLabel = "Hands-Free Paused",
          assistantNote = "Paused continuous hands-free listening as requested.",
        )
    }
  }

  fun launchInstalledApp(rawQuery: String): CommandExecutionResult {
    val cleanQuery = normalizeAppQuery(rawQuery)
    if (cleanQuery.isBlank()) {
      return CommandExecutionResult(
        handled = false,
        actionLabel = "App name missing",
        assistantNote = "No app name was provided to launch.",
      )
    }
    val pm = context.packageManager

    // 1. Fast-path well-known packages (< 2ms, zero launcher scan)
    val quickPackages = knownPackagesForQuery(cleanQuery)
    for (pkg in quickPackages) {
      val launch = pm.getLaunchIntentForPackage(pkg)
      if (launch != null) {
        launch.addFlags(
          Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
        )
        startActivityFast(launch)
        val appName =
          cachedLauncherApps.firstOrNull { it.packageName == pkg }?.label ?: rawQuery.trim()
        return CommandExecutionResult(
          handled = true,
          actionLabel = "Opened $appName",
          assistantNote = "Launched $appName on the device.",
        )
      }
    }

    // 2. Match against cached launcher list (rebuild once if cache missed or fresh install)
    var apps = getLauncherAppsCached()
    var match = findBestCachedMatch(apps, cleanQuery)
    if (match == null) {
      apps = getLauncherAppsCached(forceRefresh = true)
      match = findBestCachedMatch(apps, cleanQuery)
    }

    if (match != null) {
      val launch = pm.getLaunchIntentForPackage(match.packageName)
      if (launch != null) {
        launch.addFlags(
          Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
        )
        startActivityFast(launch)
        return CommandExecutionResult(
          handled = true,
          actionLabel = "Opened ${match.label}",
          assistantNote = "Launched ${match.label} on the device.",
        )
      }
    }

    return CommandExecutionResult(
      handled = false,
      actionLabel = "App not found: $rawQuery",
      assistantNote = "Could not find an installed launcher app matching \"$rawQuery\".",
    )
  }

  private fun findBestCachedMatch(apps: List<CachedLauncherApp>, cleanQuery: String): CachedLauncherApp? {
    return apps.firstOrNull { it.labelLower == cleanQuery }
      ?: apps.firstOrNull { it.labelLower.startsWith(cleanQuery) }
      ?: apps.firstOrNull {
        it.labelLower.contains(cleanQuery) ||
          cleanQuery.contains(it.labelLower) ||
          it.packageName.lowercase().contains(cleanQuery)
      }
  }

  private fun knownPackagesForQuery(cleanQuery: String): List<String> {
    return when {
      cleanQuery.contains("play store") || cleanQuery.contains("playstore") -> listOf("com.android.vending")
      cleanQuery.contains("whatsapp") -> listOf("com.whatsapp", "com.whatsapp.w4b")
      cleanQuery.contains("youtube") -> listOf("com.google.android.youtube")
      cleanQuery.contains("chrome") -> listOf("com.android.chrome")
      cleanQuery == "google" -> listOf("com.google.android.googlequicksearchbox", "com.android.chrome")
      cleanQuery.contains("instagram") -> listOf("com.instagram.android")
      cleanQuery.contains("telegram") -> listOf("org.telegram.messenger", "org.telegram.messenger.web")
      cleanQuery.contains("facebook") -> listOf("com.facebook.katana", "com.facebook.lite")
      cleanQuery.contains("maps") -> listOf("com.google.android.apps.maps")
      cleanQuery.contains("gmail") -> listOf("com.google.android.gm")
      cleanQuery == "settings" || cleanQuery == "android settings" -> listOf("com.android.settings")
      cleanQuery.contains("tiktok") -> listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
      cleanQuery.contains("snapchat") -> listOf("com.snapchat.android")
      cleanQuery.contains("spotify") -> listOf("com.spotify.music")
      cleanQuery.contains("photos") || cleanQuery.contains("gallery") ->
        listOf("com.google.android.apps.photos", "com.miui.gallery", "com.sec.android.gallery3d")
      else -> emptyList()
    }
  }

  fun findLaunchableAppFromGoal(goal: String): String? {
    val text = goal.trim()
    if (text.isEmpty()) return null
    val lower = text.lowercase()

    // Explicit app aliases mentioned with open/in-app context for instant pre-launch on Step 0
    val explicitOpenMatch =
      Regex(
        """^(?:(?:open|launch|start|kholo|اوپن\s+کرو|کھولو)\s+([a-z0-9 ._-]{2,28})|([a-z0-9 ._-]{2,28})\s+(?:open\s+karo|open\s+karke|khol\s+kar|khol\s+ke|kholo|khol\s+do|mein|me|par|pe))""",
        RegexOption.IGNORE_CASE,
      ).find(text)
    val candidatePhrase =
      (explicitOpenMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        ?: explicitOpenMatch?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() })
        ?.trim()
    if (!candidatePhrase.isNullOrBlank()) {
      val norm = normalizeAppQuery(candidatePhrase)
      if (knownPackagesForQuery(norm).isNotEmpty()) return candidatePhrase
      val apps = getLauncherAppsCached()
      val matched = findBestCachedMatch(apps, norm)
      if (matched != null) return matched.label
    }

    val aliasHints =
      listOf(
        "play store" to "Play Store",
        "playstore" to "Play Store",
        "پلے اسٹور" to "Play Store",
        "پلے سٹور" to "Play Store",
        "whatsapp" to "WhatsApp",
        "واٹس ایپ" to "WhatsApp",
        "واٹساپ" to "WhatsApp",
        "youtube" to "YouTube",
        "یوٹیوب" to "YouTube",
        "instagram" to "Instagram",
        "انسٹاگرام" to "Instagram",
        "chrome" to "Chrome",
        "کروم" to "Chrome",
        "facebook" to "Facebook",
        "فیس بک" to "Facebook",
        "telegram" to "Telegram",
        "ٹیلیگرام" to "Telegram",
        "gmail" to "Gmail",
        "جی میل" to "Gmail",
        "tiktok" to "TikTok",
        "ٹک ٹاک" to "TikTok",
        "spotify" to "Spotify",
        "maps" to "Maps",
        "میپس" to "Maps",
      )
    for ((needle, canonical) in aliasHints) {
      if (lower.contains(needle) || text.contains(needle)) {
        return canonical
      }
    }
    return null
  }

  private fun normalizeAppQuery(rawQuery: String): String {
    val trimmed = rawQuery.trim().lowercase()
    val urduAliases =
      mapOf(
        "واٹس ایپ" to "whatsapp",
        "واٹساپ" to "whatsapp",
        "وتس ایپ" to "whatsapp",
        "what's app" to "whatsapp",
        "whats app" to "whatsapp",
        "پلے اسٹور" to "play store",
        "پلے سٹور" to "play store",
        "playstore" to "play store",
        "google play" to "play store",
        "یوٹیوب" to "youtube",
        "گوگل" to "google",
        "کروم" to "chrome",
        "کیمرہ" to "camera",
        "سیٹنگز" to "settings",
        "فون" to "phone",
        "کیلکولیٹر" to "calculator",
        "فیس بک" to "facebook",
        "انسٹاگرام" to "instagram",
        "ٹک ٹاک" to "tiktok",
        "جی میل" to "gmail",
        "میپس" to "maps",
        "ٹیلیگرام" to "telegram",
        "گیلری" to "gallery",
      )
    urduAliases.entries.firstOrNull { (k, _) -> trimmed.contains(k) }?.let { return it.value }
    return trimmed
  }

  private fun openCamera(): CommandExecutionResult {
    return try {
      val intent =
        Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      startActivityFast(intent)
      CommandExecutionResult(true, "Opened Camera", "Opened the device Camera.")
    } catch (_: Exception) {
      launchInstalledApp("Camera")
    }
  }

  private fun openCalculator(): CommandExecutionResult {
    return try {
      val intent =
        Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      startActivityFast(intent)
      CommandExecutionResult(true, "Opened Calculator", "Opened the Calculator app.")
    } catch (_: Exception) {
      launchInstalledApp("Calculator")
    }
  }

  private fun openDialer(): CommandExecutionResult {
    return try {
      val intent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      startActivityFast(intent)
      CommandExecutionResult(true, "Opened Dialer", "Opened the Phone Dialer.")
    } catch (_: Exception) {
      launchInstalledApp("Phone")
    }
  }

  private fun openLocationSettings(): CommandExecutionResult {
    return try {
      startActivityFast(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      CommandExecutionResult(true, "Opened Location Settings", "Opened device Location settings.")
    } catch (e: Exception) {
      CommandExecutionResult(false, "Location settings unavailable", "Could not open Location settings: ${e.localizedMessage}")
    }
  }

  private fun openBatterySettings(): CommandExecutionResult {
    return try {
      val intent = Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      startActivityFast(intent)
      CommandExecutionResult(true, "Opened Battery Settings", "Opened device Battery settings.")
    } catch (_: Exception) {
      try {
        startActivityFast(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        CommandExecutionResult(true, "Opened Battery Settings", "Opened device Battery Saver settings.")
      } catch (e: Exception) {
        CommandExecutionResult(false, "Battery settings unavailable", "Could not open Battery settings: ${e.localizedMessage}")
      }
    }
  }

  private fun openAppDetailsSettings(appQuery: String): CommandExecutionResult {
    val cleanQuery = normalizeAppQuery(appQuery)
    val targetPkg =
      if (cleanQuery.isBlank() || cleanQuery == "amy" || cleanQuery == "amy ai") {
        context.packageName
      } else {
        knownPackagesForQuery(cleanQuery).firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }
          ?: findBestCachedMatch(getLauncherAppsCached(), cleanQuery)?.packageName
      }

    if (targetPkg.isNullOrBlank()) {
      return CommandExecutionResult(
        handled = false,
        actionLabel = "App settings not found",
        assistantNote = "Could not find an installed app matching \"$appQuery\" to open its App Settings.",
      )
    }

    return try {
      val intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$targetPkg"))
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      startActivityFast(intent)
      CommandExecutionResult(true, "Opened $appQuery Settings", "Opened Android App Settings for $appQuery.")
    } catch (e: Exception) {
      CommandExecutionResult(false, "App settings error", "Could not open app settings: ${e.localizedMessage}")
    }
  }

  private fun tellCurrentDateTime(): CommandExecutionResult {
    val now = Date()
    val dateStr = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(now)
    val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
    return CommandExecutionResult(
      handled = true,
      actionLabel = timeStr,
      assistantNote = "Today is $dateStr and the current time is $timeStr.",
    )
  }

  private fun placeCall(target: String): CommandExecutionResult {
    val number = resolvePhoneNumber(target)
    val canCallDirect =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
        PackageManager.PERMISSION_GRANTED
    return try {
      val uri = if (number != null) Uri.parse("tel:$number") else Uri.parse("tel:")
      val action = if (canCallDirect && number != null) Intent.ACTION_CALL else Intent.ACTION_DIAL
      val intent = Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      startActivityFast(intent)
      val display = number ?: target
      val verb = if (action == Intent.ACTION_CALL) "Calling" else "Dialer opened for"
      CommandExecutionResult(
        handled = true,
        actionLabel = "$verb $display",
        assistantNote = "$verb $display.",
      )
    } catch (e: Exception) {
      Log.e(TAG, "Failed to place call", e)
      CommandExecutionResult(false, "Call failed", "No phone dialer app available or call permission denied.")
    }
  }

  private fun sendOrDraftSms(target: String, message: String): CommandExecutionResult {
    val number = resolvePhoneNumber(target)
    val canSendDirect =
      ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
        PackageManager.PERMISSION_GRANTED

    if (canSendDirect && !number.isNullOrBlank() && message.isNotBlank()) {
      return try {
        val smsManager =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
          } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
          }
        val parts = smsManager.divideMessage(message)
        if (parts.size > 1) {
          smsManager.sendMultipartTextMessage(number, null, parts, null, null)
        } else {
          smsManager.sendTextMessage(number, null, message, null, null)
        }
        CommandExecutionResult(
          handled = true,
          actionLabel = "SMS sent to $target",
          assistantNote = "Sent SMS directly to $target ($number): \"$message\".",
        )
      } catch (e: Exception) {
        Log.w(TAG, "Direct SMS failed, falling back to composer: ${e.message}")
        openSmsComposer(number, target, message)
      }
    }
    return openSmsComposer(number.orEmpty(), target, message)
  }

  private fun openSmsComposer(number: String, target: String, message: String): CommandExecutionResult {
    return try {
      val intent =
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
          if (message.isNotBlank()) putExtra("sms_body", message)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      startActivityFast(intent)
      CommandExecutionResult(
        handled = true,
        actionLabel = "SMS composer for $target",
        assistantNote = "Opened SMS composer for $target with your message ready.",
      )
    } catch (e: Exception) {
      CommandExecutionResult(false, "SMS unavailable", "No SMS messaging app is installed on this device.")
    }
  }

  private fun openWhatsAppDraft(target: String, message: String): CommandExecutionResult {
    val resolvedNumber = resolvePhoneNumber(target)?.filter { it.isDigit() }
    val encodedText = Uri.encode(message)
    val url =
      if (!resolvedNumber.isNullOrBlank()) {
        "https://wa.me/$resolvedNumber?text=$encodedText"
      } else {
        "https://api.whatsapp.com/send?text=$encodedText"
      }
    return try {
      val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      startActivityFast(intent)
      val note =
        if (!resolvedNumber.isNullOrBlank()) {
          "Opened WhatsApp chat for $target ($resolvedNumber) with message \"$message\" ready to send."
        } else {
          "Opened WhatsApp with message \"$message\" ready; please pick $target in WhatsApp to send."
        }
      CommandExecutionResult(
        handled = true,
        actionLabel = "WhatsApp for $target",
        assistantNote = note,
      )
    } catch (e: Exception) {
      CommandExecutionResult(false, "WhatsApp unavailable", "WhatsApp or browser could not be opened.")
    }
  }

  private fun readRecentNotifications(): CommandExecutionResult {
    if (!AmNotificationListenerService.isEnabledInSettings(context)) {
      val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(intent)
      return CommandExecutionResult(
        handled = false,
        actionLabel = "Notification Access needed",
        assistantNote = "Notification Access is disabled. Opened Notification Access settings so you can turn on AMY AI.",
      )
    }
    val items = AmNotificationListenerService.notifications.value
    if (items.isEmpty()) {
      return CommandExecutionResult(
        handled = true,
        actionLabel = "0 unread notifications",
        assistantNote = "There are currently no unread notifications captured from other apps.",
      )
    }
    val summary =
      items.take(8).joinToString("\n") { n ->
        "- [${n.appLabel}] ${n.title}: ${n.text}"
      }
    return CommandExecutionResult(
      handled = true,
      actionLabel = "${items.size} notifications read",
      assistantNote = "Latest device notifications:\n$summary\nSummarize these clearly for Mr AM.",
    )
  }

  private fun readRecentSms(): CommandExecutionResult {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
      return CommandExecutionResult(
        handled = false,
        actionLabel = "READ_SMS permission needed",
        assistantNote = "SMS permission is not granted yet. Ask Mr AM to allow SMS in Setup or Settings.",
      )
    }
    return try {
      val rows = mutableListOf<String>()
      context.contentResolver.query(
        Telephony.Sms.Inbox.CONTENT_URI,
        arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
        null,
        null,
        "${Telephony.Sms.DATE} DESC",
      )?.use { cursor ->
        val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
        val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
        var count = 0
        while (cursor.moveToNext() && count < 6) {
          val addr = if (addrIdx >= 0) cursor.getString(addrIdx).orEmpty() else "Unknown"
          val body = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty() else ""
          rows.add("- From $addr: $body")
          count++
        }
      }
      if (rows.isEmpty()) {
        CommandExecutionResult(true, "SMS Inbox empty", "No recent SMS messages found in the inbox.")
      } else {
        CommandExecutionResult(
          handled = true,
          actionLabel = "Read ${rows.size} SMS messages",
          assistantNote = "Latest SMS inbox messages:\n${rows.joinToString("\n")}\nSummarize clearly.",
        )
      }
    } catch (e: Exception) {
      CommandExecutionResult(false, "SMS read failed", "Could not read SMS inbox: ${e.localizedMessage}")
    }
  }

  private fun readActiveScreen(): CommandExecutionResult {
    val svc = AmAccessibilityService.instance
    if (svc == null) {
      openAccessibilitySettings()
      return CommandExecutionResult(
        handled = false,
        actionLabel = "Accessibility needed",
        assistantNote = "AMY AI Accessibility Service is not enabled yet. Opened Accessibility Settings.",
      )
    }
    val screenText = svc.readActiveScreenText()
    return if (screenText.isBlank()) {
      CommandExecutionResult(true, "Screen empty", "No readable UI text was found on the active screen.")
    } else {
      CommandExecutionResult(
        handled = true,
        actionLabel = "Read active screen",
        assistantNote = "Visible text and controls on the active screen:\n$screenText\nExplain or summarize what is on screen.",
      )
    }
  }

  private fun tapOnActiveScreen(label: String): CommandExecutionResult {
    val svc = AmAccessibilityService.instance
    if (svc == null) {
      openAccessibilitySettings()
      return CommandExecutionResult(false, "Accessibility needed", "Accessibility Service is disabled. Opened Accessibility Settings.")
    }
    val ok = svc.tapByTextOrDesc(label)
    return if (ok) {
      CommandExecutionResult(true, "Tapped \"$label\"", "Tapped UI element matching \"$label\" on screen.")
    } else {
      CommandExecutionResult(false, "Element not found", "Could not find a clickable element matching \"$label\" on the current screen.")
    }
  }

  private fun typeOnActiveScreen(text: String, autoSend: Boolean): CommandExecutionResult {
    val svc = AmAccessibilityService.instance
    if (svc == null) {
      openAccessibilitySettings()
      return CommandExecutionResult(false, "Accessibility needed", "Accessibility Service is disabled. Opened Accessibility Settings.")
    }
    val ok = svc.typeIntoField(text = text, fieldHint = "", submitSearch = autoSend)
    return if (ok) {
      CommandExecutionResult(
        handled = true,
        actionLabel = if (autoSend) "Typed & submitted" else "Typed text on screen",
        assistantNote = "Entered \"$text\" into the active input field" + if (autoSend) " and submitted." else ".",
      )
    } else {
      CommandExecutionResult(false, "No active text field", "Could not find an editable text box on the active screen.")
    }
  }

  private fun scrollActiveScreen(forward: Boolean): CommandExecutionResult {
    val svc = AmAccessibilityService.instance
    if (svc == null) {
      openAccessibilitySettings()
      return CommandExecutionResult(false, "Accessibility needed", "Accessibility Service is disabled. Opened Accessibility Settings.")
    }
    val ok = svc.scrollScreenWithFallback(forward)
    return CommandExecutionResult(
      handled = ok,
      actionLabel = if (forward) "Scrolled down" else "Scrolled up",
      assistantNote = if (ok) "Scrolled the active screen." else "No scrollable view found on screen.",
    )
  }

  private fun performGlobalNav(nav: GlobalNavAction): CommandExecutionResult {
    val svc = AmAccessibilityService.instance
    if (svc == null) {
      openAccessibilitySettings()
      return CommandExecutionResult(false, "Accessibility needed", "Accessibility Service is disabled. Opened Accessibility Settings.")
    }
    val ok =
      when (nav) {
        GlobalNavAction.BACK -> svc.performBack()
        GlobalNavAction.HOME -> svc.performHome()
        GlobalNavAction.RECENTS -> svc.performRecents()
        GlobalNavAction.NOTIFICATIONS_SHADE -> svc.openNotificationShade()
      }
    return CommandExecutionResult(
      handled = ok,
      actionLabel = "Nav: ${nav.name.lowercase().replace('_', ' ')}",
      assistantNote = "Executed system navigation ${nav.name.lowercase().replace('_', ' ')}.",
    )
  }

  private fun openAccessibilitySettings() {
    try {
      context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
  }

  private fun setScreenBrightness(percent: Int): CommandExecutionResult {
    if (!Settings.System.canWrite(context)) {
      val intent =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(intent)
      return CommandExecutionResult(
        handled = false,
        actionLabel = "Write Settings needed",
        assistantNote = "Opened Modify System Settings permission screen so AMY AI can adjust brightness.",
      )
    }
    return try {
      Settings.System.putInt(
        context.contentResolver,
        Settings.System.SCREEN_BRIGHTNESS_MODE,
        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
      )
      val value = ((percent.coerceIn(5, 100) / 100f) * 255f).toInt().coerceIn(10, 255)
      Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
      CommandExecutionResult(
        handled = true,
        actionLabel = "Brightness $percent%",
        assistantNote = "Set screen brightness to $percent%.",
      )
    } catch (e: Exception) {
      CommandExecutionResult(false, "Brightness error", "Failed to update brightness: ${e.localizedMessage}")
    }
  }

  private fun toggleDoNotDisturb(enable: Boolean): CommandExecutionResult {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    if (nm == null || !nm.isNotificationPolicyAccessGranted) {
      val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(intent)
      return CommandExecutionResult(
        handled = false,
        actionLabel = "DND Access needed",
        assistantNote = "Opened Do Not Disturb access settings so AMY AI can toggle DND.",
      )
    }
    return try {
      nm.setInterruptionFilter(
        if (enable) NotificationManager.INTERRUPTION_FILTER_PRIORITY
        else NotificationManager.INTERRUPTION_FILTER_ALL,
      )
      val state = if (enable) "ON" else "OFF"
      CommandExecutionResult(
        handled = true,
        actionLabel = "Do Not Disturb $state",
        assistantNote = "Turned Do Not Disturb $state.",
      )
    } catch (e: Exception) {
      CommandExecutionResult(false, "DND error", "Failed to toggle Do Not Disturb: ${e.localizedMessage}")
    }
  }

  private fun resolvePhoneNumber(target: String): String? {
    val stripped = target.trim()
    val digitRatio = stripped.count { it.isDigit() || it == '+' || it == '-' || it == ' ' }
    if (stripped.any { it.isDigit() } && digitRatio == stripped.length) {
      return stripped.filter { it.isDigit() || it == '+' }
    }
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
      return null
    }
    return try {
      context.contentResolver.query(
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        arrayOf(
          ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
          ContactsContract.CommonDataKinds.Phone.NUMBER,
        ),
        "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
        arrayOf("%$stripped%"),
        null,
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
          if (numberIdx >= 0) cursor.getString(numberIdx) else null
        } else {
          null
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Contact lookup failed: ${e.message}")
      null
    }
  }

  private fun setAlarm(hour: Int, minute: Int, label: String): CommandExecutionResult {
    return try {
      val intent =
        Intent(AlarmClock.ACTION_SET_ALARM).apply {
          putExtra(AlarmClock.EXTRA_HOUR, hour)
          putExtra(AlarmClock.EXTRA_MINUTES, minute)
          putExtra(AlarmClock.EXTRA_MESSAGE, label)
          putExtra(AlarmClock.EXTRA_SKIP_UI, false)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      val formatted = "%02d:%02d".format(hour, minute)
      CommandExecutionResult(true, "Alarm set for $formatted", "Opened Clock to set an alarm for $formatted.")
    } catch (e: Exception) {
      CommandExecutionResult(false, "Alarm failed", "No compatible Clock app found.")
    }
  }

  private fun setTimer(seconds: Int, label: String): CommandExecutionResult {
    return try {
      val intent =
        Intent(AlarmClock.ACTION_SET_TIMER).apply {
          putExtra(AlarmClock.EXTRA_LENGTH, seconds)
          putExtra(AlarmClock.EXTRA_MESSAGE, label)
          putExtra(AlarmClock.EXTRA_SKIP_UI, false)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      CommandExecutionResult(true, "Timer (${seconds}s)", "Started timer request for $seconds seconds.")
    } catch (e: Exception) {
      CommandExecutionResult(false, "Timer failed", "No compatible Clock app found.")
    }
  }

  private fun toggleFlashlight(enable: Boolean): CommandExecutionResult {
    return try {
      val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
      val cameraId =
        cm?.cameraIdList?.firstOrNull { id ->
          cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
      if (cm != null && cameraId != null) {
        cm.setTorchMode(cameraId, enable)
        val state = if (enable) "ON" else "OFF"
        CommandExecutionResult(true, "Flashlight $state", "Turned the device flashlight $state.")
      } else {
        CommandExecutionResult(false, "No flash hardware", "Device does not expose a camera flash.")
      }
    } catch (e: Exception) {
      CommandExecutionResult(false, "Flashlight error", "Unable to toggle flashlight: ${e.localizedMessage}")
    }
  }

  private fun openSystemPanel(panel: SystemPanelType): CommandExecutionResult {
    return try {
      val intent =
        when (panel) {
          SystemPanelType.WIFI ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
              Intent(Settings.ACTION_WIFI_SETTINGS)
            }
          SystemPanelType.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
          SystemPanelType.DISPLAY_BRIGHTNESS -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
          SystemPanelType.SOUND_DND ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              Intent(Settings.Panel.ACTION_VOLUME)
            } else {
              Intent(Settings.ACTION_SOUND_SETTINGS)
            }
          SystemPanelType.SETTINGS_MAIN -> Intent(Settings.ACTION_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

      startActivityFast(intent)
      val label = panel.name.lowercase().replace('_', ' ')
      CommandExecutionResult(true, "Opened $label panel", "Opened system $label settings panel.")
    } catch (e: Exception) {
      CommandExecutionResult(false, "Settings panel error", "Could not open system settings panel.")
    }
  }

  private fun adjustVolume(direction: VolumeDirection): CommandExecutionResult {
    return try {
      val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
      if (am != null) {
        val flag = AudioManager.FLAG_SHOW_UI
        when (direction) {
          VolumeDirection.UP -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, flag)
          VolumeDirection.DOWN -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, flag)
          VolumeDirection.MUTE -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, flag)
        }
        CommandExecutionResult(
          handled = true,
          actionLabel = "Volume ${direction.name.lowercase()}",
          assistantNote = "Adjusted media volume (${direction.name.lowercase()}).",
        )
      } else {
        CommandExecutionResult(false, "Audio service error", "Audio manager unavailable.")
      }
    } catch (e: Exception) {
      CommandExecutionResult(false, "Volume error", "Could not adjust volume.")
    }
  }

  private fun openWebSearch(query: String, onYouTube: Boolean): CommandExecutionResult {
    return try {
      val url =
        if (onYouTube) "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
        else "https://www.google.com/search?q=${Uri.encode(query)}"
      startActivityFast(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      val target = if (onYouTube) "YouTube" else "Google"
      CommandExecutionResult(true, "$target search: $query", "Opened $target search results for \"$query\".")
    } catch (e: Exception) {
      CommandExecutionResult(false, "Search unavailable", "No browser or search app available.")
    }
  }

  private fun openCalendarInsert(title: String): CommandExecutionResult {
    return try {
      val intent =
        Intent(Intent.ACTION_INSERT).apply {
          data = CalendarContract.Events.CONTENT_URI
          putExtra(CalendarContract.Events.TITLE, title)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      startActivityFast(intent)
      CommandExecutionResult(true, "Calendar: $title", "Opened Calendar to add \"$title\".")
    } catch (e: Exception) {
      CommandExecutionResult(false, "Calendar unavailable", "No Calendar app available.")
    }
  }
}
