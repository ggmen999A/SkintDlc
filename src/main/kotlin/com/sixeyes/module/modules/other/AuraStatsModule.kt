package com.sixeyes.module.modules.other

import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.combat.AuraTelemetry
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.combat.HitAuraModule
import com.sixeyes.module.modules.combat.legit.LegitAcceptanceCriteria
import com.sixeyes.module.modules.combat.legit.LegitAuraModule
import sweetie.evaware.flora.api.Commando
import java.io.File

/**
 * Baseline benchmark for aura configurations: swing/hit counters and click
 * interval profile, read from [AuraTelemetry]. Enabling HitAura or LegitAura
 * starts a fresh sample; the numbers stay on screen after disabling so two runs
 * can be compared back to back (see `legit-aura-plan.md`, phase 0).
 */
object AuraStatsModule : Module(
    name = "AuraStats",
    category = OTHER,
    description = "Swing/hit counters and click interval profile for the active aura",
    subCategory = SubCategory.DEBUG
) {
    val showHud by boolean(
        name = "Show HUD",
        value = true,
        description = "Draw the counters on screen"
    )

    val logToFile by boolean(
        name = "Log To File",
        value = false,
        description = "Append a summary line to logs/aura-stats.log when a sample ends"
    )

    private var wasActive = false

    /** Telemetry of the aura that is currently running; LegitAura wins if both are on. */
    private fun activeTelemetry(): AuraTelemetry = when {
        LegitAuraModule.isEnabled() -> LegitAuraModule.telemetry
        else -> HitAuraModule.telemetry
    }

    private fun anyAuraActive(): Boolean = HitAuraModule.isEnabled() || LegitAuraModule.isEnabled()

    override fun onEnable() {
        wasActive = anyAuraActive()
    }

    override fun onDisable() {
        dumpIfNeeded()
    }

    override fun reset() {
        wasActive = anyAuraActive()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        val active = anyAuraActive()
        if (wasActive && !active) {
            dumpIfNeeded()
        }
        wasActive = active
    }

    private fun dumpIfNeeded() {
        if (!logToFile) return
        val line: String = if (LegitAuraModule.isEnabled()) {
            val snapshot = LegitAuraModule.statsSnapshot()
            if (snapshot.clicks == 0) return
            snapshot.summary() + " " + LegitAcceptanceCriteria.report(LegitAuraModule.acceptance())
        } else {
            val snapshot = HitAuraModule.telemetry.snapshot()
            if (snapshot.swings == 0) return
            snapshot.summary()
        }
        runCatching {
            val file = File(mc.gameDirectory, "logs/aura-stats.log")
            file.parentFile?.mkdirs()
            file.appendText("${System.currentTimeMillis()} $line\n")
        }
    }

    @Commando
    fun onRender(event: OverlayRenderEvent) {
        if (!showHud) return
        val snapshot = activeTelemetry().snapshot()
        if (snapshot.swings == 0) return

        val matrix = MatrixControl.matrix4fStack
        val labelColor = Color4b(170, 175, 190, 230)
        val valueColor = when {
            snapshot.hits == 0 -> Color4b(255, 185, 30, 240)
            snapshot.hitRate < 0.7f -> Color4b(255, 120, 60, 240)
            else -> Color4b(120, 235, 140, 240)
        }

        val lines = mutableListOf(
            "AuraStats  ${snapshot.label}",
            "swings ${snapshot.swings}  hits ${snapshot.hits}  hr ${(snapshot.hitRate * 100.0f).toInt()}%",
            "interval ${fmt(snapshot.meanIntervalMs)}ms  std ${fmt(snapshot.stdIntervalMs)}  cv ${fmt(snapshot.intervalCv)}",
            "spm ${fmt(snapshot.swingsPerMinute)}  last ${snapshot.lastIntervalMs}ms  unconf ${snapshot.unconfirmed}"
        )
        if (LegitAuraModule.isEnabled()) {
            lines += LegitAuraModule.statsSnapshot().hudLines()
            lines += LegitAcceptanceCriteria.hudLine(LegitAuraModule.acceptance())
            lines += "gate ${LegitAuraModule.lastGate}"
        }

        lines.forEachIndexed { index, line ->
            Fonts.google_sans_medium.drawString(
                matrix = matrix,
                text = line,
                x = 6.0f,
                y = 52.0f + index * 10.0f,
                size = 8.0f,
                color = if (index == 0) labelColor else valueColor,
                shadow = true,
                pipeline = ClientRenderPipeline.HUD_TEXT
            )
        }
    }

    private fun fmt(value: Float): String = String.format(java.util.Locale.ROOT, "%.2f", value)
}
