package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "ApkInstallReceiver"

sealed interface ApkInstallEvent {
  data object Idle : ApkInstallEvent

  data class PendingUserConfirmation(val confirmIntent: Intent? = null) : ApkInstallEvent

  data object ConfirmationLaunched : ApkInstallEvent

  data object Succeeded : ApkInstallEvent

  data class Failed(
    val status: Int,
    val message: String,
    val isSignatureConflict: Boolean = false,
  ) : ApkInstallEvent
}

class ApkInstallReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

    when (status) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        val confirmIntent =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
          } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
          }
        if (confirmIntent != null) {
          confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          _installEvents.value = ApkInstallEvent.PendingUserConfirmation(confirmIntent)
        } else {
          _installEvents.value =
            ApkInstallEvent.Failed(
              status,
              "Android installer confirmation intent was missing.",
            )
        }
      }
      PackageInstaller.STATUS_SUCCESS -> {
        Log.i(TAG, "APK update installed successfully")
        _installEvents.value = ApkInstallEvent.Succeeded
      }
      PackageInstaller.STATUS_FAILURE_ABORTED -> {
        _installEvents.value = ApkInstallEvent.Failed(status, "Installation cancelled.")
      }
      else -> {
        val signatureConflict =
          status == PackageInstaller.STATUS_FAILURE_CONFLICT ||
            message.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true) ||
            message.contains("signatures do not match", ignoreCase = true)
        val detail =
          when {
            signatureConflict ->
              "Installed build has an older temporary signature. Uninstall the old app first, then install this new build from GitHub once — all future updates will install directly inside AMY AI."
            message.isNotBlank() -> message
            status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
              "This APK is incompatible with your device."
            status == PackageInstaller.STATUS_FAILURE_STORAGE ->
              "Insufficient storage space to install update."
            else -> "Package installation failed (code $status)."
          }
        Log.w(TAG, "APK installation error ($status): $detail")
        _installEvents.value = ApkInstallEvent.Failed(status, detail, isSignatureConflict = signatureConflict)
      }
    }
  }

  companion object {
    private val _installEvents = MutableStateFlow<ApkInstallEvent>(ApkInstallEvent.Idle)
    val installEvents: StateFlow<ApkInstallEvent> = _installEvents.asStateFlow()

    fun acknowledgePendingConfirmation() {
      if (_installEvents.value is ApkInstallEvent.PendingUserConfirmation) {
        _installEvents.value = ApkInstallEvent.ConfirmationLaunched
      }
    }

    fun reset() {
      _installEvents.value = ApkInstallEvent.Idle
    }
  }
}
