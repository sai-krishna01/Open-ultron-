package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.ActiveBrainConfig
import com.example.data.BrainProvider
import com.example.data.CustomBrainProfile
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
import com.example.ultron.ai.BrainTestResult
import java.util.Locale

private val PERSONA_PRESETS = listOf(
    "Ultron Classic" to "",
    "Code Architect" to "You are Ultron Code Architect: a senior systems engineer giving crisp, high-signal coding and debugging answers.",
    "Research Analyst" to "You are Ultron Research Analyst: break complex questions into sharp executive insights and clear trade-offs.",
    "Voice Tutor" to "You are Ultron Mentor: explain concepts simply with memorable analogies and quick comprehension checks."
)

@Composable
fun BrainScreen(
    brainConfig: ActiveBrainConfig,
    isBuiltInFirebaseAvailable: Boolean,
    isTestingBrain: Boolean,
    isFetchingModels: Boolean,
    discoveredModels: List<String>,
    testResult: BrainTestResult?,
    onSelectProviderPreset: (BrainProvider) -> Unit,
    onApplyBrainConfig: (
        provider: BrainProvider,
        profileName: String,
        baseUrl: String,
        modelId: String,
        customSystemPrompt: String,
        temperature: Float,
        fallbackToBuiltIn: Boolean,
        apiKeyInput: String
    ) -> Unit,
    onSaveNamedProfile: (
        name: String,
        provider: BrainProvider,
        baseUrl: String,
        modelId: String,
        customSystemPrompt: String,
        temperature: Float,
        apiKeyInput: String
    ) -> Unit,
    onActivateProfile: (CustomBrainProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onDetectModels: (
        provider: BrainProvider,
        baseUrl: String,
        apiKeyInput: String
    ) -> Unit,
    onTestConnection: (
        provider: BrainProvider,
        profileName: String,
        baseUrl: String,
        modelId: String,
        customSystemPrompt: String,
        temperature: Float,
        fallbackToBuiltIn: Boolean,
        apiKeyInput: String
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalUltronAccent.current

    var selectedProvider by rememberSaveable { mutableStateOf(brainConfig.provider) }
    var profileName by rememberSaveable { mutableStateOf(brainConfig.profileName) }
    var baseUrl by rememberSaveable { mutableStateOf(brainConfig.baseUrl) }
    var modelId by rememberSaveable { mutableStateOf(brainConfig.modelId) }
    var apiKeyDraft by rememberSaveable { mutableStateOf("") }
    var revealKey by rememberSaveable { mutableStateOf(false) }
    var systemPrompt by rememberSaveable { mutableStateOf(brainConfig.customSystemPrompt) }
    var temperature by rememberSaveable { mutableFloatStateOf(brainConfig.temperature) }
    var fallbackEnabled by rememberSaveable { mutableStateOf(brainConfig.fallbackToBuiltInGemini) }

    LaunchedEffect(
        brainConfig.provider,
        brainConfig.activeProfileId,
        brainConfig.baseUrl,
        brainConfig.modelId,
        brainConfig.profileName
    ) {
        selectedProvider = brainConfig.provider
        profileName = brainConfig.profileName
        baseUrl = brainConfig.baseUrl
        modelId = brainConfig.modelId
        systemPrompt = brainConfig.customSystemPrompt
        temperature = brainConfig.temperature
        fallbackEnabled = brainConfig.fallbackToBuiltInGemini
        apiKeyDraft = ""
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item(key = "brain_header") {
            Column {
                Text(
                    text = "CUSTOM BRAIN STUDIO",
                    style = MaterialTheme.typography.headlineSmall,
                    color = HudTextPrimary
                )
                Text(
                    text = "Plug in free NVIDIA NIM, OpenRouter, Groq, Cerebras, Gemini, or local Ollama keys",
                    style = MaterialTheme.typography.bodySmall,
                    color = HudTextSecondary
                )
            }
        }

        // Active Brain Status Banner
        item(key = "active_brain_card") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
                border = BorderStroke(1.dp, accent.primary.copy(alpha = 0.55f)),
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
                                imageVector = Icons.Default.Memory,
                                contentDescription = null,
                                tint = accent.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "ACTIVE: ${brainConfig.profileName.uppercase()}",
                                style = MaterialTheme.typography.titleSmall,
                                color = accent.secondary
                            )
                        }
                        val builtInReady = brainConfig.provider == BrainProvider.FIREBASE_GEMINI && isBuiltInFirebaseAvailable
                        val isConfiguredSuccess = builtInReady || brainConfig.hasStoredKey
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isConfiguredSuccess) {
                                StatusSuccessContainer
                            } else {
                                StatusAmberContainer
                            }
                        ) {
                            Text(
                                text = when {
                                    builtInReady -> "KEYLESS READY"
                                    brainConfig.provider == BrainProvider.FIREBASE_GEMINI -> "REQUIRES CONFIG"
                                    brainConfig.hasStoredKey -> "KEY ENCRYPTED"
                                    !brainConfig.provider.requiresApiKey -> "LOCAL / NO KEY"
                                    else -> "KEY NEEDED"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isConfiguredSuccess) {
                                    StatusSuccess
                                } else {
                                    StatusAmber
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${brainConfig.provider.displayName} · ${brainConfig.modelId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = HudTextPrimary
                    )
                    if (brainConfig.maskedKeyPreview.isNotBlank() && brainConfig.provider != BrainProvider.FIREBASE_GEMINI) {
                        Text(
                            text = "Stored Keystore secret: ${brainConfig.maskedKeyPreview}",
                            style = MaterialTheme.typography.labelSmall,
                            color = HudTextMuted,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }

                    if (testResult != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (testResult.success) StatusSuccessContainer else StatusDangerContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = testResult.message,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (testResult.success) StatusSuccess else StatusDanger,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        // Free Provider Presets
        item(key = "provider_presets") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
                border = BorderStroke(1.dp, HudOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "1. CHOOSE AI PROVIDER",
                        style = MaterialTheme.typography.titleSmall,
                        color = accent.secondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        BrainProvider.entries.forEach { provider ->
                            val isSelected = selectedProvider == provider
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedProvider = provider
                                    onSelectProviderPreset(provider)
                                },
                                label = { Text(provider.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.container,
                                    selectedLabelColor = accent.secondary
                                ),
                                modifier = Modifier.testTag("provider_${provider.name.lowercase()}")
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = selectedProvider.freeTierHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = HudTextSecondary
                    )
                    if (selectedProvider == BrainProvider.FIREBASE_GEMINI && !isBuiltInFirebaseAvailable) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StatusAmberContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Built-in Gemini isn't bundled in this APK build (missing google-services.json). Select Groq Cloud (Free), OpenRouter (:free), NVIDIA NIM (Free), Cerebras (Free), or Gemini Custom Key above and paste a free API key.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusAmber,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        // API Key + Model + Base URL Configuration
        item(key = "endpoint_config") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
                border = BorderStroke(1.dp, HudOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "2. API KEY & MODEL ROUTING",
                        style = MaterialTheme.typography.titleSmall,
                        color = accent.secondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        label = { Text("Brain Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = brainFieldColors(accent.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("brain_name_input")
                    )

                    if (selectedProvider != BrainProvider.FIREBASE_GEMINI) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it },
                            label = {
                                Text(
                                    if (brainConfig.hasStoredKey && selectedProvider == brainConfig.provider) {
                                        "Replace API Key (stored: ${brainConfig.maskedKeyPreview})"
                                    } else {
                                        "Custom Free API Key (${selectedProvider.keyPrefixHint})"
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Key, contentDescription = null, tint = accent.secondary)
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { revealKey = !revealKey },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = if (revealKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = "Toggle API key visibility",
                                        tint = HudTextSecondary
                                    )
                                }
                            },
                            visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = brainFieldColors(accent.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_api_key_input")
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = StatusSuccess,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "AES-256 encrypted via Android Keystore",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HudTextMuted
                                )
                            }
                            if (brainConfig.hasStoredKey && selectedProvider == brainConfig.provider) {
                                OutlinedButton(
                                    onClick = onClearApiKey,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    border = BorderStroke(1.dp, HudOutline)
                                ) {
                                    Text("Clear Key", style = MaterialTheme.typography.labelSmall, color = StatusDanger)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    onApplyBrainConfig(
                                        selectedProvider,
                                        profileName,
                                        baseUrl,
                                        modelId,
                                        systemPrompt,
                                        temperature,
                                        fallbackEnabled,
                                        apiKeyDraft
                                    )
                                    apiKeyDraft = ""
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent.primary,
                                    contentColor = accent.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("quick_apply_brain_button")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save & Use")
                            }

                            OutlinedButton(
                                onClick = {
                                    onTestConnection(
                                        selectedProvider,
                                        profileName,
                                        baseUrl,
                                        modelId,
                                        systemPrompt,
                                        temperature,
                                        fallbackEnabled,
                                        apiKeyDraft
                                    )
                                },
                                enabled = !isTestingBrain,
                                border = BorderStroke(1.dp, accent.primary),
                                modifier = Modifier.testTag("quick_test_brain_button")
                            ) {
                                if (isTestingBrain) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = accent.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test & Connect")
                            }
                        }

                        if (testResult != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (testResult.success) StatusSuccessContainer else StatusDangerContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = testResult.message,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (testResult.success) StatusSuccess else StatusDanger,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("OpenAI-Compatible Base URL") },
                            placeholder = { Text(selectedProvider.defaultBaseUrl) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = brainFieldColors(accent.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("brain_base_url_input")
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = modelId,
                                onValueChange = { modelId = it },
                                label = { Text("Model ID") },
                                placeholder = { Text(selectedProvider.defaultModel) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = brainFieldColors(accent.primary),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("brain_model_id_input")
                            )
                            OutlinedButton(
                                onClick = {
                                    onDetectModels(selectedProvider, baseUrl, apiKeyDraft)
                                },
                                enabled = !isFetchingModels,
                                border = BorderStroke(1.dp, accent.primary),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                                modifier = Modifier.testTag("detect_models_button")
                            ) {
                                if (isFetchingModels) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = accent.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Text("Detect", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        val chipsToShow = (discoveredModels + selectedProvider.suggestedModels).distinct()
                        if (chipsToShow.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                chipsToShow.forEach { suggested ->
                                    AssistChip(
                                        onClick = { modelId = suggested },
                                        label = { Text(suggested, style = MaterialTheme.typography.labelSmall) },
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = HudSurface,
                                            labelColor = if (modelId == suggested) accent.secondary else HudTextSecondary
                                        ),
                                        border = BorderStroke(
                                            1.dp,
                                            if (modelId == suggested) accent.primary else HudOutline
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Custom Brain Personality & Fallback
        item(key = "persona_config") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
                border = BorderStroke(1.dp, HudOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "3. CUSTOM BRAIN PERSONA & FAILOVER",
                        style = MaterialTheme.typography.titleSmall,
                        color = accent.secondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        PERSONA_PRESETS.forEach { (label, prompt) ->
                            AssistChip(
                                onClick = { systemPrompt = prompt },
                                label = { Text(label) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = HudSurface,
                                    labelColor = HudTextPrimary
                                ),
                                border = BorderStroke(1.dp, HudOutline)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = systemPrompt,
                        onValueChange = { systemPrompt = it },
                        label = { Text("Custom Brain Instructions (optional)") },
                        placeholder = { Text("Leave blank for default Ultron persona…") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        colors = brainFieldColors(accent.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("brain_system_prompt_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "CREATIVITY TEMPERATURE · ${String.format(Locale.US, "%.2f", temperature)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = HudTextSecondary
                    )
                    Slider(
                        value = temperature,
                        onValueChange = { temperature = it },
                        valueRange = 0.0f..1.2f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent.primary,
                            activeTrackColor = accent.primary
                        )
                    )

                    if (selectedProvider != BrainProvider.FIREBASE_GEMINI) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-Fallback to Built-in Gemini",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = HudTextPrimary
                                )
                                Text(
                                    text = if (isBuiltInFirebaseAvailable) {
                                        "If a free API key hits rate limits or times out, seamlessly route to Built-in Gemini"
                                    } else {
                                        "Built-in Gemini is not bundled in this APK build (keep this ready for Firebase-configured builds)"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HudTextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = fallbackEnabled,
                                onCheckedChange = { fallbackEnabled = it }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                onApplyBrainConfig(
                                    selectedProvider,
                                    profileName,
                                    baseUrl,
                                    modelId,
                                    systemPrompt,
                                    temperature,
                                    fallbackEnabled,
                                    apiKeyDraft
                                )
                                apiKeyDraft = ""
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent.primary,
                                contentColor = accent.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("apply_brain_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Activate Brain")
                        }

                        if (selectedProvider != BrainProvider.FIREBASE_GEMINI) {
                            OutlinedButton(
                                onClick = {
                                    onTestConnection(
                                        selectedProvider,
                                        profileName,
                                        baseUrl,
                                        modelId,
                                        systemPrompt,
                                        temperature,
                                        fallbackEnabled,
                                        apiKeyDraft
                                    )
                                },
                                enabled = !isTestingBrain,
                                border = BorderStroke(1.dp, accent.primary),
                                modifier = Modifier.testTag("test_brain_button")
                            ) {
                                if (isTestingBrain) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = accent.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            onSaveNamedProfile(
                                profileName,
                                selectedProvider,
                                baseUrl,
                                modelId,
                                systemPrompt,
                                temperature,
                                apiKeyDraft
                            )
                            apiKeyDraft = ""
                        },
                        border = BorderStroke(1.dp, HudOutline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_brain_profile_button")
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save as Custom Brain Profile", color = HudTextPrimary)
                    }
                }
            }
        }

        // Saved Custom Brain Profiles
        if (brainConfig.savedProfiles.isNotEmpty()) {
            item(key = "saved_profiles_header") {
                Text(
                    text = "SAVED CUSTOM BRAINS (${brainConfig.savedProfiles.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = HudTextSecondary
                )
            }

            items(brainConfig.savedProfiles, key = { it.id }) { profile ->
                val isActive = brainConfig.activeProfileId == profile.id
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = HudSurfaceElevated),
                    border = BorderStroke(
                        1.dp,
                        if (isActive) accent.primary else HudOutline
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = HudTextPrimary
                                )
                                if (isActive) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Active brain",
                                        tint = StatusSuccess,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${profile.provider.shortBadge} · ${profile.modelId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextMuted
                            )
                        }
                        if (!isActive) {
                            OutlinedButton(
                                onClick = { onActivateProfile(profile) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                border = BorderStroke(1.dp, accent.primary)
                            ) {
                                Text("Use", style = MaterialTheme.typography.labelMedium, color = accent.secondary)
                            }
                        }
                        IconButton(
                            onClick = { onDeleteProfile(profile.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete saved brain profile",
                                tint = HudTextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun brainFieldColors(focusedBorder: androidx.compose.ui.graphics.Color) =
    OutlinedTextFieldDefaults.colors(
        focusedContainerColor = HudSurface,
        unfocusedContainerColor = HudSurface,
        focusedBorderColor = focusedBorder,
        unfocusedBorderColor = HudOutline,
        focusedTextColor = HudTextPrimary,
        unfocusedTextColor = HudTextPrimary,
        cursorColor = focusedBorder
    )
