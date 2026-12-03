package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AssistantPreferences
import com.example.data.ChatMessage
import com.example.data.MessageRole
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SkyCyan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
  preferences: AssistantPreferences,
  messages: List<ChatMessage>,
  streamingReply: String?,
  isGenerating: Boolean,
  aiError: String?,
  onSendMessage: (String) -> Unit,
  onListenText: (String) -> Unit,
  onRetryPrompt: (String) -> Unit,
  onClearHistory: () -> Unit,
  onOpenScan: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var input by remember { mutableStateOf("") }
  var searchActive by remember { mutableStateOf(false) }
  var searchQuery by remember { mutableStateOf("") }
  var feedbackToast by remember { mutableStateOf<String?>(null) }
  val listState = rememberLazyListState()

  val filteredMessages =
    remember(messages, searchQuery) {
      if (searchQuery.isBlank()) messages
      else messages.filter { it.text.contains(searchQuery, ignoreCase = true) }
    }

  LaunchedEffect(filteredMessages.size, streamingReply) {
    if (filteredMessages.isNotEmpty()) {
      listState.animateScrollToItem(filteredMessages.lastIndex)
    }
  }

  Column(
    modifier = modifier.fillMaxSize().background(ObsidianBg),
  ) {
    // Subheader matching Screenshot_20261202-113046
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = preferences.assistantName,
        style = MaterialTheme.typography.titleMedium,
        color = Color.White,
        fontWeight = FontWeight.SemiBold,
      )
      Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
          onClick = { searchActive = !searchActive },
          modifier = Modifier.testTag("chat_search_toggle"),
        ) {
          Text("Search", color = SkyCyan)
        }
        TextButton(
          onClick = onClearHistory,
          enabled = messages.isNotEmpty(),
          modifier = Modifier.testTag("chat_clear_button"),
        ) {
          Text("Clear", color = if (messages.isNotEmpty()) SkyCyan else MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }

    if (searchActive) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("Search messages…") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = SkyCyan) },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Filled.Close, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = NeonCyan,
            unfocusedBorderColor = ObsidianOutline,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
          ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
      )
    }

    if (!feedbackToast.isNullOrBlank()) {
      Text(
        text = feedbackToast.orEmpty(),
        style = MaterialTheme.typography.labelSmall,
        color = EmeraldAccent,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
      )
    }

    LazyColumn(
      state = listState,
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      modifier = Modifier.weight(1f),
    ) {
      if (filteredMessages.isEmpty() && streamingReply == null) {
        item {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(30.dp))
              Text(
                text = "Start a conversation with ${preferences.assistantName}",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
              )
              Text(
                text = "Ask questions in English, Urdu, or Hindi mix, or command your device hands-free.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      items(filteredMessages, key = { it.id.ifBlank { "${it.role}_${it.text.hashCode()}" } }) { msg ->
        val isUser = msg.role == MessageRole.USER.name
        val timeText =
          remember(msg.createdAt) {
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(msg.createdAt ?: Date())
          }

        if (isUser) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
          ) {
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = ObsidianSurfaceElevated,
              border = BorderStroke(1.dp, ObsidianOutline),
              modifier = Modifier.widthIn(max = 310.dp),
            ) {
              Text(
                text = msg.text,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = timeText,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start,
          ) {
            Text(
              text = preferences.assistantName.uppercase(),
              style = MaterialTheme.typography.labelSmall,
              color = SkyCyan,
              fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = ObsidianSurface,
              border = BorderStroke(1.dp, ObsidianOutline),
              modifier = Modifier.widthIn(max = 330.dp),
            ) {
              Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (msg.actionLabel.isNotBlank()) {
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = EmeraldAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.4f)),
                    modifier = Modifier.padding(bottom = 8.dp),
                  ) {
                    Text(
                      text = msg.actionLabel,
                      style = MaterialTheme.typography.labelSmall,
                      color = EmeraldAccent,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                  }
                }
                Text(
                  text = msg.text,
                  style = MaterialTheme.typography.bodyLarge,
                  color = Color.White,
                )
              }
            }

            Spacer(modifier = Modifier.height(6.dp))
            // Action row matching Screenshot_20261202-113046 (Time · Listen · Copy · Share · Retry)
            Row(
              horizontalArrangement = Arrangement.spacedBy(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = timeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = "Listen",
                style = MaterialTheme.typography.labelMedium,
                color = SkyCyan,
                modifier = Modifier.clickable { onListenText(msg.text) },
              )
              Text(
                text = "Copy",
                style = MaterialTheme.typography.labelMedium,
                color = SkyCyan,
                modifier =
                  Modifier.clickable {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("AMY AI Reply", msg.text))
                    feedbackToast = "Copied reply to clipboard"
                  },
              )
              Text(
                text = "Share",
                style = MaterialTheme.typography.labelMedium,
                color = SkyCyan,
                modifier =
                  Modifier.clickable {
                    val share =
                      Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, msg.text)
                      }
                    context.startActivity(Intent.createChooser(share, "Share AMY AI reply"))
                  },
              )
              val prevUserMsg =
                remember(filteredMessages, msg.id) {
                  val idx = filteredMessages.indexOf(msg)
                  if (idx > 0) filteredMessages.subList(0, idx).lastOrNull { it.role == MessageRole.USER.name } else null
                }
              if (prevUserMsg != null) {
                Text(
                  text = "Retry",
                  style = MaterialTheme.typography.labelMedium,
                  color = SkyCyan,
                  modifier = Modifier.clickable { onRetryPrompt(prevUserMsg.text) },
                )
              }
            }
          }
        }
      }

      if (streamingReply != null || isGenerating) {
        item {
          Column(modifier = Modifier.fillMaxWidth()) {
            Text(
              text = preferences.assistantName.uppercase(),
              style = MaterialTheme.typography.labelSmall,
              color = SkyCyan,
              fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = ObsidianSurface,
              border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.5f)),
              modifier = Modifier.widthIn(max = 330.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (streamingReply.isNullOrBlank()) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = NeonCyan,
                  )
                  Spacer(modifier = Modifier.width(10.dp))
                  Text("Thinking…", style = MaterialTheme.typography.bodyMedium, color = SkyCyan)
                } else {
                  Text(streamingReply, style = MaterialTheme.typography.bodyLarge, color = Color.White)
                }
              }
            }
          }
        }
      }

      if (!aiError.isNullOrBlank()) {
        item {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = aiError,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(12.dp),
            )
          }
        }
      }
    }

    // Input bar matching Screenshot_20261202-113046
    Surface(
      shape = RoundedCornerShape(28.dp),
      color = ObsidianSurface,
      border = BorderStroke(1.dp, ObsidianOutline),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onOpenScan) {
          Icon(
            imageVector = Icons.Filled.AttachFile,
            contentDescription = "Visual Scan attachment",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        OutlinedTextField(
          value = input,
          onValueChange = { input = it },
          placeholder = {
            Text(
              "Ask ${preferences.assistantName} anything...",
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              fontSize = 14.sp,
            )
          },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
          keyboardActions =
            KeyboardActions(
              onSend = {
                val trimmed = input.trim()
                if (trimmed.isNotEmpty() && !isGenerating) {
                  input = ""
                  onSendMessage(trimmed)
                }
              },
            ),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = Color.Transparent,
              unfocusedBorderColor = Color.Transparent,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
          modifier = Modifier.weight(1f).testTag("chat_message_input"),
        )
        Surface(
          shape = CircleShape,
          color = ElectricBlue,
          modifier = Modifier.size(40.dp),
        ) {
          IconButton(
            onClick = {
              val trimmed = input.trim()
              if (trimmed.isNotEmpty() && !isGenerating) {
                input = ""
                onSendMessage(trimmed)
              }
            },
            enabled = !isGenerating,
            modifier = Modifier.testTag("chat_send_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.Send,
              contentDescription = "Send message",
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }
}
