package com.example.domain

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.example.data.GeminiAssistantService
import com.example.data.VoiceLanguage
import com.example.service.AmAccessibilityService
import com.example.service.DeviceCommandExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PendingTaskConfirmation(
  val title: String,
  val summary: String,
  val spokenPrompt: String,
  val directAction: DeviceAction? = null,
  val agentStepDecision: GeminiAssistantService.AgentPlanStepDecision? = null,
  val stepIndex: Int = 0,
)

data class AgentTaskState(
  val goal: String = "",
  val isRunning: Boolean = false,
  val planSteps: List<String> = emptyList(),
  val currentStepNumber: Int = 0,
  val maxSteps: Int = 10,
  val stepHistory: List<String> = emptyList(),
  val statusMessage: String = "",
  val pendingConfirmation: PendingTaskConfirmation? = null,
  val lastCompletedMessage: String = "",
)

class AgentTaskEngine(
  private val context: Context,
  private val executor: DeviceCommandExecutor,
  private val aiService: GeminiAssistantService,
) {
  private val _state = MutableStateFlow(AgentTaskState())
  val state: StateFlow<AgentTaskState> = _state.asStateFlow()

  private var activeJob: Job? = null
  private var activeGoal: String = ""
  private var activeApiKey: String = ""
  private var activeLanguage: VoiceLanguage = VoiceLanguage.URDU
  private var history: MutableList<String> = mutableListOf()
  private var activeScope: CoroutineScope? = null
  private var onSpeakUpdate: ((String) -> Unit)? = null
  private var onTaskFinished: ((goal: String, summary: String, success: Boolean) -> Unit)? = null

  fun looksLikeAutomationGoal(rawInput: String): Boolean {
    val text = rawInput.trim()
    val lower = text.lowercase()
    if (lower.isEmpty()) return false

    val hasAppVerb =
      Regex(
        """\b(open|launch|search|tap|click|press|scroll|type|write|send|download|check|turn|enable|disable|find|copy|paste|play|watch|select|kholo|khol|chala|chalao|bhejo|likho|dhundo|dabao|dekho|parho)\b""",
      ).containsMatchIn(lower) ||
        text.contains("کھول") ||
        text.contains("چلا") ||
        text.contains("سرچ") ||
        text.contains("لکھ") ||
        text.contains("بھیج") ||
        text.contains("ڈھونڈ") ||
        text.contains("کلک") ||
        text.contains("اوپن") ||
        text.contains("دبا")

    val hasConnectorOrUiContext =
      Regex(
        """\b(and\s+then|and|then|aur|phir|karke|kar\s+ke|kar\s+k|uske\s+baad|inside|in\s+app|on\s+youtube|on\s+whatsapp|in\s+whatsapp|in\s+chrome|in\s+settings|screen|button|menu|setting|chat|video|status|reel|shorts|mein\s+ja|ja\s+kar|par|pe)\b""",
      ).containsMatchIn(lower) ||
        text.contains("کر کے") ||
        text.contains("کرکے") ||
        text.contains("اور") ||
        text.contains("پھر") ||
        text.contains("جا کر") ||
        text.contains("اس کے بعد") ||
        text.contains("میں") ||
        text.contains("پر") ||
        text.contains("بٹن") ||
        text.contains("اسکرین") ||
        text.contains("ویڈیو") ||
        text.contains("چیٹ")

    return hasAppVerb && hasConnectorOrUiContext
  }

  fun requestDirectActionConfirmation(
    action: DeviceAction,
    spec: SafetyConfirmationSpec,
    rawGoal: String,
  ) {
    _state.value =
      AgentTaskState(
        goal = rawGoal,
        isRunning = false,
        planSteps = listOf(spec.detailSummary),
        currentStepNumber = 1,
        maxSteps = 1,
        stepHistory = listOf("Waiting for Mr AM confirmation"),
        statusMessage = spec.detailSummary,
        pendingConfirmation =
          PendingTaskConfirmation(
            title = spec.actionTitle,
            summary = spec.detailSummary,
            spokenPrompt = spec.spokenPrompt,
            directAction = action,
          ),
      )
  }

  fun startGoal(
    scope: CoroutineScope,
    goal: String,
    userApiKey: String,
    voiceLanguage: VoiceLanguage = VoiceLanguage.URDU,
    onSpeak: (String) -> Unit,
    onFinished: (goal: String, summary: String, success: Boolean) -> Unit,
  ) {
    activeJob?.cancel()
    activeScope = scope
    activeGoal = goal.trim()
    activeApiKey = userApiKey.trim()
    activeLanguage = voiceLanguage
    history = mutableListOf()
    onSpeakUpdate = onSpeak
    onTaskFinished = onFinished

    _state.value =
      AgentTaskState(
        goal = activeGoal,
        isRunning = true,
        planSteps = listOf("Understanding goal and inspecting device state"),
        currentStepNumber = 0,
        maxSteps = 12,
        stepHistory = emptyList(),
        statusMessage = "Planning steps for: $activeGoal",
        pendingConfirmation = null,
      )

    launchLoopFromStep(startStep = 1)
  }

  fun confirmPending(
    onDirectResult: (DeviceAction, com.example.service.CommandExecutionResult) -> Unit,
  ) {
    val pending = _state.value.pendingConfirmation ?: return
    if (pending.directAction != null) {
      _state.value =
        _state.value.copy(
          pendingConfirmation = null,
          isRunning = false,
          statusMessage = "Executed ${pending.summary}",
          lastCompletedMessage = "Confirmed and executed: ${pending.summary}",
        )
      val result = executor.execute(pending.directAction)
      onDirectResult(pending.directAction, result)
      return
    }

    val decision = pending.agentStepDecision ?: return
    _state.value =
      _state.value.copy(
        pendingConfirmation = null,
        isRunning = true,
        statusMessage = "Confirmed — continuing task",
      )
    val scope = activeScope ?: return
    activeJob?.cancel()
    activeJob =
      scope.launch {
        try {
          val actionOutcome = executeAgentDecision(decision, confirmed = true)
          history.add("Step ${pending.stepIndex} (Confirmed): ${decision.actionType} ${decision.target} -> $actionOutcome")
          _state.value = _state.value.copy(stepHistory = history.toList())
          delay(1000L)
          runStepLoop(startStep = pending.stepIndex + 1)
        } catch (e: CancellationException) {
          throw e
        } catch (t: Throwable) {
          finishWithOutcome("Task failed after confirmation: ${t.localizedMessage ?: "unknown error"}", success = false)
        }
      }
  }

  fun cancelPendingOrRunning(): String {
    activeJob?.cancel()
    activeJob = null
    val goalLabel = _state.value.goal.ifBlank { "task" }
    _state.value =
      AgentTaskState(
        goal = "",
        isRunning = false,
        statusMessage = "Stopped $goalLabel",
        lastCompletedMessage = "Cancelled $goalLabel as requested.",
      )
    return "Cancelled $goalLabel as requested."
  }

  private fun launchLoopFromStep(startStep: Int) {
    val scope = activeScope ?: return
    activeJob?.cancel()
    activeJob =
      scope.launch {
        runStepLoop(startStep)
      }
  }

  private suspend fun runStepLoop(startStep: Int) {
    val maxSteps = 12
    val svc = AmAccessibilityService.instance
    if (svc == null) {
      try {
        context.startActivity(
          Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
      } catch (_: Exception) {
      }
      val msg =
        if (activeLanguage == VoiceLanguage.URDU) {
          "ایکسیسبیلٹی کنٹرول بند ہے، اس لیے میں دوسری ایپس کے اندر کام نہیں کر سکتی۔ میں نے ایکسیسبیلٹی سیٹنگز کھول دی ہیں، براہِ کرم ایمی اے آئی کو آن کریں۔"
        } else {
          "Accessibility Control is currently disabled, so I cannot read or interact with other app screens yet. I opened Accessibility Settings — please enable AMY AI and try again."
        }
      finishWithOutcome(msg, success = false)
      return
    }

    if (activeApiKey.isBlank()) {
      finishWithOutcome(
        "Please add your Gemini or OpenAI API key in Settings so AMY can plan multi-step automation.",
        success = false,
      )
      return
    }

    val installedApps = withContext(Dispatchers.IO) { executor.listInstalledAppSummaries(90) }

    try {
      for (step in startStep..maxSteps) {
        val snapshot = withContext(Dispatchers.Main) { svc.captureScreenSnapshot() }
        if (snapshot?.isProtected == true) {
          val lockMsg =
            if (activeLanguage == VoiceLanguage.URDU) {
              "حفاظت کے لیے کام روک دیا گیا ہے کیونکہ اسکرین لاک یا پاس ورڈ کھلا ہے۔ براہِ کرم خود ان لاک کریں۔"
            } else {
              "Stopped because a protected lock screen, password, or biometric prompt is active. Please unlock it yourself for security."
            }
          finishWithOutcome(lockMsg, success = false)
          return
        }

        val screenBitmap =
          runCatching { svc.captureScreenScreenshotBitmap(maxDimension = 720) }.getOrNull()
        val screenText = snapshot?.toPromptText() ?: "Unable to inspect current window."
        try {
          val decision =
            aiService.planNextAgentStep(
              userGoal = activeGoal,
              installedAppsSummary = installedApps,
              screenSummary = screenText,
              stepHistory = history,
              stepNumber = step,
              maxSteps = maxSteps,
              userApiKey = activeApiKey,
              screenBitmap = screenBitmap,
              voiceLanguage = activeLanguage,
            )

          val currentSteps =
            if (decision.planSteps.isNotEmpty()) decision.planSteps else _state.value.planSteps
          _state.value =
            _state.value.copy(
              isRunning = true,
              planSteps = currentSteps,
              currentStepNumber = step,
              statusMessage = decision.thought.ifBlank { "Step $step: ${decision.actionType}" },
            )

          when (decision.actionType) {
            "COMPLETE" -> {
              val summary =
                decision.spokenUpdate.ifBlank { decision.thought }.ifBlank {
                  "Completed and verified: $activeGoal"
                }
              finishWithOutcome(summary, success = true)
              return
            }
            "FAIL" -> {
              val summary =
                decision.spokenUpdate.ifBlank { decision.thought }.ifBlank {
                  "I could not complete \"$activeGoal\" safely on the current screen."
                }
              finishWithOutcome(summary, success = false)
              return
            }
            "REQUEST_CONFIRMATION" -> {
              val summary =
                decision.confirmationSummary.ifBlank {
                  "Confirm next step: ${decision.target} ${decision.textInput}".trim()
                }
              val spoken =
                decision.spokenUpdate.ifBlank {
                  "$summary. Should I proceed? Say confirm or cancel."
                }
              _state.value =
                _state.value.copy(
                  isRunning = false,
                  statusMessage = "Waiting for confirmation",
                  pendingConfirmation =
                    PendingTaskConfirmation(
                      title = "Confirm Action",
                      summary = summary,
                      spokenPrompt = spoken,
                      agentStepDecision = decision,
                      stepIndex = step,
                    ),
                )
              onSpeakUpdate?.invoke(spoken)
              return
            }
          }

          val labelLower = "${decision.target} ${decision.textInput}".lowercase()
          val guardSpec =
            if (
              decision.actionType in setOf("TAP_NODE", "TAP_ORDINAL") &&
              Regex("""\b(send|place\s+order|pay\s+now|checkout|delete|uninstall|confirm\s+payment|call)\b""")
                .containsMatchIn(labelLower) &&
              history.none { it.contains("(Confirmed)") }
            ) {
              SafetyConfirmationSpec(
                actionTitle = "Confirm Sensitive Tap",
                detailSummary = "Tap \"${decision.target}\" on screen",
                spokenPrompt = "I am ready to tap \"${decision.target}\". Please confirm if you want me to go ahead.",
              )
            } else {
              DeviceCommandParser.detectSensitiveActionIntent("${decision.target} ${decision.textInput}")
                ?.takeIf { history.none { h -> h.contains("(Confirmed)") } }
            }

          if (guardSpec != null) {
            _state.value =
              _state.value.copy(
                isRunning = false,
                statusMessage = "Waiting for confirmation",
                pendingConfirmation =
                  PendingTaskConfirmation(
                    title = guardSpec.actionTitle,
                    summary = guardSpec.detailSummary,
                    spokenPrompt = guardSpec.spokenPrompt,
                    agentStepDecision = decision,
                    stepIndex = step,
                  ),
              )
            onSpeakUpdate?.invoke(guardSpec.spokenPrompt)
            return
          }

          val prevPackage = withContext(Dispatchers.Main) { svc.currentForegroundPackage() }
          val outcome = executeAgentDecision(decision, confirmed = false)
          history.add("Step $step: ${decision.actionType} target=\"${decision.target}\" -> $outcome")
          _state.value = _state.value.copy(stepHistory = history.toList())

          // Give newly launched apps / URLs time to open and render their foreground window cleanly
          if (decision.actionType == "OPEN_APP" || decision.actionType == "OPEN_URL") {
            waitForForegroundTransition(svc, prevPackage, maxWaitMs = 2600L)
          } else {
            delay(1050L)
          }
        } finally {
          screenBitmap?.recycle()
        }
      }

      finishWithOutcome(
        "I reached the $maxSteps-step limit while working on \"$activeGoal\". Let me know if you want me to continue.",
        success = false,
      )
    } catch (e: CancellationException) {
      throw e
    } catch (t: Throwable) {
      finishWithOutcome(
        "Stopped automation due to an error: ${t.localizedMessage ?: "unknown failure"}",
        success = false,
      )
    }
  }

  private suspend fun waitForForegroundTransition(
    svc: AmAccessibilityService,
    previousPkg: String,
    maxWaitMs: Long,
  ) {
    delay(800L)
    val deadline = System.currentTimeMillis() + (maxWaitMs - 800L).coerceAtLeast(400L)
    while (System.currentTimeMillis() < deadline) {
      val nowPkg = withContext(Dispatchers.Main) { svc.currentForegroundPackage() }
      if (nowPkg.isNotBlank() && nowPkg != context.packageName && nowPkg != previousPkg) {
        delay(550L)
        return
      }
      delay(250L)
    }
  }

  private suspend fun executeAgentDecision(
    decision: GeminiAssistantService.AgentPlanStepDecision,
    confirmed: Boolean,
  ): String {
    val svc = AmAccessibilityService.instance
      ?: return "Accessibility service disconnected."

    return withContext(Dispatchers.Main) {
      when (decision.actionType) {
        "OPEN_APP" -> {
          val res = executor.launchInstalledApp(decision.target)
          res.assistantNote
        }
        "OPEN_URL" -> {
          try {
            val url =
              if (decision.target.startsWith("http://") || decision.target.startsWith("https://")) {
                decision.target
              } else {
                "https://${decision.target}"
              }
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Opened URL $url"
          } catch (e: Exception) {
            "Failed to open URL: ${e.localizedMessage}"
          }
        }
        "TAP_NODE" -> {
          val idx = decision.target.removePrefix("#").toIntOrNull()
          val ok =
            if (idx != null) {
              svc.tapNodeByIndex(idx)
            } else {
              svc.tapByTextOrDesc(decision.target, decision.ordinalIndex)
            }
          if (ok) "Tapped ${decision.target}" else "Could not find or tap ${decision.target}"
        }
        "TAP_ORDINAL" -> {
          val ok = svc.tapByTextOrDesc(decision.target, decision.ordinalIndex)
          if (ok) "Tapped item #${decision.ordinalIndex} matching ${decision.target}" else "No match for ${decision.target}"
        }
        "TYPE_TEXT" -> {
          val ok = svc.typeIntoField(decision.textInput, fieldHint = decision.target, submitSearch = decision.submit)
          if (ok) "Entered \"${decision.textInput}\"" else "Could not find editable field"
        }
        "SCROLL" -> {
          val forward = !decision.target.equals("UP", ignoreCase = true)
          val ok = svc.scrollScreenWithFallback(forward)
          if (ok) "Scrolled ${if (forward) "down" else "up"}" else "Scroll unavailable"
        }
        "GLOBAL_NAV" -> {
          val ok =
            when (decision.target.uppercase()) {
              "HOME" -> svc.performHome()
              "RECENTS" -> svc.performRecents()
              "NOTIFICATIONS" -> svc.openNotificationShade()
              else -> svc.performBack()
            }
          if (ok) "Executed navigation ${decision.target}" else "Navigation failed"
        }
        "COPY_TEXT" -> {
          val copied = svc.copyTextFromScreen(decision.target)
          if (copied != null) "Copied \"$copied\"" else "Could not find text to copy"
        }
        "PASTE_TEXT" -> {
          val pasted = svc.pasteIntoActiveField()
          if (pasted) "Pasted clipboard text" else "Could not paste clipboard text"
        }
        "SYSTEM_ACTION" -> {
          when (decision.target.uppercase()) {
            "FLASHLIGHT_ON" -> executor.execute(DeviceAction.ToggleFlashlight(true)).assistantNote
            "FLASHLIGHT_OFF" -> executor.execute(DeviceAction.ToggleFlashlight(false)).assistantNote
            "WIFI" -> executor.execute(DeviceAction.OpenSystemPanel(SystemPanelType.WIFI)).assistantNote
            "BLUETOOTH" -> executor.execute(DeviceAction.OpenSystemPanel(SystemPanelType.BLUETOOTH)).assistantNote
            "LOCATION" -> executor.execute(DeviceAction.OpenLocationSettings).assistantNote
            "BATTERY" -> executor.execute(DeviceAction.OpenBatterySettings).assistantNote
            else -> "Unknown system action ${decision.target}"
          }
        }
        "WAIT" -> {
          delay(1200L)
          "Waited for UI update"
        }
        "REQUEST_CONFIRMATION" -> {
          if (confirmed && decision.target.isNotBlank()) {
            val idx = decision.target.removePrefix("#").toIntOrNull()
            val ok =
              if (idx != null) svc.tapNodeByIndex(idx) else svc.tapByTextOrDesc(decision.target)
            if (ok) "Confirmed and tapped ${decision.target}" else "Confirmed action"
          } else {
            "Awaiting confirmation"
          }
        }
        else -> "Unsupported action ${decision.actionType}"
      }
    }
  }

  private fun finishWithOutcome(message: String, success: Boolean) {
    _state.value =
      _state.value.copy(
        isRunning = false,
        pendingConfirmation = null,
        statusMessage = if (success) "Completed" else "Stopped",
        lastCompletedMessage = message,
      )
    onTaskFinished?.invoke(activeGoal, message, success)
  }
}
