package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.mc
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.module.Module
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.HumanoidArm
import sweetie.evaware.flora.api.Commando
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

object ViewModelModule : Module(
    name = "ViewModel",
    category = RENDER,
    description = "Adjust hand positions, scale, swing speed, sway, and 12 custom animations",
    subCategory = SubCategory.COSMETIC
) {
    enum class SwingMode(val displayName: String) {
        CLASSIC_1_8("1.8 BlockHit"),
        SMOOTH("Smooth"),
        SLIDE_1_7("1.7 Slide"),
        SLASH("Slash"),
        STAB("Stab"),
        CHOP("Chop"),
        HAMMER("Hammer"),
        HOOK("Hook"),
        LOOP("Loop"),
        DOUBLE_TAP("Double Tap"),
        PUSH("Push"),
        SPIN("Spin")
    }

    // Main Hand settings
    val mainX by number(
        name = "Main X",
        value = 0.0,
        min = -2.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Horizontal offset for main hand"
    )

    val mainY by number(
        name = "Main Y",
        value = 0.0,
        min = -2.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Vertical offset for main hand"
    )

    val mainZ by number(
        name = "Main Z",
        value = 0.0,
        min = -2.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Forward/backward offset for main hand"
    )

    val mainScale by number(
        name = "Main Scale",
        value = 1.0,
        min = 0.2,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Scale factor for main hand item"
    )

    // Off Hand settings
    val offX by number(
        name = "Off X",
        value = 0.0,
        min = -2.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Horizontal offset for off hand"
    )

    val offY by number(
        name = "Off Y",
        value = 0.0,
        min = -2.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Vertical offset for off hand"
    )

    val offZ by number(
        name = "Off Z",
        value = 0.0,
        min = -2.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Forward/backward offset for off hand"
    )

    val offScale by number(
        name = "Off Scale",
        value = 1.0,
        min = 0.2,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Scale factor for off hand item"
    )

    // Custom Swing settings
    val customSwing by boolean(
        name = "Custom Swing",
        value = true,
        description = "Enable custom item swing animations"
    )

    val swingMode by enum(
        name = "Swing Mode",
        defaultValue = SwingMode.CLASSIC_1_8,
        nameMapper = { it.displayName },
        description = "Custom swing animation style",
        isVisible = { customSwing }
    )

    val swingStrength by number(
        name = "Swing Strength",
        value = 35.0,
        min = 10.0,
        max = 90.0,
        step = 5.0,
        precision = 0,
        description = "Intensity of swing rotation",
        isVisible = { customSwing }
    )

    val swingSpeed by number(
        name = "Swing Speed",
        value = 1.0,
        min = 0.2,
        max = 3.0,
        step = 0.1,
        precision = 1,
        description = "Swing animation speed multiplier",
        isVisible = { customSwing }
    )

    val combatOnly by boolean(
        name = "Combat Only",
        value = false,
        description = "Only use custom swing animations during combat",
        isVisible = { customSwing }
    )

    val sway by number(
        name = "Sway",
        value = 0.6,
        min = 0.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Hand inertia lag when rotating camera (0 = off)"
    )

    val swayRoll by boolean(
        name = "Sway Roll",
        value = true,
        description = "Tilt weapon into rotational turns for natural banking",
        isVisible = { sway > 0.0 }
    )

    val jumpDip by boolean(
        name = "Jump Dip",
        value = true,
        description = "Physical inertia dip when jumping or landing",
        isVisible = { sway > 0.0 }
    )

    val swaySmoothness by number(
        name = "Sway Damping",
        value = 7.0,
        min = 3.0,
        max = 15.0,
        step = 0.5,
        precision = 1,
        description = "Damping rate for camera sway inertia",
        isVisible = { sway > 0.0 }
    )

    enum class HurtCamMode(val displayName: String) {
        OFF("Off"),
        SMOOTH("Smooth Directional"),
        SUBTLE("Subtle"),
        VANILLA("Vanilla")
    }

    val hurtCamMode by enum(
        name = "HurtCam Mode",
        defaultValue = HurtCamMode.SMOOTH,
        nameMapper = { it.displayName },
        description = "Directional camera wobble when damaged"
    )

    val hurtCamStrength by number(
        name = "HurtCam Strength",
        value = 1.0,
        min = 0.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Intensity multiplier for camera damage tilt",
        isVisible = { hurtCamMode != HurtCamMode.OFF }
    )

    // Sway state
    private var swayX: Float = 0f
    private var swayY: Float = 0f
    private var dipY: Float = 0f
    private var lastYaw: Float = Float.NaN
    private var lastPitch: Float = Float.NaN
    private var lastNs: Long = 0L
    private var lastStrike: Long = 0L

    override fun onEnable() {
        resetState()
    }

    override fun onDisable() {
        resetState()
    }

    override fun reset() {
        resetState()
    }

    private fun resetState() {
        swayX = 0f
        swayY = 0f
        dipY = 0f
        lastYaw = Float.NaN
        lastPitch = Float.NaN
        lastNs = 0L
        lastStrike = 0L
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        val p = event.packet
        if (p is ServerboundAttackPacket || p is ServerboundInteractPacket) {
            lastStrike = System.currentTimeMillis()
        }
    }

    private fun inCombat(): Boolean {
        if (System.currentTimeMillis() - lastStrike < 3000L) return true
        val target = mc.crosshairPickEntity
        return target != null && target.isAlive
    }

    private fun applySway(poseStack: PoseStack, side: Float) {
        val swayStrength = sway.toFloat()
        if (swayStrength <= 0.0f) return
        val player = mc.player ?: return

        val now = System.nanoTime()
        val dt = if (lastNs == 0L) 0.016f else ((now - lastNs).toFloat() / 1_000_000_000f).coerceIn(0.001f, 0.1f)
        lastNs = now

        val yaw = player.yRot
        val pitch = player.xRot

        if (!lastYaw.isNaN() && !lastPitch.isNaN()) {
            swayX = Mth.clamp(swayX + Mth.wrapDegrees(yaw - lastYaw) * 0.08f, -6.0f, 6.0f)
            swayY = Mth.clamp(swayY + (pitch - lastPitch) * 0.08f, -5.0f, 5.0f)
        }

        lastYaw = yaw
        lastPitch = pitch

        val decayRate = swaySmoothness.toFloat().coerceAtLeast(1.0f)
        val decay = exp((-dt * decayRate).toDouble()).toFloat()
        swayX *= decay
        swayY *= decay

        // Jump & land inertia vertical dip
        if (jumpDip) {
            val vy = player.deltaMovement.y.toFloat()
            if (!player.onGround()) {
                if (vy > 0.05f) {
                    dipY = Mth.clamp(dipY + vy * 0.15f, -2.5f, 3.0f)
                } else if (vy < -0.1f) {
                    dipY = Mth.clamp(dipY + vy * 0.08f, -2.5f, 3.0f)
                }
            }
            val dipDecay = exp((-dt * 8.0f).toDouble()).toFloat()
            dipY *= dipDecay
            poseStack.translate(0.0f, -dipY * 0.015f * swayStrength, 0.0f)
        }

        poseStack.translate(-swayX * 0.006f * swayStrength, swayY * 0.005f * swayStrength, 0.0f)
        poseStack.rotateDegrees(Axis.YP, -swayX * 0.8f * swayStrength)
        poseStack.rotateDegrees(Axis.XP, swayY * 0.45f * swayStrength)
        if (swayRoll) {
            poseStack.rotateDegrees(Axis.ZP, -swayX * 0.45f * swayStrength * side)
        }
    }

    fun handleHurtCam(cameraRenderState: CameraRenderState, poseStack: PoseStack): Boolean {
        if (!isEnabled()) return false

        val entityState = cameraRenderState.entityRenderState
        if (!entityState.isLiving) return false

        // Preserve vanilla death camera roll if dying
        if (entityState.isDeadOrDying) {
            val deathTime = entityState.deathTime.coerceAtMost(20.0f)
            val roll = 40.0f - 8000.0f / (deathTime + 200.0f)
            poseStack.rotateDegrees(Axis.ZP, roll)
            return true
        }

        val hurtTime = entityState.hurtTime
        if (hurtTime <= 0.0f) return true

        val mode = hurtCamMode
        if (mode == HurtCamMode.OFF) return true

        val hurtDuration = entityState.hurtDuration.coerceAtLeast(1).toFloat()
        val hurtDir = entityState.hurtDir
        val progress = (hurtTime / hurtDuration).coerceIn(0f, 1f)
        val strength = hurtCamStrength.toFloat()

        when (mode) {
            HurtCamMode.VANILLA -> {
                val wave = (sin(progress * PI) * sin(progress * PI) * sin(progress * PI) * sin(progress * PI)).toFloat()
                poseStack.rotateDegrees(Axis.YP, -hurtDir)
                poseStack.rotateDegrees(Axis.ZP, -wave * 14.0f * strength)
                poseStack.rotateDegrees(Axis.YP, hurtDir)
            }
            HurtCamMode.SMOOTH -> {
                val impulse = (sin(progress * PI) * (1.0f - progress * 0.25f)).toFloat()
                poseStack.rotateDegrees(Axis.YP, -hurtDir)
                poseStack.rotateDegrees(Axis.ZP, -impulse * 8.5f * strength)
                poseStack.rotateDegrees(Axis.XP, impulse * 2.2f * strength)
                poseStack.rotateDegrees(Axis.YP, hurtDir)
            }
            HurtCamMode.SUBTLE -> {
                val impulse = sin(progress * PI).toFloat()
                poseStack.rotateDegrees(Axis.YP, -hurtDir)
                poseStack.rotateDegrees(Axis.ZP, -impulse * 3.2f * strength)
                poseStack.rotateDegrees(Axis.YP, hurtDir)
            }
            HurtCamMode.OFF -> {}
        }
        return true
    }

    fun applyPosition(poseStack: PoseStack, hand: InteractionHand) {
        if (!isEnabled()) return
        applySway(poseStack, if (hand == InteractionHand.MAIN_HAND) 1f else -1f)

        if (hand == InteractionHand.MAIN_HAND) {
            poseStack.translate(mainX.toFloat(), mainY.toFloat(), mainZ.toFloat())
        } else {
            poseStack.translate(offX.toFloat(), offY.toFloat(), offZ.toFloat())
        }
    }

    fun applyScale(poseStack: PoseStack, hand: InteractionHand) {
        if (!isEnabled()) return

        val s = if (hand == InteractionHand.MAIN_HAND) mainScale.toFloat() else offScale.toFloat()
        if (s != 1.0f) {
            poseStack.scale(s, s, s)
        }
    }

    fun modifySwingDuration(baseDuration: Int): Int {
        if (!isEnabled() || !customSwing) return baseDuration
        val speed = swingSpeed.toFloat().coerceAtLeast(0.1f)
        return (baseDuration.toFloat() / speed).roundToInt().coerceAtLeast(1)
    }

    private fun crest(p: Float, peak: Float): Float {
        if (p <= 0.0f || p >= 1.0f) return 0.0f
        return if (p < peak) {
            val f1 = 1.0f - p / peak
            1.0f - f1 * f1 * f1
        } else {
            val f = (p - peak) / (1.0f - peak)
            1.0f - f * f * (3.0f - 2.0f * f)
        }
    }

    fun applyCustomSwing(poseStack: PoseStack, arm: HumanoidArm, swingProgress: Float): Boolean {
        if (!isEnabled() || !customSwing) return false
        if (combatOnly && !inCombat()) return false

        val p = swingProgress.coerceIn(0f, 1f)
        if (p <= 0.0001f || p >= 0.9999f) return false

        val side = if (arm == HumanoidArm.RIGHT) 1f else -1f
        val g = Mth.sin((Mth.sqrt(p).toDouble() * PI))
        val anim = sin(p.toDouble() * PI).toFloat()
        val strength = swingStrength.toFloat()
        val intensity = (strength / 35.0f).coerceIn(0.2f, 3.0f)

        val f1 = p * p * (3.0f - 2.0f * p)
        val f2 = sin(Mth.sqrt(f1).toDouble() * PI).toFloat()
        val f3 = sin(f1.toDouble() * f1 * PI).toFloat()

        when (swingMode) {
            SwingMode.CLASSIC_1_8 -> {
                poseStack.translate(side * -0.18f * g, 0.06f * g, -0.08f * g)
                poseStack.rotateDegrees(Axis.YP, side * 45.0f)
                poseStack.rotateDegrees(Axis.ZP, side * -18.0f * g)
                poseStack.rotateDegrees(Axis.XP, -(50.0f + strength * 0.9f) * g)
                poseStack.rotateDegrees(Axis.YP, side * (-45.0f + 28.0f * g))
            }
            SwingMode.SMOOTH -> {
                poseStack.rotateDegrees(Axis.YP, side * (45.0f + f3 * -20.0f))
                poseStack.rotateDegrees(Axis.ZP, side * f2 * -20.0f)
                poseStack.rotateDegrees(Axis.XP, f2 * -(70.0f + strength * 0.4f))
                poseStack.rotateDegrees(Axis.YP, side * -45.0f)
            }
            SwingMode.SLIDE_1_7 -> {
                poseStack.translate(side * -0.12f * f2, -0.12f * f2, 0.0f)
                poseStack.rotateDegrees(Axis.YP, side * 45.0f)
                poseStack.rotateDegrees(Axis.ZP, side * f2 * -30.0f)
                poseStack.rotateDegrees(Axis.XP, f2 * -(40.0f + strength * 0.6f))
                poseStack.rotateDegrees(Axis.YP, side * -45.0f)
            }
            SwingMode.SLASH -> {
                val f = crest(p, 0.3f) * intensity
                poseStack.translate(side * -0.3f * f, 0.05f * sin(PI * p.toDouble()).toFloat() * intensity, -0.1f * f)
                poseStack.rotateDegrees(Axis.ZP, side * 64.0f * f)
                poseStack.rotateDegrees(Axis.XP, side * 48.0f * f)
                poseStack.rotateDegrees(Axis.YP, -14.0f * f)
            }
            SwingMode.STAB -> {
                val f4 = sin(f1.toDouble() * PI).toFloat() * intensity
                poseStack.translate(side * -0.05f * f4, 0.05f * f4, -0.35f * f4)
                poseStack.rotateDegrees(Axis.XP, f4 * -(18.0f + strength * 0.3f))
            }
            SwingMode.CHOP -> {
                poseStack.rotateDegrees(Axis.YP, side * 30.0f)
                poseStack.rotateDegrees(Axis.XP, f2 * -(110.0f + strength * 0.5f))
                poseStack.rotateDegrees(Axis.YP, side * -30.0f)
            }
            SwingMode.HAMMER -> {
                val fH1 = if (p < 0.28f) sin((PI * p / 0.28f).toDouble()).toFloat() * intensity else 0.0f
                val fH2 = if (p <= 0.18f) 0.0f else crest((p - 0.18f) / 0.82f, 0.28f) * intensity
                poseStack.translate(side * -0.06f * fH2, 0.16f * fH1 - 0.1f * fH2, 0.06f * fH1 - 0.24f * fH2)
                poseStack.rotateDegrees(Axis.YP, 30.0f * fH1 - 105.0f * fH2)
                poseStack.rotateDegrees(Axis.XP, side * (10.0f + strength * 0.2f) * fH2)
            }
            SwingMode.HOOK -> {
                val fH = crest(p, 0.42f)
                val fH1 = fH * fH * intensity
                val fH2 = fH * intensity
                poseStack.translate(side * -0.1f * fH2, -0.24f * fH2, -0.06f * fH2)
                poseStack.rotateDegrees(Axis.XP, side * -(100.0f + strength * 0.4f) * fH2)
                poseStack.rotateDegrees(Axis.ZP, side * 30.0f * fH1)
                poseStack.rotateDegrees(Axis.YP, -25.0f * fH2)
            }
            SwingMode.LOOP -> {
                val ang = PI * 2.0 * p
                val cosVal = cos(ang).toFloat()
                val sinVal = sin(ang).toFloat()
                val sinHalf = sin(PI * p).toFloat() * intensity
                val f4 = 0.17f * intensity
                poseStack.translate(side * f4 * 0.6f * (cosVal - 1.0f), f4 * sinVal, -0.12f * sinHalf)
                poseStack.rotateDegrees(Axis.XP, side * (40.0f + strength * 0.3f) * sinVal * intensity)
                poseStack.rotateDegrees(Axis.YP, -40.0f * sinHalf)
            }
            SwingMode.DOUBLE_TAP -> {
                val sinVal = sin(PI * 2.0 * p).toFloat()
                val fDT = sinVal * sinVal * (if (p < 0.5f) 1.0f else 0.65f) * intensity
                poseStack.translate(side * -0.08f * fDT, 0.06f * fDT, -0.1f * fDT)
                poseStack.rotateDegrees(Axis.ZP, side * 26.0f * fDT)
                poseStack.rotateDegrees(Axis.YP, -(50.0f + strength * 0.3f) * fDT)
                poseStack.rotateDegrees(Axis.XP, side * -22.0f * fDT)
            }
            SwingMode.PUSH -> {
                val fP = (0.5f - 0.5f * cos(PI * 2.0 * p).toFloat()) * intensity
                poseStack.translate(0.0f, -0.06f * fP, -0.1f * fP)
                poseStack.rotateDegrees(Axis.YP, -(24.0f + strength * 0.4f) * fP)
                poseStack.rotateDegrees(Axis.ZP, side * 10.0f * fP)
            }
            SwingMode.SPIN -> {
                val rot = p * 360.0f
                val tilt = strength * 0.35f * anim
                poseStack.translate(side * -0.10f * anim, 0.04f * anim, -0.16f * anim)
                poseStack.rotateDegrees(Axis.YP, side * (45.0f + tilt))
                poseStack.rotateDegrees(Axis.ZP, side * -10.0f * anim)
                poseStack.rotateDegrees(Axis.XP, -rot)
                poseStack.rotateDegrees(Axis.YP, side * -45.0f)
            }
        }
        return true
    }
}
