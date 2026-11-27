package com.sixeyes.client.util.combat

import net.minecraft.core.Holder
import net.minecraft.util.Mth
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import kotlin.math.max
import kotlin.math.min

object ExplosionUtil {

    private val ARMOR_SLOTS = arrayOf(
        EquipmentSlot.FEET,
        EquipmentSlot.LEGS,
        EquipmentSlot.CHEST,
        EquipmentSlot.HEAD
    )

    /**
     * Calculates the raycast exposure (0.0 to 1.0) between an explosion point and an entity's bounding box.
     * Supports hypothetical ghost blocks (e.g. newly placed obsidian) and ignored blocks (e.g. blocks being mined).
     */
    fun getExposure(
        explosionPos: Vec3,
        entity: Entity,
        level: Level,
        ghostBlock: net.minecraft.core.BlockPos? = null,
        ignoredBlock: net.minecraft.core.BlockPos? = null
    ): Double {
        val box = entity.boundingBox
        val minX = box.minX
        val minY = box.minY
        val minZ = box.minZ
        val maxX = box.maxX
        val maxY = box.maxY
        val maxZ = box.maxZ

        val midY = (minY + maxY) * 0.5

        // Sample 12 representative points across the bounding box (corners + middle heights)
        val xPoints = doubleArrayOf(minX + 0.05, maxX - 0.05)
        val yPoints = doubleArrayOf(minY + 0.05, midY, maxY - 0.05)
        val zPoints = doubleArrayOf(minZ + 0.05, maxZ - 0.05)

        var nonOccluded = 0
        var total = 0

        val ghostAABB = if (ghostBlock != null) net.minecraft.world.phys.AABB(ghostBlock) else null

        for (x in xPoints) {
            for (y in yPoints) {
                for (z in zPoints) {
                    val point = Vec3(x, y, z)

                    // If a ghost block would occlude this ray, treat as occluded
                    if (ghostAABB != null && ghostAABB.clip(explosionPos, point).isPresent) {
                        total++
                        continue
                    }

                    val hit = level.clip(
                        ClipContext(
                            explosionPos,
                            point,
                            ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE,
                            entity
                        )
                    )
                    if (hit.type == HitResult.Type.MISS) {
                        nonOccluded++
                    } else if (ignoredBlock != null && hit.type == HitResult.Type.BLOCK && hit.blockPos == ignoredBlock) {
                        // The obstruction is the block being mined, re-clip past it
                        val dir = point.subtract(explosionPos)
                        val step = if (dir.lengthSqr() > 1e-4) dir.normalize().scale(0.05) else Vec3.ZERO
                        val secondHit = level.clip(
                            ClipContext(
                                hit.location.add(step),
                                point,
                                ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE,
                                entity
                            )
                        )
                        if (secondHit.type == HitResult.Type.MISS) {
                            nonOccluded++
                        }
                    }
                    total++
                }
            }
        }

        return if (total > 0) nonOccluded.toDouble() / total.toDouble() else 0.0
    }

    /**
     * Calculates realistic explosion damage against a LivingEntity taking into account:
     * - Raycast terrain exposure (with ghost / ignored block simulation)
     * - Distance impact formula
     * - Armor & Armor Toughness reduction
     * - Resistance potion effect
     * - Protection & Blast Protection enchantments
     */
    fun calculateDamage(
        explosionPos: Vec3,
        target: LivingEntity,
        power: Double = 6.0,
        level: Level,
        ghostBlock: net.minecraft.core.BlockPos? = null,
        ignoredBlock: net.minecraft.core.BlockPos? = null
    ): Double {
        val radius = power * 2.0
        val dist = target.position().distanceTo(explosionPos)
        if (dist > radius) return 0.0

        val exposure = getExposure(explosionPos, target, level, ghostBlock, ignoredBlock)
        if (exposure <= 0.0) return 0.0

        val impact = (1.0 - (dist / radius)) * exposure
        var damage = (impact * impact + impact) / 2.0 * 7.0 * radius + 1.0

        // Armor reduction: CombatRules formula
        val armor = target.armorValue.toDouble()
        val toughness = target.getAttributeValue(Attributes.ARMOR_TOUGHNESS)
        val f = 2.0 + toughness / 4.0
        val f1 = (armor - damage / f).coerceIn(armor * 0.2, 20.0)
        damage *= (1.0 - f1 / 25.0)

        // Resistance potion effect (-20% per level)
        val resistance = target.getEffect(MobEffects.RESISTANCE)
        if (resistance != null) {
            val resLevel = resistance.amplifier + 1
            damage *= (1.0 - resLevel * 0.2).coerceAtLeast(0.0)
        }

        // Protection / Blast Protection enchantments
        var epf = 0
        for (slot in ARMOR_SLOTS) {
            val armorStack = target.getItemBySlot(slot)
            if (armorStack.isEmpty) continue
            val enchantments = armorStack.enchantments
            for (holder in enchantments.keySet()) {
                val key = holder.unwrapKey().orElse(null)?.identifier()?.path?.lowercase() ?: ""
                val lvl = enchantments.getLevel(holder)
                if (key.contains("blast_protection")) {
                    epf += lvl * 2
                } else if (key.contains("protection")) {
                    epf += lvl
                }
            }
        }
        val epfFactor = min(20, epf) / 25.0
        damage *= (1.0 - epfFactor)

        return max(0.0, damage)
    }
}
