package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.ui.theme.UltronAccent

enum class OrbState(val label: String, val detail: String) {
    IDLE("STANDBY", "Tap orb or speak to begin"),
    LISTENING("LISTENING", "Capturing live acoustic signal"),
    THINKING("REASONING", "Synthesizing neural response"),
    TOOL_CALL("EXECUTING TOOL", "Running local fast-path module"),
    APPROVAL_PENDING("APPROVAL GATE", "Awaiting explicit confirmation"),
    SPEAKING("VOCALIZING", "Transmitting voice reply"),
    ERROR("FAULT DETECTED", "Inspect diagnostic detail")
}

enum class OrbStyle(val displayName: String) {
    NEURAL("Neural Dust Cloud"),
    CLASSIC("Classic Filament Sphere");

    companion object {
        fun fromKey(key: String?): OrbStyle =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: NEURAL
    }
}

enum class ReplyStyle(val displayName: String) {
    SHORT("Concise Spoken"),
    DETAILED("Detailed Analysis");

    companion object {
        fun fromKey(key: String?): ReplyStyle =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: SHORT
    }
}

data class UltronSettings(
    val accent: UltronAccent = UltronAccent.ULTRON,
    val orbStyle: OrbStyle = OrbStyle.NEURAL,
    val replyStyle: ReplyStyle = ReplyStyle.SHORT,
    val callMe: String = "sir",
    val creatorName: String = "",
    val languageTag: String = "en-US",
    val autoSpeak: Boolean = true,
    val voicePitch: Float = 0.84f,
    val voiceRate: Float = 1.05f,
    val privacyShieldEnabled: Boolean = true,
    val bargeInEnabled: Boolean = true
)

enum class ApprovalActionType(val label: String) {
    SEND_EMAIL("Draft Email"),
    SEND_SMS("Draft SMS"),
    DIAL_CALL("Open Dialer"),
    CREATE_EVENT("Calendar Event"),
    WEB_SEARCH("Open Web Search"),
    CLEAR_HISTORY("Clear Transcript")
}

data class PendingApprovalAction(
    val id: Long = System.currentTimeMillis(),
    val type: ApprovalActionType,
    val title: String,
    val summary: String,
    val target: String = "",
    val subject: String = "",
    val body: String = ""
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user" or "assistant"
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val routeLabel: String = "LOCAL",
    val latencyMs: Long = 0L,
    val redactedCount: Int = 0,
    val hasAttachment: Boolean = false
)

@Entity(tableName = "memory_facts")
data class MemoryFactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fact: String,
    val category: String = "General",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueLabel: String = "Today",
    val isDone: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val channel: String, // "VOICE", "TEXT", "VISION", "GATE", "SHIELD"
    val tool: String,
    val summary: String,
    val outcome: String // "OK", "REDACTED", "APPROVED", "DISCARDED", "ERROR"
)
