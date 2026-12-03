package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SkyCyan
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun AmAiBrandBadge(
  modifier: Modifier = Modifier,
  size: Dp = 40.dp,
) {
  Surface(
    modifier = modifier.size(size),
    shape = RoundedCornerShape(12.dp),
    color = ObsidianSurface,
    border = BorderStroke(1.dp, ObsidianOutline),
  ) {
    Image(
      painter = painterResource(id = R.drawable.ic_amai_fg),
      contentDescription = "AMY AI emblem",
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
    )
  }
}

@Composable
fun AmAiOrbVisualizer(
  assistantName: String,
  isListening: Boolean,
  isSpeaking: Boolean,
  isThinking: Boolean,
  amplitude: Float,
  onOrbTap: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val transition = rememberInfiniteTransition(label = "orb_rotation")
  val rotationA by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
      label = "rot_a",
    )
  val rotationB by
    transition.animateFloat(
      initialValue = 360f,
      targetValue = 0f,
      animationSpec = infiniteRepeatable(tween(13000, easing = LinearEasing)),
      label = "rot_b",
    )
  val pulse by
    transition.animateFloat(
      initialValue = 0.88f,
      targetValue = 1.06f,
      animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
      label = "pulse",
    )
  val wavePhase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = (2 * PI).toFloat(),
      animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
      label = "wave",
    )

  val activeLevel =
    when {
      isListening -> amplitude.coerceIn(0.25f, 1f)
      isSpeaking -> 0.72f
      isThinking -> 0.55f
      else -> 0.22f
    }

  val statusCaption =
    when {
      isListening -> "LISTENING TO YOUR VOICE"
      isSpeaking -> "SPEAKING RESPONSE"
      isThinking -> "WORKING ON TASK"
      else -> "HOW CAN I HELP YOU?"
    }

  Box(
    modifier =
      modifier
        .size(292.dp)
        .clickable(onClick = onOrbTap),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val center = Offset(size.width / 2f, size.height / 2f)
      val outerRadius = size.minDimension * 0.44f * (if (isListening || isSpeaking) pulse else 1f)
      val innerRadius = outerRadius * 0.76f

      // Subtle atmospheric radial glow
      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                NeonCyan.copy(alpha = 0.14f + activeLevel * 0.14f),
                NeonPurple.copy(alpha = 0.08f),
                Color.Transparent,
              ),
            center = center,
            radius = size.minDimension * 0.5f,
          ),
        center = center,
        radius = size.minDimension * 0.5f,
      )

      // Faint concentric guide rings
      drawCircle(
        color = SkyCyan.copy(alpha = 0.16f),
        radius = outerRadius + 14.dp.toPx(),
        center = center,
        style = Stroke(width = 1.dp.toPx()),
      )
      drawCircle(
        color = NeonPurple.copy(alpha = 0.18f),
        radius = innerRadius,
        center = center,
        style = Stroke(width = 1.dp.toPx()),
      )

      // Cardinal crosshair ticks
      val tickLen = 6.dp.toPx()
      val tickDist = outerRadius + 14.dp.toPx()
      listOf(
        Offset(center.x, center.y - tickDist),
        Offset(center.x, center.y + tickDist),
        Offset(center.x - tickDist, center.y),
        Offset(center.x + tickDist, center.y),
      ).forEach { pt ->
        drawLine(
          color = SkyCyan.copy(alpha = 0.4f),
          start = Offset(pt.x - tickLen, pt.y),
          end = Offset(pt.x + tickLen, pt.y),
          strokeWidth = 1.2.dp.toPx(),
        )
        drawLine(
          color = SkyCyan.copy(alpha = 0.4f),
          start = Offset(pt.x, pt.y - tickLen),
          end = Offset(pt.x, pt.y + tickLen),
          strokeWidth = 1.2.dp.toPx(),
        )
      }

      // Glowing outer cyan arc
      val outerTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
      val outerArcSize = Size(outerRadius * 2, outerRadius * 2)
      drawArc(
        brush = Brush.sweepGradient(listOf(NeonCyan, ElectricBlue, NeonPurple, NeonCyan)),
        startAngle = rotationA,
        sweepAngle = 115f,
        useCenter = false,
        topLeft = outerTopLeft,
        size = outerArcSize,
        style = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round),
      )
      drawArc(
        brush = Brush.sweepGradient(listOf(NeonPurple, NeonCyan, ElectricBlue, NeonPurple)),
        startAngle = rotationA + 180f,
        sweepAngle = 105f,
        useCenter = false,
        topLeft = outerTopLeft,
        size = outerArcSize,
        style = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round),
      )

      // Secondary counter-rotating orbital arc
      val midRadius = outerRadius * 0.89f
      drawArc(
        color = SkyCyan.copy(alpha = 0.35f),
        startAngle = rotationB,
        sweepAngle = 80f,
        useCenter = false,
        topLeft = Offset(center.x - midRadius, center.y - midRadius),
        size = Size(midRadius * 2, midRadius * 2),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
      )
    }

    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 24.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.width(18.dp).height(1.dp).background(Color.White.copy(alpha = 0.25f)))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "AI ASSISTANT",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          letterSpacing = 2.sp,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.width(18.dp).height(1.dp).background(Color.White.copy(alpha = 0.25f)))
      }

      Spacer(modifier = Modifier.height(6.dp))

      Text(
        text = assistantName,
        style =
          TextStyle(
            fontSize = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            brush = Brush.horizontalGradient(listOf(NeonCyan, SkyCyan, NeonPurple)),
          ),
      )

      Spacer(modifier = Modifier.height(10.dp))

      // Live audio waveform bars
      Canvas(modifier = Modifier.width(148.dp).height(28.dp)) {
        val barCount = 21
        val gap = 3.dp.toPx()
        val barWidth = (size.width - gap * (barCount - 1)) / barCount
        val centerIdx = barCount / 2f
        for (i in 0 until barCount) {
          val distFromCenter = 1f - (abs(i - centerIdx) / centerIdx)
          val harmonic = 0.55f + 0.45f * sin(wavePhase + i * 0.55f)
          val heightFactor = (0.18f + distFromCenter * activeLevel * harmonic).coerceIn(0.15f, 1f)
          val barHeight = size.height * heightFactor
          val x = i * (barWidth + gap)
          val y = (size.height - barHeight) / 2f
          drawRoundRect(
            brush = Brush.verticalGradient(listOf(NeonCyan, ElectricBlue, NeonPurple)),
            topLeft = Offset(x, y),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = statusCaption,
        style = MaterialTheme.typography.labelSmall,
        color = SkyCyan.copy(alpha = 0.85f),
        letterSpacing = 1.3.sp,
      )
    }
  }
}
