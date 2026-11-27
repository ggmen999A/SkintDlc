package com.sixeyes.client.util.render.entity

import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.render.Box3DUtil
import com.sixeyes.client.util.render.ProjectedBox
import com.sixeyes.module.modules.combat.AntiBotModule
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap

/**
 * High-performance per-frame visual cache for entities.
 *
 * Eliminates redundant matrix multiplications, position interpolations and
 * frustum projections across ESPModule, BoxESPModule, TagsModule and TracersModule.
 */
data class CachedEntityVisual(
    val entity: Entity,
    val interpX: Double,
    val interpY: Double,
    val interpZ: Double,
    val minX: Double,
    val minY: Double,
    val minZ: Double,
    val maxX: Double,
    val maxY: Double,
    val maxZ: Double,
    val distanceSq: Double,
    val distance: Double,
    val projectedBox: ProjectedBox,
    val isVisibleLoS: Boolean,
    val isBot: Boolean
)

object EntityRenderCache {
    private val cache = ArrayList<CachedEntityVisual>(64)
    private val entityMap = ConcurrentHashMap<Int, CachedEntityVisual>()
    private val boxPool = ArrayDeque<ProjectedBox>(64)
    private var lastUpdateFrame = -1L
    private var lastPartialTicks = -1f

    fun clear() {
        for (item in cache) {
            boxPool.addLast(item.projectedBox)
        }
        cache.clear()
        entityMap.clear()
    }

    /**
     * Updates the entity visual cache for the current frame.
     * Guaranteed to compute once per frame even if invoked by multiple modules.
     */
    fun update(partialTicks: Float, force: Boolean = false) {
        val level = mc.level ?: return
        val camera = mc.gameRenderer.mainCamera()
        if (!camera.isInitialized) return
        val camPos = camera.position()

        val currentFrame = mc.level?.gameTime ?: 0L
        if (!force && currentFrame == lastUpdateFrame && kotlin.math.abs(partialTicks - lastPartialTicks) < 0.001f && cache.isNotEmpty()) {
            return
        }

        clear()
        lastUpdateFrame = currentFrame
        lastPartialTicks = partialTicks

        for (entity in level.entitiesForRendering()) {
            if (entity === mc.player) continue
            if (entity is LivingEntity && (!entity.isAlive || entity.isRemoved || entity.health <= 0f)) continue

            val interpX = Mth.lerp(partialTicks.toDouble(), entity.xo, entity.x)
            val interpY = Mth.lerp(partialTicks.toDouble(), entity.yo, entity.y)
            val interpZ = Mth.lerp(partialTicks.toDouble(), entity.zo, entity.z)

            val dx = interpX - camPos.x
            val dy = interpY - camPos.y
            val dz = interpZ - camPos.z
            val distSq = dx * dx + dy * dy + dz * dz

            // Skip entities beyond 256m for optimal render performance
            if (distSq > 256.0 * 256.0) continue

            val height = entity.bbHeight.toDouble()
            val halfW = entity.bbWidth.toDouble() * 0.5
            val minX = interpX - halfW
            val maxX = interpX + halfW
            val minY = interpY
            val maxY = interpY + height
            val minZ = interpZ - halfW
            val maxZ = interpZ + halfW

            val box = if (boxPool.isNotEmpty()) boxPool.removeLast() else ProjectedBox()
            val valid = Box3DUtil.project(box, minX, minY, minZ, maxX, maxY, maxZ)
            if (!valid) {
                boxPool.addLast(box)
                continue
            }

            val isLoS = if (entity is LivingEntity) !EntityTargetFilter.isOccluded(entity) else true
            val isBot = AntiBotModule.shouldHideFromTags(entity)

            val visual = CachedEntityVisual(
                entity = entity,
                interpX = interpX,
                interpY = interpY,
                interpZ = interpZ,
                minX = minX,
                minY = minY,
                minZ = minZ,
                maxX = maxX,
                maxY = maxY,
                maxZ = maxZ,
                distanceSq = distSq,
                distance = kotlin.math.sqrt(distSq),
                projectedBox = box,
                isVisibleLoS = isLoS,
                isBot = isBot
            )

            cache.add(visual)
            entityMap[entity.id] = visual
        }
    }

    fun getAll(): List<CachedEntityVisual> = cache

    fun get(entity: Entity): CachedEntityVisual? = entityMap[entity.id]
}
