package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.MemoryItem
import com.example.data.MemoryTab
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SkyCyan

@Composable
fun MemoriesScreen(
  assistantName: String,
  memories: List<MemoryItem>,
  onAddMemory: (MemoryTab, String, String, String) -> Unit,
  onTogglePinned: (MemoryItem) -> Unit,
  onToggleCompleted: (MemoryItem) -> Unit,
  onListenMemory: (String) -> Unit,
  onDeleteMemory: (String) -> Unit,
  onClearAll: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var selectedTab by remember { mutableStateOf(MemoryTab.FACT) }
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf("All") }
  var showAddDialog by remember { mutableStateOf(false) }

  val filtered =
    remember(memories, selectedTab, searchQuery, selectedFilter) {
      memories
        .filter { it.tab == selectedTab.name }
        .filter { item ->
          when (selectedFilter) {
            "Pinned" -> item.pinned
            "All" -> true
            else -> item.category.equals(selectedFilter, ignoreCase = true)
          }
        }
        .filter { item ->
          searchQuery.isBlank() ||
            item.title.contains(searchQuery, ignoreCase = true) ||
            item.content.contains(searchQuery, ignoreCase = true)
        }
        .sortedByDescending { it.pinned }
    }

  Box(modifier = modifier.fillMaxSize().background(ObsidianBg)) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Header bar matching Screenshot_20261202-113006
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column {
          Text(
            text = "Memories",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "${memories.size} saved items · synced with voice",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row {
          TextButton(
            onClick = {
              val exportText =
                memories.joinToString("\n\n") { "[${it.tab} · ${it.category}] ${it.title}\n${it.content}" }
                  .ifBlank { "No saved memories yet." }
              val share =
                Intent(Intent.ACTION_SEND).apply {
                  type = "text/plain"
                  putExtra(Intent.EXTRA_TEXT, exportText)
                }
              context.startActivity(Intent.createChooser(share, "Export AM AI Memories"))
            },
          ) {
            Text("Export", color = SkyCyan)
          }
          TextButton(
            onClick = onClearAll,
            enabled = memories.isNotEmpty(),
          ) {
            Text("Clear", color = if (memories.isNotEmpty()) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }

      // 3 Tabs: Facts, Notes & Journal, Tasks
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
      ) {
        MemoryTab.entries.forEach { tab ->
          val active = selectedTab == tab
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
              Modifier
                .weight(1f)
                .clickable { selectedTab = tab }
                .padding(vertical = 8.dp)
                .testTag("memories_tab_${tab.name.lowercase()}"),
          ) {
            Text(
              text = tab.label,
              style = MaterialTheme.typography.titleSmall,
              color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
              fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
              modifier =
                Modifier
                  .width(36.dp)
                  .height(3.dp)
                  .background(if (active) NeonCyan else Color.Transparent, RoundedCornerShape(50)),
            )
          }
        }
      }

      // Search Field
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("Search facts, notes, journal, or tasks…") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = SkyCyan) },
        singleLine = true,
        shape = RoundedCornerShape(24.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = NeonCyan,
            unfocusedBorderColor = ObsidianOutline,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
          ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
      )

      // Filter Chips
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        listOf("All", "Pinned", "Personal", "Preferences", "Work", "Journal").forEach { chip ->
          val selected = selectedFilter == chip
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (selected) Color(0xFF282038) else ObsidianSurface,
            border = BorderStroke(1.dp, if (selected) NeonCyan else ObsidianOutline),
            modifier = Modifier.clickable { selectedFilter = chip },
          ) {
            Text(
              text = chip,
              style = MaterialTheme.typography.labelLarge,
              color = Color.White,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      if (filtered.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxSize().padding(28.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = Icons.Filled.Psychology,
              contentDescription = null,
              tint = NeonCyan,
              modifier = Modifier.size(48.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "No ${selectedTab.label.lowercase()} yet",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "Say \"$assistantName, remember my car plate is ABC-123\" or tap + Add below.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        }
      } else {
        LazyColumn(
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(filtered, key = { it.id }) { item ->
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = ObsidianSurface,
              border = BorderStroke(1.dp, if (item.pinned) NeonCyan.copy(alpha = 0.6f) else ObsidianOutline),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top,
              ) {
                if (item.tab == MemoryTab.TASK.name) {
                  Checkbox(
                    checked = item.completed,
                    onCheckedChange = { onToggleCompleted(item) },
                  )
                }
                Column(modifier = Modifier.weight(1f)) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                      shape = RoundedCornerShape(6.dp),
                      color = ObsidianSurfaceElevated,
                    ) {
                      Text(
                        text = item.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = SkyCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                      text = item.title,
                      style = MaterialTheme.typography.titleSmall,
                      color = Color.White,
                      fontWeight = FontWeight.SemiBold,
                      textDecoration = if (item.completed) TextDecoration.LineThrough else null,
                    )
                  }
                  if (item.content.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                      text = item.content,
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                IconButton(
                  onClick = {
                    val spoken =
                      listOf(item.title, item.content)
                        .filter { it.isNotBlank() }
                        .joinToString(". ")
                    onListenMemory(spoken)
                  },
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Listen to memory",
                    tint = SkyCyan,
                  )
                }
                IconButton(onClick = { onTogglePinned(item) }) {
                  Icon(
                    imageVector = if (item.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = "Pin memory",
                    tint = if (item.pinned) NeonCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                IconButton(onClick = { onDeleteMemory(item.id) }) {
                  Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Delete memory",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }
    }

    ExtendedFloatingActionButton(
      onClick = { showAddDialog = true },
      icon = { Icon(Icons.Filled.Add, contentDescription = null) },
      text = {
        val itemLabel =
          when (selectedTab) {
            MemoryTab.FACT -> "Add Fact"
            MemoryTab.NOTE -> "Add Note"
            MemoryTab.TASK -> "Add Task"
          }
        Text(itemLabel)
      },
      containerColor = ElectricBlue,
      contentColor = Color.White,
      modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).testTag("memories_add_fab"),
    )
  }

  if (showAddDialog) {
    AddMemoryDialog(
      tab = selectedTab,
      onDismiss = { showAddDialog = false },
      onSave = { category, title, content ->
        onAddMemory(selectedTab, category, title, content)
        showAddDialog = false
      },
    )
  }
}

@Composable
private fun AddMemoryDialog(
  tab: MemoryTab,
  onDismiss: () -> Unit,
  onSave: (category: String, title: String, content: String) -> Unit,
) {
  var category by remember { mutableStateOf(if (tab == MemoryTab.NOTE) "Journal" else "Personal") }
  var title by remember { mutableStateOf("") }
  var content by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianSurface,
    title = { Text("New ${tab.label}", color = Color.White) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("Title") },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = ObsidianOutline,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
        )
        OutlinedTextField(
          value = category,
          onValueChange = { category = it },
          label = { Text("Category (Personal, Preferences, Work)") },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = ObsidianOutline,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
        )
        OutlinedTextField(
          value = content,
          onValueChange = { content = it },
          label = { Text("Details") },
          minLines = 3,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = ObsidianOutline,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { if (title.isNotBlank()) onSave(category, title, content) },
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel", color = SkyCyan)
      }
    },
  )
}
