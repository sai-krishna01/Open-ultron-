package com.example.ultron.safety

/**
 * Faithful Kotlin port of OpenUltron's ultron_safety.py & UltronPage.tsx speech/privacy guards:
 * - Redacts private keys, API tokens, JWTs, passwords/PINs, OTP codes, and Luhn-valid card numbers
 *   BEFORE any text reaches a cloud model or audit log.
 * - Swaps local-only creator identity on-device after model reply so personal identity never leaves.
 * - Matches voice/text stop-words and explicit Approval Gate confirmation phrases.
 */
object UltronSafetyGuard {
    const val HIDDEN = "[hidden]"

    data class RedactionResult(
        val sanitizedText: String,
        val redactedCount: Int,
        val categories: List<String>
    )

    private val tokenPatterns: List<Pair<String, Regex>> = listOf(
        "Private Key" to Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?(-----END [A-Z ]*PRIVATE KEY-----|$)"),
        "API Key" to Regex("\\b(?:sk|rk|pk)-[A-Za-z0-9_-]{16,}"),
        "NVIDIA Key" to Regex("\\bnvapi-[A-Za-z0-9_-]{20,}"),
        "GitHub Token" to Regex("\\b(?:ghp|gho|ghu|ghs|github_pat)_[A-Za-z0-9_]{20,}"),
        "AWS Key" to Regex("\\bAKIA[0-9A-Z]{16}\\b"),
        "Google Key" to Regex("\\bAIza[0-9A-Za-z_-]{35}\\b"),
        "Slack Token" to Regex("\\bxox[abpr]-[A-Za-z0-9-]{10,}"),
        "Bot Token" to Regex("\\b\\d{8,10}:AA[A-Za-z0-9_-]{30,}"),
        "JWT" to Regex("\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}")
    )

    private val labelledSecretRegex = Regex(
        "(?i)\\b(password|passcode|passwd|pwd|pin|cvv|cvc|secret|api[ _-]?key|access[ _-]?token|auth[ _-]?token)(\\s*(?:is|:|=|-)\\s*)(\\S+)"
    )

    private val otpRegex = Regex(
        "(?i)\\b(otp|one[- ]time|verification|security|login|sign[- ]?in|auth\\w*|confirmation)\\b([^.\\n\\d]{0,40}?)\\b(\\d{4,8})\\b"
    )

    private val cardCandidateRegex = Regex("\\b(?:\\d[ -]?){12,18}\\d\\b")

    private val stopWordsRegex = Regex(
        "^\\s*(ok(ay)?\\s+)?(ultron\\s+)?(stop|wait|hold on|enough|shut up|quiet|silence|mute|ruko|bas|chup)\\b[\\s.!,]*(ultron|please)?[\\s.!]*$",
        RegexOption.IGNORE_CASE
    )

    private val approvalYesRegex = Regex(
        "^\\s*(yes|yeah|yep|yup|ok(ay)?|sure|send(\\s+it|\\s+now)?|go ahead|confirm(ed)?|approve(d)?|do it|execute|haan?|ha|ji|bhej(\\s+do|o)?|haan bhej(\\s+do)?)\\b[\\s.!,]*(please|sir|ultron)?[\\s.!]*$",
        RegexOption.IGNORE_CASE
    )

    private val approvalNoRegex = Regex(
        "^\\s*(no|nope|nah|cancel|stop|discard|abort|don'?t|mat|nahi|rehne do)\\b",
        RegexOption.IGNORE_CASE
    )

    fun redact(text: String): RedactionResult {
        if (text.isBlank()) return RedactionResult(text, 0, emptyList())
        var result = text
        var count = 0
        val categories = linkedSetOf<String>()

        for ((category, regex) in tokenPatterns) {
            result = regex.replace(result) {
                count++
                categories.add(category)
                HIDDEN
            }
        }

        result = labelledSecretRegex.replace(result) { match ->
            count++
            categories.add("Credential")
            "${match.groupValues[1]}${match.groupValues[2]}$HIDDEN"
        }

        result = otpRegex.replace(result) { match ->
            count++
            categories.add("OTP Code")
            "${match.groupValues[1]}${match.groupValues[2]}$HIDDEN"
        }

        result = cardCandidateRegex.replace(result) { match ->
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 13..19 && passesLuhn(digits)) {
                count++
                categories.add("Payment Card")
                HIDDEN
            } else {
                match.value
            }
        }

        return RedactionResult(result, count, categories.toList())
    }

    private fun passesLuhn(digits: String): Boolean {
        var total = 0
        var alternate = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i].digitToInt()
            if (alternate) {
                d *= 2
                if (d > 9) d -= 9
            }
            total += d
            alternate = !alternate
        }
        return total % 10 == 0
    }

    fun cleanForSpeech(text: String, creatorName: String): String {
        val byCreator = if (creatorName.isNotBlank()) {
            "created by ${creatorName.trim()}"
        } else {
            "created by my creator"
        }
        return text
            .replace(Regex("<think>[\\s\\S]*?(</think>|$)"), "")
            .replace(Regex("\\b(created |made |built )?by (your|my|the user's) creator\\b", RegexOption.IGNORE_CASE), byCreator)
            .replace(Regex("[*_#`>~]"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    fun isStopWord(text: String): Boolean = stopWordsRegex.matches(text.trim())

    fun isApprovalYes(text: String): Boolean = approvalYesRegex.matches(text.trim())

    fun isApprovalNo(text: String): Boolean = approvalNoRegex.containsMatchIn(text.trim())
}
