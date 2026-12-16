package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ChatMessageEntity
import com.example.data.OrbState
import com.example.data.PendingApprovalAction
import com.example.ui.UltronUiState
import com.example.ui.components.NeuralOrbCanvas
import com.example.ui.theme.HudOutline
import com.example.ui.theme.HudSurface
import com.example.ui.theme.HudSurfaceElevated
import com.example.ui.theme.HudSurfaceHighest
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.HudVoid
import com.example.ui.theme.LocalUltronAccent
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusDangerContainer
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer

@Composable
fun HudScreen(
    uiState: UltronUiState,
    onOrbTap: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onClearPhoto: () -> Unit,
    onApproveAction: () -> Unit,
    onDiscardAction: () -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onToggleOrbDemo: () -> Unit,
    onSpeakMessage: (String) -> Unit,
    onDismissBanner: () -> Unit,
    onOpenBrain: () -> Unit,
    onLaunchVoicePopup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalUltronAccent.current
    var commandText by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val itemCount = uiState.messages.size + if (uiState.streamingReply.isNotEmpty()) 1 else 0
    LaunchedEffect(itemCount, uiState.streamingReply.length) {
        if (itemCount > 0) {
            listState.animateScrollToItem(itemCount - 1)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        accent.primary.copy(alpha = 0.14f),
                        HudVoid,
                        HudVoid
                    ),
                    radius = 950f
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Top Holographic Telemetry Bar
            HudTelemetryHeader(
                uiState = uiState,
                onToggleAutoSpeak = { onToggleAutoSpeak(!uiState.settings.autoSpeak) },
                onToggleOrbDemo = onToggleOrbDemo,
                onOpenBrain = onOpenBrain
            )

            // Scrollable Orb + Approval Gate + Live Transcript
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Hero Neural Orb Section
                item(key = "orb_hero") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val orbSize = if (uiState.messages.isEmpty()) 216.dp else 156.dp
                        NeuralOrbCanvas(
                            orbState = uiState.orbState,
                            orbStyle = uiState.settings.orbStyle,
                            rmsLevel = uiState.rmsLevel,
                            onClick = onOrbTap,
                            size = orbSize
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        // Live State Pill + Telemetry
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = when (uiState.orbState) {
                                    OrbState.APPROVAL_PENDING -> StatusAmberContainer
                                    OrbState.ERROR -> StatusDangerContainer
                                    else -> accent.container
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when (uiState.orbState) {
                                        OrbState.APPROVAL_PENDING -> StatusAmber.copy(alpha = 0.6f)
                                        OrbState.ERROR -> StatusDanger.copy(alpha = 0.6f)
                                        else -> accent.primary.copy(alpha = 0.55f)
                                    }
                                )
                            ) {
                                Text(
                                    text = uiState.orbState.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = when (uiState.orbState) {
                                        OrbState.APPROVAL_PENDING -> StatusAmber
                                        OrbState.ERROR -> StatusDanger
                                        else -> accent.secondary
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }

                            if (uiState.lastLatencyMs > 0L) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = HudSurfaceElevated,
                                    border = BorderStroke(1.dp, HudOutline)
                                ) {
                                    Text(
                                        text = "${uiState.lastLatencyMs}ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HudTextSecondary,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        val captionText = when {
                            uiState.liveCaption.isNotBlank() &&
                                (uiState.orbState == OrbState.LISTENING || uiState.isDemoRunning) -> uiState.liveCaption
                            uiState.activeToolLabel.isNotBlank() -> uiState.activeToolLabel
                            else -> uiState.orbState.detail
                        }
                        Text(
                            text = captionText,
                            style = MaterialTheme.typography.bodySmall,
                            color = HudTextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp, start = 16.dp, end = 16.dp)
                        )
                    }
                }

                // Error or Status Banner
                if (uiState.errorMessage != null || uiState.statusBanner != null) {
                    item(key = "status_banner") {
                        val isError = uiState.errorMessage != null
                        val message = uiState.errorMessage ?: uiState.statusBanner.orEmpty()
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isError) StatusDangerContainer else HudSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (isError) StatusDanger.copy(alpha = 0.6f) else accent.primary.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isError) Icons.Default.WarningAmber else Icons.Default.GppGood,
                                    contentDescription = null,
                                    tint = if (isError) StatusDanger else accent.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HudTextPrimary
                                    )
                                    if (uiState.showVoicePopupFallback) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        OutlinedButton(
                                            onClick = onLaunchVoicePopup,
                                            border = BorderStroke(1.dp, accent.primary),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("voice_popup_fallback_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Mic,
                                                contentDescription = null,
                                                tint = accent.secondary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Use Voice Popup",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.secondary
                                            )
                                        }
                                    }
                                    if (uiState.suggestBrainSetup) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        OutlinedButton(
                                            onClick = onOpenBrain,
                                            border = BorderStroke(1.dp, accent.primary),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("setup_brain_fallback_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Key,
                                                contentDescription = null,
                                                tint = accent.secondary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Setup Free Brain Key",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent.secondary
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = onDismissBanner,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss message",
                                        tint = HudTextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Approval Gate Card (when a side-effect action is held)
                item(key = "approval_gate") {
                    AnimatedVisibility(
                        visible = uiState.pendingApproval != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        uiState.pendingApproval?.let { action ->
                            ApprovalGateCard(
                                action = action,
                                onApprove = onApproveAction,
                                onDiscard = onDiscardAction
                            )
                        }
                    }
                }

                // Quick Command Deck (always helpful on empty state, compact otherwise)
                if (uiState.messages.isEmpty()) {
                    item(key = "empty_prompt_deck") {
                        QuickCommandsRow(
                            onCommand = onSubmitCommand,
                            onPickPhoto = onPickPhoto
                        )
                    }
                }

                // Transcript Messages
                items(
                    items = uiState.messages,
                    key = { it.id }
                ) { message ->
                    TranscriptBubble(
                        message = message,
                        onSpeak = { onSpeakMessage(message.content) }
                    )
                }

                // Live Streaming Reply Card
                if (uiState.streamingReply.isNotEmpty()) {
                    item(key = "streaming_reply") {
                        StreamingReplyCard(text = uiState.streamingReply)
                    }
                }
            }

            // Quick commands strip when conversation already active
            if (uiState.messages.isNotEmpty()) {
                QuickCommandsRow(
                    onCommand = onSubmitCommand,
                    onPickPhoto = onPickPhoto,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            // Attached Image Preview Chip
            AnimatedVisibility(visible = uiState.attachedImageUri != null) {
                uiState.attachedImageUri?.let { uri ->
                    AttachedVisionBar(
                        imageUri = uri,
                        onClear = onClearPhoto
                    )
                }
            }

            // Bottom Command Deck Input Bar
            HudCommandInputBar(
                value = commandText,
                onValueChange = { commandText = it },
                orbState = uiState.orbState,
                hasAttachment = uiState.attachedImageUri != null,
                onPickPhoto = onPickPhoto,
                onMicTap = onOrbTap,
                onSend = {
                    val toSend = commandText
                    commandText = ""
                    onSubmitCommand(toSend)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HudTelemetryHeader(
    uiState: UltronUiState,
    onToggleAutoSpeak: () -> Unit,
    onToggleOrbDemo: () -> Unit,
    onOpenBrain: () -> Unit
) {
    val accent = LocalUltronAccent.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "OPEN ULTRON",
                    style = MaterialTheme.typography.headlineSmall,
                    color = HudTextPrimary
                )
                Surface(
                    onClick = onOpenBrain,
                    shape = RoundedCornerShape(50),
                    color = accent.container,
                    border = BorderStroke(1.dp, accent.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("hud_active_brain_pill")
                ) {
                    Text(
                        text = uiState.brainConfig.provider.shortBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent.secondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (uiState.settings.privacyShieldEnabled) StatusSuccess else HudTextMuted
                        )
                )
                Text(
                    text = if (uiState.settings.privacyShieldEnabled) {
                        "SHIELD ON · ${uiState.totalRedactedSession} REDACTED"
                    } else {
                        "SHIELD PAUSED"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = HudTextSecondary
                )
            }
        }

        IconButton(
            onClick = onToggleOrbDemo,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("orb_demo_button")
        ) {
            Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = stringResource(R.string.cd_orb_demo),
                tint = if (uiState.isDemoRunning) accent.primary else HudTextSecondary
            )
        }

        IconButton(
            onClick = onToggleAutoSpeak,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("toggle_speech_button")
        ) {
            Icon(
                imageVector = if (uiState.settings.autoSpeak) {
                    Icons.AutoMirrored.Filled.VolumeUp
                } else {
                    Icons.AutoMirrored.Filled.VolumeOff
                },
                contentDescription = stringResource(R.string.cd_toggle_speech),
                tint = if (uiState.settings.autoSpeak) accent.primary else HudTextMuted
            )
        }
    }
}

@Composable
private fun ApprovalGateCard(
    action: PendingApprovalAction,
    onApprove: () -> Unit,
    onDiscard: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = StatusAmberContainer),
        border = BorderStroke(1.5.dp, StatusAmber),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("approval_gate_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = StatusAmber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.approval_gate_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = StatusAmber
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = action.title,
                style = MaterialTheme.typography.titleMedium,
                color = HudTextPrimary
            )
            Text(
                text = action.summary,
                style = MaterialTheme.typography.bodySmall,
                color = HudTextSecondary,
                modifier = Modifier.padding(top = 2.dp)
            )
            Text(
                text = stringResource(R.string.approval_gate_hint),
                style = MaterialTheme.typography.labelSmall,
                color = StatusAmber.copy(alpha = 0.85f),
                modifier = Modifier.padding(top = 6.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onDiscard,
                    border = BorderStroke(1.dp, HudOutline),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("discard_action_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_discard),
                        color = HudTextPrimary
                    )
                }
                Button(
                    onClick = onApprove,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusAmber,
                        contentColor = HudVoid
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("approve_action_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_approve),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickCommandsRow(
    onCommand: (String) -> Unit,
    onPickPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalUltronAccent.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        AssistChip(
            onClick = { onCommand("Time and battery") },
            label = { Text("Time & Battery") },
            leadingIcon = {
                Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = HudSurfaceElevated,
                labelColor = HudTextPrimary,
                leadingIconContentColor = accent.secondary
            ),
            border = BorderStroke(1.dp, HudOutline),
            modifier = Modifier.testTag("chip_time_battery")
        )
        AssistChip(
            onClick = { onCommand("Morning brief") },
            label = { Text("Morning Brief") },
            leadingIcon = {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = HudSurfaceElevated,
                labelColor = HudTextPrimary,
                leadingIconContentColor = accent.secondary
            ),
            border = BorderStroke(1.dp, HudOutline),
            modifier = Modifier.testTag("chip_morning_brief")
        )
        AssistChip(
            onClick = onPickPhoto,
            label = { Text("Vision Scan") },
            leadingIcon = {
                Icon(Icons.Default.ImageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = HudSurfaceElevated,
                labelColor = HudTextPrimary,
                leadingIconContentColor = accent.secondary
            ),
            border = BorderStroke(1.dp, HudOutline),
            modifier = Modifier.testTag("chip_vision_scan")
        )
        AssistChip(
            onClick = { onCommand("Draft email to team@example.org about project status update") },
            label = { Text("Test Approval Gate") },
            leadingIcon = {
                Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = HudSurfaceElevated,
                labelColor = HudTextPrimary,
                leadingIconContentColor = StatusAmber
            ),
            border = BorderStroke(1.dp, HudOutline),
            modifier = Modifier.testTag("chip_test_gate")
        )
    }
}

@Composable
private fun TranscriptBubble(
    message: ChatMessageEntity,
    onSpeak: () -> Unit
) {
    val accent = LocalUltronAccent.current
    val isUser = message.role == "user"

    Row(
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            color = if (isUser) accent.container else HudSurfaceElevated,
            border = BorderStroke(
                1.dp,
                if (isUser) accent.primary.copy(alpha = 0.45f) else HudOutline
            ),
            modifier = Modifier.fillMaxWidth(0.92f)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isUser) "YOU · ${message.routeLabel}" else "ULTRON · ${message.routeLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) accent.secondary else HudTextMuted
                        )
                        if (message.redactedCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = StatusSuccessContainer
                            ) {
                                Text(
                                    text = "REDACTED x${message.redactedCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusSuccess,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (!isUser && message.latencyMs > 0L) {
                            Text(
                                text = "${message.latencyMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextMuted
                            )
                        }
                    }

                    if (!isUser) {
                        IconButton(
                            onClick = onSpeak,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = stringResource(R.string.cd_speak_message),
                                tint = accent.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = HudTextPrimary
                )
            }
        }
    }
}

@Composable
private fun StreamingReplyCard(text: String) {
    val accent = LocalUltronAccent.current
    Surface(
        shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
        color = HudSurfaceElevated,
        border = BorderStroke(1.dp, accent.primary.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(0.92f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "ULTRON · STREAMING…",
                style = MaterialTheme.typography.labelSmall,
                color = accent.secondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = HudTextPrimary
            )
        }
    }
}

@Composable
private fun AttachedVisionBar(
    imageUri: Uri,
    onClear: () -> Unit
) {
    val accent = LocalUltronAccent.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = HudSurfaceElevated,
        border = BorderStroke(1.dp, accent.primary.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(8.dp)
        ) {
            AsyncImage(
                model = imageUri,
                contentDescription = "Selected photo for vision analysis",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, HudOutline, RoundedCornerShape(8.dp))
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "VISION PAYLOAD READY",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent.secondary
                )
                Text(
                    text = "Ask Ultron what is in this screenshot or photo",
                    style = MaterialTheme.typography.bodySmall,
                    color = HudTextSecondary
                )
            }
            IconButton(
                onClick = onClear,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.cd_clear_image),
                    tint = HudTextSecondary
                )
            }
        }
    }
}

@Composable
private fun HudCommandInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    orbState: OrbState,
    hasAttachment: Boolean,
    onPickPhoto: () -> Unit,
    onMicTap: () -> Unit,
    onSend: () -> Unit
) {
    val accent = LocalUltronAccent.current
    val isActiveVoice = orbState == OrbState.LISTENING || orbState == OrbState.SPEAKING

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        FilledIconButton(
            onClick = onPickPhoto,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = HudSurfaceElevated,
                contentColor = if (hasAttachment) accent.primary else HudTextSecondary
            ),
            modifier = Modifier
                .size(48.dp)
                .testTag("vision_picker_button")
        ) {
            Icon(
                imageVector = Icons.Default.ImageSearch,
                contentDescription = stringResource(R.string.cd_pick_photo)
            )
        }

        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.input_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    color = HudTextMuted
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = HudSurface,
                unfocusedContainerColor = HudSurface,
                focusedBorderColor = accent.primary,
                unfocusedBorderColor = HudOutline,
                focusedTextColor = HudTextPrimary,
                unfocusedTextColor = HudTextPrimary,
                cursorColor = accent.primary
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = {
                if (value.isNotBlank() || hasAttachment) onSend()
            }),
            modifier = Modifier
                .weight(1f)
                .testTag("command_input_field")
        )

        if (value.isNotBlank() || hasAttachment) {
            FilledIconButton(
                onClick = onSend,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = accent.primary,
                    contentColor = accent.onPrimary
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("send_command_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.cd_send_command)
                )
            }
        } else {
            FilledIconButton(
                onClick = onMicTap,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isActiveVoice) accent.primary else HudSurfaceHighest,
                    contentColor = if (isActiveVoice) accent.onPrimary else accent.secondary
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("voice_mic_button")
            ) {
                Icon(
                    imageVector = if (isActiveVoice) Icons.Default.Stop else Icons.Default.Mic,
                    contentDescription = stringResource(R.string.cd_voice_mic)
                )
            }
        }
    }
}
