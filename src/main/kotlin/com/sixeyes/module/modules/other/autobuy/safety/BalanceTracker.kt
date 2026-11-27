package com.sixeyes.module.modules.other.autobuy.safety

import com.sixeyes.client.extensions.mc
import com.sixeyes.module.modules.other.AuctionHelperModule
import net.minecraft.world.scores.DisplaySlot
import java.util.Locale
import java.util.regex.Pattern

object BalanceTracker {

    @Volatile
    var currentBalance: Double = -1.0
        private set

    private val BALANCE_KEYWORDS = listOf("баланс", "монет", "деньг", "филик", "balance", "coins", "money")
    private val BALANCE_LINE_PATTERN = Pattern.compile(
        """(?iu)(?:баланс|монет|деньг|филик|balance|coins|money)[a-zа-яё]*[\s:]*([$¤₽]?\s*[\d\s.,'’]+)\s*([kKmMbBкКмМтТ]|тыс\.?|млн\.?|млрд\.?)?"""
    )

    fun updateFromScoreboard() {
        val level = mc.level ?: return
        val scoreboard = level.scoreboard
        val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return

        for (scoreEntry in scoreboard.listPlayerScores(objective)) {
            val owner = scoreEntry.owner
            val team = scoreboard.getPlayersTeam(owner)
            val fullText = if (team != null) {
                "${team.playerPrefix.string}$owner${team.playerSuffix.string}"
            } else {
                owner
            }

            parseBalanceFromText(fullText)?.let {
                if (it > 0.0 && it.isFinite()) {
                    currentBalance = it
                    return
                }
            }
        }
    }

    fun parseBalanceFromText(rawText: String): Double? {
        val clean = AuctionHelperModule.stripFormatting(rawText).trim()
        val lower = clean.lowercase(Locale.ROOT)

        if (!BALANCE_KEYWORDS.any { lower.contains(it) }) return null

        val matcher = BALANCE_LINE_PATTERN.matcher(clean)
        if (matcher.find()) {
            val numRaw = matcher.group(1)?.replace(Regex("""[$¤₽\s]"""), "") ?: return null
            val suffix = matcher.group(2)
            return AuctionHelperModule.parseNumericToken(numRaw, suffix)
        }
        return null
    }

    fun canAfford(price: Double): Boolean {
        // If balance couldn't be detected yet, allow by default
        if (currentBalance < 0.0) return true
        return currentBalance >= price
    }

    fun setBalanceManual(balance: Double) {
        currentBalance = balance
    }
}
