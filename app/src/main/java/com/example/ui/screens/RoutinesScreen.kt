package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.RoutineCommandType
import com.example.data.VoiceRoutine
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SkyCyan

@Composable
fun RoutinesScreen(
  routines: List<VoiceRoutine>,
  onRunRoutine: (VoiceRoutine) -> Unit,
  onToggleRoutine: (VoiceRoutine) -> Unit,
  onAddRoutine: (String, String, String, RoutineCommandType, String) -> Unit,
  onDeleteRoutine: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showCreateDialog by remember { mutableStateOf(false) }

  Box(modifier = modifier.fillMaxSize().background(ObsidianBg)) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = "Automation & Shortcuts",
        style = MaterialTheme.typography.headlineSmall,
        color = Color.White,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = "Speak a trigger phrase or tap Run to automate apps, routines, and AI workflows.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(14.dp))

      LazyColumn(
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        items(routines, key = { it.id }) { routine ->
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, if (routine.enabled) NeonCyan.copy(alpha = 0.45f) else ObsidianOutline),
            modifier = Modifier.fillMaxWidth().testTag("routine_card_${routine.id}"),
          ) {
            Column(modifier = Modifier.padding(16.dp)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianSurfaceElevated,
                    modifier = Modifier.size(38.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(Icons.Filled.Bolt, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                    }
                  }
                  Spacer(modifier = Modifier.width(12.dp))
                  Column {
                    Text(
                      text = routine.name,
                      style = MaterialTheme.typography.titleMedium,
                      color = Color.White,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text = "Trigger: \"${routine.triggerPhrase}\"",
                      style = MaterialTheme.typography.labelMedium,
                      color = SkyCyan,
                    )
                  }
                }
                Switch(
                  checked = routine.enabled,
                  onCheckedChange = { onToggleRoutine(routine) },
                  colors =
                    SwitchDefaults.colors(
                      checkedThumbColor = Color.White,
                      checkedTrackColor = ElectricBlue,
                    ),
                )
              }

              Spacer(modifier = Modifier.height(10.dp))
              Text(
                text = routine.stepsSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(12.dp))
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Button(
                  onClick = { onRunRoutine(routine) },
                  shape = RoundedCornerShape(20.dp),
                  colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                  contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                  Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Run Now")
                }

                IconButton(onClick = { onDeleteRoutine(routine.id) }) {
                  Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Delete routine",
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
      onClick = { showCreateDialog = true },
      icon = { Icon(Icons.Filled.Add, contentDescription = null) },
      text = { Text("New Routine") },
      containerColor = ElectricBlue,
      contentColor = Color.White,
      modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).testTag("routines_add_fab"),
    )
  }

  if (showCreateDialog) {
    CreateRoutineDialog(
      onDismiss = { showCreateDialog = false },
      onSave = { name, trigger, summary, type, target ->
        onAddRoutine(name, trigger, summary, type, target)
        showCreateDialog = false
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateRoutineDialog(
  onDismiss: () -> Unit,
  onSave: (String, String, String, RoutineCommandType, String) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var trigger by remember { mutableStateOf("") }
  var summary by remember { mutableStateOf("") }
  var target by remember { mutableStateOf("") }
  var selectedType by remember { mutableStateOf(RoutineCommandType.AI_PROMPT) }
  var expanded by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianSurface,
    title = { Text("Create Voice Routine", color = Color.White) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Routine Name") },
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
          value = trigger,
          onValueChange = { trigger = it },
          label = { Text("Voice Trigger (e.g., Night mode)") },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = ObsidianOutline,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
            ),
        )
        ExposedDropdownMenuBox(
          expanded = expanded,
          onExpandedChange = { expanded = !expanded },
        ) {
          OutlinedTextField(
            value = selectedType.label,
            onValueChange = {},
            readOnly = true,
            label = { Text("Action Type") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = NeonCyan,
                unfocusedBorderColor = ObsidianOutline,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
              ),
            modifier = Modifier.menuAnchor().fillMaxWidth(),
          )
          ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(ObsidianSurfaceElevated),
          ) {
            RoutineCommandType.entries.forEach { type ->
              DropdownMenuItem(
                text = { Text(type.label, color = Color.White) },
                onClick = {
                  selectedType = type
                  expanded = false
                },
              )
            }
          }
        }
        OutlinedTextField(
          value = target,
          onValueChange = { target = it },
          label = { Text("App Name, Search Query, or AI Prompt") },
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
          value = summary,
          onValueChange = { summary = it },
          label = { Text("Description") },
          singleLine = true,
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
        onClick = {
          if (name.isNotBlank() && trigger.isNotBlank()) {
            onSave(
              name,
              trigger,
              summary.ifBlank { "Trigger ${selectedType.label}" },
              selectedType,
              target.ifBlank { trigger },
            )
          }
        },
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
      ) {
        Text("Create")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel", color = SkyCyan) }
    },
  )
}
