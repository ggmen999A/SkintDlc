package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.listener.listeners.RenderListener
import com.sixeyes.client.ui.widget.UIColors
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.HandRenderContext
import com.sixeyes.client.util.render.HandShaderRenderer
import com.sixeyes.module.Module

object HandShaderModule : Module(
    name = "HandShader",
    category = RENDER,
    description = "Next-Gen 3D Hand Shaders with Dual Kawase Bloom, Weapon Trails, Smart Segmentation, and Combat Kinetics",
    subCategory = SubCategory.COSMETIC
) {
    enum class Style(val displayName: String, val id: Int) {
        NEON("Neon", 0),
        LIQUID("Liquid", 1),
        CRYSTAL("Crystal", 2),
        HOLO("Holo", 3),
        GALAXY("Galaxy", 4),
        CHROMA("Chroma", 5),
        THUNDER("Thunderstorm", 6),
        INFERNO("Inferno", 7),
        GLITCH("Cyber Glitch", 8),
        FROST("Sub-Zero Frost", 9);

        override fun toString(): String = displayName
    }

    enum class RenderMode(val displayName: String, val id: Int) {
        TEXTURE_BLEND("Texture Blend", 1),
        SHADER_FILL("Shader Fill", 0),
        OUTLINE_ONLY("Outline Only", 2),
        GLASS_CHAMS("Glass Chams", 3);

        override fun toString(): String = displayName
    }

    enum class TargetMode(val displayName: String) {
        ALL("All"),
        ITEMS_ONLY("Items Only"),
        HANDS_ONLY("Hands Only"),
        MAIN_HAND("Main Hand"),
        OFFHAND("Offhand");

        override fun toString(): String = displayName
    }

    enum class GlowQuality(val displayName: String) {
        HIGH("High"),
        QUARTER("Quarter"),
        OFF("Off");

        override fun toString(): String = displayName
    }

    enum class PalettePreset(val displayName: String) {
        CUSTOM("Custom"),
        CYBERPUNK("Cyberpunk 2077"),
        VAPORWAVE("Vaporwave"),
        BLOOD_MOON("Blood Moon"),
        TOXIC_ACID("Toxic Acid"),
        DEEP_NEBULA("Deep Nebula"),
        GOLD_CELESTIAL("Gold Celestial"),
        OBSIDIAN_CORE("Obsidian Core");

        override fun toString(): String = displayName
    }

    enum class GlintMode(val displayName: String, val id: Int) {
        LIQUID_METAL("Liquid Metal", 0),
        RUNIC_GLYPHS("Runic Glyphs", 1),
        PLASMA_DISCHARGE("Plasma Discharge", 2);

        override fun toString(): String = displayName
    }

    val style by enum(
        name = "Style",
        defaultValue = Style.NEON,
        nameMapper = { it.displayName },
        description = "Visual shader effect applied to first-person hands and items"
    )

    val renderMode by enum(
        name = "Render Mode",
        defaultValue = RenderMode.TEXTURE_BLEND,
        nameMapper = { it.displayName },
        description = "How the shader combines with original item/hand textures"
    )

    val applyTo by enum(
        name = "Apply To",
        defaultValue = TargetMode.ALL,
        nameMapper = { it.displayName },
        description = "Which elements receive the shader effect"
    )

    val filterMaps by boolean(
        name = "Filter Maps & UI",
        value = true,
        description = "Exclude maps, compasses, clocks, and spyglasses from shader"
    )

    val depthCheck by boolean(
        name = "Depth Check",
        value = true,
        description = "Occlude shader behind walls and world geometry"
    )

    // Palette & Themes
    val palettePreset by enum(
        name = "Palette",
        defaultValue = PalettePreset.CUSTOM,
        nameMapper = { it.displayName },
        description = "Aesthetic multi-stop gradient color preset"
    )

    val themeSync by boolean(
        name = "Theme Sync",
        value = true,
        description = "Syncs shader primary and secondary colors with active ClickGUI theme",
        isVisible = { palettePreset == PalettePreset.CUSTOM }
    )

    val primaryColor by color(
        name = "Primary",
        value = Color4b(138, 108, 255, 255),
        description = "Primary shader accent color",
        isVisible = { palettePreset == PalettePreset.CUSTOM && !themeSync }
    )

    val secondaryColor by color(
        name = "Secondary",
        value = Color4b(72, 219, 255, 255),
        description = "Secondary shader accent color",
        isVisible = { palettePreset == PalettePreset.CUSTOM && !themeSync }
    )

    // Dual-Wield Asymmetry
    val independentHands by boolean(
        name = "Independent Hands",
        value = false,
        description = "Configure separate styles and colors for main hand and offhand"
    )

    val offhandStyle by enum(
        name = "Offhand Style",
        defaultValue = Style.FROST,
        nameMapper = { it.displayName },
        description = "Visual style applied to offhand items and left arm",
        isVisible = { independentHands }
    )

    val offhandPrimaryColor by color(
        name = "Offhand Primary",
        value = Color4b(0, 210, 255, 255),
        description = "Offhand primary accent color",
        isVisible = { independentHands && !themeSync && palettePreset == PalettePreset.CUSTOM }
    )

    val offhandSecondaryColor by color(
        name = "Offhand Secondary",
        value = Color4b(200, 245, 255, 255),
        description = "Offhand secondary accent color",
        isVisible = { independentHands && !themeSync && palettePreset == PalettePreset.CUSTOM }
    )

    // Smart Material Segmentation
    val smartSegmentation by boolean(
        name = "Smart Segmentation",
        value = true,
        description = "Preserves natural wood hilt and skin textures while making blade glow"
    )

    val originalMix by number(
        name = "Texture Mix",
        value = 0.25,
        min = 0.0,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "How much of the original item and hand texture detail blends through",
        isVisible = { renderMode == RenderMode.TEXTURE_BLEND }
    )

    val outlineStrength by number(
        name = "Edge Outline",
        value = 0.85,
        min = 0.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Intensity of the 3D Fresnel glowing edge contour around hands and held items"
    )

    // Dual Kawase Bloom
    val glowQuality by enum(
        name = "Glow Blur",
        defaultValue = GlowQuality.QUARTER,
        nameMapper = { it.displayName },
        description = "Dual Kawase bloom quality (High = 3-pass pyramid, Quarter = 2-pass, Off = none)"
    )

    val glowStrength by number(
        name = "Outer Glow",
        value = 0.90,
        min = 0.0,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Soft bloom aura radius intensity around first-person hands",
        isVisible = { glowQuality != GlowQuality.OFF }
    )

    val glowRadius by number(
        name = "Glow Radius",
        value = 6.5,
        min = 1.0,
        max = 16.0,
        step = 0.5,
        precision = 1,
        description = "Blur spread radius of the outer glow halo",
        isVisible = { glowQuality != GlowQuality.OFF && glowStrength > 0.01 }
    )

    // Weapon Motion Trails
    val weaponTrails by boolean(
        name = "Weapon Trails",
        value = true,
        description = "Generates a glowing chromatic motion trail behind weapons during swings"
    )

    val trailStrength by number(
        name = "Trail Strength",
        value = 0.75,
        min = 0.1,
        max = 2.0,
        step = 0.05,
        precision = 2,
        description = "Brightness and longevity of the weapon motion trail",
        isVisible = { weaponTrails }
    )

    // Custom Enchantment Glint
    val customGlint by boolean(
        name = "Custom Glint",
        value = true,
        description = "Replaces vanilla purple glint with procedural liquid metal or runes"
    )

    val glintMode by enum(
        name = "Glint Mode",
        defaultValue = GlintMode.LIQUID_METAL,
        nameMapper = { it.displayName },
        description = "Procedural enchantment glint pattern",
        isVisible = { customGlint }
    )

    val glintColor by color(
        name = "Glint Color",
        value = Color4b(255, 215, 0, 255),
        description = "Custom tint color of the enchantment sheen",
        isVisible = { customGlint }
    )

    val glintSpeed by number(
        name = "Glint Speed",
        value = 1.2,
        min = 0.2,
        max = 3.0,
        step = 0.1,
        precision = 1,
        description = "Animation wave velocity of enchantment sheen",
        isVisible = { customGlint }
    )

    // Screen-Space Godrays
    val godrays by boolean(
        name = "Light Shafts",
        value = false,
        description = "Radial crepuscular light rays radiating outward from glowing weapons"
    )

    val godraysStrength by number(
        name = "Rays Intensity",
        value = 0.65,
        min = 0.1,
        max = 1.5,
        step = 0.05,
        precision = 2,
        description = "Intensity of radial light shafts",
        isVisible = { godrays }
    )

    // Combat Kinetics
    val combatOverheat by boolean(
        name = "Combat Overheat",
        value = true,
        description = "Blade heats up to incandescent white-hot during sustained combat combos"
    )

    val critShockwave by boolean(
        name = "Crit Shockwave",
        value = true,
        description = "Luminous shockwave ripples down blade on critical hits"
    )

    val shieldBarrier by boolean(
        name = "Shield Barrier",
        value = true,
        description = "Hexagonal holographic energy barrier when holding shield"
    )

    val swingReaction by boolean(
        name = "Swing Flare",
        value = true,
        description = "Temporarily intensifies shader speed and sheen during attacks"
    )

    val damageFlash by boolean(
        name = "Damage Pulse",
        value = true,
        description = "Pulses red outline when taking damage"
    )

    val shineStrength by number(
        name = "Shine Sweep",
        value = 0.55,
        min = 0.0,
        max = 1.5,
        step = 0.05,
        precision = 2,
        description = "Animated diagonal specular sheen across weapons and items"
    )

    val speed by number(
        name = "Speed",
        value = 1.0,
        min = 0.1,
        max = 3.0,
        step = 0.1,
        precision = 1,
        description = "Animation speed multiplier"
    )

    val alpha by number(
        name = "Alpha",
        value = 0.95,
        min = 0.15,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "Overall opacity of the shaded hand"
    )

    override fun onDisable() {
        HandShaderRenderer.resetFrameState()
    }

    override fun onWorldChange() {
        super.onWorldChange()
        HandShaderRenderer.resetFrameState()
    }

    fun shouldRender(): Boolean {
        if (!isEnabled()) return false
        if (!RenderListener.isOpenGLActive()) return false
        val player = mc.player ?: return false
        if (mc.level == null) return false
        if (!mc.options.cameraType.isFirstPerson) return false

        val mainItem = player.mainHandItem
        val offItem = player.offhandItem

        if (filterMaps) {
            val mainBlacklisted = HandRenderContext.isBlacklisted(mainItem)
            val offBlacklisted = HandRenderContext.isBlacklisted(offItem)
            if (mainBlacklisted && offBlacklisted) return false
        }

        return when (applyTo) {
            TargetMode.ALL -> true
            TargetMode.ITEMS_ONLY -> !mainItem.isEmpty || !offItem.isEmpty
            TargetMode.HANDS_ONLY -> mainItem.isEmpty || offItem.isEmpty
            TargetMode.MAIN_HAND -> true
            TargetMode.OFFHAND -> !offItem.isEmpty
        }
    }

    fun effectiveGlowStrength(): Float {
        if (glowQuality == GlowQuality.OFF) return 0f
        return glowStrength.toFloat().coerceIn(0f, 2f)
    }

    fun resolveColors(): Pair<Color4b, Color4b> {
        if (palettePreset != PalettePreset.CUSTOM) {
            return when (palettePreset) {
                PalettePreset.CYBERPUNK -> Color4b(0, 240, 255, 255) to Color4b(255, 0, 60, 255)
                PalettePreset.VAPORWAVE -> Color4b(85, 230, 255, 255) to Color4b(184, 77, 255, 255)
                PalettePreset.BLOOD_MOON -> Color4b(138, 3, 3, 255) to Color4b(230, 36, 36, 255)
                PalettePreset.TOXIC_ACID -> Color4b(0, 255, 136, 255) to Color4b(173, 255, 47, 255)
                PalettePreset.DEEP_NEBULA -> Color4b(43, 0, 255, 255) to Color4b(255, 0, 183, 255)
                PalettePreset.GOLD_CELESTIAL -> Color4b(10, 25, 49, 255) to Color4b(255, 215, 0, 255)
                PalettePreset.OBSIDIAN_CORE -> Color4b(18, 14, 36, 255) to Color4b(121, 40, 202, 255)
                PalettePreset.CUSTOM -> primaryColor to secondaryColor
            }
        }
        val c1 = if (themeSync) UIColors.primary(255) else primaryColor
        val c2 = if (themeSync) M3Theme.current.tertiary.alpha(255) else secondaryColor
        return c1 to c2
    }

    fun resolvePrimaryColor(): Color4b = resolveColors().first

    fun resolveSecondaryColor(): Color4b = resolveColors().second

    fun resolveOffhandColors(): Pair<Color4b, Color4b> {
        if (!independentHands) return resolveColors()
        val c1 = if (themeSync) UIColors.primary(255) else offhandPrimaryColor
        val c2 = if (themeSync) M3Theme.current.tertiary.alpha(255) else offhandSecondaryColor
        return c1 to c2
    }

    fun getSwingFactor(): Float {
        if (!swingReaction) return 0f
        val player = mc.player ?: return 0f
        val partialTicks = runCatching { mc.getDeltaTracker().getGameTimeDeltaPartialTick(false) }.getOrDefault(1f)
        return player.getSwingAnimation(partialTicks).coerceIn(0f, 1f)
    }

    fun getDamageFactor(): Float {
        if (!damageFlash) return 0f
        val player = mc.player ?: return 0f
        val hurtTime = player.hurtTime.toFloat()
        val hurtDuration = player.hurtDuration.coerceAtLeast(1).toFloat()
        return (hurtTime / hurtDuration).coerceIn(0f, 1f)
    }
}
