package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SkyCyan

@Composable
fun SplashScreen(modifier: Modifier = Modifier) {
  val transition = rememberInfiniteTransition(label = "splash_rings")
  val rotation by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec = infiniteRepeatable(tween(6500, easing = LinearEasing)),
      label = "ring_rot",
    )

  Box(
    modifier = modifier.fillMaxSize().background(ObsidianBg).systemBarsPadding(),
    contentAlignment = Alignment.Center,
  ) {
    // Corner atmospheric diagonal glow bands matching screenshot 1
    Canvas(modifier = Modifier.fillMaxSize()) {
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(NeonCyan.copy(alpha = 0.14f), Color.Transparent),
            center = Offset(0f, 0f),
            radius = size.width * 0.7f,
          ),
        center = Offset(0f, 0f),
        radius = size.width * 0.7f,
      )
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(NeonPurple.copy(alpha = 0.14f), Color.Transparent),
            center = Offset(size.width, size.height),
            radius = size.width * 0.75f,
          ),
        center = Offset(size.width, size.height),
        radius = size.width * 0.75f,
      )
    }

    Box(
      modifier = Modifier.size(290.dp),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.45f
        drawCircle(
          color = SkyCyan.copy(alpha = 0.14f),
          radius = r,
          center = c,
          style = Stroke(width = 1.dp.toPx()),
        )
        drawArc(
          brush = Brush.sweepGradient(listOf(NeonCyan, ElectricBlue, NeonPurple, NeonCyan)),
          startAngle = rotation,
          sweepAngle = 110f,
          useCenter = false,
          topLeft = Offset(c.x - r, c.y - r),
          size = Size(r * 2, r * 2),
          style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
        )
        drawArc(
          brush = Brush.sweepGradient(listOf(NeonPurple, NeonCyan, ElectricBlue, NeonPurple)),
          startAngle = rotation + 180f,
          sweepAngle = 110f,
          useCenter = false,
          topLeft = Offset(c.x - r, c.y - r),
          size = Size(r * 2, r * 2),
          style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
        )
      }

      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 42.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.AutoAwesome,
          contentDescription = null,
          tint = NeonCyan,
          modifier = Modifier.size(32.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "AMY AI",
          style =
            TextStyle(
              fontSize = 40.sp,
              fontWeight = FontWeight.ExtraBold,
              brush = Brush.horizontalGradient(listOf(NeonCyan, SkyCyan, NeonPurple)),
            ),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(modifier = Modifier.width(16.dp).height(1.dp).background(Color.White.copy(alpha = 0.25f)))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Personal AI Agent",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Spacer(modifier = Modifier.width(8.dp))
          Box(modifier = Modifier.width(16.dp).height(1.dp).background(Color.White.copy(alpha = 0.25f)))
        }
        Spacer(modifier = Modifier.height(14.dp))
        LinearProgressIndicator(
          modifier = Modifier.fillMaxWidth(0.75f).height(6.dp).clip(RoundedCornerShape(50)),
          color = NeonCyan,
          trackColor = ObsidianSurfaceElevated,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
          text = "L o a d i n g",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          letterSpacing = 2.sp,
        )
      }
    }

    Text(
      text = "AMY AI · Personal Assistant",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
    )
  }
}
