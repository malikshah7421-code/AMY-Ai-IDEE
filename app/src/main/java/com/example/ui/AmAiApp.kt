package com.example.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.service.ApkInstallEvent
import com.example.service.CapturedNotification
import com.example.ui.components.AmAiBrandBadge
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MemoriesScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.RoutinesScreen
import com.example.ui.screens.ScanScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WorkspaceHostScreen
import com.example.ui.screens.WorkspaceMode
import com.example.ui.theme.AmberTrial
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SkyCyan
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

enum class AppDestination(val title: String) {
  HOME("AMY AI"),
  SCAN("Visual Scan"),
  MEMORIES("Memories"),
  CHAT("Chat"),
  ROUTINES("Routines"),
  MARKETS("Markets Brief"),
  MARKETING("Marketing Studio"),
  DOCUMENTS("Documents Vault"),
  CODING("Website & Coding"),
  STUDY("Study & Whiteboard"),
  SETTINGS("Settings"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmAiApp(
  launchListeningSignal: Int,
  onConsumeLaunchSignal: () -> Unit,
) {
  val context = LocalContext.current
  val application = context.applicationContext as Application
  val scope = rememberCoroutineScope()

  val vm: AssistantViewModel =
    viewModel(
      factory = AssistantViewModel.Factory(application),
    )

  val prefs by vm.preferences.collectAsStateWithLifecycle()
  val messages by vm.messages.collectAsStateWithLifecycle()
  val memories by vm.memories.collectAsStateWithLifecycle()
  val routines by vm.routines.collectAsStateWithLifecycle()
  val isListening by vm.isListening.collectAsStateWithLifecycle()
  val isSpeaking by vm.isSpeaking.collectAsStateWithLifecycle()
  val isGenerating by vm.isGenerating.collectAsStateWithLifecycle()
  val voiceAmplitude by vm.voiceAmplitude.collectAsStateWithLifecycle()
  val usingGoogleTts by vm.usingGoogleTts.collectAsStateWithLifecycle()
  val voiceEngineStatus by vm.voiceEngineStatus.collectAsStateWithLifecycle()
  val agentTaskState by vm.agentTaskState.collectAsStateWithLifecycle()
  val voiceFallbackPrompt by vm.voiceFallbackPrompt.collectAsStateWithLifecycle()
  val partialTranscript by vm.partialTranscript.collectAsStateWithLifecycle()
  val capturedNotifications by vm.capturedNotifications.collectAsStateWithLifecycle()
  val streamingReply by vm.streamingReply.collectAsStateWithLifecycle()
  val aiError by vm.aiError.collectAsStateWithLifecycle()
  val statusBanner by vm.statusBanner.collectAsStateWithLifecycle()
  val batteryStatus by vm.batteryStatus.collectAsStateWithLifecycle()
  val permissions by vm.permissions.collectAsStateWithLifecycle()
  val scanResult by vm.scanStreamingText.collectAsStateWithLifecycle()
  val scanLoading by vm.scanLoading.collectAsStateWithLifecycle()
  val scanError by vm.scanError.collectAsStateWithLifecycle()
  val workspaceOutput by vm.workspaceOutput.collectAsStateWithLifecycle()
  val workspaceLoading by vm.workspaceLoading.collectAsStateWithLifecycle()
  val workspaceError by vm.workspaceError.collectAsStateWithLifecycle()
  val appUpdateState by vm.appUpdateState.collectAsStateWithLifecycle()
  val availableUpdateSummary by vm.availableUpdateSummary.collectAsStateWithLifecycle()
  val apkInstallEvents by vm.apkInstallEvents.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current

  val micPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      vm.refreshDeviceStatus()
      if (granted) vm.startVoiceCapture()
    }

  val onMicTap: () -> Unit = {
    if (isListening) {
      vm.stopVoiceCapture()
    } else if (!permissions.microphoneGranted) {
      micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    } else {
      vm.stopSpeaking()
      vm.startVoiceCapture()
    }
  }

  LaunchedEffect(launchListeningSignal) {
    if (launchListeningSignal > 0 && prefs.onboardingCompleted) {
      onConsumeLaunchSignal()
      if (permissions.microphoneGranted) vm.startVoiceCapture()
    }
  }

  LaunchedEffect(prefs.onboardingCompleted) {
    if (prefs.onboardingCompleted) {
      delay(260L)
      vm.triggerAutoStartGreetingIfNeeded()
      vm.autoCheckForUpdatesIfNeeded()
    }
  }

  LaunchedEffect(apkInstallEvents) {
    val pending = apkInstallEvents as? ApkInstallEvent.PendingUserConfirmation ?: return@LaunchedEffect
    val confirmIntent = pending.confirmIntent
    vm.acknowledgePendingInstallConfirmation()
    if (confirmIntent != null) {
      runCatching { context.startActivity(confirmIntent) }
    }
  }

  LaunchedEffect(vm) {
    vm.moveToBackgroundSignal.collectLatest {
      (context as? Activity)?.moveTaskToBack(true)
    }
  }

  if (!prefs.onboardingCompleted) {
    OnboardingScreen(
      preferences = prefs,
      permissions = permissions,
      isSpeaking = isSpeaking,
      voiceEngineStatus = voiceEngineStatus,
      onSpeakGuide = vm::speakGuideText,
      onStopSpeaking = vm::stopSpeaking,
      onSaveIdentity = vm::updateIdentity,
      onVerifyAndSaveApiKey = vm::verifyAndSaveUserApiKey,
      onSaveElevenLabsSettings = vm::saveElevenLabsSettings,
      onRefreshPermissions = vm::refreshDeviceStatus,
      onEnableBackgroundService = vm::setBackgroundServiceEnabled,
      onFinishOnboarding = { vm.completeOnboarding(startGreeting = false) },
    )
    return
  }

  var currentDest by rememberSaveable { mutableStateOf(AppDestination.HOME) }
  var showNotifDialog by remember { mutableStateOf(false) }
  val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

  DisposableEffect(lifecycleOwner, currentDest) {
    val observer =
      LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
          vm.refreshUnknownSourcesPermissionOnResume()
          if (currentDest == AppDestination.HOME) {
            vm.resumeHandsFreeIfNeeded()
          }
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  BackHandler(enabled = drawerState.isOpen) {
    scope.launch { drawerState.close() }
  }
  BackHandler(enabled = !drawerState.isOpen && currentDest != AppDestination.HOME) {
    currentDest = AppDestination.HOME
  }

  val navigateTo: (AppDestination) -> Unit = { dest ->
    if (dest != currentDest) {
      vm.clearWorkspaceOutput()
      currentDest = dest
    }
    scope.launch { drawerState.close() }
  }

  ModalNavigationDrawer(
    drawerState = drawerState,
    drawerContent = {
      ModalDrawerSheet(
        drawerContainerColor = ObsidianBg,
        drawerContentColor = Color.White,
        modifier = Modifier.width(300.dp),
      ) {
        Column(
          modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            AmAiBrandBadge(size = 44.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
              Text("AMY AI", style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.Bold)
              Text(
                "Personal AI Agent · ${prefs.userName}",
                style = MaterialTheme.typography.bodySmall,
                color = EmeraldAccent,
              )
            }
          }

          Spacer(modifier = Modifier.height(14.dp))
          DrawerSectionHeader("HOME")
          DrawerNavPill(Icons.Filled.Home, "Home", currentDest == AppDestination.HOME) {
            navigateTo(AppDestination.HOME)
          }
          DrawerNavPill(Icons.Filled.CenterFocusStrong, "Visual Scan", currentDest == AppDestination.SCAN) {
            navigateTo(AppDestination.SCAN)
          }
          DrawerNavPill(Icons.Filled.Psychology, "Memories", currentDest == AppDestination.MEMORIES) {
            navigateTo(AppDestination.MEMORIES)
          }
          DrawerNavPill(Icons.Filled.ChatBubbleOutline, "Chat", currentDest == AppDestination.CHAT) {
            navigateTo(AppDestination.CHAT)
          }
          DrawerNavPill(Icons.Filled.Bolt, "Routines & Shortcuts", currentDest == AppDestination.ROUTINES) {
            navigateTo(AppDestination.ROUTINES)
          }

          Spacer(modifier = Modifier.height(12.dp))
          DrawerSectionHeader("WORKSPACES")
          DrawerNavPill(Icons.Filled.ShowChart, "Markets Brief", currentDest == AppDestination.MARKETS) {
            navigateTo(AppDestination.MARKETS)
          }
          DrawerNavPill(Icons.Filled.Storefront, "Marketing Studio", currentDest == AppDestination.MARKETING) {
            navigateTo(AppDestination.MARKETING)
          }
          DrawerNavPill(Icons.Filled.Description, "Documents Vault", currentDest == AppDestination.DOCUMENTS) {
            navigateTo(AppDestination.DOCUMENTS)
          }
          DrawerNavPill(Icons.Filled.Code, "Website / Coding", currentDest == AppDestination.CODING) {
            navigateTo(AppDestination.CODING)
          }
          DrawerNavPill(Icons.Filled.MenuBook, "Study / Whiteboard", currentDest == AppDestination.STUDY) {
            navigateTo(AppDestination.STUDY)
          }

          Spacer(modifier = Modifier.weight(1f, fill = true))
          HorizontalDivider(color = ObsidianOutline, modifier = Modifier.padding(vertical = 12.dp))

          Surface(
            shape = RoundedCornerShape(22.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.fillMaxWidth().clickable { navigateTo(AppDestination.SETTINGS) },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Filled.Settings, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(20.dp))
              Spacer(modifier = Modifier.width(12.dp))
              Text("Settings", style = MaterialTheme.typography.titleSmall, color = Color.White, modifier = Modifier.weight(1f))
              if (availableUpdateSummary != null && !availableUpdateSummary!!.buildInProgress) {
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = ElectricBlue,
                  modifier = Modifier.padding(end = 8.dp),
                ) {
                  Text(
                    text = "UPDATE",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
              Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
          }
        }
      }
    },
  ) {
    val showBottomBar =
      currentDest in setOf(AppDestination.HOME, AppDestination.SCAN, AppDestination.MEMORIES, AppDestination.CHAT)

    Scaffold(
      containerColor = ObsidianBg,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      topBar = {
        Column(modifier = Modifier.background(ObsidianBg)) {
          TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianBg, titleContentColor = Color.White),
            navigationIcon = {
              IconButton(
                onClick = { scope.launch { drawerState.open() } },
                modifier = Modifier.testTag("drawer_menu_button"),
              ) {
                Icon(Icons.Filled.Menu, contentDescription = "Open navigation menu", tint = Color.White)
              }
            },
            title = {
              Text(
                text = if (currentDest == AppDestination.HOME) prefs.assistantName else currentDest.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
              )
            },
            actions = {
              IconButton(
                onClick = {
                  vm.refreshDeviceStatus()
                  showNotifDialog = true
                },
                modifier = Modifier.testTag("topbar_notifications_button"),
              ) {
                BadgedBox(
                  badge = {
                    if (capturedNotifications.isNotEmpty() || !permissions.notificationAccessEnabled) {
                      Badge(containerColor = AmberTrial)
                    }
                  },
                ) {
                  Icon(
                    imageVector = Icons.Filled.Notifications,
                    contentDescription = "Captured notifications",
                    tint = Color.White,
                  )
                }
              }
              IconButton(
                onClick = { vm.toggleTtsMuted() },
                modifier = Modifier.testTag("topbar_mute_button"),
              ) {
                Icon(
                  imageVector = if (prefs.ttsMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                  contentDescription = if (prefs.ttsMuted) "Unmute voice replies" else "Mute voice replies",
                  tint = if (prefs.ttsMuted) MaterialTheme.colorScheme.onSurfaceVariant else SkyCyan,
                )
              }
              AmAiBrandBadge(
                size = 34.dp,
                modifier = Modifier.padding(end = 12.dp).clickable { navigateTo(AppDestination.SETTINGS) },
              )
            },
          )
        }
      },
      bottomBar = {
        if (showBottomBar) {
          AmAiBottomNavBar(
            currentDest = currentDest,
            isListening = isListening,
            onSelectDest = navigateTo,
            onMicTap = onMicTap,
          )
        }
      },
    ) { innerPadding ->
      Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        when (currentDest) {
          AppDestination.HOME ->
            HomeScreen(
              preferences = prefs,
              batteryStatus = batteryStatus,
              isListening = isListening,
              isSpeaking = isSpeaking,
              isGenerating = isGenerating,
              voiceAmplitude = voiceAmplitude,
              partialTranscript = partialTranscript,
              statusBanner = statusBanner,
              aiError = aiError,
              onOrbTap = onMicTap,
              onQuickCommand = { cmd -> vm.submitCommandOrChat(cmd, fromVoice = false) },
              onSelectMood = vm::updateMood,
              onSelectLanguage = vm::updateVoiceLanguage,
              onNavigateToRoutines = { navigateTo(AppDestination.ROUTINES) },
              onNavigateToStudy = { navigateTo(AppDestination.STUDY) },
              agentTaskState = agentTaskState,
              voiceFallbackPrompt = voiceFallbackPrompt,
              onConfirmPendingAction = vm::confirmPendingAction,
              onCancelPendingAction = vm::cancelPendingAction,
              onStopAgentTask = vm::stopAgentTask,
              onApproveDeviceVoice = vm::approveTemporaryDeviceVoice,
              onRetryElevenLabs = vm::retryElevenLabsVoice,
              onOpenVoiceSettings = { navigateTo(AppDestination.SETTINGS) },
              onDismissFallbackPrompt = vm::dismissVoiceFallbackPrompt,
            )

          AppDestination.CHAT ->
            ChatScreen(
              preferences = prefs,
              messages = messages,
              streamingReply = streamingReply,
              isGenerating = isGenerating,
              aiError = aiError,
              onSendMessage = { msg -> vm.submitCommandOrChat(msg, fromVoice = false) },
              onListenText = vm::speakText,
              onRetryPrompt = { msg -> vm.submitCommandOrChat(msg, fromVoice = false) },
              onClearHistory = vm::clearChatHistory,
              onOpenScan = { navigateTo(AppDestination.SCAN) },
            )

          AppDestination.SCAN ->
            ScanScreen(
              scanResult = scanResult,
              scanLoading = scanLoading,
              scanError = scanError,
              onAnalyzeImage = vm::analyzeVisualImage,
              onListenResult = vm::speakText,
            )

          AppDestination.MEMORIES ->
            MemoriesScreen(
              assistantName = prefs.assistantName,
              memories = memories,
              onAddMemory = vm::addMemory,
              onTogglePinned = vm::toggleMemoryPinned,
              onToggleCompleted = vm::toggleTaskCompleted,
              onListenMemory = vm::speakText,
              onDeleteMemory = vm::deleteMemory,
              onClearAll = vm::clearAllMemories,
            )

          AppDestination.ROUTINES ->
            RoutinesScreen(
              routines = routines,
              onRunRoutine = { routine ->
                vm.runRoutine(routine)
                navigateTo(AppDestination.CHAT)
              },
              onToggleRoutine = vm::toggleRoutineEnabled,
              onAddRoutine = vm::addRoutine,
              onDeleteRoutine = vm::deleteRoutine,
            )

          AppDestination.MARKETING ->
            WorkspaceHostScreen(
              mode = WorkspaceMode.MARKETING,
              output = workspaceOutput,
              loading = workspaceLoading,
              error = workspaceError,
              onGenerate = vm::runWorkspaceGeneration,
              onListenOutput = vm::speakText,
            )

          AppDestination.DOCUMENTS ->
            WorkspaceHostScreen(
              mode = WorkspaceMode.DOCUMENTS,
              output = workspaceOutput,
              loading = workspaceLoading,
              error = workspaceError,
              onGenerate = vm::runWorkspaceGeneration,
              onListenOutput = vm::speakText,
            )

          AppDestination.CODING ->
            WorkspaceHostScreen(
              mode = WorkspaceMode.CODING,
              output = workspaceOutput,
              loading = workspaceLoading,
              error = workspaceError,
              onGenerate = vm::runWorkspaceGeneration,
              onListenOutput = vm::speakText,
            )

          AppDestination.STUDY ->
            WorkspaceHostScreen(
              mode = WorkspaceMode.STUDY,
              output = workspaceOutput,
              loading = workspaceLoading,
              error = workspaceError,
              onGenerate = vm::runWorkspaceGeneration,
              onListenOutput = vm::speakText,
            )

          AppDestination.MARKETS ->
            WorkspaceHostScreen(
              mode = WorkspaceMode.MARKETS,
              output = workspaceOutput,
              loading = workspaceLoading,
              error = workspaceError,
              onGenerate = vm::runWorkspaceGeneration,
              onListenOutput = vm::speakText,
            )

          AppDestination.SETTINGS ->
            SettingsScreen(
              preferences = prefs,
              permissions = permissions,
              usingGoogleTts = usingGoogleTts,
              voiceEngineStatus = voiceEngineStatus,
              appUpdateState = appUpdateState,
              availableUpdateSummary = availableUpdateSummary,
              onSaveIdentity = vm::updateIdentity,
              onVerifyAndSaveApiKey = vm::verifyAndSaveUserApiKey,
              onSaveElevenLabsSettings = vm::saveElevenLabsSettings,
              onConfirmCustomVoiceKey = vm::confirmCustomVoiceApiKey,
              onRetryElevenLabs = vm::retryElevenLabsVoice,
              onApproveDeviceFallbackVoice = vm::approveTemporaryDeviceVoice,
              onRevertToDefaultVoice = vm::revertToDefaultVoice,
              onSelectMood = vm::updateMood,
              onUpdateVoiceLanguage = vm::updateVoiceLanguage,
              onUpdateTts = vm::updateTtsSettings,
              onTestVoice = vm::speakText,
              onInstallGoogleUrduVoice = vm::openGoogleUrduVoiceInstaller,
              onToggleHandsFreeAutoListen = vm::setHandsFreeAutoListen,
              onToggleBackgroundService = vm::setBackgroundServiceEnabled,
              onToggleFloatingOverlay = vm::setFloatingOverlayEnabled,
              onToggleWakePhrase = vm::setWakePhraseEnabled,
              onUpdateWakePhrase = vm::updateWakePhrase,
              onCheckUpdates = vm::checkForUpdates,
              onOpenAvailableUpdate = vm::openAvailableUpdateSheet,
              onStartUpdateInstall = vm::startUpdateSheetInstall,
              onCancelApkDownload = vm::cancelApkDownload,
              onInstallDownloadedApk = vm::installDownloadedUpdate,
              onOpenUnknownSourcesSettings = vm::openUnknownSourcesPermission,
              onCompleteReadyInstall = vm::completeReadyInstall,
              onDismissUpdateSheet = vm::dismissUpdateSheet,
              onSaveGithubRepo = vm::saveGithubRepoSlug,
              onRefreshPermissions = vm::refreshDeviceStatus,
              onReopenSetupWizard = vm::reopenOnboarding,
            )
        }
      }
    }
  }

  if (showNotifDialog) {
    NotificationsDialog(
      enabled = permissions.notificationAccessEnabled,
      notifications = capturedNotifications,
      onOpenSettings = {
        showNotifDialog = false
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
      },
      onReadAloud = {
        val text =
          if (capturedNotifications.isEmpty()) "No unread notifications captured yet."
          else capturedNotifications.take(5).joinToString(". ") { "${it.appLabel}: ${it.title}, ${it.text}" }
        vm.speakText(text)
      },
      onSummarizeWithAi = {
        showNotifDialog = false
        vm.submitCommandOrChat("Summarize my recent notifications")
        currentDest = AppDestination.CHAT
      },
      onClear = vm::clearCapturedNotifications,
      onDismiss = { showNotifDialog = false },
    )
  }
}

@Composable
private fun NotificationsDialog(
  enabled: Boolean,
  notifications: List<CapturedNotification>,
  onOpenSettings: () -> Unit,
  onReadAloud: () -> Unit,
  onSummarizeWithAi: () -> Unit,
  onClear: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianSurface,
    title = { Text("Live Notifications", color = Color.White) },
    text = {
      Column(
        modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (!enabled) {
          Text(
            text = "Enable Notification Access so AMY AI can read WhatsApp messages and incoming alerts aloud.",
            style = MaterialTheme.typography.bodySmall,
            color = AmberTrial,
          )
          Button(
            onClick = onOpenSettings,
            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Enable Notification Access")
          }
        } else if (notifications.isEmpty()) {
          Text(
            text = "Notification Listener is active. Incoming WhatsApp, call, and app alerts will appear here.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          notifications.take(10).forEach { n ->
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = ObsidianSurfaceElevated,
              border = BorderStroke(1.dp, ObsidianOutline),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(10.dp)) {
                Text(n.appLabel, style = MaterialTheme.typography.labelSmall, color = SkyCyan)
                if (n.title.isNotBlank()) {
                  Text(n.title, style = MaterialTheme.typography.titleSmall, color = Color.White)
                }
                if (n.text.isNotBlank()) {
                  Text(n.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      if (enabled && notifications.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          TextButton(onClick = onReadAloud) { Text("Read", color = SkyCyan) }
          Button(onClick = onSummarizeWithAi, colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)) {
            Text("AI Summary")
          }
        }
      } else {
        TextButton(onClick = onDismiss) { Text("Close", color = SkyCyan) }
      }
    },
    dismissButton = {
      if (enabled && notifications.isNotEmpty()) {
        TextButton(onClick = onClear) { Text("Clear", color = CrimsonAlert) }
      }
    },
  )
}

@Composable
private fun AmAiBottomNavBar(
  currentDest: AppDestination,
  isListening: Boolean,
  onSelectDest: (AppDestination) -> Unit,
  onMicTap: () -> Unit,
) {
  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(ObsidianBg)
        .navigationBarsPadding(),
    contentAlignment = Alignment.BottomCenter,
  ) {
    Surface(
      color = ObsidianSurface,
      border = BorderStroke(1.dp, ObsidianOutline),
      modifier = Modifier.fillMaxWidth().height(68.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceAround,
      ) {
        BottomTabButton(Icons.Filled.Home, "Home", currentDest == AppDestination.HOME, "nav_home") {
          onSelectDest(AppDestination.HOME)
        }
        BottomTabButton(Icons.Filled.CenterFocusStrong, "Scan", currentDest == AppDestination.SCAN, "nav_scan") {
          onSelectDest(AppDestination.SCAN)
        }
        Spacer(modifier = Modifier.width(64.dp))
        BottomTabButton(Icons.Filled.Psychology, "Memories", currentDest == AppDestination.MEMORIES, "nav_memories") {
          onSelectDest(AppDestination.MEMORIES)
        }
        BottomTabButton(Icons.Filled.ChatBubbleOutline, "Chat", currentDest == AppDestination.CHAT, "nav_chat") {
          onSelectDest(AppDestination.CHAT)
        }
      }
    }

    Surface(
      shape = CircleShape,
      color = if (isListening) CrimsonAlert else ElectricBlue,
      border = BorderStroke(3.dp, ObsidianBg),
      shadowElevation = 10.dp,
      modifier =
        Modifier
          .offset(y = (-14).dp)
          .size(64.dp)
          .clickable(onClick = onMicTap)
          .testTag("bottom_mic_fab"),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .fillMaxSize()
            .background(
              if (isListening) Brush.linearGradient(listOf(CrimsonAlert, NeonPurple))
              else Brush.linearGradient(listOf(SkyCyan, ElectricBlue)),
            ),
      ) {
        Icon(
          imageVector = if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
          contentDescription = if (isListening) "Stop listening" else "Tap to speak",
          tint = Color.White,
          modifier = Modifier.size(28.dp),
        )
      }
    }
  }
}

@Composable
private fun BottomTabButton(
  icon: ImageVector,
  label: String,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier =
      Modifier
        .clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 6.dp)
        .testTag(testTag),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = if (selected) SkyCyan else MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(22.dp),
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = label,
      fontSize = 11.sp,
      color = if (selected) SkyCyan else MaterialTheme.colorScheme.onSurfaceVariant,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
    )
  }
}

@Composable
private fun DrawerSectionHeader(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    letterSpacing = 1.4.sp,
    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
  )
}

@Composable
private fun DrawerNavPill(
  icon: ImageVector,
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(22.dp),
    color = if (selected) ObsidianSurfaceElevated else ObsidianSurface,
    border = BorderStroke(1.dp, if (selected) ElectricBlue else Color.Transparent),
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (selected) SkyCyan else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(12.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        color = Color.White,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
      )
    }
  }
}
