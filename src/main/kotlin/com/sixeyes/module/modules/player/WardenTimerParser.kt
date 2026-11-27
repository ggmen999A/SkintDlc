package com.sixeyes.module.modules.player

import java.util.Locale

/**
 * Pure parser for chest/barrel hologram timer text on `/warp warden` and similar server events.
 */
object WardenTimerParser {
    sealed interface ParsedTimer {
        data class Countdown(val seconds: Int) : ParsedTimer
        data object OpenReady : ParsedTimer
    }

    private val AMP_HEX_REGEX = Regex("(?i)[§&]#[0-9a-f]{6}")
    private val LEGACY_X_HEX_REGEX = Regex("(?i)[§&]x(?:[§&][0-9a-f]){6}")
    private val LEGACY_CODE_REGEX = Regex("(?i)[§&][0-9a-fk-or]")

    // e.g. 01:02:03 or 00:15 or 1:05
    private val HMS_REGEX = Regex("""\b(\d{1,2}):([0-5]\d):([0-5]\d)\b""")
    private val MS_REGEX = Regex("""\b(\d{1,3}):([0-5]\d)\b""")

    // e.g. "1ч 10м 5с", "2м 15с", "1 min 30 sec", "15 сек", "15с", "15s"
    private val HOURS_UNIT_REGEX = Regex(
        """(\d{1,2})\s*(?:час(?:а|ов)?|ч|hours|hour|hrs|hr|h)(?![\p{L}\d])""",
        RegexOption.IGNORE_CASE
    )
    private val MINUTES_UNIT_REGEX = Regex(
        """(\d{1,3})\s*(?:мин(?:ут(?:а|ы)?)?|м|minutes|minute|mins|min|m)(?![\p{L}\d])""",
        RegexOption.IGNORE_CASE
    )
    private val SECONDS_UNIT_REGEX = Regex(
        """(\d{1,4})\s*(?:сек(?:унд(?:а|ы)?)?|с|seconds|second|secs|sec|s)(?![\p{L}\d])\.?""",
        RegexOption.IGNORE_CASE
    )

    // Trigger keywords followed by a bare number, e.g. "Открытие через 12", "Timer: 8"
    private val KEYWORD_NUMBER_REGEX = Regex(
        """(?<![\p{L}\d])(?:открыт\p{L}*|откро\p{L}*|таймер|через|осталось|кд|open\p{L}*|timer|cooldown)\D{0,10}(\d{1,4})(?![\p{L}\d])""",
        RegexOption.IGNORE_CASE
    )

    private val OPEN_READY_KEYWORDS = listOf(
        "можно открыть",
        "открыт",
        "открыто",
        "доступен",
        "доступна",
        "готов",
        "unlocked",
        "ready",
        "loot",
        "open"
    )

    private val NEGATIVE_OPEN_PREFIXES = listOf(
        "не ",
        "через",
        "до ",
        "откроется",
        "открытие",
        "закрыт"
    )

    fun stripFormatting(raw: String): String {
        return raw
            .replace(AMP_HEX_REGEX, "")
            .replace(LEGACY_X_HEX_REGEX, "")
            .replace(LEGACY_CODE_REGEX, "")
            .replace('\n', ' ')
            .trim()
    }

    fun parse(rawText: String?): ParsedTimer? {
        if (rawText.isNullOrBlank()) return null

        // First try line-by-line so multi-line TextDisplays don't merge numbers across unrelated lines.
        val lines = rawText.split('\n')
        var openCandidate = false
        for (line in lines) {
            val parsed = parseSingleLine(line)
            if (parsed is ParsedTimer.Countdown) return parsed
            if (parsed === ParsedTimer.OpenReady) openCandidate = true
        }
        return if (openCandidate) ParsedTimer.OpenReady else null
    }

    fun parseSingleLine(rawLine: String): ParsedTimer? {
        val clean = stripFormatting(rawLine)
        if (clean.isEmpty()) return null

        HMS_REGEX.find(clean)?.let { match ->
            val h = match.groupValues[1].toIntOrNull() ?: return@let
            val m = match.groupValues[2].toIntOrNull() ?: return@let
            val s = match.groupValues[3].toIntOrNull() ?: return@let
            val total = h * 3600 + m * 60 + s
            return if (total <= 0) ParsedTimer.OpenReady else ParsedTimer.Countdown(total)
        }

        MS_REGEX.find(clean)?.let { match ->
            val m = match.groupValues[1].toIntOrNull() ?: return@let
            val s = match.groupValues[2].toIntOrNull() ?: return@let
            val total = m * 60 + s
            return if (total <= 0) ParsedTimer.OpenReady else ParsedTimer.Countdown(total)
        }

        val hMatch = HOURS_UNIT_REGEX.find(clean)
        val mMatch = MINUTES_UNIT_REGEX.find(clean)
        val sMatch = SECONDS_UNIT_REGEX.find(clean)
        if (hMatch != null || mMatch != null || sMatch != null) {
            val h = hMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val m = mMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val s = sMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val total = h * 3600 + m * 60 + s
            return if (total <= 0) ParsedTimer.OpenReady else ParsedTimer.Countdown(total)
        }

        KEYWORD_NUMBER_REGEX.find(clean)?.let { match ->
            val secs = match.groupValues[1].toIntOrNull()
            if (secs != null) {
                return if (secs <= 0) ParsedTimer.OpenReady else ParsedTimer.Countdown(secs)
            }
        }

        val lower = clean.lowercase(Locale.ROOT)
        val isNegative = NEGATIVE_OPEN_PREFIXES.any { lower.contains(it) }
        if (!isNegative && OPEN_READY_KEYWORDS.any { containsWord(lower, it) }) {
            return ParsedTimer.OpenReady
        }

        return null
    }

    fun formatDuration(seconds: Int): String {
        val clamped = seconds.coerceAtLeast(0)
        val h = clamped / 3600
        val m = (clamped % 3600) / 60
        val s = clamped % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    private fun containsWord(text: String, keyword: String): Boolean {
        val idx = text.indexOf(keyword)
        if (idx < 0) return false
        val beforeOk = idx == 0 || !text[idx - 1].isLetterOrDigit()
        val endIdx = idx + keyword.length
        val afterOk = endIdx >= text.length || !text[endIdx].isLetterOrDigit()
        // For longer Russian inflections like "открыто"/"открытый", prefix-match when >= 5 chars.
        return beforeOk && (afterOk || keyword.length >= 5)
    }
}
