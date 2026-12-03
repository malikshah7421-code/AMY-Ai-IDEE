package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SkyCyan

@Composable
fun ScanScreen(
  scanResult: String,
  scanLoading: Boolean,
  scanError: String?,
  onAnalyzeImage: (Bitmap, String) -> Unit,
  onListenResult: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var question by remember { mutableStateOf("") }

  val photoPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
      uri?.let {
        context.contentResolver.openInputStream(it)?.use { stream ->
          val decoded = BitmapFactory.decodeStream(stream)
          if (decoded != null) {
            selectedBitmap = scaleDownBitmap(decoded, 1280)
          }
        }
      }
    }

  val cameraPreviewLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp: Bitmap? ->
      if (bmp != null) {
        selectedBitmap = scaleDownBitmap(bmp, 1280)
      }
    }

  val cameraPermLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        cameraPreviewLauncher.launch(null)
      }
    }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(ObsidianBg)
        .verticalScroll(rememberScrollState())
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Text(
      text = "Visual Scan",
      style = MaterialTheme.typography.headlineSmall,
      color = Color.White,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = "Snap a photo or pick an image — AM AI analyzes scenes, documents, code, or products using Gemini Vision.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Button(
        onClick = {
          val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
              PackageManager.PERMISSION_GRANTED
          if (granted) cameraPreviewLauncher.launch(null)
          else cameraPermLauncher.launch(Manifest.permission.CAMERA)
        },
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
        modifier = Modifier.weight(1f).height(50.dp).testTag("scan_camera_button"),
      ) {
        Icon(Icons.Filled.CameraAlt, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Take Photo")
      }

      OutlinedButton(
        onClick = {
          photoPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
          )
        },
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.weight(1f).height(50.dp).testTag("scan_gallery_button"),
      ) {
        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = SkyCyan)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Pick Photo", color = Color.White)
      }
    }

    Surface(
      shape = RoundedCornerShape(20.dp),
      color = ObsidianSurface,
      border = BorderStroke(1.dp, ObsidianOutline),
      modifier = Modifier.fillMaxWidth().height(210.dp),
    ) {
      val bmp = selectedBitmap
      if (bmp != null) {
        Image(
          bitmap = bmp.asImageBitmap(),
          contentDescription = "Selected image for Visual Scan",
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)),
        )
      } else {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = Icons.Filled.CenterFocusStrong,
              contentDescription = null,
              tint = NeonCyan,
              modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = "No image selected yet",
              style = MaterialTheme.typography.titleSmall,
              color = Color.White,
            )
            Text(
              text = "Use Camera or Android Photo Picker above",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      listOf(
        "Summarize & explain this",
        "Extract all text",
        "Translate text to Urdu",
        "Solve or debug this",
      ).forEach { preset ->
        Surface(
          shape = RoundedCornerShape(50),
          color = ObsidianSurface,
          border = BorderStroke(1.dp, ObsidianOutline),
          modifier = Modifier.clickable { question = preset },
        ) {
          Text(
            text = preset,
            style = MaterialTheme.typography.labelMedium,
            color = SkyCyan,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
          )
        }
      }
    }

    OutlinedTextField(
      value = question,
      onValueChange = { question = it },
      placeholder = { Text("Ask something about this image…") },
      shape = RoundedCornerShape(16.dp),
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedBorderColor = NeonCyan,
          unfocusedBorderColor = ObsidianOutline,
          focusedTextColor = Color.White,
          unfocusedTextColor = Color.White,
        ),
      modifier = Modifier.fillMaxWidth().testTag("scan_question_input"),
    )

    Button(
      onClick = { selectedBitmap?.let { onAnalyzeImage(it, question) } },
      enabled = selectedBitmap != null && !scanLoading,
      shape = RoundedCornerShape(24.dp),
      colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
      modifier = Modifier.fillMaxWidth().height(52.dp).testTag("scan_analyze_button"),
    ) {
      if (scanLoading) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Analyzing…")
      } else {
        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Analyze with AM AI", fontWeight = FontWeight.Bold)
      }
    }

    if (!scanError.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = scanError,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.padding(14.dp),
        )
      }
    }

    if (scanResult.isNotBlank()) {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "VISUAL ANALYSIS",
              style = MaterialTheme.typography.labelSmall,
              color = SkyCyan,
              fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = { onListenResult(scanResult) }) {
              Icon(Icons.Filled.VolumeUp, contentDescription = "Read analysis aloud", tint = NeonCyan)
            }
          }
          Text(
            text = scanResult,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
          )
        }
      }
    }
  }
}

private fun scaleDownBitmap(bitmap: Bitmap, maxDim: Int): Bitmap {
  val width = bitmap.width
  val height = bitmap.height
  if (width <= maxDim && height <= maxDim) return bitmap
  val ratio = maxDim.toFloat() / maxOf(width, height).toFloat()
  val targetW = (width * ratio).toInt().coerceAtLeast(1)
  val targetH = (height * ratio).toInt().coerceAtLeast(1)
  return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
}
