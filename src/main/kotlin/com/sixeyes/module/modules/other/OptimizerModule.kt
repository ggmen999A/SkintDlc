package com.sixeyes.module.modules.other

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.OTHER
import com.sixeyes.client.extensions.mc
import com.sixeyes.module.Module
import com.sixeyes.module.modules.render.FullbrightModule
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Camera
import net.minecraft.client.CloudStatus
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.WeatherEffectRenderer
import net.minecraft.client.renderer.blockentity.state.SignRenderState
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.client.renderer.state.level.WeatherRenderState
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.ExperienceOrb
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.decoration.GlowItemFrame
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.world.entity.decoration.painting.Painting
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.block.entity.BeaconBlockEntity
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.phys.Vec3

object OptimizerModule : Module(
    name = "Optimizer",
    category = OTHER,
    description = "Optimizes SixEyes HUD, clouds, sky, entities, shadows and particles without modifying Minecraft settings",
    subCategory = SubCategory.MISC
) {
    enum class WeatherMode(val displayName: String) {
        VANILLA("Vanilla"),
        LIGHT("Light"),
        OFF("Off");

        override fun toString(): String = displayName
    }

    enum class CloudMode(val displayName: String) {
        VANILLA("Vanilla"),
        FAST("Fast"),
        OFF("Off");

        override fun toString(): String = displayName
    }

    enum class HudBlurMode(val displayName: String) {
        VANILLA("Full"),
        FAST("Quarter"),
        OFF("Off");

        override fun toString(): String = displayName
    }

    // --- HUD / Shader Optimization (SixEyes + Vanilla HUD) ---

    val fastHud by boolean(
        name = "Fast HUD",
        value = true,
        description = "Reduces multi-shell SDF bloom and extra glass highlight quads on HUD widgets"
    )

    val hudBlurMode by enum(
        name = "HUD Blur",
        defaultValue = HudBlurMode.FAST,
        nameMapper = { it.displayName },
        description = "Quarter-res 20Hz blur cache or completely disables live backdrop blur passes"
    )

    val noVignette by boolean(
        name = "Skip Vignette",
        value = true,
        description = "Skips fullscreen vanilla vignette overlay pass without changing video settings"
    )

    // --- World GPU Optimization ---

    val cloudMode by enum(
        name = "Clouds",
        defaultValue = CloudMode.FAST,
        nameMapper = { it.displayName },
        description = "Forces flat fast clouds with trimmed range or disables cloud passes"
    )

    val fastCloudRange by number(
        name = "Cloud Range",
        value = 24.0,
        min = 8.0,
        max = 64.0,
        step = 4.0,
        precision = 0,
        unit = "ch",
        description = "Maximum cloud mesh distance in Fast Clouds mode",
        isVisible = { cloudMode == CloudMode.FAST }
    )

    val fastSky by boolean(
        name = "No Stars",
        value = true,
        description = "Skips drawing 1500 night star quads in SkyRenderer"
    )

    val weatherMode by enum(
        name = "Weather Render",
        defaultValue = WeatherMode.LIGHT,
        nameMapper = { it.displayName },
        description = "Thins or skips rain/snow columns without changing Minecraft video settings"
    )

    // --- Entity / BlockEntity / Shadow / Particle Optimization (Zero-allocation O(1) hot path) ---

    val entityCull by boolean(
        name = "Smart Entity Cull",
        value = true,
        description = "O(1) squared-distance and dot-product back-culling for non-player entities"
    )

    val entityDistance by number(
        name = "Entity Distance",
        value = 48.0,
        min = 16.0,
        max = 128.0,
        step = 4.0,
        precision = 0,
        unit = "m",
        description = "Max render distance for mobs, animals and projectiles",
        isVisible = { entityCull }
    )

    val itemDistance by number(
        name = "Item / XP Distance",
        value = 24.0,
        min = 8.0,
        max = 64.0,
        step = 2.0,
        precision = 0,
        unit = "m",
        description = "Max render distance for dropped items and XP orbs",
        isVisible = { entityCull }
    )

    val decorDistance by number(
        name = "Decor Distance",
        value = 32.0,
        min = 8.0,
        max = 64.0,
        step = 4.0,
        precision = 0,
        unit = "m",
        description = "Max render distance for armor stands, item frames, paintings and displays",
        isVisible = { entityCull }
    )

    val fovBackCull by boolean(
        name = "FOV Back Cull",
        value = true,
        description = "Skips extracting non-player entities behind the camera without sqrt overhead",
        isVisible = { entityCull }
    )

    val fastDroppedItems by boolean(
        name = "Fast Dropped Items",
        value = true,
        description = "Renders 1 mesh per ground item stack instead of up to 5 stacked copies"
    )

    val blockEntityCull by boolean(
        name = "BlockEntity Cull",
        value = true,
        description = "Limits extraction distance for chests, signs, banners and skulls (beacons exempt)"
    )

    val blockEntityDistance by number(
        name = "BlockEntity Dist",
        value = 32.0,
        min = 12.0,
        max = 64.0,
        step = 4.0,
        precision = 0,
        unit = "m",
        description = "Max render distance for block entities",
        isVisible = { blockEntityCull }
    )

    val signTextDistance by number(
        name = "Sign Text Dist",
        value = 16.0,
        min = 4.0,
        max = 48.0,
        step = 2.0,
        precision = 0,
        unit = "m",
        description = "Max distance to render sign text glyphs",
        isVisible = { blockEntityCull }
    )

    val optimizeShadows by boolean(
        name = "Fast Shadows",
        value = true,
        description = "Skips ground shadow geometry for items, orbs, projectiles, decor and distant entities"
    )

    val shadowDistance by number(
        name = "Shadow Distance",
        value = 10.0,
        min = 2.0,
        max = 16.0,
        step = 1.0,
        precision = 0,
        unit = "m",
        description = "Max distance for entity ground shadow extraction",
        isVisible = { optimizeShadows }
    )

    val optimizeLayers by boolean(
        name = "Mob Layer Cull",
        value = true,
        description = "Skips armor and equipment layers on distant non-player entities"
    )

    val layerDistance by number(
        name = "Layer Distance",
        value = 28.0,
        min = 10.0,
        max = 64.0,
        step = 2.0,
        precision = 0,
        unit = "m",
        description = "Max distance for non-player entity layers",
        isVisible = { optimizeLayers }
    )

    val optimizeParticles by boolean(
        name = "Particle Limiter",
        value = true,
        description = "O(1) active particle cap and distance spawn culling"
    )

    val maxParticles by number(
        name = "Max Particles",
        value = 350.0,
        min = 50.0,
        max = 2000.0,
        step = 50.0,
        precision = 0,
        description = "Hard limit on active particles across all groups",
        isVisible = { optimizeParticles }
    )

    val particleDistance by number(
        name = "Particle Distance",
        value = 24.0,
        min = 8.0,
        max = 64.0,
        step = 2.0,
        precision = 0,
        unit = "m",
        description = "Max distance from camera to spawn new particles",
        isVisible = { optimizeParticles }
    )

    val throttleLightmap by boolean(
        name = "Throttle Lightmap",
        value = true,
        description = "Reduces lightmap updates from 20Hz to 5Hz (auto-yields when Iris is active)"
    )

    val unfocusedCap by boolean(
        name = "Unfocused FPS Cap",
        value = true,
        description = "Limits FPS when the game window is unfocused without modifying video settings"
    )

    val unfocusedFps by number(
        name = "Unfocused Limit",
        value = 15.0,
        min = 5.0,
        max = 60.0,
        step = 5.0,
        precision = 0,
        unit = "fps",
        description = "Target framerate when the game window is in the background",
        isVisible = { unfocusedCap }
    )

    object Compat {
        private val loader: FabricLoader by lazy { FabricLoader.getInstance() }
        val hasSodium: Boolean by lazy { loader.isModLoaded("sodium") }
        val hasIris: Boolean by lazy { loader.isModLoaded("iris") }
        val hasEntityCulling: Boolean by lazy { loader.isModLoaded("entityculling") }
        val hasMoreCulling: Boolean by lazy { loader.isModLoaded("moreculling") }
        val hasImmediatelyFast: Boolean by lazy { loader.isModLoaded("immediatelyfast") }
        val hasLithium: Boolean by lazy { loader.isModLoaded("lithium") }
        val hasFerriteCore: Boolean by lazy { loader.isModLoaded("ferritecore") }
    }

    private val skipShadowTypes: ReferenceOpenHashSet<EntityType<*>> by lazy {
        ReferenceOpenHashSet<EntityType<*>>(24).apply {
            add(EntityTypes.ITEM)
            add(EntityTypes.EXPERIENCE_ORB)
            add(EntityTypes.ARMOR_STAND)
            add(EntityTypes.ARROW)
            add(EntityTypes.SPECTRAL_ARROW)
            add(EntityTypes.TRIDENT)
            add(EntityTypes.SNOWBALL)
            add(EntityTypes.EGG)
            add(EntityTypes.ENDER_PEARL)
            add(EntityTypes.EXPERIENCE_BOTTLE)
            add(EntityTypes.SPLASH_POTION)
            add(EntityTypes.LINGERING_POTION)
            add(EntityTypes.BLOCK_DISPLAY)
            add(EntityTypes.ITEM_DISPLAY)
            add(EntityTypes.TEXT_DISPLAY)
            add(EntityTypes.ITEM_FRAME)
            add(EntityTypes.GLOW_ITEM_FRAME)
        }
    }

    private var lightmapTickCounter = 0

    // Per-frame cached primitives (avoids per-entity/particle mainCamera() & sqrt calls)
    private var frameCameraValid = false
    private var frameCamX = 0.0
    private var frameCamY = 0.0
    private var frameCamZ = 0.0
    private var frameFwdX = 0.0
    private var frameFwdY = 0.0
    private var frameFwdZ = 0.0
    private var cachedPlayer: LocalPlayer? = null
    private var cachedCameraEntity: Entity? = null

    private var entityDistSq = 48.0 * 48.0
    private var itemDistSq = 24.0 * 24.0
    private var decorDistSq = 32.0 * 32.0
    private var blockEntityDistSq = 32.0 * 32.0
    private var signTextDistSq = 16.0 * 16.0
    private var shadowDistSq = 10.0 * 10.0
    private var layerDistSq = 28.0 * 28.0
    private var particleDistSq = 24.0 * 24.0
    private var cachedMaxParticles = 350

    override fun onDisable() {
        lightmapTickCounter = 0
        frameCameraValid = false
        cachedPlayer = null
        cachedCameraEntity = null
    }

    override fun reset() {
        lightmapTickCounter = 0
        frameCameraValid = false
        cachedPlayer = null
        cachedCameraEntity = null
    }

    fun updateFrame(camera: Camera?) {
        if (!isEnabled()) {
            frameCameraValid = false
            return
        }

        if (camera != null && camera.isInitialized) {
            val pos = camera.position()
            val fwd = camera.forwardVector()
            frameCamX = pos.x
            frameCamY = pos.y
            frameCamZ = pos.z
            frameFwdX = fwd.x().toDouble()
            frameFwdY = fwd.y().toDouble()
            frameFwdZ = fwd.z().toDouble()
            frameCameraValid = true
        } else {
            frameCameraValid = false
        }

        cachedPlayer = mc.player
        cachedCameraEntity = mc.cameraEntity

        val ed = entityDistance
        entityDistSq = ed * ed
        val id = itemDistance
        itemDistSq = id * id
        val dd = decorDistance
        decorDistSq = dd * dd
        val bed = blockEntityDistance
        blockEntityDistSq = bed * bed
        val sd = signTextDistance
        signTextDistSq = sd * sd
        val shd = shadowDistance
        shadowDistSq = shd * shd
        val ld = layerDistance
        layerDistSq = ld * ld
        val pd = particleDistance
        particleDistSq = pd * pd
        cachedMaxParticles = maxParticles.toInt()
    }

    fun shouldSkipEntityRender(entity: Entity, camX: Double, camY: Double, camZ: Double): Boolean {
        if (!isEnabled() || !entityCull) return false

        // Never cull players, camera entity, bosses, glowing entities, or mounted vehicle
        if (entity is Player || entity === cachedCameraEntity || entity is EnderDragon || entity is WitherBoss) {
            return false
        }
        if (entity.isCurrentlyGlowing) return false
        val player = cachedPlayer
        if (player != null && entity.hasIndirectPassenger(player)) {
            return false
        }

        val dx = entity.x - camX
        val dy = entity.y - camY
        val dz = entity.z - camZ
        val distSq = dx * dx + dy * dy + dz * dz

        val limitSq = when (entity) {
            is ItemEntity, is ExperienceOrb -> itemDistSq
            is ArmorStand, is ItemFrame, is GlowItemFrame, is Painting, is Display -> decorDistSq
            else -> entityDistSq
        }
        if (distSq > limitSq) {
            return true
        }

        // Exact sqrt-free back-hemisphere check: dot / len < -0.25  <=>  dot < 0 && dot^2 > 0.0625 * distSq
        if (fovBackCull && frameCameraValid && distSq > 100.0) {
            val dot = dx * frameFwdX + dy * frameFwdY + dz * frameFwdZ
            if (dot < 0.0 && dot * dot > 0.0625 * distSq) {
                return true
            }
        }

        return false
    }

    fun shouldSimplifyItemClusters(): Boolean = isEnabled() && fastDroppedItems

    fun shouldSkipBlockEntity(blockEntity: BlockEntity, camPos: Vec3?): Boolean {
        if (!isEnabled() || !blockEntityCull) return false
        if (blockEntity is BeaconBlockEntity) return false

        val cx: Double
        val cy: Double
        val cz: Double
        if (camPos != null) {
            cx = camPos.x
            cy = camPos.y
            cz = camPos.z
        } else if (frameCameraValid) {
            cx = frameCamX
            cy = frameCamY
            cz = frameCamZ
        } else {
            return false
        }

        val pos = blockEntity.blockPos
        val dx = pos.x + 0.5 - cx
        val dy = pos.y + 0.5 - cy
        val dz = pos.z + 0.5 - cz
        return dx * dx + dy * dy + dz * dz > blockEntityDistSq
    }

    fun shouldSkipSignText(state: SignRenderState): Boolean {
        if (!isEnabled() || !blockEntityCull || !frameCameraValid) return false
        val pos = state.blockPos
        val dx = pos.x + 0.5 - frameCamX
        val dy = pos.y + 0.5 - frameCamY
        val dz = pos.z + 0.5 - frameCamZ
        return dx * dx + dy * dy + dz * dz > signTextDistSq
    }

    fun shouldSkipEntityShadow(state: EntityRenderState): Boolean {
        if (!isEnabled() || !optimizeShadows) return false
        if (state.distanceToCameraSq > shadowDistSq) return true
        return skipShadowTypes.contains(state.entityType)
    }

    fun shouldSkipLivingLayers(state: LivingEntityRenderState): Boolean {
        if (!isEnabled() || !optimizeLayers) return false
        if (state.distanceToCameraSq <= layerDistSq) return false
        return state.entityType !== EntityTypes.PLAYER
    }

    fun shouldSkipParticleSpawn(x: Double, y: Double, z: Double, currentParticleCount: Int): Boolean {
        if (!isEnabled() || !optimizeParticles) return false
        if (currentParticleCount >= maxParticles.toInt()) return true

        if (frameCameraValid) {
            val dx = x - frameCamX
            val dy = y - frameCamY
            val dz = z - frameCamZ
            if (dx * dx + dy * dy + dz * dz > particleDistSq) {
                return true
            }
        }
        return false
    }

    fun shouldSkipParticleAdd(currentParticleCount: Int): Boolean {
        if (!isEnabled() || !optimizeParticles) return false
        return currentParticleCount >= maxParticles.toInt()
    }

    fun shouldThrottleLightmapTick(): Boolean {
        if (!isEnabled() || !throttleLightmap) return false
        if (Compat.hasIris) return false
        if (FullbrightModule.isEnabled()) return false
        val player = cachedPlayer ?: mc.player ?: return false
        if (player.isUnderWater) return false

        lightmapTickCounter++
        return (lightmapTickCounter and 3) != 0
    }

    fun shouldCancelWeatherExtract(): Boolean =
        isEnabled() && weatherMode == WeatherMode.OFF

    fun thinWeatherState(state: WeatherRenderState) {
        if (!isEnabled() || weatherMode != WeatherMode.LIGHT) return
        thinColumnList(state.rainColumns)
        thinColumnList(state.snowColumns)
    }

    private fun thinColumnList(list: MutableList<WeatherEffectRenderer.ColumnInstance>) {
        val size = list.size
        if (size <= 4) return
        var writeIdx = 0
        for (i in 0 until size step 2) {
            list[writeIdx++] = list[i]
        }
        if (writeIdx < size) {
            list.subList(writeIdx, size).clear()
        }
    }

    fun shouldFastHudSurface(): Boolean = isEnabled() && fastHud

    fun activeHudBlurMode(): HudBlurMode = if (isEnabled()) hudBlurMode else HudBlurMode.VANILLA

    fun shouldFastBlur(): Boolean = isEnabled() && hudBlurMode == HudBlurMode.FAST

    fun shouldSkipVignette(): Boolean = isEnabled() && noVignette

    fun shouldSkipStars(): Boolean = isEnabled() && fastSky

    fun activeCloudMode(): CloudMode = if (isEnabled()) cloudMode else CloudMode.VANILLA

    fun getFastCloudRangeLimit(): Int = fastCloudRange.toInt().coerceIn(8, 64)

    fun shouldThrottleUnfocused(): Boolean =
        isEnabled() && unfocusedCap && !mc.isWindowActive

    fun getUnfocusedFpsLimit(): Int = unfocusedFps.toInt().coerceIn(5, 60)
}
