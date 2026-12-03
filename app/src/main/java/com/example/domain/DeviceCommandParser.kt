package com.example.domain

sealed interface DeviceAction {
  data class OpenApp(val appQuery: String) : DeviceAction

  data class CallContact(val target: String) : DeviceAction

  data class SendSmsDraft(val target: String, val message: String) : DeviceAction

  data class SendWhatsAppDraft(val target: String, val message: String) : DeviceAction

  data class SetAlarm(val hour: Int, val minute: Int, val label: String) : DeviceAction

  data class SetTimer(val seconds: Int, val label: String) : DeviceAction

  data class ToggleFlashlight(val enable: Boolean) : DeviceAction

  data object CheckBattery : DeviceAction

  data class OpenSystemPanel(val panel: SystemPanelType) : DeviceAction

  data object OpenCamera : DeviceAction

  data object OpenCalculator : DeviceAction

  data object OpenDialer : DeviceAction

  data object OpenLocationSettings : DeviceAction

  data object OpenBatterySettings : DeviceAction

  data class OpenAppSettings(val appQuery: String) : DeviceAction

  data object TellDateTime : DeviceAction

  data class CreateNote(val title: String, val content: String) : DeviceAction

  data class AdjustVolume(val direction: VolumeDirection) : DeviceAction

  data class SetBrightness(val percent: Int) : DeviceAction

  data class ToggleDnd(val enable: Boolean) : DeviceAction

  data class WebSearch(val query: String, val onYouTube: Boolean = false) : DeviceAction

  data class RememberFact(val factText: String) : DeviceAction

  data class AddCalendarEvent(val title: String) : DeviceAction

  data class TriggerRoutine(val routineKey: String) : DeviceAction

  data object ReadNotifications : DeviceAction

  data object ReadSmsInbox : DeviceAction

  data object ReadScreen : DeviceAction

  data class TapOnScreen(val targetLabel: String) : DeviceAction

  data class TypeOnScreen(val text: String, val autoSend: Boolean = false) : DeviceAction

  data class ScrollScreen(val forward: Boolean) : DeviceAction

  data class GlobalNav(val navAction: GlobalNavAction) : DeviceAction

  data object GoToBackground : DeviceAction

  data object StopHandsFree : DeviceAction
}

enum class GlobalNavAction {
  BACK,
  HOME,
  RECENTS,
  NOTIFICATIONS_SHADE,
}

enum class SystemPanelType {
  WIFI,
  BLUETOOTH,
  DISPLAY_BRIGHTNESS,
  SOUND_DND,
  SETTINGS_MAIN,
}

enum class VolumeDirection {
  UP,
  DOWN,
  MUTE,
}

data class SafetyConfirmationSpec(
  val actionTitle: String,
  val detailSummary: String,
  val spokenPrompt: String,
)

object DeviceCommandParser {
  private val backgroundClauseRegex =
    Regex(
      """(?:(?:tum|aap|please|تم|آپ)\s+)?(?:back\s*ground\s*(?:mein|me|pe|par|per)\s*(?:chale\s+|chali\s+)?(?:jao|chalo|raho)|go\s+to\s+background|run\s+in\s+background|minimize\s+app|بیک\s*گرا[ؤو]نڈ\s*(?:میں|پہ|پر|پے)?\s*(?:چلے\s+|چلی\s+)?(?:جاؤ|جائیں|چلو|آؤ|رہو))""",
      RegexOption.IGNORE_CASE,
    )

  fun requiresSafetyConfirmation(action: DeviceAction): SafetyConfirmationSpec? {
    return when (action) {
      is DeviceAction.CallContact ->
        SafetyConfirmationSpec(
          actionTitle = "Confirm Phone Call",
          detailSummary = "Place a phone call to ${action.target}",
          spokenPrompt = "Should I place a phone call to ${action.target}? Please say confirm or cancel.",
        )
      is DeviceAction.SendSmsDraft -> {
        val msgNote =
          if (action.message.isNotBlank()) " with message \"${action.message}\"" else ""
        SafetyConfirmationSpec(
          actionTitle = "Confirm SMS Message",
          detailSummary = "Send SMS to ${action.target}$msgNote",
          spokenPrompt = "Should I send this SMS to ${action.target}$msgNote? Say confirm to proceed or cancel.",
        )
      }
      is DeviceAction.SendWhatsAppDraft -> {
        val msgNote =
          if (action.message.isNotBlank()) " with message \"${action.message}\"" else ""
        SafetyConfirmationSpec(
          actionTitle = "Confirm WhatsApp Message",
          detailSummary = "Open/send WhatsApp message to ${action.target}$msgNote",
          spokenPrompt = "Should I prepare and send the WhatsApp message to ${action.target}$msgNote? Say confirm or cancel.",
        )
      }
      else -> null
    }
  }

  fun detectSensitiveActionIntent(rawText: String): SafetyConfirmationSpec? {
    val lower = rawText.trim().lowercase()
    if (lower.isEmpty()) return null
    val hasPayment =
      Regex("""\b(pay|payment|purchase|buy|order\s+now|checkout|transfer\s+money|send\s+money)\b""").containsMatchIn(lower)
    if (hasPayment) {
      return SafetyConfirmationSpec(
        actionTitle = "Confirm Financial / Purchase Action",
        detailSummary = rawText.trim(),
        spokenPrompt = "This request involves a purchase or payment action. Please confirm if you want me to proceed.",
      )
    }
    val hasDestructive =
      Regex("""\b(delete|erase|wipe|remove\s+all|uninstall|clear\s+data|factory\s+reset)\b""").containsMatchIn(lower)
    if (hasDestructive) {
      return SafetyConfirmationSpec(
        actionTitle = "Confirm Deletion / Uninstall",
        detailSummary = rawText.trim(),
        spokenPrompt = "This request deletes data or uninstalls something. Should I proceed? Say confirm or cancel.",
      )
    }
    return null
  }

  fun isConfirmationAffirmative(rawText: String): Boolean {
    val lower = rawText.trim().lowercase()
    val token =
      """(?:yes|yeah|yep|confirm|confirmed|do\s+it|proceed|go\s+ahead|send(?:\s+it)?|ok(?:ay)?|sure|haan|han|ji(?:\s+haan)?|kar\s+do|bhej\s+do|کر\s+دو|بھیج\s+دو|ہاں|جی\s*ہاں)"""
    return Regex("""^$token(?:\s*,?\s*$token)*[.!۔]*$""").matches(lower)
  }

  fun isConfirmationNegative(rawText: String): Boolean {
    val lower = rawText.trim().lowercase()
    val token =
      """(?:no|nope|cancel|stop|abort|don't|do\s+not|mat\s+karo|nahi|naheen|ruko|band\s+karo|نہیں|روکو|منسوخ)"""
    return Regex("""^$token(?:\s*,?\s*$token)*[.!۔]*$""").matches(lower)
  }

  fun mentionsScreenContext(rawInput: String): Boolean {
    val text = rawInput.trim()
    if (text.isEmpty()) return false
    val lower = text.lowercase()
    return lower.contains("screen") ||
      lower.contains("this page") ||
      lower.contains("on my phone") ||
      lower.contains("what does it say") ||
      lower.contains("what is written here") ||
      lower.contains("what's written here") ||
      lower.contains("look at this") ||
      lower.contains("see this") ||
      lower.contains("read this") ||
      lower.contains("yahan kya likha") ||
      lower.contains("yahn kya likha") ||
      lower.contains("yahan pe kya") ||
      lower.contains("is mein kya likha") ||
      lower.contains("isme kya likha") ||
      lower.contains("ye kya likha") ||
      lower.contains("yeh kya likha") ||
      lower.contains("ye dekho") ||
      lower.contains("yeh dekho") ||
      text.contains("اسکرین") ||
      text.contains("سکرین") ||
      text.contains("یہاں کیا لکھ") ||
      text.contains("یہ کیا لکھ") ||
      text.contains("اس چیز کو دیکھو") ||
      text.contains("اس میں کیا لکھ")
  }

  private fun isDirectScreenReadQuery(rawInput: String): Boolean {
    val text = rawInput.trim()
    val lower = text.lowercase()
    if (
      lower.contains("screen setting") ||
        lower.contains("home screen") ||
        lower.contains("brightness")
    ) {
      return false
    }
    return lower.contains("read screen") ||
      lower.contains("read my screen") ||
      lower.contains("what's on my screen") ||
      lower.contains("what is on my screen") ||
      lower.contains("what is on the screen") ||
      lower.contains("what's on the screen") ||
      lower.contains("look at my screen") ||
      lower.contains("look at the screen") ||
      lower.contains("see my screen") ||
      lower.contains("see the screen") ||
      lower.contains("what is written") ||
      lower.contains("what's written") ||
      lower.contains("what does it say") ||
      lower.contains("screen par kya") ||
      lower.contains("screen pe kya") ||
      lower.contains("screen per kya") ||
      lower.contains("screen dekho") ||
      lower.contains("screen read") ||
      lower.contains("yahan kya likha") ||
      lower.contains("is mein kya likha") ||
      lower.contains("ye kya likha") ||
      lower.contains("yeh kya likha") ||
      text.contains("اسکرین") ||
      text.contains("سکرین") ||
      text.contains("یہاں کیا لکھ") ||
      text.contains("یہ کیا لکھ") ||
      text.contains("اس چیز کو دیکھو")
  }

  private fun containsMultiStepAction(rawInput: String): Boolean {
    val text = rawInput.trim()
    val lower = text.lowercase()
    val hasConnector =
      Regex("""\b(and|then|aur|phir|karke|kar\s+ke|kar\s+k|uske\s+baad|ja\s+kar|jakar|mein\s+ja)\b""")
        .containsMatchIn(lower) ||
        text.contains("کر کے") ||
        text.contains("کرکے") ||
        text.contains("اور") ||
        text.contains("پھر") ||
        text.contains("جا کر")
    if (!hasConnector) return false
    return Regex(
      """\b(search|play|type|write|send|tap|click|press|scroll|watch|check|find|select|open|download|copy|paste|likho|bhejo|dhundo|chala|chalao|dekho|parho)\b""",
    ).containsMatchIn(lower) ||
      text.contains("سرچ") ||
      text.contains("لکھ") ||
      text.contains("بھیج") ||
      text.contains("چلا") ||
      text.contains("دیکھ") ||
      text.contains("ڈھونڈ") ||
      text.contains("پڑھ") ||
      text.contains("کلک")
  }

  fun parse(rawInput: String): DeviceAction? = parseAll(rawInput).firstOrNull()

  fun parseAll(rawInput: String): List<DeviceAction> {
    val text = rawInput.trim()
    if (text.isEmpty()) return emptyList()

    val actions = mutableListOf<DeviceAction>()
    val bgMatch = backgroundClauseRegex.find(text)
    if (bgMatch != null) {
      actions.add(DeviceAction.GoToBackground)
      val remainder =
        text
          .removeRange(bgMatch.range)
          .replace(Regex("""^\s*(?:,|۔|\band\b|\bthen\b|\baur\b|\bphir\b|اور|پھر)+\s*""", RegexOption.IGNORE_CASE), "")
          .replace(Regex("""\s*(?:,|۔|\band\b|\bthen\b|\baur\b|\bphir\b|اور|پھر)+\s*$""", RegexOption.IGNORE_CASE), "")
          .trim()
      if (remainder.isNotEmpty()) {
        parseSingle(remainder)?.let { actions.add(it) }
      }
      return actions
    }

    parseSingle(text)?.let { actions.add(it) }
    return actions
  }

  private fun parseSingle(rawInput: String): DeviceAction? {
    val text = rawInput.trim()
    if (text.isEmpty()) return null
    val lower = text.lowercase()

    // 0. Fallback Go to background & stay active
    if (
      backgroundClauseRegex.containsMatchIn(text) ||
        (text.contains("بیک گراؤنڈ") && (text.contains("جاؤ") || text.contains("چلے") || text.contains("چلی") || text.contains("جائیں") || text.contains("چلو")))
    ) {
      return DeviceAction.GoToBackground
    }

    // 0b. Stop hands-free voice loop
    if (
      lower == "stop listening" ||
        lower == "chup ho jao" ||
        lower == "khamosh" ||
        text.contains("چپ ہو جاؤ") ||
        (text.contains("بند کرو") && lower.length < 24)
    ) {
      return DeviceAction.StopHandsFree
    }

    // 1. Morning / Driving routines
    if (lower.contains("morning routine") || lower.contains("subah ki routine")) {
      return DeviceAction.TriggerRoutine("MORNING_ROUTINE")
    }
    if (lower.contains("driving mode") || lower.contains("drive mode") || lower.contains("gaari mode")) {
      return DeviceAction.TriggerRoutine("DRIVING_MODE")
    }

    // 2. Date & Time query
    if (
      Regex(
        """^(?:what(?:'s|\s+is)\s+the\s+(?:time|date|day)|tell\s+(?:me\s+)?the\s+(?:time|date)|current\s+(?:time|date)|time\s+kya\s+(?:hua|hai)|waqt\s+kya|aaj\s+kya\s+(?:tarikh|date|din)\s+hai|آج\s+کیا\s+تاریخ\s+ہے|وقت\s+کیا\s+ہوا\s+ہے)\??$""",
        RegexOption.IGNORE_CASE,
      ).matches(lower)
    ) {
      return DeviceAction.TellDateTime
    }

    // 2b. Create note
    val noteMatch =
      Regex(
        """^(?:create|save|add|take|write|make)\s+(?:a\s+)?note(?:\s+(?:titled|about|that|:))?\s+(.+)$""",
        RegexOption.IGNORE_CASE,
      ).find(text)
    if (noteMatch != null) {
      val content = noteMatch.groupValues[1].trim()
      if (content.isNotEmpty()) {
        return DeviceAction.CreateNote(title = content.take(36), content = content)
      }
    }

    // 2c. Remember fact
    val rememberMatch =
      Regex(
        """^(?:(?:(?:hey|hi|ok)\s+)?[a-zA-Z0-9_]+\s*,\s*)?(?:please\s+)?(?:remember(?:\s+that)?|yaad\s+rakho(?:\s+ke)?)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
      ).find(text)
    if (rememberMatch != null) {
      val fact = rememberMatch.groupValues[1].trim()
      if (fact.isNotEmpty()) return DeviceAction.RememberFact(fact)
    }

    // 3. Read Notifications
    if (
      (lower.contains("notification") && (lower.contains("read") || lower.contains("check") || lower.contains("parho") || lower.contains("kya") || lower.contains("show"))) ||
        lower.contains("any new messages") ||
        lower.contains("who messaged me")
    ) {
      return DeviceAction.ReadNotifications
    }

    // 4. Read SMS Inbox
    if (
      (lower.contains("sms") || lower.contains("text messages")) &&
        (lower.contains("read") || lower.contains("check") || lower.contains("latest") || lower.contains("parho"))
    ) {
      return DeviceAction.ReadSmsInbox
    }

    // 5. Accessibility screen reading, tapping, typing, scrolling, global nav
    if (isDirectScreenReadQuery(text)) {
      return DeviceAction.ReadScreen
    }

    val typeMatch =
      Regex("""^(?:type|write|likho)\s+(.+?)(?:\s+and\s+send)?$""", RegexOption.IGNORE_CASE).find(text)
    if (typeMatch != null) {
      val autoSend = lower.endsWith("and send")
      val payload = typeMatch.groupValues[1].trim()
      if (payload.isNotEmpty()) return DeviceAction.TypeOnScreen(payload, autoSend)
    }

    val tapMatch =
      Regex("""^(?:tap|click|press)\s+(?:on\s+)?(?:button\s+)?(.+)$""", RegexOption.IGNORE_CASE).find(text)
    if (tapMatch != null) {
      val label = tapMatch.groupValues[1].trim()
      if (label.isNotEmpty()) return DeviceAction.TapOnScreen(label)
    }

    if (lower.contains("scroll down") || lower.contains("niche scroll")) {
      return DeviceAction.ScrollScreen(forward = true)
    }
    if (lower.contains("scroll up") || lower.contains("upar scroll")) {
      return DeviceAction.ScrollScreen(forward = false)
    }
    if (lower == "go back" || lower == "back jao") {
      return DeviceAction.GlobalNav(GlobalNavAction.BACK)
    }
    if (lower == "go home" || lower == "home screen") {
      return DeviceAction.GlobalNav(GlobalNavAction.HOME)
    }
    if (lower == "recent apps" || lower == "open recents") {
      return DeviceAction.GlobalNav(GlobalNavAction.RECENTS)
    }
    if (lower == "open notification shade" || lower == "pull down notifications") {
      return DeviceAction.GlobalNav(GlobalNavAction.NOTIFICATIONS_SHADE)
    }

    // 6. Battery settings & Battery check
    if (lower.contains("battery") && lower.contains("setting")) {
      return DeviceAction.OpenBatterySettings
    }
    if (
      lower.contains("battery") &&
        (lower.contains("check") ||
          lower.contains("percent") ||
          lower.contains("status") ||
          lower.contains("level") ||
          lower.contains("kitni") ||
          lower.contains("kya") ||
          lower == "battery")
    ) {
      return DeviceAction.CheckBattery
    }

    // 7. Flashlight / Torch
    if (lower.contains("flashlight") || lower.contains("torch")) {
      val turnOff =
        lower.contains("off") || lower.contains("band") || lower.contains("close") || lower.contains("disable")
      return DeviceAction.ToggleFlashlight(enable = !turnOff)
    }

    // 8. Do Not Disturb (DND) toggle
    if (lower.contains("do not disturb") || lower.contains("dnd")) {
      val disable = lower.contains("off") || lower.contains("disable") || lower.contains("band")
      return DeviceAction.ToggleDnd(enable = !disable)
    }

    // 9. Brightness direct control
    if (lower.contains("brightness")) {
      if (lower.contains("setting")) {
        return DeviceAction.OpenSystemPanel(SystemPanelType.DISPLAY_BRIGHTNESS)
      }
      val pctMatch = Regex("""(\d{1,3})\s*%?""").find(lower)
      val pct =
        when {
          pctMatch != null -> (pctMatch.groupValues[1].toIntOrNull() ?: 50).coerceIn(5, 100)
          lower.contains("max") || lower.contains("full") || lower.contains("high") || lower.contains("up") -> 100
          lower.contains("min") || lower.contains("low") || lower.contains("dim") || lower.contains("down") -> 20
          else -> 60
        }
      return DeviceAction.SetBrightness(pct)
    }

    // 10. System settings panels (Wi-Fi, Bluetooth, Location, Display, App Settings)
    if (lower.contains("location settings") || lower == "open location" || lower.contains("gps settings")) {
      return DeviceAction.OpenLocationSettings
    }
    if (lower.contains("display settings") || lower.contains("screen settings")) {
      return DeviceAction.OpenSystemPanel(SystemPanelType.DISPLAY_BRIGHTNESS)
    }
    val appSettingsMatch =
      Regex("""^(?:open|show)\s+(.+?)\s+app\s+settings$""", RegexOption.IGNORE_CASE).find(text)
    if (appSettingsMatch != null) {
      return DeviceAction.OpenAppSettings(appSettingsMatch.groupValues[1].trim())
    }
    if (lower.contains("wi-fi") || lower.contains("wifi")) {
      return DeviceAction.OpenSystemPanel(SystemPanelType.WIFI)
    }
    if (lower.contains("bluetooth")) {
      return DeviceAction.OpenSystemPanel(SystemPanelType.BLUETOOTH)
    }
    if (lower.contains("mobile data") || lower.contains("cellular") || lower.contains("network settings")) {
      return DeviceAction.OpenSystemPanel(SystemPanelType.WIFI)
    }

    // 10b. Quick direct system utilities (Camera, Calculator, Dialer)
    if (lower == "open camera" || lower == "camera kholo" || lower == "launch camera" || text == "کیمرہ کھولو") {
      return DeviceAction.OpenCamera
    }
    if (lower == "open calculator" || lower == "calculator kholo" || lower == "launch calculator" || text == "کیلکولیٹر کھولو") {
      return DeviceAction.OpenCalculator
    }
    if (lower == "open dialer" || lower == "open phone dialer" || lower == "dialer kholo") {
      return DeviceAction.OpenDialer
    }

    // 11. Volume adjustments
    if (lower.contains("volume")) {
      return when {
        lower.contains("mute") || lower.contains("silent") || lower.contains("zero") ->
          DeviceAction.AdjustVolume(VolumeDirection.MUTE)
        lower.contains("down") || lower.contains("low") || lower.contains("kam") || lower.contains("decrease") ->
          DeviceAction.AdjustVolume(VolumeDirection.DOWN)
        else -> DeviceAction.AdjustVolume(VolumeDirection.UP)
      }
    }

    // 12. Alarm
    if (lower.contains("alarm")) {
      val timeMatch = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE).find(lower)
      var hour = timeMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 7
      val minute = timeMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
      val amPm = timeMatch?.groupValues?.getOrNull(3)?.lowercase()
      if (amPm == "pm" && hour in 1..11) hour += 12
      if (amPm == "am" && hour == 12) hour = 0
      hour = hour.coerceIn(0, 23)
      val safeMin = minute.coerceIn(0, 59)
      return DeviceAction.SetAlarm(hour = hour, minute = safeMin, label = "AM AI Alarm")
    }

    // 13. Timer
    if (lower.contains("timer")) {
      val numMatch = Regex("""(\d+)\s*(min|minute|minutes|sec|second|seconds|hour|hours)?""", RegexOption.IGNORE_CASE)
        .find(lower)
      val value = numMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 5
      val unit = numMatch?.groupValues?.getOrNull(2)?.lowercase().orEmpty()
      val seconds =
        when {
          unit.startsWith("sec") -> value
          unit.startsWith("hour") -> value * 3600
          else -> value * 60
        }.coerceIn(5, 86400)
      return DeviceAction.SetTimer(seconds = seconds, label = "AM AI Timer")
    }

    // 14. Calendar reminder
    val calendarMatch =
      Regex("""(?:add\s+(?:calendar\s+)?(?:event|reminder)|remind\s+me\s+(?:to|about))\s+(.+)""", RegexOption.IGNORE_CASE)
        .find(text)
    if (calendarMatch != null) {
      return DeviceAction.AddCalendarEvent(calendarMatch.groupValues[1].trim())
    }

    // 15. WhatsApp message (English & Urdu/Hinglish multi-clause)
    val waMatchUr =
      Regex(
        """(?:whatsapp|واٹس\s*ایپ)(?:\s+(?:open\s+karke|khol\s+kar|par|pe|mein|اوپن\s+کر\s+کے))?\s+([a-zA-Z0-9\u0600-\u06FF +_-]+?)\s+(?:ko|کو)\s+(?:message(?:\s+karo)?|likho|bhejo|میسج\s+کرو|لکھو)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
      ).find(text)
    if (waMatchUr != null) {
      val target = waMatchUr.groupValues[1].trim()
      val msg = waMatchUr.groupValues[2].trim()
      if (target.isNotEmpty()) return DeviceAction.SendWhatsAppDraft(target = target, message = msg)
    }

    val waMatch =
      Regex(
        """(?:send\s+)?whatsapp(?:\s+message)?\s+(?:to\s+)?([a-zA-Z0-9 +_-]+?)(?:\s+(?:saying|message|text|:)\s+(.+))?$""",
        RegexOption.IGNORE_CASE,
      ).find(text)
    if (waMatch != null && !lower.startsWith("open whatsapp") && !lower.startsWith("launch whatsapp")) {
      val target = waMatch.groupValues[1].trim()
      val msg = waMatch.groupValues.getOrNull(2)?.trim().orEmpty()
      val launchVerbs = setOf("open", "kholo", "chalao", "start", "launch", "open karo", "khol do")
      if (target.isNotEmpty() && target.lowercase() !in launchVerbs) {
        return DeviceAction.SendWhatsAppDraft(target = target, message = msg)
      }
    }

    // 16. SMS message
    val smsMatch =
      Regex(
        """(?:send\s+(?:an?\s+)?sms|text\s+message)\s+(?:to\s+)?([a-zA-Z0-9 +_-]+?)(?:\s+(?:saying|message|text|:)\s+(.+))?$""",
        RegexOption.IGNORE_CASE,
      ).find(text)
    if (smsMatch != null) {
      val target = smsMatch.groupValues[1].trim()
      val msg = smsMatch.groupValues.getOrNull(2)?.trim().orEmpty()
      if (target.isNotEmpty()) {
        return DeviceAction.SendSmsDraft(target = target, message = msg)
      }
    }

    // 17. Phone call
    val callMatchEn = Regex("""^(?:call|dial|phone)\s+(.+)$""", RegexOption.IGNORE_CASE).find(text)
    if (callMatchEn != null) {
      return DeviceAction.CallContact(callMatchEn.groupValues[1].trim())
    }
    val callMatchUr = Regex("""^(.+?)\s+ko\s+call\s+(?:karo|lagao|milao)$""", RegexOption.IGNORE_CASE).find(text)
    if (callMatchUr != null) {
      return DeviceAction.CallContact(callMatchUr.groupValues[1].trim())
    }

    // 18. YouTube / Google search (English & Urdu/Hinglish)
    val ytSearch =
      Regex("""^(?:search\s+youtube(?:\s+for)?|play\s+on\s+youtube|youtube\s+search)\s+(.+)$""", RegexOption.IGNORE_CASE)
        .find(text)
    if (ytSearch != null) {
      return DeviceAction.WebSearch(query = ytSearch.groupValues[1].trim(), onYouTube = true)
    }
    val googleUrSearch =
      Regex(
        """^(?:google|گوگل)\s+(?:open\s+karke|khol\s+kar|par|pe|اوپن\s+کر\s+کے)\s+(.+?)\s+(?:search\s+karo|dhundo|سرچ\s+کرو)$""",
        RegexOption.IGNORE_CASE,
      ).find(text)
    if (googleUrSearch != null) {
      return DeviceAction.WebSearch(query = googleUrSearch.groupValues[1].trim(), onYouTube = false)
    }
    val webSearch =
      Regex("""^(?:search(?:\s+(?:google|web))?(?:\s+for)?|google)\s+(.+)$""", RegexOption.IGNORE_CASE)
        .find(text)
    if (webSearch != null) {
      return DeviceAction.WebSearch(query = webSearch.groupValues[1].trim(), onYouTube = false)
    }

    // 19. App launching (English, Roman Urdu, and Urdu script) — only when not a multi-step in-app goal
    if (!containsMultiStepAction(text)) {
      val openEn = Regex("""^(?:open|launch|start|kholo|کھولو|اوپن\s+کرو)\s+(.+)$""", RegexOption.IGNORE_CASE).find(text)
      if (openEn != null) {
        val appTarget = openEn.groupValues[1].trim()
        if (appTarget.equals("settings", ignoreCase = true) || appTarget.equals("system settings", ignoreCase = true) || appTarget.equals("android settings", ignoreCase = true)) {
          return DeviceAction.OpenSystemPanel(SystemPanelType.SETTINGS_MAIN)
        }
        return DeviceAction.OpenApp(appTarget)
      }
      val openUr =
        Regex(
          """^(.+?)\s+(?:kholo|chalao|open\s+karo|khol\s+do|کھولو|کھولیں|کھول\s+دو|اوپن\s+کرو|اوپن\s+کریں|چلاؤ|چلائیں)$""",
          RegexOption.IGNORE_CASE,
        ).find(text)
      if (openUr != null) {
        return DeviceAction.OpenApp(openUr.groupValues[1].trim())
      }
    }

    return null
  }
}
