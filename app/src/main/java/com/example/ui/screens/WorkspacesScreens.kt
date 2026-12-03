package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SkyCyan
import java.io.BufferedReader
import java.io.InputStreamReader

enum class WorkspaceMode(val title: String, val subtitle: String) {
  MARKETING("Marketing Studio", "Generate high-converting campaigns & hooks"),
  DOCUMENTS("Documents Vault", "Load text, CSV, Markdown, or code via Android file picker"),
  CODING("Website & Coding", "Generate HTML, JavaScript, Kotlin, or Python modules"),
  STUDY("Study & Whiteboard", "Step-by-step explanations, flashcards & quizzes"),
  MARKETS("Markets Brief", "AI-powered fundamental & macro briefs on any ticker"),
}

@Composable
fun WorkspaceHostScreen(
  mode: WorkspaceMode,
  output: String,
  loading: Boolean,
  error: String?,
  onGenerate: (String) -> Unit,
  onListenOutput: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var promptInput by remember(mode) { mutableStateOf("") }
  var channel by remember { mutableStateOf("Instagram / Reels") }
  var goal by remember { mutableStateOf("Sales & Conversions") }
  var languageTab by remember { mutableStateOf("Website (HTML)") }
  var docName by remember { mutableStateOf<String?>(null) }
  var docText by remember { mutableStateOf("") }

  val openDocLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      uri?.let {
        context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (cursor.moveToFirst() && idx >= 0) docName = cursor.getString(idx)
        }
        try {
          context.contentResolver.openInputStream(it)?.use { stream ->
            val reader = BufferedReader(InputStreamReader(stream))
            docText = reader.readText().take(24000)
          }
        } catch (_: Exception) {
          docText = ""
        }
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
    Row(verticalAlignment = Alignment.CenterVertically) {
      val icon =
        when (mode) {
          WorkspaceMode.MARKETING -> Icons.Filled.AutoAwesome
          WorkspaceMode.DOCUMENTS -> Icons.Filled.Description
          WorkspaceMode.CODING -> Icons.Filled.Code
          WorkspaceMode.STUDY -> Icons.Filled.MenuBook
          WorkspaceMode.MARKETS -> Icons.Filled.ShowChart
        }
      Icon(icon, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(26.dp))
      Spacer(modifier = Modifier.width(10.dp))
      Column {
        Text(mode.title, style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
        Text(mode.subtitle, style = MaterialTheme.typography.bodySmall, color = SkyCyan)
      }
    }

    when (mode) {
      WorkspaceMode.MARKETING -> {
        Text("CHANNEL TEMPLATE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf("Instagram / Reels", "LinkedIn Post", "X Thread", "WhatsApp Broadcast").forEach { item ->
            WorkspaceChip(label = item, selected = channel == item) { channel = item }
          }
        }
        Text("CAMPAIGN GOAL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf("Sales & Conversions", "Lead Generation", "Viral Reach", "Brand Awareness").forEach { item ->
            WorkspaceChip(label = item, selected = goal == item) { goal = item }
          }
        }
      }

      WorkspaceMode.CODING -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf("Website (HTML)", "JavaScript", "Kotlin", "Python").forEach { lang ->
            WorkspaceChip(label = lang, selected = languageTab == lang) { languageTab = lang }
          }
        }
      }

      WorkspaceMode.DOCUMENTS -> {
        Button(
          onClick = { openDocLauncher.launch(arrayOf("text/*", "application/json", "application/xml")) },
          shape = RoundedCornerShape(20.dp),
          colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
        ) {
          Icon(Icons.Filled.Add, contentDescription = null)
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (docName == null) "Import Document" else "Loaded: $docName")
        }
        if (docText.isNotBlank()) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = docText.take(600) + if (docText.length > 600) "\n…" else "",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(12.dp),
            )
          }
        }
      }

      WorkspaceMode.STUDY -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf(
            "Explain simply + 3 quiz questions",
            "Create 5 flashcards",
            "Step-by-step math breakdown",
          ).forEach { template ->
            WorkspaceChip(label = template, selected = promptInput == template) { promptInput = template }
          }
        }
      }

      WorkspaceMode.MARKETS -> {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf("AAPL fundamentals brief", "NVDA AI growth outlook", "Bitcoin & Crypto macro risks", "Gold & USD drivers").forEach { q ->
            WorkspaceChip(label = q, selected = promptInput == q) { promptInput = q }
          }
        }
      }
    }

    OutlinedTextField(
      value = promptInput,
      onValueChange = { promptInput = it },
      placeholder = {
        val hint =
          when (mode) {
            WorkspaceMode.MARKETING -> "Describe your product, offer, launch, or topic…"
            WorkspaceMode.DOCUMENTS -> "Ask a question about the imported document…"
            WorkspaceMode.CODING -> "Describe a website, component, or script to generate…"
            WorkspaceMode.STUDY -> "Enter a topic, homework problem, or concept…"
            WorkspaceMode.MARKETS -> "Ask AI brief on AAPL, NVDA, Gold, Forex, or Crypto…"
          }
        Text(hint)
      },
      minLines = 3,
      shape = RoundedCornerShape(16.dp),
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedBorderColor = NeonCyan,
          unfocusedBorderColor = ObsidianOutline,
          focusedTextColor = Color.White,
          unfocusedTextColor = Color.White,
        ),
      modifier = Modifier.fillMaxWidth(),
    )

    Button(
      onClick = {
        val builtPrompt =
          when (mode) {
            WorkspaceMode.MARKETING ->
              "Create high-converting $channel copy focused on '$goal' for: $promptInput. Include hook, body, CTA, and hashtags."
            WorkspaceMode.DOCUMENTS ->
              "Document ($docName):\n$docText\n\nUser Question: ${promptInput.ifBlank { "Summarize the key points clearly." }}"
            WorkspaceMode.CODING ->
              "Write clean, production-ready $languageTab code for: $promptInput"
            WorkspaceMode.STUDY ->
              "Act as an expert tutor. Teach and break down clearly: $promptInput"
            WorkspaceMode.MARKETS ->
              "Provide an educational market research brief (catalysts, risks, key metrics to watch — clearly noting no real-time feed is attached) for: $promptInput"
          }
        onGenerate(builtPrompt)
      },
      enabled = !loading && (promptInput.isNotBlank() || docText.isNotBlank()),
      shape = RoundedCornerShape(24.dp),
      colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
      modifier = Modifier.fillMaxWidth().height(52.dp),
    ) {
      if (loading) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Generating…")
      } else {
        Text(
          text =
            when (mode) {
              WorkspaceMode.MARKETING -> "Generate Instant Copy"
              WorkspaceMode.DOCUMENTS -> "Analyze Document"
              WorkspaceMode.CODING -> "Build Code"
              WorkspaceMode.STUDY -> "Explain & Study"
              WorkspaceMode.MARKETS -> "Generate Market Brief"
            },
          fontWeight = FontWeight.Bold,
        )
      }
    }

    if (!error.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(error, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(14.dp))
      }
    }

    if (output.isNotBlank()) {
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
            Text("WORKSPACE OUTPUT", style = MaterialTheme.typography.labelSmall, color = SkyCyan, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(
                onClick = { onListenOutput(output) },
              ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Listen to output", tint = SkyCyan)
              }
              IconButton(
                onClick = {
                  val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  cb.setPrimaryClip(ClipData.newPlainText("AMY AI Workspace", output))
                },
              ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy output", tint = NeonCyan)
              }
            }
          }
          Text(output, style = MaterialTheme.typography.bodyMedium, color = Color.White)
        }
      }
    }
  }
}

@Composable
private fun WorkspaceChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (selected) ObsidianSurfaceElevated else ObsidianSurface,
    border = BorderStroke(1.dp, if (selected) NeonCyan else ObsidianOutline),
    modifier = Modifier.clickable(onClick = onClick),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      color = Color.White,
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
    )
  }
}
