package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.module.Module

/**
 * ColorGradingModule: Cinematic film LUTs, contrast, vibrance and color temperature.
 */
object ColorGradingModule : Module(
    name = "ColorGrading",
    category = RENDER,
    description = "Cinematic film LUTs, contrast, vibrance and color temperature",
    subCategory = SubCategory.COSMETIC
) {
    enum class Preset(val displayName: String) {
        CUSTOM("Custom"),
        CYBERPUNK("Cyberpunk Neon"),
        GOLDEN_HOUR("Golden Hour"),
        NORDIC_CHILL("Nordic Chill"),
        ANIME_VIBRANT("Anime Vibrant"),
        CLEAN_PVP("Clean PvP")
    }

    val preset by enum(
        name = "Preset",
        defaultValue = Preset.CUSTOM,
        nameMapper = { it.displayName },
        description = "Color grading style preset"
    )

    val saturation by number(
        name = "Saturation",
        value = 108.0,
        min = 0.0,
        max = 200.0,
        step = 5.0,
        precision = 0,
        unit = "%",
        description = "Color saturation",
        isVisible = { preset == Preset.CUSTOM }
    )

    val contrast by number(
        name = "Contrast",
        value = 104.0,
        min = 50.0,
        max = 150.0,
        step = 2.0,
        precision = 0,
        unit = "%",
        description = "Contrast around midpoint",
        isVisible = { preset == Preset.CUSTOM }
    )

    val vibrance by number(
        name = "Vibrance",
        value = 15.0,
        min = 0.0,
        max = 100.0,
        step = 5.0,
        precision = 0,
        unit = "%",
        description = "Smart saturation for muted tones",
        isVisible = { preset == Preset.CUSTOM }
    )

    val exposure by number(
        name = "Exposure",
        value = 100.0,
        min = 60.0,
        max = 140.0,
        step = 2.0,
        precision = 0,
        unit = "%",
        description = "Scene exposure",
        isVisible = { preset == Preset.CUSTOM }
    )

    val warmth by number(
        name = "Warmth",
        value = 0.0,
        min = -100.0,
        max = 100.0,
        step = 5.0,
        precision = 0,
        unit = "%",
        description = "Color temperature (cool vs warm)",
        isVisible = { preset == Preset.CUSTOM }
    )

    val effectiveSaturation: Float get() = when (preset) {
        Preset.CYBERPUNK -> 1.35f
        Preset.GOLDEN_HOUR -> 1.15f
        Preset.NORDIC_CHILL -> 0.90f
        Preset.ANIME_VIBRANT -> 1.40f
        Preset.CLEAN_PVP -> 1.20f
        Preset.CUSTOM -> saturation.toFloat() / 100f
    }

    val effectiveContrast: Float get() = when (preset) {
        Preset.CYBERPUNK -> 1.18f
        Preset.GOLDEN_HOUR -> 1.08f
        Preset.NORDIC_CHILL -> 1.10f
        Preset.ANIME_VIBRANT -> 1.12f
        Preset.CLEAN_PVP -> 1.25f
        Preset.CUSTOM -> contrast.toFloat() / 100f
    }

    val effectiveVibrance: Float get() = when (preset) {
        Preset.CYBERPUNK -> 0.40f
        Preset.GOLDEN_HOUR -> 0.20f
        Preset.NORDIC_CHILL -> 0.10f
        Preset.ANIME_VIBRANT -> 0.60f
        Preset.CLEAN_PVP -> 0.30f
        Preset.CUSTOM -> vibrance.toFloat() / 100f
    }

    val effectiveExposure: Float get() = when (preset) {
        Preset.CYBERPUNK -> 0.95f
        Preset.GOLDEN_HOUR -> 1.05f
        Preset.NORDIC_CHILL -> 1.02f
        Preset.ANIME_VIBRANT -> 1.08f
        Preset.CLEAN_PVP -> 1.00f
        Preset.CUSTOM -> exposure.toFloat() / 100f
    }

    val effectiveWarmth: Float get() = when (preset) {
        Preset.CYBERPUNK -> -0.25f
        Preset.GOLDEN_HOUR -> 0.45f
        Preset.NORDIC_CHILL -> -0.50f
        Preset.ANIME_VIBRANT -> 0.10f
        Preset.CLEAN_PVP -> 0.00f
        Preset.CUSTOM -> warmth.toFloat() / 100f
    }
}
