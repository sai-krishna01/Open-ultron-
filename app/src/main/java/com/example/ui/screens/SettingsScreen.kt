package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.OrbStyle
import com.example.data.ReplyStyle
import com.example.data.UltronSettings
import com.example.ui.theme.HudOutline
import com.example.ui.theme.HudSurface
import com.example.ui.theme.HudSurfaceElevated
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.LocalUltronAccent
import com.example.ui.theme.UltronAccent
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: UltronSettings,
    onAccentChange: (UltronAccent) -> Unit,
    onOrbStyleChange: (OrbStyle) -> Unit,
    onReplyStyleChange: (ReplyStyle) -> Unit,
    onLanguageChange: (String) -> Unit,
    onCallMeChange: (String) -> Unit,
    onCreatorNameChange: (String) -> Unit,
    onAutoSpeakChange: (Boolean) -> Unit,
    onVoicePitchChange: (Float) -> Unit,
    onVoiceRateChange: (Float) -> Unit,
    onPrivacyShieldChange: (Boolean) -> Unit,
    onBargeInChange: (Boolean) -> Unit,
    onTestVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalUltronAccent.current
    val languages = listOf(
        "en-US" to "English (US)",
        "en-GB" to "English (UK)",
        "en-IN" to "English (IN)",
        "hi-IN" to "Hindi (IN)"
    )

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = "ULTRON CORE CONFIG",
                style = MaterialTheme.typography.headlineSmall,
                color = HudTextPrimary
            )
            Text(
                text = "Customize neural orb geometry, voice synthesis, and local privacy identity",
                style = MaterialTheme.typography.bodySmall,
                color = HudTextSecondary
            )
        }

        // Accent & Orb Geometry
        item {
            SettingsCard(title = "HOLOGRAPHIC CORE & ACCENT") {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    UltronAccent.entries.forEach { option ->
                        val selected = settings.accent == option
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onAccentChange(option) }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .testTag("accent_${option.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(option.primary)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) HudTextPrimary else HudOutline,
                                        shape = CircleShape
                                    )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = option.displayName.substringBefore(" "),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) HudTextPrimary else HudTextMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OrbStyle.entries.forEach { style ->
                        FilterChip(
                            selected = settings.orbStyle == style,
                            onClick = { onOrbStyleChange(style) },
                            label = { Text(style.displayName) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("orb_style_${style.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Voice Synthesis & Reply Style
        item {
            SettingsCard(title = "VOICE ENGINE & RESPONSE STYLE") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ReplyStyle.entries.forEach { style ->
                        FilterChip(
                            selected = settings.replyStyle == style,
                            onClick = { onReplyStyleChange(style) },
                            label = { Text(style.displayName) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    languages.forEach { (tag, label) ->
                        FilterChip(
                            selected = settings.languageTag == tag,
                            onClick = { onLanguageChange(tag) },
                            label = { Text(label.substringAfter("(").substringBefore(")")) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "VOICE PITCH · ${String.format(Locale.US, "%.2f", settings.voicePitch)}x",
                    style = MaterialTheme.typography.labelMedium,
                    color = HudTextSecondary
                )
                Slider(
                    value = settings.voicePitch,
                    onValueChange = onVoicePitchChange,
                    valueRange = 0.65f..1.30f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent.primary,
                        activeTrackColor = accent.primary
                    )
                )

                Text(
                    text = "SPEECH RATE · ${String.format(Locale.US, "%.2f", settings.voiceRate)}x",
                    style = MaterialTheme.typography.labelMedium,
                    color = HudTextSecondary
                )
                Slider(
                    value = settings.voiceRate,
                    onValueChange = onVoiceRateChange,
                    valueRange = 0.75f..1.40f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent.primary,
                        activeTrackColor = accent.primary
                    )
                )

                Button(
                    onClick = onTestVoice,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent.container,
                        contentColor = accent.secondary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_ultron_voice_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Test Ultron Voice")
                }
            }
        }

        // Local-Only Persona Identity
        item {
            SettingsCard(title = "LOCAL-ONLY IDENTITY (NEVER SENT TO CLOUD)") {
                OutlinedTextField(
                    value = settings.callMe,
                    onValueChange = onCallMeChange,
                    label = { Text("Address me as") },
                    placeholder = { Text("sir") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = HudSurface,
                        unfocusedContainerColor = HudSurface,
                        focusedBorderColor = accent.primary,
                        unfocusedBorderColor = HudOutline,
                        focusedTextColor = HudTextPrimary,
                        unfocusedTextColor = HudTextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("call_me_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = settings.creatorName,
                    onValueChange = onCreatorNameChange,
                    label = { Text("Creator name (swapped locally on-device)") },
                    placeholder = { Text("Optional local name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = HudSurface,
                        unfocusedContainerColor = HudSurface,
                        focusedBorderColor = accent.primary,
                        unfocusedBorderColor = HudOutline,
                        focusedTextColor = HudTextPrimary,
                        unfocusedTextColor = HudTextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("creator_name_input")
                )
            }
        }

        // Safety & Voice Toggles
        item {
            SettingsCard(title = "GUARDRAILS & AUTOMATION") {
                SettingsToggleRow(
                    title = "Auto-Speak Replies",
                    subtitle = "Vocalize Ultron responses via neural TTS",
                    checked = settings.autoSpeak,
                    onCheckedChange = onAutoSpeakChange
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Privacy Redaction Shield",
                    subtitle = "Strip OTPs, API keys, passwords, and Luhn cards before AI routing",
                    checked = settings.privacyShieldEnabled,
                    onCheckedChange = onPrivacyShieldChange
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Stop-Word Interruption",
                    subtitle = "Saying \"stop\", \"wait\", or \"quiet\" immediately silences Ultron",
                    checked = settings.bargeInEnabled,
                    onCheckedChange = onBargeInChange
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
        border = BorderStroke(1.dp, HudOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = LocalUltronAccent.current.secondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = HudTextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = HudTextSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
