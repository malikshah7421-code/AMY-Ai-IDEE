package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.auth.configureAppCheck
import com.example.service.AssistantForegroundService
import com.example.ui.AmAiApp
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.AMAITheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
  private var launchListeningCounter by mutableIntStateOf(0)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // REQUIRED: Configure App Check with launch intent before setContent, ViewModels, or Firebase ops.
    configureAppCheck(this, intent)

    if (intent?.getBooleanExtra(AssistantForegroundService.EXTRA_START_LISTENING, false) == true) {
      launchListeningCounter += 1
    }

    enableEdgeToEdge()
    setContent {
      AMAITheme(darkTheme = true) {
        AppNavigation(
          launchListeningSignal = launchListeningCounter,
          onConsumeLaunchSignal = { launchListeningCounter = 0 },
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    if (intent.getBooleanExtra(AssistantForegroundService.EXTRA_START_LISTENING, false)) {
      launchListeningCounter += 1
    }
  }
}

@Composable
fun AppNavigation(
  launchListeningSignal: Int,
  onConsumeLaunchSignal: () -> Unit,
) {
  var splashVisible by remember { mutableStateOf(true) }

  LaunchedEffect(Unit) {
    delay(900L)
    splashVisible = false
  }

  if (splashVisible) {
    SplashScreen()
  } else {
    AmAiApp(
      launchListeningSignal = launchListeningSignal,
      onConsumeLaunchSignal = onConsumeLaunchSignal,
    )
  }
}
