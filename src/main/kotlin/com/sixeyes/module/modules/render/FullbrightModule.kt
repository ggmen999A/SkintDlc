package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.mc
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.client.renderer.state.LightmapRenderState
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import org.joml.Vector3f
import sweetie.evaware.flora.api.Commando

object FullbrightModule : Module(
    name = "Fullbright",
    category = RENDER,
    description = "Brightens the world to see clearly in darkness",
    subCategory = SubCategory.COSMETIC
) {
    enum class BrightMode(val displayName: String) {
        GAMMA("Gamma"),
        POTION("Night Vision")
    }

    val mode by enum(
        name = "Mode",
        defaultValue = BrightMode.GAMMA,
        nameMapper = { it.displayName },
        description = "Method used to illuminate dark areas"
    )

    val gammaValue by number(
        name = "Gamma",
        value = 16.0,
        min = 1.0,
        max = 25.0,
        step = 1.0,
        precision = 0,
        description = "Target brightness multiplier",
        isVisible = { mode == BrightMode.GAMMA }
    )

    private var appliedNightVision = false
    private var lightmapDirty = false
    private var lastAppliedActive = false
    private var lastAppliedMode: BrightMode? = null
    private var lastAppliedGamma = Double.NaN

    override fun onEnable() {
        lightmapDirty = true
        applyLight()
    }

    override fun onDisable() {
        lightmapDirty = true
        removeAppliedNightVision()
    }

    override fun onWorldChange() {
        super.onWorldChange()
        appliedNightVision = false
        lightmapDirty = true
    }

    fun isGammaActive(): Boolean = isEnabled() && mode == BrightMode.GAMMA

    fun consumeLightmapDirty(): Boolean {
        val active = isGammaActive()
        val stateChanged = active != lastAppliedActive ||
            (active && (lastAppliedMode != mode || lastAppliedGamma != gammaValue))
        if (!lightmapDirty && !stateChanged) {
            return false
        }
        lightmapDirty = false
        lastAppliedActive = active
        lastAppliedMode = if (active) mode else null
        lastAppliedGamma = if (active) gammaValue else Double.NaN
        return true
    }

    fun modifyLightmapState(state: LightmapRenderState) {
        val floor = (gammaValue / 16.0).coerceIn(0.08, 1.0).toFloat()
        val cur = state.ambientColor
        state.ambientColor = Vector3f(
            maxOf(cur.x(), floor),
            maxOf(cur.y(), floor),
            maxOf(cur.z(), floor)
        )
        state.brightness = maxOf(state.brightness, 1.0f)
    }

    private fun applyLight() {
        val p = mc.player ?: return
        when (mode) {
            BrightMode.GAMMA -> {
                removeAppliedNightVision()
            }
            BrightMode.POTION -> {
                if (!p.hasEffect(MobEffects.NIGHT_VISION)) {
                    p.addEffect(
                        MobEffectInstance(
                            MobEffects.NIGHT_VISION,
                            -1,
                            0,
                            false,
                            false,
                            false
                        )
                    )
                    appliedNightVision = true
                }
            }
        }
    }

    private fun removeAppliedNightVision() {
        if (!appliedNightVision) return
        mc.player?.let { p ->
            val existing = p.getEffect(MobEffects.NIGHT_VISION)
            if (existing != null && existing.isInfiniteDuration && existing.amplifier == 0) {
                p.removeEffect(MobEffects.NIGHT_VISION)
            }
        }
        appliedNightVision = false
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        applyLight()
    }
}
