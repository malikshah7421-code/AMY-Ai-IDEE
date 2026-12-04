package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "AmAccessibilityService"

data class UiNodeSnapshot(
  val index: Int,
  val className: String,
  val roleTag: String,
  val text: String,
  val contentDescription: String,
  val hintText: String,
  val viewIdResourceName: String,
  val bounds: Rect,
  val clickable: Boolean,
  val editable: Boolean,
  val scrollable: Boolean,
  val checked: Boolean?,
)

data class ScreenSnapshot(
  val packageName: String,
  val nodes: List<UiNodeSnapshot>,
  val isProtected: Boolean = false,
) {
  fun toPromptText(): String {
    if (isProtected) {
      return "PROTECTED SCREEN (lock screen, password field, or biometric/secure window active)."
    }
    if (nodes.isEmpty()) {
      return "Active package: $packageName. No readable accessibility UI nodes found (screen may contain graphics, video, or web canvas — inspect screenshot if available)."
    }
    val sb = StringBuilder("Active package: $packageName\n")
    for (n in nodes) {
      val label =
        buildString {
          if (n.text.isNotBlank()) append(n.text)
          if (n.hintText.isNotBlank() && n.hintText != n.text) {
            if (isNotEmpty()) append(" | ")
            append("hint: ${n.hintText}")
          }
          if (n.contentDescription.isNotBlank() && n.contentDescription != n.text && n.contentDescription != n.hintText) {
            if (isNotEmpty()) append(" | ")
            append("desc: ${n.contentDescription}")
          }
          if (isEmpty() && n.viewIdResourceName.isNotBlank()) {
            append(n.viewIdResourceName.substringAfterLast('/'))
          }
        }.trim()
      val stateNote =
        when (n.checked) {
          true -> " (checked)"
          false -> " (unchecked)"
          null -> ""
        }
      sb.append("[#${n.index}] ${n.roleTag} $label$stateNote @(${n.bounds.centerX()},${n.bounds.centerY()})\n")
    }
    return sb.toString().trim()
  }
}

class AmAccessibilityService : AccessibilityService() {
  @Volatile private var lastSnapshotNodes: List<UiNodeSnapshot> = emptyList()

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
    _isConnected.value = true
    Log.d(TAG, "AMY AI Accessibility Service connected")
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null) return
    val pkg = event.packageName?.toString()
    if (!pkg.isNullOrBlank()) {
      _activePackage.value = pkg
    }
  }

  override fun onInterrupt() {
    Log.w(TAG, "AMY AI Accessibility Service interrupted")
  }

  override fun onDestroy() {
    if (instance === this) instance = null
    _isConnected.value = false
    super.onDestroy()
  }

  fun currentForegroundPackage(): String {
    val activeRootPkg = rootInActiveWindow?.packageName?.toString()?.trim().orEmpty()
    if (activeRootPkg.isNotEmpty()) return activeRootPkg
    val appWindowPkg =
      windows
        ?.firstOrNull { w ->
          w.type == AccessibilityWindowInfo.TYPE_APPLICATION && w.root != null
        }
        ?.root
        ?.packageName
        ?.toString()
        ?.trim()
        .orEmpty()
    return appWindowPkg.ifBlank { _activePackage.value }
  }

  private fun collectInteractiveRoots(): List<AccessibilityNodeInfo> {
    val roots = mutableListOf<AccessibilityNodeInfo>()
    val seenIds = mutableSetOf<Int>()

    rootInActiveWindow?.let { activeRoot ->
      roots.add(activeRoot)
      seenIds.add(activeRoot.windowId)
    }

    val allWindows =
      try {
        windows.orEmpty()
      } catch (_: Exception) {
        emptyList()
      }
    for (win in allWindows) {
      if (win.id in seenIds) continue
      val isAppOrDialog =
        win.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
          win.type == AccessibilityWindowInfo.TYPE_SYSTEM
      if (!isAppOrDialog) continue
      val winRoot = win.root ?: continue
      val winPkg = winRoot.packageName?.toString().orEmpty()
      if (win.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && winPkg == packageName) continue
      roots.add(winRoot)
      seenIds.add(win.id)
    }
    return roots
  }

  fun isProtectedScreen(): Boolean {
    val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    if (km?.isKeyguardLocked == true) return true
    val roots = collectInteractiveRoots()
    for (root in roots) {
      val pkg = root.packageName?.toString().orEmpty()
      if (pkg.contains("biometric", ignoreCase = true) || pkg.contains("keyguard", ignoreCase = true)) {
        return true
      }
      var hasFocusedPassword = false
      traverseNodesUntil(root) { node ->
        if (node.isPassword && (node.isFocused || node.isAccessibilityFocused)) {
          hasFocusedPassword = true
          true
        } else {
          false
        }
      }
      if (hasFocusedPassword) return true
    }
    return false
  }

  fun captureScreenSnapshot(maxNodes: Int = 110): ScreenSnapshot? {
    val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    if (km?.isKeyguardLocked == true) {
      return ScreenSnapshot(
        packageName = _activePackage.value.ifBlank { "com.android.systemui" },
        nodes = emptyList(),
        isProtected = true,
      )
    }

    val roots = collectInteractiveRoots()
    if (roots.isEmpty()) return null
    val pkg =
      roots.firstOrNull()?.packageName?.toString().orEmpty().ifBlank { _activePackage.value }
    var protectedScreen =
      pkg.contains("biometric", ignoreCase = true) || pkg.contains("keyguard", ignoreCase = true)
    val snapshots = mutableListOf<UiNodeSnapshot>()
    var idx = 0

    for (root in roots) {
      if (snapshots.size >= maxNodes) break
      traverseNodesUntil(root) { node ->
        if (snapshots.size >= maxNodes) return@traverseNodesUntil true
        if (!node.isVisibleToUser) return@traverseNodesUntil false
        if (node.isPassword && (node.isFocused || node.isAccessibilityFocused)) {
          protectedScreen = true
        }

        val text = node.text?.toString()?.trim().orEmpty().take(160)
        val desc = node.contentDescription?.toString()?.trim().orEmpty().take(160)
        val hint =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()?.trim().orEmpty().take(120)
          } else {
            ""
          }
        val viewId = node.viewIdResourceName?.trim().orEmpty()
        val isClickable = node.isClickable
        val isEditable = node.isEditable
        val isScrollable = node.isScrollable

        val hasReadableIdentity = text.isNotEmpty() || desc.isNotEmpty() || hint.isNotEmpty() || isEditable
        if (!hasReadableIdentity && !isClickable) return@traverseNodesUntil false

        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() <= 0 || bounds.height() <= 0) return@traverseNodesUntil false

        val classSimple = node.className?.toString()?.substringAfterLast('.').orEmpty()
        val roleTag =
          when {
            isEditable -> "[Input]"
            node.isCheckable -> "[Switch]"
            isClickable -> "[Btn]"
            isScrollable -> "[List]"
            else -> "[Text]"
          }
        val checkedState = if (node.isCheckable) node.isChecked else null

        snapshots.add(
          UiNodeSnapshot(
            index = idx++,
            className = classSimple,
            roleTag = roleTag,
            text = if (node.isPassword) "[Password Field]" else text,
            contentDescription = desc,
            hintText = hint,
            viewIdResourceName = viewId,
            bounds = bounds,
            clickable = isClickable,
            editable = isEditable,
            scrollable = isScrollable,
            checked = checkedState,
          ),
        )
        snapshots.size >= maxNodes
      }
    }

    lastSnapshotNodes = snapshots
    return ScreenSnapshot(
      packageName = pkg,
      nodes = snapshots,
      isProtected = protectedScreen,
    )
  }

  suspend fun captureScreenScreenshotBitmap(maxDimension: Int = 960): Bitmap? {
    if (isProtectedScreen()) return null
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null

    return withTimeoutOrNull(2_200L) {
      suspendCancellableCoroutine { cont ->
        try {
          takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
              override fun onSuccess(screenshot: ScreenshotResult) {
                var rawHwBitmap: Bitmap? = null
                var softBitmap: Bitmap? = null
                try {
                  val hwBuffer = screenshot.hardwareBuffer
                  rawHwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                  hwBuffer.close()
                  if (rawHwBitmap == null) {
                    if (cont.isActive) cont.resume(null)
                    return
                  }
                  softBitmap = rawHwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                  rawHwBitmap.recycle()
                  rawHwBitmap = null
                  if (softBitmap == null) {
                    if (cont.isActive) cont.resume(null)
                    return
                  }
                  val w = softBitmap.width
                  val h = softBitmap.height
                  val finalBitmap =
                    if (maxOf(w, h) > maxDimension) {
                      val scale = maxDimension.toFloat() / maxOf(w, h).toFloat()
                      val scaledW = (w * scale).toInt().coerceAtLeast(1)
                      val scaledH = (h * scale).toInt().coerceAtLeast(1)
                      val scaled = Bitmap.createScaledBitmap(softBitmap, scaledW, scaledH, true)
                      if (scaled !== softBitmap) softBitmap.recycle()
                      scaled
                    } else {
                      softBitmap
                    }
                  if (cont.isActive) cont.resume(finalBitmap) else finalBitmap.recycle()
                } catch (e: Throwable) {
                  Log.w(TAG, "Screenshot processing failed: ${e.message}")
                  rawHwBitmap?.recycle()
                  softBitmap?.recycle()
                  if (cont.isActive) cont.resume(null)
                }
              }

              override fun onFailure(errorCode: Int) {
                Log.w(TAG, "Accessibility takeScreenshot failed with code $errorCode")
                if (cont.isActive) cont.resume(null)
              }
            },
          )
        } catch (t: Throwable) {
          Log.w(TAG, "takeScreenshot exception: ${t.message}")
          if (cont.isActive) cont.resume(null)
        }
      }
    }
  }

  fun readActiveScreenText(maxNodes: Int = 140): String {
    val snapshot = captureScreenSnapshot(maxNodes) ?: return ""
    return snapshot.toPromptText()
  }

  fun tapNodeByIndex(index: Int): Boolean {
    val targetSnap = lastSnapshotNodes.firstOrNull { it.index == index } ?: return false
    val roots = collectInteractiveRoots()
    for (root in roots) {
      var clicked = false
      traverseNodesUntil(root) { node ->
        if (!node.isVisibleToUser) return@traverseNodesUntil false
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect == targetSnap.bounds) {
          var clickableNode: AccessibilityNodeInfo? = node
          while (clickableNode != null && !clickableNode.isClickable) {
            clickableNode = clickableNode.parent
          }
          val actionNode = clickableNode ?: node
          if (actionNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            clicked = true
            return@traverseNodesUntil true
          }
        }
        false
      }
      if (clicked) return true
    }
    return performTapGesture(targetSnap.bounds.centerX().toFloat(), targetSnap.bounds.centerY().toFloat())
  }

  fun tapByText(targetLabel: String): Boolean = tapByTextOrDesc(targetLabel, occurrenceIndex = 0)

  fun tapByTextOrDesc(query: String, occurrenceIndex: Int = 0): Boolean {
    val cleanTarget = query.trim().lowercase()
    if (cleanTarget.isEmpty()) return false
    val roots = collectInteractiveRoots()
    if (roots.isEmpty()) return false
    val exactMatches = mutableListOf<AccessibilityNodeInfo>()
    val prefixMatches = mutableListOf<AccessibilityNodeInfo>()
    val partialMatches = mutableListOf<AccessibilityNodeInfo>()

    for (root in roots) {
      traverseNodes(root) { node ->
        if (!node.isVisibleToUser) return@traverseNodes
        val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        val hint =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()?.trim()?.lowercase().orEmpty()
          } else {
            ""
          }
        val viewId = node.viewIdResourceName?.substringAfterLast('/')?.trim()?.lowercase().orEmpty()
        when {
          text == cleanTarget || desc == cleanTarget || hint == cleanTarget -> exactMatches.add(node)
          text.startsWith(cleanTarget) || desc.startsWith(cleanTarget) || hint.startsWith(cleanTarget) ->
            prefixMatches.add(node)
          text.contains(cleanTarget) || desc.contains(cleanTarget) || hint.contains(cleanTarget) || viewId.contains(cleanTarget) ->
            partialMatches.add(node)
        }
      }
    }

    val candidates =
      when {
        exactMatches.isNotEmpty() -> exactMatches
        prefixMatches.isNotEmpty() -> prefixMatches
        else -> partialMatches
      }
    if (candidates.isEmpty()) return false
    // Prefer candidates that are clickable or have a clickable ancestor
    val orderedCandidates =
      candidates.sortedByDescending { node ->
        var p: AccessibilityNodeInfo? = node
        var depth = 0
        var clickable = false
        while (p != null && depth < 4) {
          if (p.isClickable) {
            clickable = true
            break
          }
          p = p.parent
          depth++
        }
        if (clickable) 1 else 0
      }
    val safeIndex = occurrenceIndex.coerceIn(0, orderedCandidates.lastIndex)
    val chosen = orderedCandidates[safeIndex]

    var clickableNode: AccessibilityNodeInfo? = chosen
    while (clickableNode != null && !clickableNode.isClickable) {
      clickableNode = clickableNode.parent
    }
    val target = clickableNode ?: chosen
    if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
      return true
    }
    val rect = Rect()
    chosen.getBoundsInScreen(rect)
    return if (!rect.isEmpty) {
      performTapGesture(rect.centerX().toFloat(), rect.centerY().toFloat())
    } else {
      false
    }
  }

  fun typeIntoActiveField(textToType: String, autoTapSend: Boolean = false): Boolean {
    return typeIntoField(text = textToType, fieldHint = "", submitSearch = autoTapSend)
  }

  fun typeIntoField(
    text: String,
    fieldHint: String = "",
    submitSearch: Boolean = false,
  ): Boolean {
    val roots = collectInteractiveRoots()
    if (roots.isEmpty()) return false
    val cleanHint = fieldHint.trim().lowercase()

    var targetNode: AccessibilityNodeInfo? = null
    if (cleanHint.isNotEmpty()) {
      for (root in roots) {
        if (targetNode != null) break
        traverseNodesUntil(root) { node ->
          if (node.isEditable && node.isVisibleToUser) {
            val nodeText = node.text?.toString()?.lowercase().orEmpty()
            val nodeDesc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val hintText =
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.lowercase().orEmpty()
              } else {
                ""
              }
            val viewId = node.viewIdResourceName?.lowercase().orEmpty()
            if (
              nodeText.contains(cleanHint) ||
                nodeDesc.contains(cleanHint) ||
                hintText.contains(cleanHint) ||
                viewId.contains(cleanHint)
            ) {
              targetNode = node
              return@traverseNodesUntil true
            }
          }
          false
        }
      }
    }

    if (targetNode == null) {
      for (root in roots) {
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && focused.isVisibleToUser) {
          targetNode = focused
          break
        }
      }
    }

    if (targetNode == null) {
      for (root in roots) {
        if (targetNode != null) break
        traverseNodesUntil(root) { node ->
          if (node.isEditable && node.isVisibleToUser) {
            targetNode = node
            true
          } else {
            false
          }
        }
      }
    }

    val editable = targetNode ?: return false
    if (editable.isPassword) return false

    editable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    editable.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    val args =
      Bundle().apply {
        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
      }
    var typed = editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    if (!typed && text.isNotEmpty()) {
      val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
      if (cm != null) {
        val prevClip = cm.primaryClip
        cm.setPrimaryClip(ClipData.newPlainText("AMY AI Input", text))
        typed = editable.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        if (prevClip != null) {
          cm.setPrimaryClip(prevClip)
        }
      }
    }
    if (typed && submitSearch) {
      var submitted = false
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        submitted = editable.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
      }
      if (!submitted) {
        submitted =
          tapFirstMatchingAny(
            listOf("send", "بھیجیں", "search", "go", "submit", "done", "next"),
          )
      }
      return submitted || typed
    }
    return typed
  }

  private fun tapFirstMatchingAny(cleanTargets: List<String>): Boolean {
    if (cleanTargets.isEmpty()) return false
    val roots = collectInteractiveRoots()
    if (roots.isEmpty()) return false
    val exactMatches = mutableListOf<AccessibilityNodeInfo>()
    val prefixMatches = mutableListOf<AccessibilityNodeInfo>()
    val partialMatches = mutableListOf<AccessibilityNodeInfo>()

    for (root in roots) {
      traverseNodes(root) { node ->
        if (!node.isVisibleToUser || node.isEditable) return@traverseNodes
        val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        val hint =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()?.trim()?.lowercase().orEmpty()
          } else {
            ""
          }
        val viewId = node.viewIdResourceName?.substringAfterLast('/')?.trim()?.lowercase().orEmpty()
        for (target in cleanTargets) {
          when {
            text == target || desc == target || hint == target -> {
              exactMatches.add(node)
              return@traverseNodes
            }
            text.startsWith(target) || desc.startsWith(target) || hint.startsWith(target) -> {
              prefixMatches.add(node)
              return@traverseNodes
            }
            text.contains(target) || desc.contains(target) || hint.contains(target) || viewId.contains(target) -> {
              partialMatches.add(node)
              return@traverseNodes
            }
          }
        }
      }
    }

    val candidates =
      when {
        exactMatches.isNotEmpty() -> exactMatches
        prefixMatches.isNotEmpty() -> prefixMatches
        else -> partialMatches
      }
    if (candidates.isEmpty()) return false

    val chosen =
      candidates.firstOrNull { node ->
        var p: AccessibilityNodeInfo? = node
        var depth = 0
        while (p != null && depth < 4) {
          if (p.isClickable) return@firstOrNull true
          p = p.parent
          depth++
        }
        false
      } ?: candidates.first()

    var clickableNode: AccessibilityNodeInfo? = chosen
    while (clickableNode != null && !clickableNode.isClickable) {
      clickableNode = clickableNode.parent
    }
    val actionTarget = clickableNode ?: chosen
    if (actionTarget.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true

    val rect = Rect()
    chosen.getBoundsInScreen(rect)
    return if (!rect.isEmpty) {
      performTapGesture(rect.centerX().toFloat(), rect.centerY().toFloat())
    } else {
      false
    }
  }

  fun copyTextFromScreen(query: String = ""): String? {
    val roots = collectInteractiveRoots()
    val cleanQuery = query.trim().lowercase()
    var matchedText: String? = null
    for (root in roots) {
      if (matchedText != null) break
      traverseNodesUntil(root) { node ->
        if (!node.isVisibleToUser || node.isPassword) return@traverseNodesUntil false
        val txt = node.text?.toString()?.trim().orEmpty()
        if (txt.isEmpty()) return@traverseNodesUntil false
        if (cleanQuery.isEmpty() || txt.lowercase().contains(cleanQuery)) {
          matchedText = txt
          return@traverseNodesUntil true
        }
        false
      }
    }
    val copied = matchedText ?: return null
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    cm.setPrimaryClip(ClipData.newPlainText("AMY AI Copy", copied))
    return copied
  }

  fun pasteIntoActiveField(): Boolean {
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    val clipText =
      cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
    if (clipText.isEmpty()) return false
    for (root in collectInteractiveRoots()) {
      val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
      if (focused != null && focused.isEditable && !focused.isPassword) {
        if (focused.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return true
      }
    }
    return typeIntoField(clipText, submitSearch = false)
  }

  fun scrollScreen(forward: Boolean): Boolean = scrollScreenWithFallback(forward)

  fun scrollScreenWithFallback(forward: Boolean): Boolean {
    var scrolled = false
    for (root in collectInteractiveRoots()) {
      if (scrolled) break
      traverseNodesUntil(root) { node ->
        if (node.isScrollable && node.isVisibleToUser) {
          val action =
            if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
          if (node.performAction(action)) {
            scrolled = true
            return@traverseNodesUntil true
          }
        }
        false
      }
    }
    if (scrolled) return true

    val dm = resources.displayMetrics
    val x = dm.widthPixels / 2f
    val startY = if (forward) dm.heightPixels * 0.72f else dm.heightPixels * 0.28f
    val endY = if (forward) dm.heightPixels * 0.28f else dm.heightPixels * 0.72f
    return performSwipeGesture(x, startY, x, endY)
  }

  private fun performTapGesture(x: Float, y: Float): Boolean {
    if (x < 0f || y < 0f) return false
    val path = Path().apply { moveTo(x, y) }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 25L)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    return dispatchGesture(gesture, null, null)
  }

  private fun performSwipeGesture(startX: Float, startY: Float, endX: Float, endY: Float): Boolean {
    val path =
      Path().apply {
        moveTo(startX, startY)
        lineTo(endX, endY)
      }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 120L)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    return dispatchGesture(gesture, null, null)
  }

  fun performBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

  fun performHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

  fun performRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

  fun openNotificationShade(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

  private fun traverseNodes(root: AccessibilityNodeInfo, visitor: (AccessibilityNodeInfo) -> Unit) {
    traverseNodesUntil(root) { node ->
      visitor(node)
      false
    }
  }

  private fun traverseNodesUntil(
    root: AccessibilityNodeInfo,
    maxVisit: Int = 550,
    visitor: (AccessibilityNodeInfo) -> Boolean,
  ): Boolean {
    val queue = ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)
    var visited = 0
    while (queue.isNotEmpty() && visited < maxVisit) {
      val current = queue.removeFirst()
      visited++
      if (visitor(current)) return true
      for (i in 0 until current.childCount) {
        current.getChild(i)?.let { queue.add(it) }
      }
    }
    return false
  }

  companion object {
    @Volatile
    var instance: AmAccessibilityService? = null
      private set

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _activePackage = MutableStateFlow("")
    val activePackage: StateFlow<String> = _activePackage.asStateFlow()

    fun isEnabledInSettings(context: Context): Boolean {
      if (instance != null) return true
      return try {
        val enabledServices =
          Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
          ) ?: return false
        val expected = ComponentName(context, AmAccessibilityService::class.java).flattenToString()
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
          if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        false
      } catch (_: Exception) {
        false
      }
    }
  }
}
