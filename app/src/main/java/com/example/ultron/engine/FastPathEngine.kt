package com.example.ultron.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.CalendarContract
import com.example.data.ApprovalActionType
import com.example.data.PendingApprovalAction
import com.example.data.UltronRepository
import com.example.data.UltronSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow

sealed interface FastPathResult {
    data class InstantReply(
        val reply: String,
        val toolName: String
    ) : FastPathResult

    data class ProposeApproval(
        val reply: String,
        val action: PendingApprovalAction,
        val toolName: String
    ) : FastPathResult

    data object NotHandled : FastPathResult
}

/**
 * OpenUltron's sub-second local fast-path router (~0.05s, zero cloud call):
 * Handles time, date, live device battery & volume, safe arithmetic, local memory & reminders,
 * morning brief, and approval-gated side-effect proposals (email, SMS, dial, calendar, search, wipe).
 */
class FastPathEngine(
    private val context: Context,
    private val repository: UltronRepository
) {
    private val emailRegex = Regex("\\b([A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,})\\b")
    private val phoneRegex = Regex("\\+?\\d[\\d\\s().-]{6,}\\d")

    suspend fun tryHandle(rawInput: String, settings: UltronSettings): FastPathResult {
        val text = rawInput.trim()
        val lower = text.lowercase(Locale.US)
        val honorific = settings.callMe.trim().let { if (it.isNotEmpty()) ", $it" else "" }

        // 1. Live time & date
        if (lower.matches(Regex("^(what('s| is) the )?(current )?(time|date|day)(\\s+(now|today|please))?[? .!]*$")) ||
            lower.contains("time and battery") || lower.contains("time & battery")
        ) {
            val now = Date()
            val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
            val dateStr = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(now)
            val reply = if (lower.contains("battery")) {
                val battery = readBatteryStatus()
                "It is $timeStr on $dateStr$honorific. $battery"
            } else if (lower.contains("date") || lower.contains("day")) {
                "Today is $dateStr, and the time is $timeStr$honorific."
            } else {
                "The current time is $timeStr$honorific."
            }
            return FastPathResult.InstantReply(reply, "system_clock")
        }

        // 2. Real Android battery telemetry
        if (lower.contains("battery") && (lower.contains("level") || lower.contains("status") || lower.contains("percent") || lower.startsWith("battery") || lower.contains("how much"))) {
            return FastPathResult.InstantReply("${readBatteryStatus()}$honorific.", "battery_telemetry")
        }

        // 3. Real Android AudioManager media volume controls
        if (lower.contains("volume")) {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audio != null) {
                val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                when {
                    lower.contains("mute") || lower.contains("silent") || lower.contains("zero") -> {
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                        return FastPathResult.InstantReply("Media volume muted$honorific.", "audio_control")
                    }
                    lower.contains("up") || lower.contains("increase") || lower.contains("louder") -> {
                        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                        val updatedPct = ((audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / max)
                        return FastPathResult.InstantReply("Media volume increased to $updatedPct percent$honorific.", "audio_control")
                    }
                    lower.contains("down") || lower.contains("decrease") || lower.contains("lower") || lower.contains("quieter") -> {
                        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                        val updatedPct = ((audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / max)
                        return FastPathResult.InstantReply("Media volume lowered to $updatedPct percent$honorific.", "audio_control")
                    }
                    else -> {
                        val pct = (current * 100) / max
                        return FastPathResult.InstantReply("Media volume is currently at $pct percent$honorific.", "audio_control")
                    }
                }
            }
        }

        // 4. Local-first Memory Vault write & recall
        val rememberMatch = Regex("^(?:ultron\\s+)?remember(?:\\s+that)?\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
        if (rememberMatch != null) {
            val fact = rememberMatch.groupValues[1].trim()
            if (fact.length >= 3) {
                repository.addMemory(fact, category = "Voice Note")
                return FastPathResult.InstantReply(
                    "Stored locally in my memory vault$honorific: \"$fact\". It stays on this device.",
                    "memory_store"
                )
            }
        }

        val forgetMatch = Regex("^(?:ultron\\s+)?forget(?:\\s+about)?\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
        if (forgetMatch != null) {
            val query = forgetMatch.groupValues[1].trim()
            val removed = repository.forgetMatching(query)
            val reply = if (removed > 0) {
                "Purged $removed matching memory record${if (removed > 1) "s" else ""}$honorific."
            } else {
                "No stored memory matched \"$query\"$honorific."
            }
            return FastPathResult.InstantReply(reply, "memory_purge")
        }

        if (lower.contains("what do you remember") || lower.contains("list memories") || lower.contains("show memory")) {
            val facts = repository.getRecentMemories()
            val reply = if (facts.isEmpty()) {
                "Your local memory vault is currently empty$honorific. Tell me to remember anything and I will keep it on-device."
            } else {
                val preview = facts.take(4).joinToString("; ") { it.fact }
                "I have ${facts.size} local memor${if (facts.size == 1) "y" else "ies"} saved$honorific. Recent entries: $preview."
            }
            return FastPathResult.InstantReply(reply, "memory_recall")
        }

        // 5. Local Reminders & Morning Brief
        val remindMatch = Regex("^(?:ultron\\s+)?remind me(?:\\s+to)?\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
        if (remindMatch != null) {
            val reminderText = remindMatch.groupValues[1].trim()
            if (reminderText.isNotEmpty()) {
                repository.addReminder(reminderText, dueLabel = "Scheduled")
                return FastPathResult.InstantReply(
                    "Reminder locked in locally$honorific: \"$reminderText\".",
                    "reminder_create"
                )
            }
        }

        if (lower.contains("morning brief") || lower.contains("daily brief") || lower.contains("my reminders")) {
            val now = Date()
            val dateStr = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now)
            val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
            val activeReminders = repository.getActiveReminders()
            val memoryCount = repository.getRecentMemories().size
            val battery = readBatteryStatus()
            val reminderLine = if (activeReminders.isEmpty()) {
                "You have no pending reminders."
            } else {
                "Active reminders: ${activeReminders.take(3).joinToString(", ") { it.title }}."
            }
            return FastPathResult.InstantReply(
                "Morning brief for $dateStr at $timeStr$honorific. $battery $reminderLine You have $memoryCount items in local memory.",
                "morning_brief"
            )
        }

        // 6. Safe local arithmetic calculator
        val calcMatch = Regex("^(?:calculate|compute|what is|what's)?\\s*([0-9]+(?:\\.[0-9]+)?(?:\\s*[+\\-*/^]\\s*[0-9]+(?:\\.[0-9]+)?)+)\\s*[?]?$", RegexOption.IGNORE_CASE).find(text)
        if (calcMatch != null) {
            val expr = calcMatch.groupValues[1]
            val value = evaluateSafeMath(expr)
            if (value != null) {
                val formatted = if (value % 1.0 == 0.0) value.toLong().toString() else String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
                return FastPathResult.InstantReply("$expr equals $formatted$honorific.", "local_calculator")
            }
        }

        // 7. Approval-Gated Side Effects (NEVER execute silently!)
        if (lower.startsWith("send email") || lower.startsWith("draft email") || lower.startsWith("email ")) {
            val recipient = emailRegex.find(text)?.value ?: ""
            val body = text
                .replace(Regex("^(send|draft)?\\s*email\\s*(to\\s*)?", RegexOption.IGNORE_CASE), "")
                .replace(recipient, "")
                .replace(Regex("^(about|saying|that|:|-)+\\s*", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifEmpty { "Quick follow-up sent via OpenUltron." }
            val action = PendingApprovalAction(
                type = ApprovalActionType.SEND_EMAIL,
                title = "Send Email Draft",
                summary = "To: ${recipient.ifEmpty { "(choose in email app)" }} · \"$body\"",
                target = recipient,
                subject = "Message from OpenUltron",
                body = body
            )
            return FastPathResult.ProposeApproval(
                reply = "I drafted an email${if (recipient.isNotEmpty()) " to $recipient" else ""}$honorific. Approval gate is active — say yes or tap Approve to open your mail composer.",
                action = action,
                toolName = "email_draft_gate"
            )
        }

        if (lower.startsWith("send sms") || lower.startsWith("text ") || lower.startsWith("send message")) {
            val phone = phoneRegex.find(text)?.value?.trim() ?: ""
            val body = text
                .replace(Regex("^(send sms|send message|text)\\s*(to\\s*)?", RegexOption.IGNORE_CASE), "")
                .replace(phone, "")
                .replace(Regex("^(saying|that|:|-)+\\s*", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifEmpty { "Sent via OpenUltron." }
            val action = PendingApprovalAction(
                type = ApprovalActionType.SEND_SMS,
                title = "Send SMS Draft",
                summary = "To: ${phone.ifEmpty { "(select contact)" }} · \"$body\"",
                target = phone,
                body = body
            )
            return FastPathResult.ProposeApproval(
                reply = "SMS draft held at the approval gate$honorific. Confirm with yes or tap Approve to hand off to Messages.",
                action = action,
                toolName = "sms_draft_gate"
            )
        }

        if (lower.startsWith("call ") || lower.startsWith("dial ")) {
            val phone = phoneRegex.find(text)?.value?.trim() ?: ""
            if (phone.isNotEmpty()) {
                val action = PendingApprovalAction(
                    type = ApprovalActionType.DIAL_CALL,
                    title = "Dial Phone Number",
                    summary = "Open system dialer for $phone",
                    target = phone
                )
                return FastPathResult.ProposeApproval(
                    reply = "Ready to open the dialer for $phone$honorific. Say yes or tap Approve to proceed.",
                    action = action,
                    toolName = "dialer_gate"
                )
            }
        }

        if (lower.startsWith("schedule ") || lower.startsWith("create event ") || lower.startsWith("add to calendar ")) {
            val eventTitle = text.replace(Regex("^(schedule|create event|add to calendar)\\s+", RegexOption.IGNORE_CASE), "").trim()
            val action = PendingApprovalAction(
                type = ApprovalActionType.CREATE_EVENT,
                title = "Create Calendar Event",
                summary = "Event: \"$eventTitle\"",
                subject = eventTitle
            )
            return FastPathResult.ProposeApproval(
                reply = "Calendar event \"$eventTitle\" is staged at the approval gate$honorific. Say yes or tap Approve to launch Calendar.",
                action = action,
                toolName = "calendar_gate"
            )
        }

        if (lower.startsWith("search web ") || lower.startsWith("google ") || lower.startsWith("search for ")) {
            val query = text.replace(Regex("^(search web|search for|google)\\s+", RegexOption.IGNORE_CASE), "").trim()
            if (query.isNotEmpty()) {
                val action = PendingApprovalAction(
                    type = ApprovalActionType.WEB_SEARCH,
                    title = "Open External Web Search",
                    summary = "Query: \"$query\"",
                    target = query
                )
                return FastPathResult.ProposeApproval(
                    reply = "External web search for \"$query\" is held at the approval gate$honorific. Tap Approve or say yes to open your browser.",
                    action = action,
                    toolName = "web_search_gate"
                )
            }
        }

        if (lower == "clear chat" || lower == "clear history" || lower == "wipe transcript") {
            val action = PendingApprovalAction(
                type = ApprovalActionType.CLEAR_HISTORY,
                title = "Clear Local Transcript",
                summary = "Permanently remove conversation history from this device."
            )
            return FastPathResult.ProposeApproval(
                reply = "Clearing the local transcript requires confirmation$honorific. Say yes or tap Approve to confirm.",
                action = action,
                toolName = "history_wipe_gate"
            )
        }

        return FastPathResult.NotHandled
    }

    fun executeApprovedAction(action: PendingApprovalAction): String {
        return when (action.type) {
            ApprovalActionType.SEND_EMAIL -> {
                val intent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:${Uri.encode(action.target)}")
                    putExtra(Intent.EXTRA_SUBJECT, action.subject)
                    putExtra(Intent.EXTRA_TEXT, action.body)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafe(intent, "Opened your email app with the drafted message.")
            }
            ApprovalActionType.SEND_SMS -> {
                val intent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("smsto:${Uri.encode(action.target)}")
                    putExtra("sms_body", action.body)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafe(intent, "Handed the SMS draft off to your messaging app.")
            }
            ApprovalActionType.DIAL_CALL -> {
                val intent = Intent(Intent.ACTION_DIAL).apply {
                    data = Uri.parse("tel:${Uri.encode(action.target)}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafe(intent, "Opened the dialer for ${action.target}.")
            }
            ApprovalActionType.CREATE_EVENT -> {
                val intent = Intent(Intent.ACTION_INSERT).apply {
                    data = CalendarContract.Events.CONTENT_URI
                    putExtra(CalendarContract.Events.TITLE, action.subject)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafe(intent, "Opened Calendar to save \"${action.subject}\".")
            }
            ApprovalActionType.WEB_SEARCH -> {
                val url = "https://www.google.com/search?q=${Uri.encode(action.target)}"
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafe(intent, "Opened external search for \"${action.target}\".")
            }
            ApprovalActionType.CLEAR_HISTORY -> {
                "Local conversation transcript cleared."
            }
        }
    }

    private fun launchSafe(intent: Intent, successMsg: String): String {
        return try {
            context.startActivity(intent)
            successMsg
        } catch (e: Exception) {
            "Action approved, but no compatible app was found on this device to handle it."
        }
    }

    private fun readBatteryStatus(): String {
        val statusIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = statusIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = statusIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = statusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return if (pct >= 0) {
            "Battery is at $pct percent${if (charging) " and charging" else ""}."
        } else {
            "Battery telemetry is currently unavailable."
        }
    }

    private fun evaluateSafeMath(expr: String): Double? {
        return try {
            val tokens = Regex("[0-9]+(?:\\.[0-9]+)?|[+\\-*/^]").findAll(expr).map { it.value }.toList()
            if (tokens.size < 3 || tokens.size % 2 == 0) return null
            val values = mutableListOf(tokens[0].toDouble())
            val ops = mutableListOf<String>()
            var i = 1
            while (i < tokens.size) {
                val op = tokens[i]
                val num = tokens[i + 1].toDouble()
                if (op == "^") {
                    values[values.lastIndex] = values.last().pow(num)
                } else if (op == "*" || op == "/") {
                    if (op == "/" && num == 0.0) return null
                    values[values.lastIndex] = if (op == "*") values.last() * num else values.last() / num
                } else {
                    ops.add(op)
                    values.add(num)
                }
                i += 2
            }
            var acc = values[0]
            for (idx in ops.indices) {
                acc = if (ops[idx] == "+") acc + values[idx + 1] else acc - values[idx + 1]
            }
            acc
        } catch (_: Exception) {
            null
        }
    }
}
