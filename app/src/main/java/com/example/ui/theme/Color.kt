package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Deep Obsidian HUD Surface Tokens
val HudVoid = Color(0xFF06070B)
val HudSurface = Color(0xFF0D1017)
val HudSurfaceElevated = Color(0xFF141924)
val HudSurfaceHighest = Color(0xFF1D2434)
val HudOutline = Color(0xFF283145)
val HudOutlineSubtle = Color(0xFF1B2232)

val HudTextPrimary = Color(0xFFF3F6FC)
val HudTextSecondary = Color(0xFF9BA6BC)
val HudTextMuted = Color(0xFF6B768C)

// Semantic Status Tokens
val StatusAmber = Color(0xFFFFB020)
val StatusAmberContainer = Color(0xFF342409)
val StatusDanger = Color(0xFFFF453A)
val StatusDangerContainer = Color(0xFF3A1214)
val StatusSuccess = Color(0xFF2BD97C)
val StatusSuccessContainer = Color(0xFF0E2F1E)

enum class UltronAccent(
    val displayName: String,
    val primary: Color,
    val secondary: Color,
    val glow: Color,
    val container: Color,
    val onPrimary: Color
) {
    ULTRON(
        displayName = "Ultron Crimson",
        primary = Color(0xFFFF333B),
        secondary = Color(0xFFFF7A66),
        glow = Color(0xFFFF1E2D),
        container = Color(0xFF3B1117),
        onPrimary = Color(0xFFFFFFFF)
    ),
    ARC(
        displayName = "Arc Cyan",
        primary = Color(0xFF00E5FF),
        secondary = Color(0xFF69F0FF),
        glow = Color(0xFF00B8D4),
        container = Color(0xFF082E38),
        onPrimary = Color(0xFF041A20)
    ),
    STARK(
        displayName = "Solar Gold",
        primary = Color(0xFFFFB300),
        secondary = Color(0xFFFFD54F),
        glow = Color(0xFFFF8F00),
        container = Color(0xFF382706),
        onPrimary = Color(0xFF1F1400)
    ),
    MATRIX(
        displayName = "Neural Emerald",
        primary = Color(0xFF00E676),
        secondary = Color(0xFF69F0AE),
        glow = Color(0xFF00C853),
        container = Color(0xFF09311D),
        onPrimary = Color(0xFF031E10)
    );

    companion object {
        fun fromKey(key: String?): UltronAccent =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: ULTRON
    }
}
