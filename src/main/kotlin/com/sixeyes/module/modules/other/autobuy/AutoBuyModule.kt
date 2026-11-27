package com.sixeyes.module.modules.other.autobuy

import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PacketReceiveEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.other.autobuy.engine.AutoBuyController
import com.sixeyes.module.modules.other.autobuy.engine.ExecutionPipeline
import com.sixeyes.module.modules.other.autobuy.filter.AutoBuyServer
import com.sixeyes.module.modules.other.autobuy.filter.presets.ServerPresets
import com.sixeyes.module.modules.other.autobuy.safety.BalanceTracker
import com.sixeyes.module.modules.other.autobuy.safety.CaptchaGuard
import com.sixeyes.module.modules.other.autobuy.telemetry.AutoBuyTelemetry
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket
import sweetie.evaware.flora.api.Commando

object AutoBuyModule : Module(
    name = "AutoBuy",
    category = OTHER,
    description = "Intelligent auction sniper with anti-scam for FunTime, HolyWorld, FillCube",
    subCategory = SubCategory.MISC
) {
    val server by mode(
        name = "Server",
        value = "Auto",
        modes = listOf("Auto", "FunTime", "HolyWorld", "FillCube", "ReallyWorld", "SpookyTime"),
        description = "Target server profile for item presets & price formatting"
    )

    val execMode by enum(
        name = "Execution",
        defaultValue = ExecutionPipeline.ExecutionMode.RAGE,
        description = "Rage (0ms instant click) vs Legit (Gaussian humanized delay)"
    )

    val reactionDelay by number(
        name = "Reaction Delay",
        value = 140.0,
        min = 80.0,
        max = 350.0,
        step = 5.0,
        precision = 0,
        description = "Base delay for humanized clicks in Legit mode (ms)",
        isVisible = { execMode == ExecutionPipeline.ExecutionMode.LEGIT }
    )

    val refreshDelay by number(
        name = "Refresh Delay",
        value = 500.0,
        min = 250.0,
        max = 2000.0,
        step = 50.0,
        precision = 0,
        description = "Delay between automatic auction refresh clicks (ms)"
    )

    val autoConfirm by boolean(
        name = "Auto Confirm",
        value = true,
        description = "Automatically solve and click purchase confirmation menus"
    )

    val autoRefresh by boolean(
        name = "Auto Refresh",
        value = true,
        description = "Automatically click refresh button in auction house"
    )

    val unitPrice by boolean(
        name = "Unit Price",
        value = true,
        description = "Evaluate by price per 1 piece when stack > 1"
    )

    val loadPresets by boolean(
        name = "Load Presets",
        value = true,
        description = "Automatically load meta item targets for the selected server on enable"
    )

    val showHud by boolean(
        name = "HUD Info",
        value = true,
        description = "Display AutoBuy session statistics on screen"
    )

    val controller = AutoBuyController()

    override fun onEnable() {
        super.onEnable()
        val srv = AutoBuyServer.fromString(server)
        controller.server = srv
        controller.executionMode = execMode
        controller.reactionDelayMs = reactionDelay.toLong()
        controller.refreshDelayMs = refreshDelay.toLong()
        controller.autoConfirm = autoConfirm
        controller.autoRefresh = autoRefresh
        controller.unitPriceMode = unitPrice

        if (loadPresets) {
            controller.targets = ServerPresets.getPresetsForServer(srv)
        }
        controller.reset()
        CaptchaGuard.reset()
    }

    override fun onDisable() {
        super.onDisable()
        controller.reset()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled()) return
        val srv = AutoBuyServer.fromString(server)
        controller.server = srv
        controller.executionMode = execMode
        controller.reactionDelayMs = reactionDelay.toLong()
        controller.refreshDelayMs = refreshDelay.toLong()
        controller.autoConfirm = autoConfirm
        controller.autoRefresh = autoRefresh
        controller.unitPriceMode = unitPrice

        controller.onTick()
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (!isEnabled()) return
        val packet = event.packet
        if (packet is ClientboundSystemChatPacket) {
            val content = packet.content().string
            CaptchaGuard.checkChatMessage(content)
        } else if (packet is ClientboundOpenScreenPacket) {
            controller.handlePacketOpenScreen(packet.containerId, packet.title.string)
        } else if (packet is ClientboundContainerSetContentPacket) {
            if (autoConfirm) {
                com.sixeyes.client.extensions.mc.execute {
                    controller.handlePacketConfirmation(packet.containerId, packet.items)
                }
            }
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (!isEnabled() || !showHud) return

        val matrix = MatrixControl.matrix4fStack
        val font = Fonts.google_sans_medium
        val fontSize = 7.0f

        val title = "AutoBuy [${server} | ${execMode}]"
        val stats = AutoBuyTelemetry.getSummary()
        val balanceStr = if (BalanceTracker.currentBalance >= 0.0) {
            "Balance: ${BalanceTracker.currentBalance.toLong()}$"
        } else {
            "Balance: Tracking..."
        }

        val x = 6.0f
        val y = 140.0f
        val w = maxOf(font.getWidth(title, fontSize), font.getWidth(stats, fontSize), font.getWidth(balanceStr, fontSize)) + 8f
        val h = 28.0f

        RenderUtils.roundedRect(
            matrix = matrix,
            x = x - 2f,
            y = y - 2f,
            width = w,
            height = h,
            color = Color4b(18, 18, 18, 200),
            radius = 3.0f,
            pipeline = ClientRenderPipeline.POPUP_RECT
        )

        font.drawString(
            matrix = matrix,
            text = title,
            x = x,
            y = y,
            size = fontSize,
            color = Color4b(0, 255, 170, 255),
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        font.drawString(
            matrix = matrix,
            text = stats,
            x = x,
            y = y + 8.5f,
            size = fontSize,
            color = Color4b.WHITE,
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )

        font.drawString(
            matrix = matrix,
            text = balanceStr,
            x = x,
            y = y + 17f,
            size = fontSize,
            color = Color4b(255, 215, 0, 255),
            shadow = false,
            pipeline = ClientRenderPipeline.POPUP_TEXT
        )
    }
}
