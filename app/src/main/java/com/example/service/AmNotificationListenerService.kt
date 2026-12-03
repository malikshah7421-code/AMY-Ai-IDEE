package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "AmNotifListener"

data class CapturedNotification(
  val key: String,
  val packageName: String,
  val appLabel: String,
  val title: String,
  val text: String,
  val timestampMs: Long,
)

class AmNotificationListenerService : NotificationListenerService() {

  override fun onListenerConnected() {
    super.onListenerConnected()
    _isConnected.value = true
    try {
      val initial =
        activeNotifications
          ?.mapNotNull { mapSbn(it) }
          ?.sortedByDescending { it.timestampMs }
          ?.take(30)
          ?: emptyList()
      _notifications.value = initial
    } catch (e: Exception) {
      Log.w(TAG, "Initial notification fetch failed: ${e.message}")
    }
  }

  override fun onListenerDisconnected() {
    _isConnected.value = false
    super.onListenerDisconnected()
  }

  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    val item = sbn?.let { mapSbn(it) } ?: return
    if (item.packageName == packageName) return
    val current = _notifications.value.toMutableList()
    current.removeAll { it.key == item.key }
    current.add(0, item)
    _notifications.value = current.take(30)
  }

  override fun onNotificationRemoved(sbn: StatusBarNotification?) {
    val key = sbn?.key ?: return
    _notifications.value = _notifications.value.filterNot { it.key == key }
  }

  private fun mapSbn(sbn: StatusBarNotification): CapturedNotification? {
    val extras = sbn.notification?.extras ?: return null
    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
    val text =
      extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        ?: ""
    if (title.isBlank() && text.isBlank()) return null

    val appLabel =
      try {
        val pm = packageManager
        val ai = pm.getApplicationInfo(sbn.packageName, 0)
        pm.getApplicationLabel(ai).toString()
      } catch (_: Exception) {
        sbn.packageName.substringAfterLast('.')
      }

    return CapturedNotification(
      key = sbn.key,
      packageName = sbn.packageName,
      appLabel = appLabel,
      title = title,
      text = text,
      timestampMs = sbn.postTime,
    )
  }

  companion object {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _notifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
    val notifications: StateFlow<List<CapturedNotification>> = _notifications.asStateFlow()

    fun isEnabledInSettings(context: Context): Boolean {
      if (_isConnected.value) return true
      return try {
        val flat =
          Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?: return false
        val expected = ComponentName(context, AmNotificationListenerService::class.java).flattenToString()
        flat.split(':').any { it.equals(expected, ignoreCase = true) }
      } catch (_: Exception) {
        false
      }
    }

    fun clearCaptured() {
      _notifications.value = emptyList()
    }
  }
}
