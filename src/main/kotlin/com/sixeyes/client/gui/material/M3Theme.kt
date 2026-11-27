package com.sixeyes.client.gui.material

import com.sixeyes.client.util.other.color.Color4b
import java.awt.Color
import java.util.Locale

data class M3Palette(
    val name: String,
    val surface: Color4b,
    val surfaceDim: Color4b,
    val surfaceBright: Color4b,
    val surfaceContainerLowest: Color4b,
    val surfaceContainerLow: Color4b,
    val surfaceContainer: Color4b,
    val surfaceContainerHigh: Color4b,
    val surfaceContainerHighest: Color4b,
    val onSurface: Color4b,
    val onSurfaceVariant: Color4b,
    val outline: Color4b,
    val outlineVariant: Color4b,
    val primary: Color4b,
    val onPrimary: Color4b,
    val primaryContainer: Color4b,
    val onPrimaryContainer: Color4b,
    val secondary: Color4b,
    val secondaryContainer: Color4b,
    val onSecondaryContainer: Color4b,
    val tertiary: Color4b,
    val tertiaryContainer: Color4b,
    val error: Color4b = Color4b.fromHex("#ffb4ab"),
    val scrim: Color4b = Color4b(0, 0, 0, 180),
    val stateHover: Color4b = Color4b(255, 255, 255, 18),
    val statePressed: Color4b = Color4b(255, 255, 255, 36),
    val stateFocus: Color4b = Color4b(255, 255, 255, 28)
)

object M3Theme {

    private fun createPalette(
        name: String,
        primaryHex: String,
        secondaryHex: String,
        tertiaryHex: String,
        bgR: Int,
        bgG: Int,
        bgB: Int,
        primContHex: String? = null,
        secContHex: String? = null,
        onPrimHex: String? = null
    ): M3Palette {
        val prim = Color4b.fromHex(primaryHex)
        val sec = Color4b.fromHex(secondaryHex)
        val ter = Color4b.fromHex(tertiaryHex)

        val lum = 0.2126f * (prim.r / 255f) + 0.7152f * (prim.g / 255f) + 0.0722f * (prim.b / 255f)
        val onPrim = onPrimHex?.let { Color4b.fromHex(it) } ?: if (lum > 0.62f) Color4b(18, 20, 24, 255) else Color4b.WHITE

        val primCont = primContHex?.let { Color4b.fromHex(it) } ?: prim.interpolateTo(Color4b.BLACK, 0.62).with(a = 255)
        val onPrimCont = prim.interpolateTo(Color4b.WHITE, 0.78).with(a = 255)

        val secCont = secContHex?.let { Color4b.fromHex(it) } ?: sec.interpolateTo(Color4b.BLACK, 0.65).with(a = 255)
        val onSecCont = sec.interpolateTo(Color4b.WHITE, 0.78).with(a = 255)
        val terCont = ter.interpolateTo(Color4b.BLACK, 0.65).with(a = 255)

        return M3Palette(
            name = name,
            surface = Color4b(bgR, bgG, bgB, 245),
            surfaceDim = Color4b((bgR * 0.72f).toInt(), (bgG * 0.72f).toInt(), (bgB * 0.72f).toInt(), 250),
            surfaceBright = Color4b((bgR + 36).coerceAtMost(255), (bgG + 36).coerceAtMost(255), (bgB + 46).coerceAtMost(255), 255),
            surfaceContainerLowest = Color4b((bgR * 0.52f).toInt(), (bgG * 0.52f).toInt(), (bgB * 0.52f).toInt(), 250),
            surfaceContainerLow = Color4b((bgR + 8).coerceAtMost(255), (bgG + 8).coerceAtMost(255), (bgB + 10).coerceAtMost(255), 245),
            surfaceContainer = Color4b((bgR + 14).coerceAtMost(255), (bgG + 14).coerceAtMost(255), (bgB + 18).coerceAtMost(255), 250),
            surfaceContainerHigh = Color4b((bgR + 22).coerceAtMost(255), (bgG + 22).coerceAtMost(255), (bgB + 28).coerceAtMost(255), 255),
            surfaceContainerHighest = Color4b((bgR + 32).coerceAtMost(255), (bgG + 32).coerceAtMost(255), (bgB + 40).coerceAtMost(255), 255),
            onSurface = Color4b(236, 238, 245, 255),
            onSurfaceVariant = Color4b(196, 202, 216, 255),
            outline = Color4b(136, 146, 168, 255),
            outlineVariant = Color4b((bgR + 42).coerceAtMost(255), (bgG + 42).coerceAtMost(255), (bgB + 56).coerceAtMost(255), 150),
            primary = prim,
            onPrimary = onPrim,
            primaryContainer = primCont,
            onPrimaryContainer = onPrimCont,
            secondary = sec,
            secondaryContainer = secCont,
            onSecondaryContainer = onSecCont,
            tertiary = ter,
            tertiaryContainer = terCont
        )
    }

    // 1. Amethyst (Глубокий нео-пурпур с лавандовыми акцентами)
    val AMETHYST = createPalette(
        name = "Amethyst",
        primaryHex = "#c084fc",
        secondaryHex = "#cfc1e8",
        tertiaryHex = "#f7b2cc",
        bgR = 18, bgG = 15, bgB = 25,
        primContHex = "#581c87"
    )

    // 2. Neverlose (Культовый стиль Neverlose: электрический синий и ледяной циан)
    val NEVERLOSE = createPalette(
        name = "Neverlose",
        primaryHex = "#00a8ff",
        secondaryHex = "#00e5ff",
        tertiaryHex = "#38bdf8",
        bgR = 9, bgG = 14, bgB = 24,
        primContHex = "#024a77"
    )

    // 3. Celestial (Эфирный космический индиго и ультрафиолет)
    val CELESTIAL = createPalette(
        name = "Celestial",
        primaryHex = "#7c5cfc",
        secondaryHex = "#a855f7",
        tertiaryHex = "#38bdf8",
        bgR = 14, bgG = 15, bgB = 32,
        primContHex = "#3b1e8e"
    )

    // 4. Expensive 3.1 (Премиальный кобальтовый сине-фиолетовый с ледяным акцентом)
    val EXPENSIVE = createPalette(
        name = "Expensive 3.1",
        primaryHex = "#7b9cff",
        secondaryHex = "#a3b8ff",
        tertiaryHex = "#79d5ff",
        bgR = 14, bgG = 17, bgB = 28,
        primContHex = "#213f99"
    )

    // 5. Sakura Bloom (Нежная японская сакура: сочный розовый неон и пастельный коралл)
    val SAKURA = createPalette(
        name = "Sakura Bloom",
        primaryHex = "#ff6b9d",
        secondaryHex = "#ffa8c5",
        tertiaryHex = "#f472b6",
        bgR = 23, bgG = 14, bgB = 20,
        primContHex = "#7d183d"
    )

    // 6. Acid Toxic (Ядовито-кислотный PvP неон: флуоресцентный токсичный лайм)
    val ACID_TOXIC = createPalette(
        name = "Acid Toxic",
        primaryHex = "#10ff70",
        secondaryHex = "#a6ff00",
        tertiaryHex = "#00f5a0",
        bgR = 10, bgG = 17, bgB = 11,
        primContHex = "#055720"
    )

    // 7. Dracula Pro (Культовый вампирский стиль: неоновая орхидея и терминальный циан)
    val DRACULA = createPalette(
        name = "Dracula Pro",
        primaryHex = "#ff79c6",
        secondaryHex = "#bd93f9",
        tertiaryHex = "#8be9fd",
        bgR = 20, bgG = 19, bgB = 30,
        primContHex = "#6b1a4a"
    )

    // 8. Vampire Blood (Кровавый багрянец и винный рубин на угольном ониксе)
    val VAMPIRE = createPalette(
        name = "Vampire Blood",
        primaryHex = "#ff1e42",
        secondaryHex = "#cc0e35",
        tertiaryHex = "#ff5773",
        bgR = 20, bgG = 10, bgB = 12,
        primContHex = "#6d0416"
    )

    // 9. Ice Glacier (Кристальный арктический ледник: ультрахолодная лазурь)
    val ICE_GLACIER = createPalette(
        name = "Ice Glacier",
        primaryHex = "#38d9ff",
        secondaryHex = "#9ce5ff",
        tertiaryHex = "#60a5fa",
        bgR = 9, bgG = 17, bgB = 25,
        primContHex = "#05486b"
    )

    // 10. Royal Gold (Имперское 24k золото и коньячный янтарь на темном граните)
    val ROYAL_GOLD = createPalette(
        name = "Royal Gold",
        primaryHex = "#ffd000",
        secondaryHex = "#ff9900",
        tertiaryHex = "#ffe066",
        bgR = 22, bgG = 18, bgB = 10,
        primContHex = "#664b00"
    )

    // 11. Bubblegum (Гиперпоп неоновый дуэт: яркая розовая фуксия и тропический циан)
    val BUBBLEGUM = createPalette(
        name = "Bubblegum",
        primaryHex = "#ff2a85",
        secondaryHex = "#00f5d4",
        tertiaryHex = "#f43f5e",
        bgR = 21, bgG = 12, bgB = 26,
        primContHex = "#730036"
    )

    // 12. Cyber Neon (Холодная глубокая бездна и электрический циан)
    val CYBER_NEON = createPalette(
        name = "Cyber Neon",
        primaryHex = "#4de8f4",
        secondaryHex = "#9ee0e4",
        tertiaryHex = "#85d5ff",
        bgR = 10, bgG = 18, bgB = 22,
        primContHex = "#004f55"
    )

    // 13. Synthwave (Ретро-вейв 80s: глубокая индиго-ночь, неоновая фуксия и бирюза)
    val SYNTHWAVE = createPalette(
        name = "Synthwave",
        primaryHex = "#ff52b8",
        secondaryHex = "#2de2e6",
        tertiaryHex = "#f6d365",
        bgR = 18, bgG = 14, bgB = 28,
        primContHex = "#800052"
    )

    // 14. Emerald (Глубокий нефритовый сочный изумруд)
    val EMERALD = createPalette(
        name = "Emerald",
        primaryHex = "#10b981",
        secondaryHex = "#34d399",
        tertiaryHex = "#6ee7b7",
        bgR = 11, bgG = 20, bgB = 15,
        primContHex = "#004d32"
    )

    // 15. Crimson Rose (Яркий неоновый рубин и бордовые глубины)
    val CRIMSON = createPalette(
        name = "Crimson Rose",
        primaryHex = "#ff4d6d",
        secondaryHex = "#e9b7bf",
        tertiaryHex = "#ff8ba2",
        bgR = 22, bgG = 13, bgB = 16,
        primContHex = "#85002f"
    )

    // 16. Sunset Amber (Теплый калифорнийский закат, медово-мандариновый)
    val SUNSET = createPalette(
        name = "Sunset Amber",
        primaryHex = "#ff9f1c",
        secondaryHex = "#ffbf69",
        tertiaryHex = "#ff7043",
        bgR = 24, bgG = 16, bgB = 10,
        primContHex = "#683500"
    )

    // 17. Midnight OLED (Истинный оникс, холодное титановое серебро)
    val MIDNIGHT = createPalette(
        name = "Midnight OLED",
        primaryHex = "#e2e4ee",
        secondaryHex = "#b8bcc8",
        tertiaryHex = "#91a0b5",
        bgR = 9, bgG = 10, bgB = 12,
        primContHex = "#3a3e49"
    )

    // 18. Phantom Void (Мистический ультрафиолет и лавандовый призрачный туман)
    val PHANTOM = createPalette(
        name = "Phantom Void",
        primaryHex = "#8b5cf6",
        secondaryHex = "#c084fc",
        tertiaryHex = "#06b6d4",
        bgR = 14, bgG = 12, bgB = 24,
        primContHex = "#3c1671"
    )

    // 19. Matrix Code (Кибер-матрица: флуоресцентный хакерский зеленый)
    val MATRIX = createPalette(
        name = "Matrix Code",
        primaryHex = "#00ff66",
        secondaryHex = "#22c55e",
        tertiaryHex = "#4ade80",
        bgR = 8, bgG = 14, bgB = 9,
        primContHex = "#024217"
    )

    // 20. Primordial (Темный титановый графит и глубокий ультрамариновый неон)
    val PRIMORDIAL = createPalette(
        name = "Primordial",
        primaryHex = "#0090ff",
        secondaryHex = "#00d4ff",
        tertiaryHex = "#60a5fa",
        bgR = 13, bgG = 15, bgB = 21,
        primContHex = "#003770"
    )

    // 21. Nordic Frost (Скандинавский лед: арктическая темная лазурь и пудровый ледяной иней)
    val NORDIC_FROST = createPalette(
        name = "Nordic Frost",
        primaryHex = "#a2e6ff",
        secondaryHex = "#b8ced8",
        tertiaryHex = "#b4c6ff",
        bgR = 12, bgG = 19, bgB = 24,
        primContHex = "#004d67"
    )

    // 22. Solar Flare (Плазма: теплый базальт, вулканический кармин и раскаленный оранжевый)
    val SOLAR_FLARE = createPalette(
        name = "Solar Flare",
        primaryHex = "#ff7844",
        secondaryHex = "#e8bcae",
        tertiaryHex = "#ffb03a",
        bgR = 23, bgG = 15, bgB = 14,
        primContHex = "#7e2500"
    )

    // 23. Matcha Moss (Спокойная японская матча: темно-оливковый фон и фисташковый акцент)
    val MATCHA = createPalette(
        name = "Matcha Moss",
        primaryHex = "#b5e076",
        secondaryHex = "#c6d0b3",
        tertiaryHex = "#85dcb8",
        bgR = 17, bgG = 19, bgB = 14,
        primContHex = "#3b5600"
    )

    // 24. Monokai Pro (Стильный хакерский сетап: коралловый оранжевый и сочный желтый)
    val MONOKAI = createPalette(
        name = "Monokai Pro",
        primaryHex = "#ff6188",
        secondaryHex = "#ffd866",
        tertiaryHex = "#a9dc76",
        bgR = 18, bgG = 18, bgB = 22,
        primContHex = "#6e1329"
    )

    // 25. Velvet Void (Мистический баклажан, сливовый бархат и винтажное розовое золото)
    val VELVET_VOID = createPalette(
        name = "Velvet Void",
        primaryHex = "#ea80fc",
        secondaryHex = "#dcbadc",
        tertiaryHex = "#f8a5c2",
        bgR = 20, bgG = 14, bgB = 22,
        primContHex = "#79009c"
    )

    // 26. Cyberpunk 2077 (Матричный темный графит с ядовито-желтым канарским акцентом)
    val CYBERPUNK = createPalette(
        name = "Cyberpunk",
        primaryHex = "#ffee00",
        secondaryHex = "#d7d49e",
        tertiaryHex = "#00f0ff",
        bgR = 17, bgG = 18, bgB = 12,
        primContHex = "#544e00"
    )

    // 27. Retro Holiday (Новогодний рубин и сверкающее шампанское золото)
    val RETRO_HOLIDAY = createPalette(
        name = "Retro Holiday",
        primaryHex = "#e61946",
        secondaryHex = "#ffc107",
        tertiaryHex = "#2ecc71",
        bgR = 15, bgG = 22, bgB = 17,
        primContHex = "#75051e"
    )

    // Backward compatibility
    val MATERIAL: M3Palette get() = AMETHYST

    val themes: List<M3Palette> = listOf(
        AMETHYST,
        NEVERLOSE,
        CELESTIAL,
        EXPENSIVE,
        SAKURA,
        ACID_TOXIC,
        DRACULA,
        VAMPIRE,
        ICE_GLACIER,
        ROYAL_GOLD,
        BUBBLEGUM,
        CYBER_NEON,
        SYNTHWAVE,
        EMERALD,
        CRIMSON,
        SUNSET,
        MIDNIGHT,
        PHANTOM,
        MATRIX,
        PRIMORDIAL,
        NORDIC_FROST,
        SOLAR_FLARE,
        MATCHA,
        MONOKAI,
        VELVET_VOID,
        CYBERPUNK,
        RETRO_HOLIDAY
    )

    enum class BackgroundStyle(val displayName: String) {
        DARK("Dark"),
        OLED("OLED"),
        TINTED("Tinted")
    }

    var backgroundStyle: BackgroundStyle = BackgroundStyle.DARK
        set(value) {
            field = value
            reapplyTheme()
        }

    var currentPrimary: Color4b = AMETHYST.primary
        private set
    var currentSecondary: Color4b = AMETHYST.secondary
        private set

    var activePresetName: String? = "Amethyst"
        private set

    var isRainbow: Boolean = false
    var rainbowSpeed: Float = 1.0f

    var current: M3Palette = AMETHYST
        set(value) {
            field = value
            onThemeChanged?.invoke(value)
        }

    var onThemeChanged: ((M3Palette) -> Unit)? = null

    fun getByName(name: String): M3Palette =
        themes.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: AMETHYST

    fun deriveSecondary(primary: Color4b): Color4b {
        val hsb = Color.RGBtoHSB(primary.r, primary.g, primary.b, null)
        val secHue = (hsb[0] + 0.08f) % 1.0f
        return Color4b.ofHSB(secHue, (hsb[1] * 0.82f).coerceIn(0.2f, 0.95f), hsb[2].coerceIn(0.6f, 1f))
    }

    fun createDynamicPalette(
        primary: Color4b,
        secondary: Color4b? = null,
        style: BackgroundStyle = backgroundStyle,
        name: String = "Custom"
    ): M3Palette {
        val hsb = Color.RGBtoHSB(primary.r, primary.g, primary.b, null)
        val h = hsb[0]
        val s = hsb[1]
        val b = hsb[2]

        // Perceived luminance (ITU-R BT.709)
        val lum = 0.2126f * (primary.r / 255f) + 0.7152f * (primary.g / 255f) + 0.0722f * (primary.b / 255f)
        val onPrimary = if (lum > 0.58f) Color4b.ofHSB(h, (s * 0.4f).coerceIn(0.1f, 0.5f), 0.12f, 1f) else Color4b.WHITE
        val primaryContainer = Color4b.ofHSB(h, s.coerceIn(0.55f, 0.9f), (b * 0.45f).coerceIn(0.20f, 0.52f), 1f)
        val onPrimaryContainer = Color4b.ofHSB(h, (s * 0.25f).coerceIn(0.06f, 0.35f), 0.96f, 1f)

        val sec = secondary ?: deriveSecondary(primary)
        val secHsb = Color.RGBtoHSB(sec.r, sec.g, sec.b, null)
        val secH = secHsb[0]
        val secS = secHsb[1]
        val secContainer = Color4b.ofHSB(secH, secS.coerceIn(0.4f, 0.8f), 0.30f, 1f)
        val onSecContainer = Color4b.ofHSB(secH, 0.2f, 0.94f, 1f)

        val terH = (h + 0.14f) % 1.0f
        val tertiary = Color4b.ofHSB(terH, 0.60f, 0.95f, 1f)
        val terContainer = Color4b.ofHSB(terH, 0.55f, 0.28f, 1f)

        val surface: Color4b
        val surfaceDim: Color4b
        val surfaceBright: Color4b
        val surfaceContainerLowest: Color4b
        val surfaceContainerLow: Color4b
        val surfaceContainer: Color4b
        val surfaceContainerHigh: Color4b
        val surfaceContainerHighest: Color4b
        val onSurface: Color4b
        val onSurfaceVariant: Color4b
        val outline: Color4b
        val outlineVariant: Color4b

        when (style) {
            BackgroundStyle.OLED -> {
                surface = Color4b(7, 7, 10, 252)
                surfaceDim = Color4b(0, 0, 0, 255)
                surfaceBright = Color4b(32, 32, 38, 255)
                surfaceContainerLowest = Color4b(0, 0, 0, 255)
                surfaceContainerLow = Color4b(11, 11, 15, 250)
                surfaceContainer = Color4b(16, 16, 21, 252)
                surfaceContainerHigh = Color4b(23, 23, 29, 255)
                surfaceContainerHighest = Color4b(33, 33, 41, 255)
                onSurface = Color4b(240, 240, 245, 255)
                onSurfaceVariant = Color4b(195, 195, 208, 255)
                outline = Color4b(110, 110, 128, 255)
                outlineVariant = Color4b(50, 50, 62, 160)
            }
            BackgroundStyle.TINTED -> {
                surface = Color4b.ofHSB(h, 0.24f, 0.10f, 0.96f)
                surfaceDim = Color4b.ofHSB(h, 0.28f, 0.07f, 0.98f)
                surfaceBright = Color4b.ofHSB(h, 0.18f, 0.26f, 1f)
                surfaceContainerLowest = Color4b.ofHSB(h, 0.30f, 0.05f, 0.98f)
                surfaceContainerLow = Color4b.ofHSB(h, 0.24f, 0.12f, 0.96f)
                surfaceContainer = Color4b.ofHSB(h, 0.22f, 0.16f, 0.98f)
                surfaceContainerHigh = Color4b.ofHSB(h, 0.20f, 0.21f, 1f)
                surfaceContainerHighest = Color4b.ofHSB(h, 0.18f, 0.27f, 1f)
                onSurface = Color4b.ofHSB(h, 0.06f, 0.96f, 1f)
                onSurfaceVariant = Color4b.ofHSB(h, 0.10f, 0.85f, 1f)
                outline = Color4b.ofHSB(h, 0.20f, 0.65f, 1f)
                outlineVariant = Color4b.ofHSB(h, 0.24f, 0.36f, 0.6f)
            }
            BackgroundStyle.DARK -> {
                surface = Color4b.ofHSB(h, 0.10f, 0.08f, 0.96f)
                surfaceDim = Color4b.ofHSB(h, 0.12f, 0.05f, 0.98f)
                surfaceBright = Color4b.ofHSB(h, 0.08f, 0.24f, 1f)
                surfaceContainerLowest = Color4b.ofHSB(h, 0.14f, 0.04f, 0.98f)
                surfaceContainerLow = Color4b.ofHSB(h, 0.10f, 0.10f, 0.96f)
                surfaceContainer = Color4b.ofHSB(h, 0.10f, 0.13f, 0.98f)
                surfaceContainerHigh = Color4b.ofHSB(h, 0.09f, 0.17f, 1f)
                surfaceContainerHighest = Color4b.ofHSB(h, 0.08f, 0.22f, 1f)
                onSurface = Color4b.ofHSB(h, 0.04f, 0.94f, 1f)
                onSurfaceVariant = Color4b.ofHSB(h, 0.06f, 0.82f, 1f)
                outline = Color4b.ofHSB(h, 0.12f, 0.60f, 1f)
                outlineVariant = Color4b.ofHSB(h, 0.16f, 0.32f, 0.6f)
            }
        }

        return M3Palette(
            name = name,
            surface = surface,
            surfaceDim = surfaceDim,
            surfaceBright = surfaceBright,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            onSurface = onSurface,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
            outlineVariant = outlineVariant,
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = sec,
            secondaryContainer = secContainer,
            onSecondaryContainer = onSecContainer,
            tertiary = tertiary,
            tertiaryContainer = terContainer
        )
    }

    private fun reapplyTheme() {
        val preset = activePresetName?.let { name -> themes.firstOrNull { it.name.equals(name, ignoreCase = true) } }
        if (preset != null && backgroundStyle == BackgroundStyle.DARK) {
            current = preset
            currentPrimary = preset.primary
            currentSecondary = preset.secondary
        } else {
            current = createDynamicPalette(currentPrimary, currentSecondary, backgroundStyle, activePresetName ?: "Custom")
        }
    }

    fun setCustomColors(
        primary: Color4b,
        secondary: Color4b? = null,
        style: BackgroundStyle = backgroundStyle
    ) {
        currentPrimary = primary
        currentSecondary = secondary ?: deriveSecondary(primary)
        backgroundStyle = style
        activePresetName = null
        current = createDynamicPalette(currentPrimary, currentSecondary, style, "Custom")
    }

    fun setPreset(name: String) {
        val found = themes.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: AMETHYST
        activePresetName = found.name
        currentPrimary = found.primary
        currentSecondary = found.secondary
        if (backgroundStyle == BackgroundStyle.DARK) {
            current = found
        } else {
            current = createDynamicPalette(found.primary, found.secondary, backgroundStyle, found.name)
        }
    }

    fun setTheme(name: String) {
        setPreset(name)
    }

    fun setTheme(palette: M3Palette) {
        current = palette
        currentPrimary = palette.primary
        currentSecondary = palette.secondary
        activePresetName = themes.firstOrNull { it.name.equals(palette.name, ignoreCase = true) }?.name
    }

    fun resetTheme() {
        isRainbow = false
        backgroundStyle = BackgroundStyle.DARK
        setPreset("Amethyst")
    }

    fun update(dt: Float) {
        if (isRainbow) {
            val hue = ((System.currentTimeMillis() % 6000L) / 6000f)
            val rainbowPrim = Color4b.ofHSB(hue, 0.85f, 1.0f)
            val rainbowSec = Color4b.ofHSB((hue + 0.12f) % 1.0f, 0.85f, 1.0f)
            currentPrimary = rainbowPrim
            currentSecondary = rainbowSec
            current = createDynamicPalette(rainbowPrim, rainbowSec, backgroundStyle, "Rainbow")
        }
    }
}

fun Color4b.toHex(includeAlpha: Boolean = false): String {
    return if (includeAlpha) {
        String.format(Locale.US, "#%02X%02X%02X%02X", r, g, b, a)
    } else {
        String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }
}