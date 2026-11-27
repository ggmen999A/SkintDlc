package com.sixeyes.module.modules.render

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.numbers.NumberFormat
import net.minecraft.world.scores.PlayerScoreEntry
import net.minecraft.world.scores.PlayerTeam
import java.util.ArrayList
import java.util.Comparator
import kotlin.math.round

/**
 * Layout cache for [GlassScoreboardModule]: rebuilds the sorted, measured line
 * model only when the underlying entries, objective identity or relevant
 * settings change. Steady-state frames hit the cache with primitive
 * comparisons only — no per-frame streams, sorting or Component formatting.
 *
 * The cache is decoupled from the Minecraft font via lambdas so the layout
 * math stays unit-testable.
 */
class ScoreboardLayoutCache {

    data class ScoreLine(
        val owner: String,
        val value: Int,
        val name: Component,
        val score: Component,
        val scoreWidth: Int,
        val nameWidth: Int,
        val isSpacer: Boolean
    )

    data class Layout(
        val title: Component,
        val titleWidth: Int,
        val lines: List<ScoreLine>,
        val maxRowWidth: Int,
        val changedOwners: Set<String>,
        val revision: Int
    )

    private var cachedStamp = 0
    private var cachedHash = 0L
    private var cachedCount = -1
    private var cachedIdentity = 0
    private var cachedKey = 0L
    private var cached: Layout? = null
    private val lastValues = HashMap<String, Int>()
    private var revision = 0

    fun invalidate() {
        cached = null
        cachedCount = -1
        lastValues.clear()
    }

    @Suppress("LongParameterList")
    fun compute(
        entries: Collection<PlayerScoreEntry>,
        objectiveIdentity: Any?,
        teamOf: (String) -> PlayerTeam?,
        numberFormat: NumberFormat,
        title: Component,
        widthOf: (Component) -> Int,
        colonWidth: Int,
        numbers: Boolean,
        hideSpacers: Boolean,
        compactNumbers: Boolean,
        limit: Int,
        settingsStamp: Int
    ): Layout {
        // Cheap change detection: order-sensitive hash over raw entries plus
        // the settings/objective stamp. Allocation-free on the happy path.
        var hash = 1125899906842597L
        var count = 0
        for (entry in entries) {
            hash = hash * 31L + entry.owner.hashCode()
            hash = hash * 31L + entry.value().toLong()
            if (entry.isHidden) hash += 1L
            count++
        }
        val identity = System.identityHashCode(objectiveIdentity)
        // Layout-affecting options are part of the internal key so the cache
        // stays self-consistent even when the caller's stamp is unchanged.
        val safeLimit = limit.coerceIn(MIN_LIMIT, MAX_LIMIT)
        val key = (if (numbers) 1L else 0L) or
            (if (hideSpacers) 2L else 0L) or
            (if (compactNumbers) 4L else 0L) or
            (safeLimit.toLong() shl 3)
        val hit = cached != null &&
            cachedStamp == settingsStamp &&
            cachedHash == hash &&
            cachedCount == count &&
            cachedIdentity == identity &&
            cachedKey == key
        if (hit) {
            return cached!!
        }

        val titleWidth = widthOf(title)

        val visible = ArrayList<Pair<PlayerScoreEntry, Component>>(count)
        for (entry in entries) {
            if (entry.isHidden) continue
            val team = teamOf(entry.owner)
            val decorated = PlayerTeam.formatNameForTeam(team, entry.ownerName())
            if (hideSpacers && decorated.getString().isBlank()) continue
            visible.add(entry to decorated)
        }
        visible.sortWith { a, b -> SCORE_ORDER.compare(a.first, b.first) }
        if (visible.size > safeLimit) {
            visible.subList(safeLimit, visible.size).clear()
        }

        val changed = HashSet<String>()
        val lines = ArrayList<ScoreLine>(visible.size)
        val currentOwners = HashSet<String>(visible.size)
        var maxRow = titleWidth
        for ((entry, decorated) in visible) {
            val rawScore = entry.formatValue(numberFormat)
            val score = if (compactNumbers) compactScore(rawScore, entry.value()) else rawScore
            val scoreWidth = if (numbers) widthOf(score) else 0
            val nameWidth = widthOf(decorated)
            val rowWidth = if (scoreWidth > 0) nameWidth + colonWidth + scoreWidth else nameWidth
            if (rowWidth > maxRow) maxRow = rowWidth

            currentOwners.add(entry.owner)
            val previous = lastValues.put(entry.owner, entry.value())
            if (previous != null && previous != entry.value()) {
                changed.add(entry.owner)
            }

            lines.add(
                ScoreLine(
                    owner = entry.owner,
                    value = entry.value(),
                    name = decorated,
                    score = score,
                    scoreWidth = scoreWidth,
                    nameWidth = nameWidth,
                    isSpacer = decorated.getString().isBlank()
                )
            )
        }
        lastValues.keys.retainAll(currentOwners)

        revision++
        val layout = Layout(
            title = title,
            titleWidth = titleWidth,
            lines = lines,
            maxRowWidth = maxRow,
            changedOwners = changed,
            revision = revision
        )
        cached = layout
        cachedStamp = settingsStamp
        cachedHash = hash
        cachedCount = count
        cachedIdentity = identity
        cachedKey = key
        return layout
    }

    companion object {
        /** Matches the "Max Entries" NumberSetting bounds. */
        const val MIN_LIMIT = 3
        const val MAX_LIMIT = 25

        val SCORE_ORDER: Comparator<PlayerScoreEntry> = Comparator.comparing(PlayerScoreEntry::value)
            .reversed()
            .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER)

        /**
         * Compacts long plain numeric scores ("12500" -> "12.5k") while
         * leaving styled or non-numeric formats untouched.
         */
        private fun compactScore(formatted: Component, rawValue: Int): Component {
            val text = formatted.string
            if (text.length < 5 || text.any { it !in '0'..'9' }) return formatted
            val value = rawValue.toLong()
            return when {
                value >= 1_000_000L -> Component.literal(oneDecimal(value / 1_000_000.0) + "M")
                value >= 10_000L -> Component.literal(oneDecimal(value / 1_000.0) + "k")
                else -> formatted
            }
        }

        private fun oneDecimal(d: Double): String {
            val rounded = round(d * 10.0).toLong()
            val whole = rounded / 10
            val frac = rounded % 10
            return if (frac == 0L) whole.toString() else "$whole.$frac"
        }
    }
}
