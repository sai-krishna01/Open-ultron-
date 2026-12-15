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
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AuditLogEntity
import com.example.ui.theme.HudOutline
import com.example.ui.theme.HudSurface
import com.example.ui.theme.HudSurfaceElevated
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.LocalUltronAccent
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusDangerContainer
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer
import com.example.ultron.safety.UltronSafetyGuard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SafetyLogScreen(
    auditLogs: List<AuditLogEntity>,
    privacyShieldEnabled: Boolean,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalUltronAccent.current
    var sampleText by rememberSaveable { mutableStateOf("") }
    val redactionPreview = remember(sampleText) { UltronSafetyGuard.redact(sampleText) }
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item(key = "safety_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SAFETY & AUDIT LOG",
                        style = MaterialTheme.typography.headlineSmall,
                        color = HudTextPrimary
                    )
                    Text(
                        text = if (privacyShieldEnabled) {
                            "Local redactor active before any cloud call"
                        } else {
                            "Privacy redactor paused in Core settings"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = HudTextSecondary
                    )
                }
                if (auditLogs.isNotEmpty()) {
                    IconButton(
                        onClick = onClearLogs,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clear_audit_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Clear audit logs",
                            tint = HudTextSecondary
                        )
                    }
                }
            }
        }

        // Live Secret Redaction Sandbox (Port of ultron_safety.py)
        item(key = "redaction_sandbox") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
                border = BorderStroke(1.dp, HudOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.GppGood,
                                contentDescription = null,
                                tint = StatusSuccess,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "PRIVACY SHIELD SANDBOX",
                                style = MaterialTheme.typography.titleSmall,
                                color = HudTextPrimary
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                sampleText = "My OTP is 482913, API key sk-proj-9a8b7c6d5e4f3g2h1i0j, and password: hunter2"
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, HudOutline),
                            modifier = Modifier.testTag("load_secret_sample_button")
                        ) {
                            Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Sample", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = sampleText,
                        onValueChange = { sampleText = it },
                        placeholder = {
                            Text(
                                text = "Type an OTP, password, or API key to preview on-device redaction…",
                                style = MaterialTheme.typography.bodySmall,
                                color = HudTextMuted
                            )
                        },
                        maxLines = 3,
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
                            .testTag("redaction_tester_input")
                    )

                    if (sampleText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = HudSurface,
                            border = BorderStroke(
                                1.dp,
                                if (redactionPreview.redactedCount > 0) StatusSuccess.copy(alpha = 0.6f) else HudOutline
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = if (redactionPreview.redactedCount > 0) {
                                        "OUTBOUND SAFE PAYLOAD (${redactionPreview.redactedCount} STRIPPED: ${redactionPreview.categories.joinToString(", ")})"
                                    } else {
                                        "OUTBOUND SAFE PAYLOAD (NO SECRETS DETECTED)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (redactionPreview.redactedCount > 0) StatusSuccess else HudTextMuted
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = redactionPreview.sanitizedText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HudTextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "audit_section_title") {
            Text(
                text = "ACTION AUDIT TRAIL (${auditLogs.size})",
                style = MaterialTheme.typography.titleSmall,
                color = HudTextSecondary
            )
        }

        if (auditLogs.isEmpty()) {
            item(key = "audit_empty") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = HudSurfaceElevated,
                    border = BorderStroke(1.dp, HudOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = accent.secondary,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No actions logged yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = HudTextPrimary
                        )
                        Text(
                            text = "Every local fast-path tool, secret redaction, approval decision, and AI route appears here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HudTextSecondary
                        )
                    }
                }
            }
        } else {
            items(auditLogs, key = { it.id }) { entry ->
                val (badgeBg, badgeFg) = when (entry.outcome) {
                    "APPROVED", "OK" -> StatusSuccessContainer to StatusSuccess
                    "REDACTED", "HELD" -> StatusAmberContainer to StatusAmber
                    "ERROR", "DISCARDED" -> StatusDangerContainer to StatusDanger
                    else -> HudSurface to HudTextSecondary
                }
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
                    border = BorderStroke(1.dp, HudOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${timeFormat.format(Date(entry.timestamp))} · ${entry.channel} · ${entry.tool}",
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextMuted
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = badgeBg
                            ) {
                                Text(
                                    text = entry.outcome,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeFg,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = entry.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = HudTextPrimary
                        )
                    }
                }
            }
        }
    }
}
