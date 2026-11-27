package com.sixeyes.module.modules.other

import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.client.util.rotation.RotationStats
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import sweetie.evaware.flora.api.Commando
import java.io.File

/**
 * Live telemetry for the legit rotation pipeline: samples the server rotation
 * each tick while a rotation is active and reports the same metrics an
 * anti-cheat derives from the aim trace (grid compliance, duplicate deltas,
 * velocity profile, delta autocorrelation).
 */
object RotationStatsModule : Module(
    name = "RotationStats",
    category = OTHER,
    description = "Live legit-rotation telemetry: grid compliance, duplicate deltas, autocorrelation",
    subCategory = SubCategory.DEBUG
) {
    val sampleSize by number(
        name = "Samples",
        value = 240.0,
        min = 60.0,
        max = 600.0,
        step = 20.0,
        precision = 0,
        description = "Ticks of aim trace kept for analysis"
    )

    val logToFile by boolean(
        name = "Log To File",
        value = false,
        description = "Append a summary line to logs/rotation-stats.log when a rotation segment ends"
    )

    private val trace = ArrayDeque<Rotation>()
    private var wasActive = false

    override fun onEnable() {
        trace.clear()
        wasActive = false
    }

    override fun onDisable() {
        trace.clear()
        wasActive = false
    }

    override fun reset() {
        trace.clear()
        wasActive = false
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!RotationManager.isActive()) {
            if (wasActive) {
                wasActive = false
                dumpSegment()
            }
            return
        }

        wasActive = true
        trace.addLast(RotationManager.getServerRotation())
        while (trace.size > sampleSize.toInt()) {
            trace.removeFirst()
        }
    }

    private fun dumpSegment() {
        if (!logToFile || trace.size < 2) return
        runCatching {
            val stats = RotationStats.of(trace.toList(), GCDUtil.getGCD())
            val file = File(mc.gameDirectory, "logs/rotation-stats.log")
            file.parentFile?.mkdirs()
            file.appendText("${System.currentTimeMillis()} ${stats.summary()}\n")
        }
    }

    @Commando
    fun onRender(event: OverlayRenderEvent) {
        if (trace.size < 2) return

        val stats = RotationStats.of(trace.toList(), GCDUtil.getGCD())

        val matrix = MatrixControl.matrix4fStack
        val labelColor = Color4b(170, 175, 190, 230)
        val valueColor = when {
            stats.offGridCount > 0 -> Color4b(255, 80, 80, 240)
            stats.duplicatePairs > 0 -> Color4b(255, 185, 30, 240)
            else -> Color4b(120, 235, 140, 240)
        }

        val lines = listOf(
            "RotationStats  samples=${trace.size}",
            "grid ${(stats.gridCompliance * 100.0f).toInt()}%  dup ${stats.duplicatePairs}  run ${stats.maxIdenticalRun}",
            "|d| mean ${"%.2f".format(stats.meanAbsAngle)}  std ${"%.2f".format(stats.angleStdDev)}  max ${"%.2f".format(stats.maxAbsAngle)}",
            "ac1 ${"%.2f".format(stats.lag1Autocorrelation)}  distinct ${"%.2f".format(stats.distinctRatio)}"
        )

        lines.forEachIndexed { index, line ->
            Fonts.google_sans_medium.drawString(
                matrix = matrix,
                text = line,
                x = 6.0f,
                y = 6.0f + index * 10.0f,
                size = 8.0f,
                color = if (index == 0) labelColor else valueColor,
                shadow = true,
                pipeline = ClientRenderPipeline.HUD_TEXT
            )
        }
    }
}
