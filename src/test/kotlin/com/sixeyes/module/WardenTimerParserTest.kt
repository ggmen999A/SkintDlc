package com.sixeyes.module

import com.sixeyes.module.modules.player.WardenTimerParser
import com.sixeyes.module.modules.player.WardenTimerParser.ParsedTimer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WardenTimerParserTest {

    @Test
    fun `parses colon countdown formats and color codes`() {
        assertEquals(ParsedTimer.Countdown(14), WardenTimerParser.parse("§6§lВарден Сундук §f- §e00:14"))
        assertEquals(ParsedTimer.Countdown(65), WardenTimerParser.parse("&#FFAA00Откроется через: &#FFFFFF01:05"))
        assertEquals(ParsedTimer.Countdown(3665), WardenTimerParser.parse("01:01:05"))
        assertEquals(ParsedTimer.OpenReady, WardenTimerParser.parse("§a00:00"))
    }

    @Test
    fun `parses russian and english unit formats`() {
        assertEquals(ParsedTimer.Countdown(12), WardenTimerParser.parse("§eДо открытия: 12 сек."))
        assertEquals(ParsedTimer.Countdown(90), WardenTimerParser.parse("§f1м 30с"))
        assertEquals(ParsedTimer.Countdown(75), WardenTimerParser.parse("1m 15s"))
        assertEquals(ParsedTimer.Countdown(9), WardenTimerParser.parse("9с"))
        assertEquals(ParsedTimer.Countdown(45), WardenTimerParser.parse("Таймер: 45"))
    }

    @Test
    fun `parses open ready states and multiline text display`() {
        assertEquals(ParsedTimer.OpenReady, WardenTimerParser.parse("§a§lОТКРЫТ!"))
        assertEquals(ParsedTimer.OpenReady, WardenTimerParser.parse("§aМожно открыть"))
        assertEquals(ParsedTimer.OpenReady, WardenTimerParser.parse("§2Бочка\n§aДоступен"))
        assertEquals(ParsedTimer.Countdown(8), WardenTimerParser.parse("§6Сундук Ур. 2\n§e00:08"))
    }

    @Test
    fun `ignores unrelated holograms and negative phrases`() {
        assertNull(WardenTimerParser.parse("§7Сундук Ур. 2"))
        assertNull(WardenTimerParser.parse("§fPlayer190"))
        assertNull(WardenTimerParser.parse("§cНе открыт"))
        assertNull(WardenTimerParser.parse("§eОткроется скоро"))
        assertNull(WardenTimerParser.parse("§cHP 20/20"))
    }

    @Test
    fun `formats duration cleanly`() {
        assertEquals("00:08", WardenTimerParser.formatDuration(8))
        assertEquals("01:25", WardenTimerParser.formatDuration(85))
        assertEquals("1:01:05", WardenTimerParser.formatDuration(3665))
    }
}
