package com.sixeyes.module.modules.combat.hitaura.rotation.impl

import com.sixeyes.client.util.rotation.GCDUtil
import com.sixeyes.client.util.rotation.RayTraceUtil
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.module.modules.combat.hitaura.rotation.RotationStrategy
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.*

/**
 * Freedon — киллаура на базе SpookyAnka, но плавнее и более хуманизированная.
 *
 * База SpookyAnka сохранена: человеческие оффсеты точки, скорость по трейсу,
 * моментум, GCD-снаппинг шагов, aim-hold, коррекция движения.
 * Отличия (плавность / хуманизация):
 * 1. Ниже базовая скорость доводки и потолки шага: yaw ~18°/тик, pitch ~10°/тик.
 * 2. Переходы модификатора скорости медленнее (лерп x0.35) — вообще нет ступенек.
 * 3. Шаги дополнительно сглаживаются экспоненциальным сглаживанием (EMA).
 * 4. Более выраженные gaussian-оффсеты + микропокачивание по синусоиде (дрожь руки).
 * 5. Ease-in на смену цели длиннее (3-4 тика) и с рандомной реакцией.
 * 6. Микропаузы-заминки: иногда ротация на тик почти останавливается,
 *    как у человека, отвлёкшегося/передумавшего (без гейта ударов).
 * 7. Затихающий overshoot: после большой довороты лёгкий перелёт с откатом.
 */
class FreedonRotation : RotationStrategy("Freedon", keepTicks = 1) {

    companion object {
        private const val MAX_YAW_STEP = 18.0f
        private const val MAX_PITCH_STEP = 10.0f
    }

    private var lastTarget: LivingEntity? = null
    private var lastDeltaYaw = 0.0f
    private var lastDeltaPitch = 0.0f
    private var smoothModifier = 0.08f
    private var reactionTicks = 0

    private var humanOffsetX = 0.0f
    private var humanOffsetY = 0.0f
    private var lastNoiseTime = 0L

    // Перелёт (overshoot)
    private var overshootYaw = 0.0f
    private var overshootPitch = 0.0f
    private var overshootActive = false

    // Микропауза-заминка
    private var hesitateTicks = 0

    // Фаза микропокачивания
    private var swayStart = 0L
    private var isInitialized = false

    override fun reset() {
        lastTarget = null
        lastDeltaYaw = 0.0f
        lastDeltaPitch = 0.0f
        smoothModifier = 0.08f
        reactionTicks = 0
        humanOffsetX = 0.0f
        humanOffsetY = 0.0f
        lastNoiseTime = 0L
        overshootYaw = 0.0f
        overshootPitch = 0.0f
        overshootActive = false
        hesitateTicks = 0
        isInitialized = false
        swayStart = 0L
    }

    override fun calculate(
        current: Rotation,
        ideal: Rotation,
        deltaYaw: Float,
        deltaPitch: Float,
        totalAngle: Float,
        target: LivingEntity,
        speed: Float,
        tickCounter: Int
    ): Rotation {
        val now = System.currentTimeMillis()
        val rng = ThreadLocalRandom.current()

        if (!isInitialized) {
            isInitialized = true
            swayStart = now
            lastNoiseTime = now
        }

        if (target != lastTarget) {
            lastTarget = target
            humanOffsetX = (rng.nextFloat() - 0.5f) * 1.8f
            humanOffsetY = (rng.nextFloat() - 0.5f) * 1.0f
            reactionTicks = 3 + rng.nextInt(2)
            overshootActive = false
            overshootYaw = 0.0f
            overshootPitch = 0.0f
        }

        // Дрожь руки: тихие gaussian-шаги оффсета, чуть чаще и крупнее чем в Ankе
        if (now - lastNoiseTime > 120 + rng.nextInt(160)) {
            humanOffsetX = rng.nextGaussian().toFloat() * 0.26f
            humanOffsetY = rng.nextGaussian().toFloat() * 0.17f
            lastNoiseTime = now
        }

        // Микропокачивание по синусоиде — лёгкий "дыхательный" свэй при удержании прицела
        val swayT = (now - swayStart) * 0.001f
        val swayX = (sin(swayT * 2.1f + sin(swayT * 0.53f) * 1.7f) * 0.35f)
        val swayY = (sin(swayT * 1.3f) * 0.18f)

        var targetYaw = Mth.wrapDegrees(ideal.yaw + humanOffsetX + swayX)
        targetYaw = Mth.wrapDegrees(targetYaw + overshootYaw)
        val targetPitch = (ideal.pitch + humanOffsetY + swayY + overshootPitch).coerceIn(-90.0f, 90.0f)

        val dYaw = Mth.wrapDegrees(targetYaw - current.yaw)
        val dPitch = targetPitch - current.pitch
        val distance = hypot(dYaw, dPitch)

        val hasTrace = RayTraceUtil.isLookingAtEntity(
            target = target,
            rotation = current,
            range = 3.0,
            throughWalls = true
        )

        // Заминка: изредка человеческая пауза перед доворотой (ротация замедляется, удары не гейтятся)
        if (hesitateTicks == 0 && distance > 6.0f && rng.nextFloat() < 0.012f) {
            hesitateTicks = 1 + rng.nextInt(2)
        }

        // Модификатор как в Ankе, но переход к нему ещё плавнее (лерп x0.35)
        val wantModifier = if (hasTrace) {
            0.055f + (rng.nextFloat() * 0.03f)
        } else {
            0.11f + (rng.nextFloat() * 0.06f)
        }
        smoothModifier += (wantModifier - smoothModifier) * 0.35f

        var stepYaw = dYaw * smoothModifier
        var stepPitch = dPitch * smoothModifier * 0.8f

        // Aim-hold: уже смотрим в бокс — гасим шаги, к КД стоим на цели
        if (hasTrace && distance < 3.0f) {
            stepYaw *= 0.28f
            stepPitch *= 0.28f
        }

        // Моментум с чуть более тяжёлой инерцией
        stepYaw = stepYaw * 0.55f + (lastDeltaYaw * 0.45f)
        stepPitch = stepPitch * 0.55f + (lastDeltaPitch * 0.45f)

        // Ease-in реакции на новую цель — дольше и мягче, чем в Ankе
        if (reactionTicks > 0) {
            val ease = 0.35f + (reactionTicks * 0.1f)
            stepYaw *= ease
            stepPitch *= ease
            reactionTicks--
        }

        // Заминка гасит шаг почти до нуля (передумал / отвлёкся)
        if (hesitateTicks > 0) {
            stepYaw *= 0.08f
            stepPitch *= 0.08f
            hesitateTicks--
        }

        // Потолки шага (ниже, чем в Ankе)
        val speedScale = (speed / 60.0f).coerceIn(0.5f, 1.5f)
        val maxYaw = MAX_YAW_STEP * speedScale
        val maxPitch = MAX_PITCH_STEP * speedScale
        stepYaw = stepYaw.coerceIn(-maxYaw, maxYaw)
        stepPitch = stepPitch.coerceIn(-maxPitch, maxPitch)

        // Overshoot: при большой довороте слегка перелетаем цель, затем затихающий откат
        if (!overshootActive && distance > 12.0f && abs(stepYaw) > 8.0f && rng.nextFloat() < 0.18f) {
            overshootYaw = (rng.nextFloat() - 0.3f) * 2.2f
            overshootPitch = (rng.nextFloat() - 0.5f) * 1.2f
            overshootActive = true
        } else if (overshootActive) {
            overshootYaw *= 0.72f
            overshootPitch *= 0.72f
            if (abs(overshootYaw) < 0.05f && abs(overshootPitch) < 0.05f) {
                overshootActive = false
                overshootYaw = 0.0f
                overshootPitch = 0.0f
            }
        }

        lastDeltaYaw = stepYaw
        lastDeltaPitch = stepPitch

        // GCD grid snapping
        val gcd = GCDUtil.getGCD()
        if (gcd > 1e-6f) {
            val mX = (stepYaw / gcd).roundToInt()
            val mY = (stepPitch / gcd).roundToInt()

            if (mX == 0 && mY == 0) {
                return current
            }

            val finalYaw = current.yaw + (mX * gcd)
            val finalPitch = (current.pitch + (mY * gcd)).coerceIn(-90.0f, 90.0f)
            return Rotation(finalYaw, finalPitch)
        }

        return Rotation(
            current.yaw + stepYaw,
            (current.pitch + stepPitch).coerceIn(-90.0f, 90.0f)
        )
    }
}
