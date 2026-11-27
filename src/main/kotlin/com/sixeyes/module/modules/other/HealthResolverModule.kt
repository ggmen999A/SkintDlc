package com.sixeyes.module.modules.other

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.extensions.mc
import com.sixeyes.module.Module
import net.minecraft.network.chat.numbers.StyledFormat
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.Objective
import net.minecraft.world.scores.ScoreHolder
import net.minecraft.world.scores.Scoreboard
import net.minecraft.world.scores.criteria.ObjectiveCriteria
import kotlin.math.max

object HealthResolverModule : Module(
    name = "HealthResolver",
    category = OTHER,
    description = "Parses real player HP from server Scoreboard (ReallyWorld, HolyWorld, FunTime)",
    subCategory = SubCategory.MISC
) {
    enum class ResolveSource(val displayName: String) {
        AUTO("Auto"),
        BELOW_NAME("Below Name"),
        TAB_LIST("Tab List");

        override fun toString(): String = displayName
    }

    val source by enum(
        name = "Source",
        defaultValue = ResolveSource.AUTO,
        description = "Where to read server-side player health from"
    )

    val scoreboardIncludesAbsorption by boolean(
        name = "Scoreboard + Absorption",
        value = true,
        description = "Treat scoreboard HP as total health (prevents double-counting absorption hearts)"
    )

    private val LEGACY_FORMAT_REGEX = Regex("§.")
    private val HEX_FORMAT_REGEX = Regex("&#[0-9a-fA-F]{6}")
    private val NUMBER_REGEX = Regex("([0-9]+(?:[.,][0-9]+)?)")

    private val POSITIVE_HINTS = listOf("hp", "health", "хп", "здоров", "❤", "♥", "❥", "❣", "серд")
    private val NEGATIVE_HINTS = listOf("ms", "мс", "ping", "пинг", "fps", "cps", "kill", "death", "elo", "coin", "bal", "lvl", "$", "₽", "%")

    fun resolveScoreboardHealth(entity: LivingEntity): Float? {
        if (!isEnabled()) return null
        if (entity !is Player || entity === mc.player) return null
        val level = mc.level ?: return null
        val scoreboard = level.scoreboard

        return when (source) {
            ResolveSource.AUTO -> {
                readObjectiveHealth(scoreboard, entity, DisplaySlot.BELOW_NAME)
                    ?: readObjectiveHealth(scoreboard, entity, DisplaySlot.LIST)
            }
            ResolveSource.BELOW_NAME -> readObjectiveHealth(scoreboard, entity, DisplaySlot.BELOW_NAME)
            ResolveSource.TAB_LIST -> readObjectiveHealth(scoreboard, entity, DisplaySlot.LIST)
        }
    }

    fun getHealth(entity: LivingEntity): Float {
        if (!entity.isAlive || entity.health <= 0f) return 0f
        val resolved = resolveScoreboardHealth(entity) ?: return entity.health
        return if (scoreboardIncludesAbsorption) {
            max(0f, resolved - entity.absorptionAmount)
        } else {
            resolved
        }
    }

    fun getTotalHealth(entity: LivingEntity): Float {
        if (!entity.isAlive || entity.health <= 0f) return 0f
        val resolved = resolveScoreboardHealth(entity)
        if (resolved != null) {
            return if (scoreboardIncludesAbsorption) {
                max(resolved, entity.absorptionAmount)
            } else {
                resolved + entity.absorptionAmount
            }
        }
        return entity.health + entity.absorptionAmount
    }

    fun getHealthProgress(entity: LivingEntity): Float {
        val maxHp = entity.maxHealth.coerceAtLeast(1f)
        return (getHealth(entity) / maxHp).coerceIn(0f, 1f)
    }

    private fun readObjectiveHealth(scoreboard: Scoreboard, player: Player, slot: DisplaySlot): Float? {
        val objective = scoreboard.getDisplayObjective(slot) ?: return null
        val scoreInfo = scoreboard.getPlayerScoreInfo(player as ScoreHolder, objective) ?: return null

        val format = objective.numberFormatOrDefault(StyledFormat.NO_STYLE)
        val formattedText = scoreInfo.formatValue(format).string
        val parsed = parseObjectiveValue(
            objectiveTitle = objective.displayName.string,
            objectiveName = objective.name,
            isHeartsRender = objective.renderType == ObjectiveCriteria.RenderType.HEARTS,
            formattedText = formattedText,
            rawValue = scoreInfo.value(),
            allowNeutralBelowName = (slot == DisplaySlot.BELOW_NAME)
        ) ?: return null

        // Ignore uninitialized 0-score entries before a player actually takes damage
        if (parsed == 0f && player.hurtTime == 0 && player.health >= player.maxHealth) {
            return null
        }
        return parsed
    }

    internal fun parseObjectiveValue(
        objectiveTitle: String,
        objectiveName: String,
        isHeartsRender: Boolean,
        formattedText: String,
        rawValue: Int,
        allowNeutralBelowName: Boolean
    ): Float? {
        val cleanTitle = stripFormatting(objectiveTitle).lowercase()
        val cleanName = stripFormatting(objectiveName).lowercase()
        val cleanValueText = stripFormatting(formattedText)
        val lowerValue = cleanValueText.lowercase()

        val hasPositiveHint = isHeartsRender ||
            POSITIVE_HINTS.any { cleanTitle.contains(it) || cleanName.contains(it) || lowerValue.contains(it) }

        val hasNegativeHint = NEGATIVE_HINTS.any {
            cleanTitle.contains(it) || cleanName.contains(it) || lowerValue.contains(it)
        }

        if (hasNegativeHint && !hasPositiveHint) return null
        if (!hasPositiveHint && !allowNeutralBelowName) return null

        val parsedFromText = parseHealthNumber(cleanValueText)
        val value = parsedFromText ?: if (hasPositiveHint || (allowNeutralBelowName && rawValue > 0)) {
            rawValue.toFloat()
        } else {
            return null
        }

        if (!value.isFinite() || value < 0f || value > 1000f) return null
        return value
    }

    internal fun stripFormatting(input: String): String {
        return input
            .replace(HEX_FORMAT_REGEX, "")
            .replace(LEGACY_FORMAT_REGEX, "")
            .trim()
    }

    internal fun parseHealthNumber(cleanText: String): Float? {
        if (cleanText.isEmpty()) return null
        val match = NUMBER_REGEX.find(cleanText) ?: return null
        return match.groupValues[1].replace(',', '.').toFloatOrNull()
    }
}
