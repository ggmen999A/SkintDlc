package com.sixeyes.module.modules.render

import com.sixeyes.client.util.other.color.Color4b
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.numbers.NumberFormat
import net.minecraft.network.chat.numbers.NumberFormatType
import net.minecraft.world.scores.PlayerScoreEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScoreboardLayoutCacheTest {

    private val fakeFormat = object : NumberFormat {
        override fun format(score: Int) = Component.literal(score.toString())
        override fun type(): NumberFormatType<*> = throw UnsupportedOperationException()
    }

    private val objective = Any()

    private fun entry(owner: String, value: Int, name: String = owner) =
        PlayerScoreEntry(owner, value, Component.literal(name), fakeFormat)

    private fun widthOf(component: Component) = component.string.length * 6

    private fun compute(
        cache: ScoreboardLayoutCache,
        entries: List<PlayerScoreEntry>,
        numbers: Boolean = true,
        hideSpacers: Boolean = false,
        compactNumbers: Boolean = false,
        limit: Int = 15,
        stamp: Int = 0
    ) = cache.compute(
        entries = entries,
        objectiveIdentity = objective,
        teamOf = { null },
        numberFormat = fakeFormat,
        title = Component.literal("Title"),
        widthOf = ::widthOf,
        colonWidth = 12,
        numbers = numbers,
        hideSpacers = hideSpacers,
        compactNumbers = compactNumbers,
        limit = limit,
        settingsStamp = stamp
    )

    @Test
    fun `test entries sorted by value descending with case-insensitive tiebreak`() {
        val cache = ScoreboardLayoutCache()
        val layout = compute(
            cache,
            listOf(entry("bob", 10), entry("carol", 30), entry("alice", 30), entry("dave", 25))
        )
        assertEquals(listOf("alice", "carol", "dave", "bob"), layout.lines.map { it.owner })
    }

    @Test
    fun `test identical input returns cached layout instance`() {
        val cache = ScoreboardLayoutCache()
        val entries = listOf(entry("alice", 30), entry("bob", 10))
        val first = compute(cache, entries)
        val second = compute(cache, entries)
        assertSame(first, second)
        val third = compute(cache, entries, stamp = 1)
        assertFalse(third === first, "settings stamp change must rebuild the layout")
    }

    @Test
    fun `test score change produces new revision and changed owners`() {
        val cache = ScoreboardLayoutCache()
        val first = compute(cache, listOf(entry("alice", 30), entry("bob", 10)))
        assertTrue(first.changedOwners.isEmpty())
        assertEquals(1, first.revision)

        val second = compute(cache, listOf(entry("alice", 30), entry("bob", 12)))
        assertEquals(setOf("bob"), second.changedOwners)
        assertEquals(first.revision + 1, second.revision)

        val third = compute(cache, listOf(entry("alice", 30), entry("bob", 12)))
        assertSame(second, third, "identical input is served from the cache")

        // A rebuild (settings stamp change) with unchanged values reports no deltas
        val rebuilt = compute(cache, listOf(entry("alice", 30), entry("bob", 12)), stamp = 7)
        assertTrue(rebuilt.changedOwners.isEmpty())
        assertEquals(second.revision + 1, rebuilt.revision)
    }

    @Test
    fun `test limit trims lowest scores`() {
        val cache = ScoreboardLayoutCache()
        val layout = compute(
            cache,
            listOf(
                entry("a", 50), entry("b", 40), entry("c", 30),
                entry("d", 20), entry("e", 10)
            ),
            limit = 3
        )
        assertEquals(listOf("a", "b", "c"), layout.lines.map { it.owner })
    }

    @Test
    fun `test limit is clamped to valid range`() {
        val cache = ScoreboardLayoutCache()
        val entries = (1..5).map { entry("p$it", it) }
        assertEquals(3, compute(cache, entries, limit = 0).lines.size)
        assertEquals(5, compute(cache, entries, limit = 99).lines.size)
    }

    @Test
    fun `test blank spacer lines hidden when hideSpacers enabled`() {
        val cache = ScoreboardLayoutCache()
        val entries = listOf(entry("spacer", 50, name = "   "), entry("real", 10))
        assertEquals(2, compute(cache, entries).lines.size)
        assertEquals(1, compute(cache, entries, hideSpacers = true).lines.size)
        assertEquals("real", compute(cache, entries, hideSpacers = true).lines[0].owner)
    }

    @Test
    fun `test compact numbers shorten long plain numeric scores`() {
        val cache = ScoreboardLayoutCache()
        val layout = compute(cache, listOf(entry("dave", 12500)), compactNumbers = true)
        assertEquals("12.5k", layout.lines[0].score.string)

        val millions = compute(cache, listOf(entry("dave", 2_400_000)), compactNumbers = true)
        assertEquals("2.4M", millions.lines[0].score.string)

        val short = compute(cache, listOf(entry("dave", 900)), compactNumbers = true)
        assertEquals("900", short.lines[0].score.string)
    }

    @Test
    fun `test numbers off drops score width from row measurement`() {
        val cache = ScoreboardLayoutCache()
        val entries = listOf(entry("alexandra", 30))
        val withNumbers = compute(cache, entries, numbers = true)
        val withoutNumbers = compute(cache, entries, numbers = false)

        assertEquals(12, withNumbers.lines[0].scoreWidth)
        assertEquals(0, withoutNumbers.lines[0].scoreWidth)
        assertTrue(withoutNumbers.maxRowWidth < withNumbers.maxRowWidth)
    }

    @Test
    fun `test maxRowWidth includes title width`() {
        val cache = ScoreboardLayoutCache()
        val layout = compute(cache, listOf(entry("x", 1)))
        // entry "x": name 6 px + colon 12 px + score 6 px = 24; title "Title" = 30 px
        assertEquals(24, layout.lines[0].nameWidth + 12 + layout.lines[0].scoreWidth)
        assertEquals(30, layout.maxRowWidth)
        val empty = compute(cache, emptyList())
        assertEquals(30, empty.titleWidth)
        assertEquals(30, empty.maxRowWidth)
    }

    @Test
    fun `test styled segments are visited per style`() {
        val segments = ArrayList<Pair<net.minecraft.network.chat.Style, String>>()
        val consumer = net.minecraft.network.chat.FormattedText.StyledContentConsumer<Any> { style, text ->
            segments.add(style to text)
            java.util.Optional.empty()
        }
        val plain = Component.literal("Hello")
        plain.visit(consumer, net.minecraft.network.chat.Style.EMPTY)
        assertEquals(1, segments.size)
        assertEquals("Hello", segments[0].second)

        segments.clear()
        val styled = Component.literal("Red ").withStyle(net.minecraft.ChatFormatting.RED)
            .append(Component.literal("Plain"))
        styled.visit(consumer, net.minecraft.network.chat.Style.EMPTY)
        assertEquals(2, segments.size)
        assertEquals("Red ", segments[0].second)
        assertEquals("Plain", segments[1].second)
    }

    @Test
    fun `test invalidate forces rebuild and clears value tracking`() {
        val cache = ScoreboardLayoutCache()
        val first = compute(cache, listOf(entry("alice", 30)))
        cache.invalidate()
        val second = compute(cache, listOf(entry("alice", 31)))
        // No previous value snapshot survives invalidation
        assertTrue(second.changedOwners.isEmpty())
        assertFalse(second === first)
    }

    @Test
    fun `test styled segment color applies base alpha over text color rgb`() {
        val styles = ArrayList<net.minecraft.network.chat.Style>()
        val consumer = net.minecraft.network.chat.FormattedText.StyledContentConsumer<Any> { style, _ ->
            styles.add(style)
            java.util.Optional.empty()
        }
        Component.literal("R").withStyle(net.minecraft.ChatFormatting.RED)
            .visit(consumer, net.minecraft.network.chat.Style.EMPTY)

        val base = Color4b(255, 255, 255, 128)
        val color = styledSegmentColor(styles[0], base)

        // TextColor.value is RGB-only (alpha byte 0); the resolved color must
        // keep the RGB and inherit the base color's alpha instead of 0.
        assertEquals(128, color.a)
        assertEquals(0xFF, color.r)
        assertEquals(0x55, color.g)
        assertEquals(0x55, color.b)
    }

    @Test
    fun `test unstyled segments fall back to the base color`() {
        val base = Color4b(-1)
        val color = styledSegmentColor(net.minecraft.network.chat.Style.EMPTY, base)
        assertEquals(base.argb, color.argb)
    }
}
