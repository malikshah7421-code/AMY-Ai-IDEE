package com.example.service

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "AssistantFgService"
private const val CHANNEL_ID = "amai_assistant_channel"
private const val NOTIFICATION_ID = 9401

enum class OrbBackgroundPhase {
  IDLE,
  LISTENING,
  SPEAKING,
  WORKING,
}

class AssistantForegroundService : Service() {
  private val mainHandler = Handler(Looper.getMainLooper())
  private var windowManager: WindowManager? = null
  private var overlayView: AmFloatingOrbView? = null
  private var currentStatusText: String = ""

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    activeServiceInstance = this
    createNotificationChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        removeOverlayBubble()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
      }
      ACTION_TOGGLE_LISTEN -> {
        startForegroundCompat()
        val cb = onToggleListenCallback
        if (cb != null) {
          mainHandler.post { cb.invoke() }
        } else {
          launchMainApp(startListening = true)
        }
        return START_STICKY
      }
      ACTION_UPDATE_STATUS -> {
        val status = intent.getStringExtra(EXTRA_STATUS_TEXT).orEmpty().trim()
        if (status.isNotEmpty()) {
          currentStatusText = status
        }
        overlayView?.setOrbPhase(_orbPhase.value)
        startForegroundCompat()
        return START_STICKY
      }
      ACTION_UPDATE_OVERLAY -> {
        val showOverlay = intent.getBooleanExtra(EXTRA_SHOW_OVERLAY, false)
        val status = intent.getStringExtra(EXTRA_STATUS_TEXT).orEmpty().trim()
        if (status.isNotEmpty()) currentStatusText = status
        startForegroundCompat()
        if (showOverlay) showOverlayBubble() else removeOverlayBubble()
        return START_STICKY
      }
      else -> {
        startForegroundCompat()
        val showOverlay = intent?.getBooleanExtra(EXTRA_SHOW_OVERLAY, false) ?: false
        if (showOverlay) showOverlayBubble() else removeOverlayBubble()
        return START_STICKY
      }
    }
  }

  override fun onDestroy() {
    if (activeServiceInstance === this) activeServiceInstance = null
    removeOverlayBubble()
    super.onDestroy()
  }

  private fun launchMainApp(startListening: Boolean) {
    val openCallback = onOpenAppCallback
    if (openCallback != null && !startListening) {
      mainHandler.post { openCallback.invoke() }
      return
    }
    val launch =
      Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (startListening) putExtra(EXTRA_START_LISTENING, true)
      }
    startActivity(launch)
  }

  private fun applyPhaseUpdate(phase: OrbBackgroundPhase, statusText: String) {
    if (statusText.isNotBlank()) {
      currentStatusText = statusText
    }
    overlayView?.setOrbPhase(phase)
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    nm?.notify(NOTIFICATION_ID, buildNotification())
  }

  private fun startForegroundCompat() {
    val notification = buildNotification()
    val hasMicPermission =
      androidx.core.content.ContextCompat.checkSelfPermission(
        this,
        android.Manifest.permission.RECORD_AUDIO,
      ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !hasMicPermission) {
      Log.w(TAG, "RECORD_AUDIO not granted; cannot start microphone foreground service on Android 14+.")
      stopSelf()
      return
    }

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicPermission) {
        startForeground(
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )
      } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startForeground(NOTIFICATION_ID, notification)
      } else {
        stopSelf()
      }
    } catch (e: Exception) {
      Log.w(TAG, "Foreground service start blocked (${e.javaClass.simpleName}): ${e.message}")
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        try {
          startForeground(NOTIFICATION_ID, notification)
        } catch (_: Exception) {
          stopSelf()
        }
      } else {
        stopSelf()
      }
    }
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.fg_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.fg_channel_desc)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(): Notification {
    val listenIntent =
      Intent(this, AssistantForegroundService::class.java).setAction(ACTION_TOGGLE_LISTEN)
    val listenPendingIntent =
      PendingIntent.getService(
        this,
        2,
        listenIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val openIntent =
      Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra(EXTRA_START_LISTENING, true)
      }
    val openPendingIntent =
      PendingIntent.getActivity(
        this,
        0,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent = Intent(this, AssistantForegroundService::class.java).setAction(ACTION_STOP)
    val stopPendingIntent =
      PendingIntent.getService(
        this,
        1,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val currentPhase = _orbPhase.value
    val listenLabel =
      if (currentPhase == OrbBackgroundPhase.LISTENING) {
        getString(R.string.fg_action_pause)
      } else {
        getString(R.string.fg_action_listen)
      }

    val defaultStatus =
      when (currentPhase) {
        OrbBackgroundPhase.LISTENING -> "Listening in background…"
        OrbBackgroundPhase.SPEAKING -> "AMY AI is speaking…"
        OrbBackgroundPhase.WORKING -> "Running your task…"
        OrbBackgroundPhase.IDLE -> getString(R.string.fg_notification_text)
      }

    val contentText = currentStatusText.ifBlank { defaultStatus }
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_tile_amai)
      .setContentTitle(getString(R.string.fg_notification_title))
      .setContentText(contentText)
      .setOngoing(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setContentIntent(listenPendingIntent)
      .addAction(0, listenLabel, listenPendingIntent)
      .addAction(0, getString(R.string.fg_action_open), openPendingIntent)
      .addAction(0, getString(R.string.fg_action_stop), stopPendingIntent)
      .build()
  }

  private fun showOverlayBubble() {
    if (overlayView != null || !Settings.canDrawOverlays(this)) return
    try {
      val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
      windowManager = wm
      val density = resources.displayMetrics.density
      val sizePx = (70 * density).toInt()
      val screenWidth = resources.displayMetrics.widthPixels

      val bubble = AmFloatingOrbView(this).apply { setOrbPhase(_orbPhase.value) }

      val layoutType =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
          @Suppress("DEPRECATION")
          WindowManager.LayoutParams.TYPE_PHONE
        }

      val params =
        WindowManager.LayoutParams(
          sizePx,
          sizePx,
          layoutType,
          WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
          PixelFormat.TRANSLUCENT,
        ).apply {
          gravity = Gravity.TOP or Gravity.START
          x = (14 * density).toInt()
          y = (220 * density).toInt()
        }

      var initialX = 0
      var initialY = 0
      var initialTouchX = 0f
      var initialTouchY = 0f
      var moved = false
      var longPressTriggered = false
      var longPressRunnable: Runnable? = null

      bubble.setOnTouchListener { v, event ->
        when (event.action) {
          MotionEvent.ACTION_DOWN -> {
            initialX = params.x
            initialY = params.y
            initialTouchX = event.rawX
            initialTouchY = event.rawY
            moved = false
            longPressTriggered = false
            val lpTask =
              Runnable {
                if (!moved) {
                  longPressTriggered = true
                  v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                  launchMainApp(startListening = false)
                }
              }
            longPressRunnable = lpTask
            mainHandler.postDelayed(lpTask, 520L)
            true
          }
          MotionEvent.ACTION_MOVE -> {
            val dx = (event.rawX - initialTouchX).toInt()
            val dy = (event.rawY - initialTouchY).toInt()
            if (abs(dx) > 10 || abs(dy) > 10) {
              moved = true
              longPressRunnable?.let { mainHandler.removeCallbacks(it) }
              longPressRunnable = null
            }
            params.x = initialX + dx
            params.y = initialY + dy
            wm.updateViewLayout(v, params)
            true
          }
          MotionEvent.ACTION_UP -> {
            longPressRunnable?.let { mainHandler.removeCallbacks(it) }
            longPressRunnable = null
            if (!moved && !longPressTriggered) {
              v.performClick()
              v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
              val toggle = onToggleListenCallback
              if (toggle != null) {
                // Single tap toggles background voice conversation directly over the current app!
                mainHandler.post { toggle.invoke() }
              } else {
                launchMainApp(startListening = true)
              }
            } else if (moved) {
              val margin = (10 * density).toInt()
              val targetX =
                if (params.x + sizePx / 2 < screenWidth / 2) margin else (screenWidth - sizePx - margin)
              ValueAnimator.ofInt(params.x, targetX).apply {
                duration = 220L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                  if (overlayView != null) {
                    params.x = anim.animatedValue as Int
                    try {
                      wm.updateViewLayout(v, params)
                    } catch (_: Exception) {
                    }
                  }
                }
                start()
              }
            }
            true
          }
          MotionEvent.ACTION_CANCEL -> {
            longPressRunnable?.let { mainHandler.removeCallbacks(it) }
            longPressRunnable = null
            false
          }
          else -> false
        }
      }

      wm.addView(bubble, params)
      overlayView = bubble
    } catch (e: Exception) {
      Log.e(TAG, "Failed to attach floating overlay orb", e)
    }
  }

  private fun removeOverlayBubble() {
    val view = overlayView ?: return
    try {
      view.stopAnimations()
      windowManager?.removeView(view)
    } catch (_: Exception) {
    } finally {
      overlayView = null
    }
  }

  private class AmFloatingOrbView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private var phase = 0f
    private var currentOrbPhase = OrbBackgroundPhase.IDLE
    private var orbitAnimator: ValueAnimator? = null

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val coreRimPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        color = Color.argb(140, 56, 189, 248)
      }
    private val outerArcPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 3.2f * density
      }
    private val innerArcPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.6f * density
        color = Color.argb(185, 168, 85, 247)
      }
    private val highlightPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.4f * density
        color = Color.argb(95, 224, 242, 254)
      }
    private val textPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        letterSpacing = 0.06f
      }
    private val barPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
      }
    private val beaconGlowPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 16, 185, 129)
        maskFilter = BlurMaskFilter(3f * density, BlurMaskFilter.Blur.NORMAL)
      }
    private val beaconCorePaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#34D399")
      }
    private val arcRect = RectF()
    private val innerRect = RectF()
    private val barRect = RectF()

    init {
      setLayerType(LAYER_TYPE_SOFTWARE, null)
      orbitAnimator =
        ValueAnimator.ofFloat(0f, 360f).apply {
          duration = 3600L
          repeatCount = ValueAnimator.INFINITE
          interpolator = LinearInterpolator()
          addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
          }
          start()
        }
    }

    fun setOrbPhase(orbPhase: OrbBackgroundPhase) {
      if (currentOrbPhase == orbPhase) return
      currentOrbPhase = orbPhase
      when (orbPhase) {
        OrbBackgroundPhase.LISTENING -> {
          beaconCorePaint.color = Color.parseColor("#10B981")
          beaconGlowPaint.color = Color.argb(200, 16, 185, 129)
          coreRimPaint.color = Color.argb(190, 52, 211, 153)
          orbitAnimator?.duration = 2200L
        }
        OrbBackgroundPhase.SPEAKING -> {
          beaconCorePaint.color = Color.parseColor("#C084FC")
          beaconGlowPaint.color = Color.argb(200, 168, 85, 247)
          coreRimPaint.color = Color.argb(190, 192, 132, 252)
          orbitAnimator?.duration = 2600L
        }
        OrbBackgroundPhase.WORKING -> {
          beaconCorePaint.color = Color.parseColor("#F59E0B")
          beaconGlowPaint.color = Color.argb(200, 245, 158, 11)
          coreRimPaint.color = Color.argb(190, 59, 130, 246)
          orbitAnimator?.duration = 1500L
        }
        OrbBackgroundPhase.IDLE -> {
          beaconCorePaint.color = Color.parseColor("#34D399")
          beaconGlowPaint.color = Color.argb(150, 16, 185, 129)
          coreRimPaint.color = Color.argb(120, 56, 189, 248)
          orbitAnimator?.duration = 4200L
        }
      }
      invalidate()
    }

    override fun onDetachedFromWindow() {
      stopAnimations()
      super.onDetachedFromWindow()
    }

    fun stopAnimations() {
      orbitAnimator?.cancel()
      orbitAnimator = null
    }

    override fun onDraw(canvas: Canvas) {
      super.onDraw(canvas)
      val w = width.toFloat()
      val h = height.toFloat()
      if (w <= 0f || h <= 0f) return

      val cx = w / 2f
      val cy = h / 2f
      val maxR = minOf(w, h) * 0.48f
      val coreR = maxR * 0.72f
      val ringR = maxR * 0.85f
      val innerRingR = maxR * 0.76f
      val pulse = 0.95f + 0.05f * sin((phase / 180f) * PI).toFloat()

      val auraPrimary =
        when (currentOrbPhase) {
          OrbBackgroundPhase.LISTENING -> Color.argb(150, 16, 185, 129)
          OrbBackgroundPhase.SPEAKING -> Color.argb(150, 168, 85, 247)
          OrbBackgroundPhase.WORKING -> Color.argb(150, 245, 158, 11)
          OrbBackgroundPhase.IDLE -> Color.argb(115, 0, 240, 255)
        }
      val auraSecondary =
        when (currentOrbPhase) {
          OrbBackgroundPhase.LISTENING -> Color.argb(85, 0, 240, 255)
          OrbBackgroundPhase.SPEAKING -> Color.argb(85, 56, 189, 248)
          OrbBackgroundPhase.WORKING -> Color.argb(85, 59, 130, 246)
          OrbBackgroundPhase.IDLE -> Color.argb(70, 168, 85, 247)
        }

      glowPaint.shader =
        RadialGradient(
          cx,
          cy,
          maxR,
          intArrayOf(auraPrimary, auraSecondary, Color.TRANSPARENT),
          floatArrayOf(0.45f, 0.76f, 1f),
          Shader.TileMode.CLAMP,
        )
      canvas.drawCircle(cx, cy, maxR * pulse, glowPaint)

      corePaint.shader =
        LinearGradient(
          cx - coreR,
          cy - coreR,
          cx + coreR,
          cy + coreR,
          intArrayOf(Color.parseColor("#0B1426"), Color.parseColor("#131F3D"), Color.parseColor("#070B14")),
          null,
          Shader.TileMode.CLAMP,
        )
      canvas.drawCircle(cx, cy, coreR, corePaint)
      canvas.drawCircle(cx, cy, coreR, coreRimPaint)

      val hiR = coreR * 0.84f
      arcRect.set(cx - hiR, cy - hiR, cx + hiR, cy + hiR)
      canvas.drawArc(arcRect, 200f, 65f, false, highlightPaint)

      arcRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
      outerArcPaint.shader =
        SweepGradient(
          cx,
          cy,
          when (currentOrbPhase) {
            OrbBackgroundPhase.LISTENING ->
              intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#00F0FF"), Color.parseColor("#34D399"), Color.parseColor("#10B981"))
            OrbBackgroundPhase.SPEAKING ->
              intArrayOf(Color.parseColor("#C084FC"), Color.parseColor("#38BDF8"), Color.parseColor("#A855F7"), Color.parseColor("#C084FC"))
            OrbBackgroundPhase.WORKING ->
              intArrayOf(Color.parseColor("#F59E0B"), Color.parseColor("#3B82F6"), Color.parseColor("#00F0FF"), Color.parseColor("#F59E0B"))
            OrbBackgroundPhase.IDLE ->
              intArrayOf(Color.parseColor("#00F0FF"), Color.parseColor("#3B82F6"), Color.parseColor("#A855F7"), Color.parseColor("#00F0FF"))
          },
          null,
        )
      canvas.drawArc(arcRect, phase, 115f, false, outerArcPaint)
      canvas.drawArc(arcRect, phase + 180f, 110f, false, outerArcPaint)

      innerRect.set(cx - innerRingR, cy - innerRingR, cx + innerRingR, cy + innerRingR)
      canvas.drawArc(innerRect, 360f - phase * 1.3f, 80f, false, innerArcPaint)

      textPaint.textSize = coreR * 0.48f
      textPaint.shader =
        LinearGradient(
          cx - coreR * 0.50f,
          cy,
          cx + coreR * 0.50f,
          cy,
          intArrayOf(Color.parseColor("#00F0FF"), Color.WHITE, Color.parseColor("#C084FC")),
          null,
          Shader.TileMode.CLAMP,
        )
      val textY = cy + textPaint.textSize * 0.16f
      canvas.drawText("AMY", cx, textY, textPaint)

      val barW = 2.2f * density
      val barGap = 2.6f * density
      val barsWidth = 3 * barW + 2 * barGap
      val startX = cx - barsWidth / 2f
      val baseY = cy + coreR * 0.56f
      barPaint.shader =
        LinearGradient(
          startX,
          baseY - 6f * density,
          startX + barsWidth,
          baseY,
          Color.parseColor("#00F0FF"),
          Color.parseColor("#A855F7"),
          Shader.TileMode.CLAMP,
        )
      val barBoost = if (currentOrbPhase == OrbBackgroundPhase.IDLE) 0.7f else 1.25f
      for (i in 0 until 3) {
        val hFactor = 0.40f + 0.60f * abs(sin((phase * 2.5f * PI / 180.0) + i * 1.1)).toFloat()
        val barH = (5.5f * density * barBoost) * hFactor
        val bx = startX + i * (barW + barGap)
        barRect.set(bx, baseY - barH, bx + barW, baseY)
        canvas.drawRoundRect(barRect, barW / 2f, barW / 2f, barPaint)
      }

      val dotX = cx + ringR * 0.72f
      val dotY = cy - ringR * 0.72f
      canvas.drawCircle(dotX, dotY, 4.8f * density, beaconGlowPaint)
      canvas.drawCircle(dotX, dotY, 2.8f * density, beaconCorePaint)
    }
  }

  companion object {
    const val ACTION_START = "com.example.action.START_ASSISTANT_FG"
    const val ACTION_STOP = "com.example.action.STOP_ASSISTANT_FG"
    const val ACTION_TOGGLE_LISTEN = "com.example.action.TOGGLE_LISTEN_BG"
    const val ACTION_UPDATE_OVERLAY = "com.example.action.UPDATE_OVERLAY"
    const val ACTION_UPDATE_STATUS = "com.example.action.UPDATE_STATUS"
    const val EXTRA_SHOW_OVERLAY = "extra_show_overlay"
    const val EXTRA_START_LISTENING = "extra_start_listening"
    const val EXTRA_STATUS_TEXT = "extra_status_text"

    @Volatile private var activeServiceInstance: AssistantForegroundService? = null
    @Volatile private var onToggleListenCallback: (() -> Unit)? = null
    @Volatile private var onOpenAppCallback: (() -> Unit)? = null

    private val _orbPhase = MutableStateFlow(OrbBackgroundPhase.IDLE)
    val orbPhase: StateFlow<OrbBackgroundPhase> = _orbPhase.asStateFlow()

    fun registerInteractionCallbacks(
      onToggleListen: () -> Unit,
      onOpenApp: () -> Unit,
    ) {
      onToggleListenCallback = onToggleListen
      onOpenAppCallback = onOpenApp
    }

    fun unregisterInteractionCallbacks() {
      onToggleListenCallback = null
      onOpenAppCallback = null
    }

    fun updatePhase(
      context: Context,
      phase: OrbBackgroundPhase,
      statusText: String = "",
    ) {
      _orbPhase.value = phase
      val svc = activeServiceInstance
      if (svc != null) {
        svc.mainHandler.post { svc.applyPhaseUpdate(phase, statusText) }
      } else if (statusText.isNotBlank()) {
        runCatching {
          val intent =
            Intent(context, AssistantForegroundService::class.java).apply {
              action = ACTION_UPDATE_STATUS
              putExtra(EXTRA_STATUS_TEXT, statusText)
            }
          context.startService(intent)
        }
      }
    }

    fun syncService(
      context: Context,
      enabled: Boolean,
      showOverlay: Boolean,
      statusText: String = "",
    ) {
      try {
        if (!enabled) {
          context.stopService(Intent(context, AssistantForegroundService::class.java))
          return
        }
        val hasMic =
          androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO,
          ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !hasMic) {
          Log.w(TAG, "Skipping foreground service start until Microphone permission is granted.")
          return
        }
        val intent =
          Intent(context, AssistantForegroundService::class.java).apply {
            action = ACTION_UPDATE_OVERLAY
            putExtra(EXTRA_SHOW_OVERLAY, showOverlay)
            if (statusText.isNotBlank()) putExtra(EXTRA_STATUS_TEXT, statusText)
          }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          context.startForegroundService(intent)
        } else {
          context.startService(intent)
        }
      } catch (e: Exception) {
        Log.e(TAG, "Unable to sync foreground service", e)
      }
    }
  }
}
