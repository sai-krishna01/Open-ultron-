package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.configureAppCheck
import com.example.ui.UltronViewModel
import com.example.ui.screens.BrainScreen
import com.example.ui.screens.HudScreen
import com.example.ui.screens.SafetyLogScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.HudSurface
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudVoid
import com.example.ui.theme.OpenUltronTheme

enum class UltronDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HUD("hud", R.string.nav_hud, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
    BRAIN("brain", R.string.nav_brain, Icons.Filled.Memory, Icons.Outlined.Memory),
    VAULT("vault", R.string.nav_vault, Icons.Filled.Psychology, Icons.Outlined.Psychology),
    SAFETY("safety", R.string.nav_safety, Icons.Filled.Shield, Icons.Outlined.Shield),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Tune, Icons.Outlined.Tune)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        // STEP 2: Full edge-to-edge obsidian HUD chrome
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb())
        )

        setContent {
            val viewModel: UltronViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            OpenUltronTheme(accent = uiState.settings.accent) {
                OpenUltronMainShell(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun OpenUltronMainShell(viewModel: UltronViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(UltronDestination.HUD) }

    // Return to primary HUD tab on system Back when viewing secondary destinations
    BackHandler(enabled = currentTab != UltronDestination.HUD) {
        currentTab = UltronDestination.HUD
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                viewModel.releaseMicOnPause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceListening()
        } else {
            viewModel.showStatusBanner(context.getString(R.string.permission_mic_denied))
        }
    }

    val systemVoiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                viewModel.dismissBanner()
                viewModel.submitCommand(spoken, fromVoice = true)
            }
        }
    }

    val launchVoicePopup: () -> Unit = {
        try {
            viewModel.releaseMicOnPause()
            systemVoiceLauncher.launch(viewModel.buildSystemVoicePopupIntent())
        } catch (_: Exception) {
            viewModel.showStatusBanner("System voice dialog is unavailable on this device.")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachImage(uri)
            currentTab = UltronDestination.HUD
        }
    }

    val triggerOrbOrMic: () -> Unit = {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onOrbPrimaryTap(
            hasAudioPermission = hasPermission,
            requestAudioPermission = {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        )
    }

    val launchVisionPicker: () -> Unit = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            containerColor = HudVoid,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = HudSurface,
                        tonalElevation = 0.dp
                    ) {
                        UltronDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = uiState.settings.accent.primary,
                                    selectedTextColor = uiState.settings.accent.secondary,
                                    indicatorColor = uiState.settings.accent.container,
                                    unselectedIconColor = HudTextMuted,
                                    unselectedTextColor = HudTextMuted
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = HudSurface) {
                        UltronDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = uiState.settings.accent.primary,
                                    selectedTextColor = uiState.settings.accent.secondary,
                                    indicatorColor = uiState.settings.accent.container,
                                    unselectedIconColor = HudTextMuted,
                                    unselectedTextColor = HudTextMuted
                                ),
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)

                    when (currentTab) {
                        UltronDestination.HUD -> HudScreen(
                            uiState = uiState,
                            onOrbTap = triggerOrbOrMic,
                            onSubmitCommand = { viewModel.submitCommand(it, fromVoice = false) },
                            onPickPhoto = launchVisionPicker,
                            onClearPhoto = { viewModel.attachImage(null) },
                            onApproveAction = { viewModel.approvePendingAction() },
                            onDiscardAction = { viewModel.discardPendingAction() },
                            onToggleAutoSpeak = { viewModel.setAutoSpeak(it) },
                            onToggleOrbDemo = { viewModel.toggleOrbDemoTour() },
                            onSpeakMessage = { viewModel.speakMessage(it) },
                            onDismissBanner = { viewModel.dismissBanner() },
                            onOpenBrain = { currentTab = UltronDestination.BRAIN },
                            onLaunchVoicePopup = launchVoicePopup,
                            modifier = contentModifier
                        )
                        UltronDestination.BRAIN -> BrainScreen(
                            brainConfig = uiState.brainConfig,
                            isBuiltInFirebaseAvailable = uiState.isBuiltInFirebaseAvailable,
                            isTestingBrain = uiState.isTestingBrain,
                            isFetchingModels = uiState.isFetchingModels,
                            discoveredModels = uiState.discoveredModels,
                            testResult = uiState.brainTestResult,
                            onSelectProviderPreset = { viewModel.selectBrainProviderPreset(it) },
                            onApplyBrainConfig = { provider, name, url, model, sysPrompt, temp, fallback, key ->
                                viewModel.applyBrainConfig(provider, name, url, model, sysPrompt, temp, fallback, key)
                            },
                            onSaveNamedProfile = { name, provider, url, model, sysPrompt, temp, key ->
                                viewModel.saveNamedBrainProfile(name, provider, url, model, sysPrompt, temp, key)
                            },
                            onActivateProfile = { viewModel.activateBrainProfile(it) },
                            onDeleteProfile = { viewModel.deleteBrainProfile(it) },
                            onClearApiKey = { viewModel.clearActiveBrainApiKey() },
                            onDetectModels = { provider, url, key ->
                                viewModel.detectLiveModels(provider, url, key)
                            },
                            onTestConnection = { provider, name, url, model, sysPrompt, temp, fallback, key ->
                                viewModel.testBrainConnection(provider, name, url, model, sysPrompt, temp, fallback, key)
                            },
                            modifier = contentModifier
                        )
                        UltronDestination.VAULT -> VaultScreen(
                            memories = uiState.memories,
                            reminders = uiState.reminders,
                            onAddMemory = { viewModel.addMemory(it) },
                            onDeleteMemory = { viewModel.deleteMemory(it) },
                            onAddReminder = { viewModel.addReminder(it) },
                            onToggleReminder = { id, done -> viewModel.toggleReminder(id, done) },
                            onDeleteReminder = { viewModel.deleteReminder(it) },
                            onRunMorningBrief = {
                                currentTab = UltronDestination.HUD
                                viewModel.submitCommand("Morning brief", fromVoice = false)
                            },
                            modifier = contentModifier
                        )
                        UltronDestination.SAFETY -> SafetyLogScreen(
                            auditLogs = uiState.auditLogs,
                            privacyShieldEnabled = uiState.settings.privacyShieldEnabled,
                            onClearLogs = { viewModel.clearAuditLogs() },
                            modifier = contentModifier
                        )
                        UltronDestination.SETTINGS -> SettingsScreen(
                            settings = uiState.settings,
                            onAccentChange = { viewModel.setAccent(it) },
                            onOrbStyleChange = { viewModel.setOrbStyle(it) },
                            onReplyStyleChange = { viewModel.setReplyStyle(it) },
                            onLanguageChange = { viewModel.setLanguageTag(it) },
                            onCallMeChange = { viewModel.setCallMe(it) },
                            onCreatorNameChange = { viewModel.setCreatorName(it) },
                            onAutoSpeakChange = { viewModel.setAutoSpeak(it) },
                            onVoicePitchChange = { viewModel.setVoicePitch(it) },
                            onVoiceRateChange = { viewModel.setVoiceRate(it) },
                            onPrivacyShieldChange = { viewModel.setPrivacyShield(it) },
                            onBargeInChange = { viewModel.setBargeIn(it) },
                            onTestVoice = {
                                val honorific = uiState.settings.callMe.ifBlank { "sir" }
                                viewModel.speakMessage(
                                    "I am Ultron, an Artificial Intelligence created by your creator. All local neural systems are online, $honorific."
                                )
                            },
                            modifier = contentModifier
                        )
                    }
                }
            }
        }
    }
}
