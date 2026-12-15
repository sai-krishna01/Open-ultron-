package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.MemoryFactEntity
import com.example.data.ReminderEntity
import com.example.ui.theme.HudOutline
import com.example.ui.theme.HudSurface
import com.example.ui.theme.HudSurfaceElevated
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.LocalUltronAccent
import com.example.ui.theme.StatusSuccess

@Composable
fun VaultScreen(
    memories: List<MemoryFactEntity>,
    reminders: List<ReminderEntity>,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onAddReminder: (String) -> Unit,
    onToggleReminder: (Long, Boolean) -> Unit,
    onDeleteReminder: (Long) -> Unit,
    onRunMorningBrief: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalUltronAccent.current
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }
    var draftInput by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LOCAL MEMORY VAULT",
                    style = MaterialTheme.typography.headlineSmall,
                    color = HudTextPrimary
                )
                Text(
                    text = "Stored exclusively on-device in SQLite Room",
                    style = MaterialTheme.typography.bodySmall,
                    color = HudTextSecondary
                )
            }
            Button(
                onClick = onRunMorningBrief,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent.container,
                    contentColor = accent.secondary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("run_morning_brief_button")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Brief", style = MaterialTheme.typography.labelLarge)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = selectedSection == 0,
                onClick = { selectedSection = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("vault_tab_memories")
            ) {
                Text("Memories (${memories.size})")
            }
            SegmentedButton(
                selected = selectedSection == 1,
                onClick = { selectedSection = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("vault_tab_reminders")
            ) {
                Text("Reminders (${reminders.count { !it.isDone }})")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = draftInput,
                onValueChange = { draftInput = it },
                placeholder = {
                    Text(
                        text = if (selectedSection == 0) {
                            "Add a fact Ultron should remember…"
                        } else {
                            "Add a local reminder…"
                        },
                        color = HudTextMuted
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = HudSurface,
                    unfocusedContainerColor = HudSurface,
                    focusedBorderColor = accent.primary,
                    unfocusedBorderColor = HudOutline,
                    focusedTextColor = HudTextPrimary,
                    unfocusedTextColor = HudTextPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("vault_input_field")
            )
            Button(
                onClick = {
                    if (draftInput.isNotBlank()) {
                        if (selectedSection == 0) onAddMemory(draftInput) else onAddReminder(draftInput)
                        draftInput = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent.primary,
                    contentColor = accent.onPrimary
                ),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("vault_add_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Save entry")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selectedSection == 0) {
            if (memories.isEmpty()) {
                VaultEmptyState(
                    icon = Icons.Default.Psychology,
                    title = "No local memories yet",
                    subtitle = "Say \"Remember that I prefer concise replies\" in the HUD or add a fact above."
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(memories, key = { it.id }) { fact ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
                            border = BorderStroke(1.dp, HudOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Psychology,
                                    contentDescription = null,
                                    tint = accent.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = fact.fact,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = HudTextPrimary
                                    )
                                    Text(
                                        text = fact.category.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HudTextMuted,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteMemory(fact.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_delete_item),
                                        tint = HudTextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (reminders.isEmpty()) {
                VaultEmptyState(
                    icon = Icons.Default.NotificationsActive,
                    title = "No reminders queued",
                    subtitle = "Say \"Remind me to review the architecture doc\" in the HUD or add one above."
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(reminders, key = { it.id }) { reminder ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
                            border = BorderStroke(1.dp, HudOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                IconButton(
                                    onClick = { onToggleReminder(reminder.id, !reminder.isDone) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = if (reminder.isDone) {
                                            Icons.Default.CheckCircle
                                        } else {
                                            Icons.Default.RadioButtonUnchecked
                                        },
                                        contentDescription = "Toggle reminder completion",
                                        tint = if (reminder.isDone) StatusSuccess else accent.secondary
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = reminder.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            textDecoration = if (reminder.isDone) TextDecoration.LineThrough else TextDecoration.None
                                        ),
                                        color = if (reminder.isDone) HudTextMuted else HudTextPrimary
                                    )
                                    Text(
                                        text = reminder.dueLabel.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HudTextMuted
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteReminder(reminder.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_delete_item),
                                        tint = HudTextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    val accent = LocalUltronAccent.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = HudSurfaceElevated,
        border = BorderStroke(1.dp, HudOutline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(28.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent.secondary,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = HudTextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = HudTextSecondary
            )
        }
    }
}
