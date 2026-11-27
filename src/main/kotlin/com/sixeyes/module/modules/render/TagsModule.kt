package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.friend.FriendManager
import com.sixeyes.client.gui.material.M3Palette
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.RenderUtils
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.entity.TotemPopTracker
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.combat.AntiBotModule
import com.sixeyes.module.modules.other.HealthResolverModule
import com.sixeyes.module.modules.other.NameProtectModule
import net.minecraft.core.component.DataComponents
import net.minecraft.resources.ResourceKey
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityAttachment
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.item.enchantment.ItemEnchantments
import sweetie.evaware.flora.api.Commando
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.sqrt

object TagsModule : Module(
    name = "Tags",
    category = RENDER,
    description = "Clean Material 3 player nametags with adaptive scaling, anti-overlap, armor, enchants, ping and totems",
    subCategory = SubCategory.ESP
) {
    val size by number(
        name = "Size",
        value = 1.0,
        min = 0.5,
        max = 2.5,
        step = 0.05,
        precision = 2,
        description = "Overall nameplate scale"
    )

    val distanceScaling by boolean(
        name = "Distance Scale",
        value = true,
        description = "Dynamically scales nametag size based on distance"
    )

    val antiOverlap by boolean(
        name = "Anti-Overlap",
        value = true,
        description = "Prevents nametags from overlapping in group fights by vertical stacking"
    )

    val self by boolean(
        name = "Self",
        value = true,
        description = "Show nametag over yourself in third-person view"
    )

    val showPing by boolean(
        name = "Ping",
        value = true,
        description = "Display player network latency"
    )

    val showDistance by boolean(
        name = "Distance",
        value = true,
        description = "Display distance to player"
    )

    val showTotems by boolean(
        name = "Totem Pops",
        value = true,
        description = "Display count of popped totems"
    )

    val showPotions by boolean(
        name = "Potions",
        value = true,
        description = "Display compact active potion effect badges"
    )

    val showArmor by boolean(
        name = "Armor",
        value = true,
        description = "Display equipped armor above the nameplate"
    )

    val showDurability by boolean(
        name = "Durability",
        value = true,
        isVisible = { showArmor },
        description = "Display durability percentage under armor items"
    )

    val showHands by boolean(
        name = "Held Items",
        value = true,
        description = "Display main-hand and off-hand items"
    )

    val showEnchants by boolean(
        name = "Enchantments",
        value = true,
        isVisible = { showArmor || showHands },
        description = "Show compact enchantment badges above items"
    )

    val friendColor by color(
        name = "Friend Color",
        value = Color4b.fromHex("#55FF55"),
        description = "Color of friend names in tags"
    )

    private data class EnchantSpec(val label: String, val maxImportantLevel: Int)

    private val ENCHANT_MAP: Map<ResourceKey<Enchantment>, EnchantSpec> = mapOf(
        Enchantments.PROTECTION to EnchantSpec("P", 4),
        Enchantments.FIRE_PROTECTION to EnchantSpec("FP", 4),
        Enchantments.BLAST_PROTECTION to EnchantSpec("BP", 4),
        Enchantments.PROJECTILE_PROTECTION to EnchantSpec("PP", 4),
        Enchantments.FEATHER_FALLING to EnchantSpec("FF", 4),
        Enchantments.THORNS to EnchantSpec("TH", 3),
        Enchantments.DEPTH_STRIDER to EnchantSpec("DS", 3),
        Enchantments.SOUL_SPEED to EnchantSpec("SS", 3),
        Enchantments.SWIFT_SNEAK to EnchantSpec("SW", 3),
        Enchantments.SHARPNESS to EnchantSpec("S", 5),
        Enchantments.SMITE to EnchantSpec("SM", 5),
        Enchantments.BANE_OF_ARTHROPODS to EnchantSpec("BA", 5),
        Enchantments.KNOCKBACK to EnchantSpec("KB", 2),
        Enchantments.FIRE_ASPECT to EnchantSpec("FA", 2),
        Enchantments.LOOTING to EnchantSpec("LT", 3),
        Enchantments.SWEEPING_EDGE to EnchantSpec("SE", 3),
        Enchantments.POWER to EnchantSpec("PW", 5),
        Enchantments.PUNCH to EnchantSpec("PN", 2),
        Enchantments.FLAME to EnchantSpec("FL", 1),
        Enchantments.INFINITY to EnchantSpec("INF", 1),
        Enchantments.UNBREAKING to EnchantSpec("U", 3),
        Enchantments.MENDING to EnchantSpec("M", 1),
        Enchantments.EFFICIENCY to EnchantSpec("EF", 5),
        Enchantments.FORTUNE to EnchantSpec("FT", 3),
        Enchantments.SILK_TOUCH to EnchantSpec("ST", 1),
        Enchantments.LOYALTY to EnchantSpec("LY", 3),
        Enchantments.RIPTIDE to EnchantSpec("RP", 3),
        Enchantments.CHANNELING to EnchantSpec("CH", 1),
        Enchantments.IMPALING to EnchantSpec("IM", 5),
        Enchantments.QUICK_CHARGE to EnchantSpec("QC", 3),
        Enchantments.MULTISHOT to EnchantSpec("MS", 1),
        Enchantments.PIERCING to EnchantSpec("PR", 4)
    )

    private data class EnchantBadge(val text: String, val highlight: Boolean)
    private data class PotionBadge(val text: String, val color: Color4b)

    private val absorptionHp = Color4b(255, 215, 64, 255)

    private class ProjectedTag {
        var target: Player? = null
        var screenX: Float = 0f
        var screenY: Float = 0f
        var depth: Float = 0f
        var scale: Float = 1.0f
        var rectW: Float = 0f
        var rectH: Float = 0f
        var displacedY: Float = 0f

        fun set(target: Player, screenX: Float, screenY: Float, depth: Float, scale: Float) {
            this.target = target
            this.screenX = screenX
            this.screenY = screenY
            this.depth = depth
            this.scale = scale
            this.displacedY = screenY
        }
    }

    private val DEPTH_COMPARATOR = Comparator<ProjectedTag> { a, b -> b.depth.compareTo(a.depth) }
    private val CLOSEST_FIRST_COMPARATOR = Comparator<ProjectedTag> { a, b -> a.depth.compareTo(b.depth) }

    private val tagPool = ArrayList<ProjectedTag>()
    private val activeTags = ArrayList<ProjectedTag>()

    private fun obtainTag(): ProjectedTag {
        return if (tagPool.isNotEmpty()) tagPool.removeAt(tagPool.lastIndex) else ProjectedTag()
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        if (RenderUtils.currentGraphics == null) return
        renderWithGraphics(event.partialTicks)
    }

    fun renderWithGraphics(partialTicks: Float) {
        if (RenderUtils.currentGraphics == null) return
        safeRun {
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun
            val camPos = camera.position()
            val guiW = mc.window.guiScaledWidth.toFloat()
            val guiH = mc.window.guiScaledHeight.toFloat()
            val isFirstPerson = mc.options.cameraType.isFirstPerson

            tagPool.addAll(activeTags)
            activeTags.clear()

            for (target in level.players()) {
                if (!target.isAlive || target.isRemoved) continue
                if (target === player && (isFirstPerson || !self)) continue
                if (AntiBotModule.shouldHideFromTags(target)) continue

                val interpX = Mth.lerp(partialTicks.toDouble(), target.xo, target.x)
                val interpY = Mth.lerp(partialTicks.toDouble(), target.yo, target.y)
                val interpZ = Mth.lerp(partialTicks.toDouble(), target.zo, target.z)

                val attachmentY = target.attachments
                    .getNullable(EntityAttachment.NAME_TAG, 0, target.getYRot(partialTicks))
                    ?.y ?: (target.bbHeight.toDouble() + 0.25)

                val worldY = interpY + attachmentY + 0.2
                val projected = ProjectionUtil.worldToScreen(interpX, worldY, interpZ) ?: continue
                if (!projected.x.isFinite() || !projected.y.isFinite() || !projected.z.isFinite() || projected.z > 1.0f) continue
                if (projected.x < -300f || projected.x > guiW + 300f || projected.y < -300f || projected.y > guiH + 300f) continue

                val distSq = camPos.distanceToSqr(interpX, worldY, interpZ).toFloat()
                val dist = sqrt(distSq).coerceAtLeast(1f)

                // Perspective distance scaling
                val distanceFactor = if (distanceScaling) {
                    (8.0f / dist).pow(0.24f).coerceIn(0.68f, 1.20f)
                } else {
                    1.0f
                }
                val scale = size.toFloat() * distanceFactor

                val tag = obtainTag()
                tag.set(target, projected.x, projected.y, distSq, scale)
                activeTags.add(tag)
            }

            if (activeTags.isEmpty()) return@safeRun

            val matrix = MatrixControl.matrix4fStack
            val palette = M3Theme.current
            val font = Fonts.google_sans_medium

            // Precalculate tag dimensions
            for (tag in activeTags) {
                val target = tag.target ?: continue
                val tagScale = tag.scale

                val fontSize = 9.0f * tagScale
                val badgeFontSize = 8.0f * tagScale
                val padX = 5.0f * tagScale
                val gap = 3.5f * tagScale
                val badgePadX = 3.5f * tagScale

                val rawName = if (NameProtectModule.isEnabled() && NameProtectModule.hideInTags) {
                    NameProtectModule.protectName(target.name.string)
                } else {
                    target.name.string
                }
                val isFriend = FriendManager.isFriend(target)
                val nameText = if (isFriend) "[F] $rawName" else rawName
                val nameW = font.width(nameText, fontSize)

                val totalHp = HealthResolverModule.getTotalHealth(target).coerceAtLeast(0f)
                val hpText = "${ceil(totalHp).toInt()} HP"
                val hpBadgeW = font.width(hpText, badgeFontSize) + badgePadX * 2f

                var metaW = 0f
                if (showPing) {
                    val ping = mc.connection?.getPlayerInfo(target.uuid)?.latency ?: -1
                    if (ping >= 0) {
                        metaW += font.width("${ping}ms", badgeFontSize) + badgePadX * 2f + gap
                    }
                }
                if (showDistance) {
                    val dist = sqrt(tag.depth).toInt()
                    metaW += font.width("${dist}m", badgeFontSize) + badgePadX * 2f + gap
                }
                if (showTotems) {
                    val pops = TotemPopTracker.getPopCount(target)
                    if (pops > 0) {
                        metaW += font.width("${pops}✟", badgeFontSize) + badgePadX * 2f + gap
                    }
                }

                tag.rectW = padX + nameW + gap + hpBadgeW + metaW + padX
                tag.rectH = 13.5f * tagScale
            }

            // Anti-overlap relaxation algorithm
            if (antiOverlap && activeTags.size > 1) {
                activeTags.sortWith(CLOSEST_FIRST_COMPARATOR)
                for (i in 1 until activeTags.size) {
                    val cur = activeTags[i]
                    for (j in 0 until i) {
                        val prev = activeTags[j]
                        val xOverlap = abs(cur.screenX - prev.screenX) < (cur.rectW + prev.rectW) * 0.5f + 4.0f
                        val yOverlap = abs(cur.displacedY - prev.displacedY) < cur.rectH * 1.35f
                        if (xOverlap && yOverlap) {
                            cur.displacedY = minOf(cur.displacedY, prev.displacedY - prev.rectH - 4.0f)
                        }
                    }
                }
            }

            // Depth sort for painter's rendering order (deepest tags first)
            activeTags.sortWith(DEPTH_COMPARATOR)

            val bgColor = palette.surface.with(a = 215)
            val badgeBg = palette.primaryContainer.with(a = 120)

            for (tag in activeTags) {
                val target = tag.target ?: continue
                val tagScale = tag.scale

                val fontSize = 9.0f * tagScale
                val badgeFontSize = 8.0f * tagScale
                val padX = 5.0f * tagScale
                val gap = 3.5f * tagScale
                val badgePadX = 3.5f * tagScale
                val badgeH = 11.0f * tagScale
                val badgeRadius = 3.0f * tagScale
                val rectRadius = 4.0f * tagScale

                val rawName = if (NameProtectModule.isEnabled() && NameProtectModule.hideInTags) {
                    NameProtectModule.protectName(target.name.string)
                } else {
                    target.name.string
                }
                val isFriend = FriendManager.isFriend(target)
                val nameText = if (isFriend) "[F] $rawName" else rawName
                val nameColor = if (isFriend) friendColor else palette.onSurface

                val hp = HealthResolverModule.getHealth(target).coerceAtLeast(0f)
                val totalHp = HealthResolverModule.getTotalHealth(target).coerceAtLeast(0f)
                val hpInt = ceil(totalHp).toInt()
                val hpText = "$hpInt HP"

                val maxHp = target.maxHealth.coerceAtLeast(1f)
                val hpPct = (hp / maxHp).coerceIn(0f, 1f)
                val hasAbsorption = target.absorptionAmount > 0f || totalHp > maxHp
                val hpColor = getHealthColor(hpPct, hasAbsorption, palette)

                val rectW = tag.rectW
                val rectH = tag.rectH
                val rectX = tag.screenX - rectW * 0.5f
                val rectY = tag.displacedY - rectH

                // Main Tag background
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = rectX,
                    y = rectY,
                    width = rectW,
                    height = rectH,
                    color = bgColor,
                    radius = rectRadius,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )

                // Optional subtle border for friends or aura targets
                if (isFriend) {
                    RenderUtils.roundedRectWithBorder(
                        matrix = matrix,
                        x = rectX,
                        y = rectY,
                        width = rectW,
                        height = rectH,
                        color = Color4b.TRANSPARENT,
                        radius = rectRadius,
                        borderWidth = 1.0f,
                        borderColor = friendColor.alpha(160),
                        pipeline = ClientRenderPipeline.HUD_RECT
                    )
                }

                // Name label
                var curX = rectX + padX
                val nameY = rectY + rectH * 0.5f - fontSize * 0.56f
                font.drawString(
                    matrix = matrix,
                    text = nameText,
                    x = curX,
                    y = nameY,
                    size = fontSize,
                    color = nameColor,
                    shadow = false,
                    pipeline = ClientRenderPipeline.HUD_TEXT
                )
                curX += font.width(nameText, fontSize) + gap

                // HP Badge
                val hpBadgeW = font.width(hpText, badgeFontSize) + badgePadX * 2f
                val badgeY = rectY + (rectH - badgeH) * 0.5f
                RenderUtils.roundedRect(
                    matrix = matrix,
                    x = curX,
                    y = badgeY,
                    width = hpBadgeW,
                    height = badgeH,
                    color = badgeBg,
                    radius = badgeRadius,
                    pipeline = ClientRenderPipeline.HUD_RECT
                )
                font.drawCenteredString(
                    matrix = matrix,
                    text = hpText,
                    centerX = curX + hpBadgeW * 0.5f,
                    y = badgeY + badgeH * 0.5f - badgeFontSize * 0.56f,
                    size = badgeFontSize,
                    color = hpColor,
                    shadow = false,
                    pipeline = ClientRenderPipeline.HUD_TEXT
                )
                curX += hpBadgeW + gap

                // Distance Badge
                if (showDistance) {
                    val dist = sqrt(tag.depth).toInt()
                    val distStr = "${dist}m"
                    val distW = font.width(distStr, badgeFontSize) + badgePadX * 2f
                    RenderUtils.roundedRect(
                        matrix = matrix,
                        x = curX,
                        y = badgeY,
                        width = distW,
                        height = badgeH,
                        color = palette.surfaceContainer.with(a = 110),
                        radius = badgeRadius,
                        pipeline = ClientRenderPipeline.HUD_RECT
                    )
                    font.drawCenteredString(
                        matrix = matrix,
                        text = distStr,
                        centerX = curX + distW * 0.5f,
                        y = badgeY + badgeH * 0.5f - badgeFontSize * 0.56f,
                        size = badgeFontSize,
                        color = palette.onSurfaceVariant,
                        shadow = false,
                        pipeline = ClientRenderPipeline.HUD_TEXT
                    )
                    curX += distW + gap
                }

                // Ping Badge
                if (showPing) {
                    val ping = mc.connection?.getPlayerInfo(target.uuid)?.latency ?: -1
                    if (ping >= 0) {
                        val pingStr = "${ping}ms"
                        val pingW = font.width(pingStr, badgeFontSize) + badgePadX * 2f
                        val pingCol = when {
                            ping < 60 -> palette.primary
                            ping < 120 -> palette.tertiary
                            else -> palette.error
                        }
                        RenderUtils.roundedRect(
                            matrix = matrix,
                            x = curX,
                            y = badgeY,
                            width = pingW,
                            height = badgeH,
                            color = palette.surfaceContainer.with(a = 110),
                            radius = badgeRadius,
                            pipeline = ClientRenderPipeline.HUD_RECT
                        )
                        font.drawCenteredString(
                            matrix = matrix,
                            text = pingStr,
                            centerX = curX + pingW * 0.5f,
                            y = badgeY + badgeH * 0.5f - badgeFontSize * 0.56f,
                            size = badgeFontSize,
                            color = pingCol,
                            shadow = false,
                            pipeline = ClientRenderPipeline.HUD_TEXT
                        )
                        curX += pingW + gap
                    }
                }

                // Totem Pops Badge
                if (showTotems) {
                    val pops = TotemPopTracker.getPopCount(target)
                    if (pops > 0) {
                        val popStr = "${pops}✟"
                        val popW = font.width(popStr, badgeFontSize) + badgePadX * 2f
                        RenderUtils.roundedRect(
                            matrix = matrix,
                            x = curX,
                            y = badgeY,
                            width = popW,
                            height = badgeH,
                            color = Color4b(255, 200, 50, 140),
                            radius = badgeRadius,
                            pipeline = ClientRenderPipeline.HUD_RECT
                        )
                        font.drawCenteredString(
                            matrix = matrix,
                            text = popStr,
                            centerX = curX + popW * 0.5f,
                            y = badgeY + badgeH * 0.5f - badgeFontSize * 0.56f,
                            size = badgeFontSize,
                            color = Color4b(255, 255, 220, 255),
                            shadow = false,
                            pipeline = ClientRenderPipeline.HUD_TEXT
                        )
                    }
                }

                var topAnchorY = rectY

                // Potion Badges Row
                if (showPotions) {
                    val potionBadges = extractEffectBadges(target)
                    if (potionBadges.isNotEmpty()) {
                        val potFontSize = 6.2f * tagScale
                        val potPadX = 3.0f * tagScale
                        val potH = 9.5f * tagScale
                        val potGap = 2.0f * tagScale

                        var totalPotW = 0f
                        val potWidths = FloatArray(potionBadges.size)
                        for (i in potionBadges.indices) {
                            val w = font.width(potionBadges[i].text, potFontSize) + potPadX * 2f
                            potWidths[i] = w
                            totalPotW += w
                        }
                        totalPotW += (potionBadges.size - 1) * potGap

                        var pX = tag.screenX - totalPotW * 0.5f
                        val pY = topAnchorY - potH - 2.0f * tagScale

                        for (i in potionBadges.indices) {
                            val b = potionBadges[i]
                            val w = potWidths[i]
                            RenderUtils.roundedRect(
                                matrix = matrix,
                                x = pX,
                                y = pY,
                                width = w,
                                height = potH,
                                color = palette.surface.with(a = 180),
                                radius = 2.5f * tagScale,
                                pipeline = ClientRenderPipeline.HUD_RECT
                            )
                            font.drawCenteredString(
                                matrix = matrix,
                                text = b.text,
                                centerX = pX + w * 0.5f,
                                y = pY + potH * 0.5f - potFontSize * 0.56f,
                                size = potFontSize,
                                color = b.color,
                                shadow = false,
                                pipeline = ClientRenderPipeline.HUD_TEXT
                            )
                            pX += w + potGap
                        }
                        topAnchorY = pY
                    }
                }

                // Equipment Row (Armor + Hands + Enchants + Durability)
                if (showArmor || showHands) {
                    renderEquipmentRow(
                        target = target,
                        centerX = tag.screenX,
                        tagTopY = topAnchorY,
                        scale = tagScale,
                        palette = palette
                    )
                }
            }
        }
    }

    private fun extractEffectBadges(target: Player): List<PotionBadge> {
        val effects = target.activeEffects
        if (effects.isEmpty()) return emptyList()
        val list = ArrayList<PotionBadge>(4)
        for (inst in effects) {
            val desc = inst.effect.registeredName.lowercase()
            val shortName = when {
                desc.contains("strength") || desc.contains("силы") -> "STR"
                desc.contains("speed") || desc.contains("скорост") -> "SPD"
                desc.contains("resistance") || desc.contains("сопротивлен") -> "RES"
                desc.contains("fire") || desc.contains("огнестойк") -> "FR"
                desc.contains("regen") || desc.contains("реген") -> "REG"
                desc.contains("absorption") || desc.contains("поглощен") -> "ABS"
                desc.contains("invis") || desc.contains("невидим") -> "INV"
                desc.contains("haste") || desc.contains("спешк") -> "HST"
                else -> desc.substringAfterLast('.').take(3).uppercase()
            }
            val durSec = inst.duration / 20
            val amp = inst.amplifier + 1
            val levelStr = if (amp > 1) "$amp " else ""
            val min = durSec / 60
            val sec = durSec % 60
            val timeStr = if (min > 0) "${min}m" else "${sec}s"
            val label = "$shortName $levelStr$timeStr".trim()
            val col = when (shortName) {
                "STR" -> Color4b(255, 90, 90, 240)
                "SPD" -> Color4b(90, 200, 255, 240)
                "RES" -> Color4b(180, 180, 180, 240)
                "FR" -> Color4b(255, 160, 40, 240)
                "REG" -> Color4b(255, 120, 200, 240)
                "ABS" -> Color4b(255, 220, 50, 240)
                else -> Color4b(220, 220, 220, 230)
            }
            list.add(PotionBadge(label, col))
            if (list.size >= 4) break
        }
        return list
    }

    private fun collectEquipmentStacks(target: Player): List<ItemStack> {
        val list = ArrayList<ItemStack>(6)
        if (showHands && !target.mainHandItem.isEmpty) {
            list.add(target.mainHandItem)
        }
        if (showArmor) {
            val armorSlots = arrayOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)
            for (slot in armorSlots) {
                val stack = target.getItemBySlot(slot)
                if (!stack.isEmpty) list.add(stack)
            }
        }
        if (showHands && !target.offhandItem.isEmpty) {
            list.add(target.offhandItem)
        }
        return list
    }

    private fun renderEquipmentRow(
        target: Player,
        centerX: Float,
        tagTopY: Float,
        scale: Float,
        palette: M3Palette
    ) {
        val stacks = collectEquipmentStacks(target)
        if (stacks.isEmpty()) return

        val gfx = RenderUtils.currentGraphics ?: return
        val matrix = MatrixControl.matrix4fStack
        val font = Fonts.google_sans_medium

        val itemScale = 0.72f * scale
        val iconSize = 16.0f * itemScale
        val slotPad = 1.5f * scale
        val slotGap = 2.0f * scale
        val stripPadX = 3.0f * scale
        val stripPadY = 2.0f * scale

        val durExtraH = if (showDurability) 6.0f * scale else 0f

        val totalSlotsW = stacks.size * iconSize + (stacks.size - 1) * slotGap
        val stripW = totalSlotsW + stripPadX * 2f
        val stripH = iconSize + stripPadY * 2f + durExtraH
        val stripX = centerX - stripW * 0.5f
        val stripY = tagTopY - stripH - 2.5f * scale

        RenderUtils.roundedRect(
            matrix = matrix,
            x = stripX,
            y = stripY,
            width = stripW,
            height = stripH,
            color = palette.surface.with(a = 175),
            radius = 3.5f * scale,
            pipeline = ClientRenderPipeline.HUD_RECT
        )

        val pose = gfx.pose()
        val enchFontSize = 6.2f * scale
        val enchLineH = enchFontSize + 1.0f * scale

        for ((index, stack) in stacks.withIndex()) {
            val itemX = stripX + stripPadX + index * (iconSize + slotGap)
            val itemY = stripY + stripPadY

            pose.pushMatrix()
            pose.translate(itemX, itemY)
            pose.scale(itemScale, itemScale)
            gfx.item(stack, 0, 0)
            gfx.itemDecorations(mc.font, stack, 0, 0)
            pose.popMatrix()

            // Durability percentage below item
            if (showDurability && stack.isDamageableItem) {
                val maxD = stack.maxDamage.coerceAtLeast(1)
                val curD = stack.damageValue
                val pct = (((maxD - curD) * 100) / maxD).coerceIn(0, 100)
                val durColor = when {
                    pct > 50 -> Color4b(120, 240, 120, 240)
                    pct > 20 -> Color4b(255, 200, 60, 240)
                    else -> Color4b(255, 65, 65, 255)
                }
                font.drawCenteredString(
                    matrix = matrix,
                    text = "$pct%",
                    centerX = itemX + iconSize * 0.5f,
                    y = itemY + iconSize + 1.2f * scale,
                    size = 5.6f * scale,
                    color = durColor,
                    shadow = true,
                    pipeline = ClientRenderPipeline.HUD_TEXT
                )
            }

            // Enchantments above item
            if (showEnchants) {
                val badges = extractEnchantBadges(stack)
                if (badges.isNotEmpty()) {
                    val slotCenterX = itemX + iconSize * 0.5f
                    var curY = stripY - 1.5f * scale - enchLineH
                    for (badge in badges) {
                        val color = if (badge.highlight) palette.error else Color4b(230, 234, 242, 240)
                        font.drawCenteredString(
                            matrix = matrix,
                            text = badge.text,
                            centerX = slotCenterX,
                            y = curY - slotPad * 0.1f,
                            size = enchFontSize,
                            color = color,
                            shadow = true,
                            pipeline = ClientRenderPipeline.HUD_TEXT
                        )
                        curY -= enchLineH
                    }
                }
            }
        }
    }

    private fun extractEnchantBadges(stack: ItemStack): List<EnchantBadge> {
        val enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY)
        if (enchantments.isEmpty) return emptyList()

        val result = ArrayList<EnchantBadge>(4)
        for (entry in enchantments.entrySet()) {
            val key = entry.key.unwrapKey().orElse(null) ?: continue
            val spec = ENCHANT_MAP[key] ?: continue
            val level = entry.intValue
            val label = if (spec.maxImportantLevel == 1 && level == 1) spec.label else "${spec.label}$level"
            result.add(EnchantBadge(label, level >= spec.maxImportantLevel && spec.maxImportantLevel > 1))
            if (result.size >= 4) break
        }
        return result
    }

    private fun getHealthColor(pct: Float, hasAbsorption: Boolean, palette: M3Palette): Color4b {
        if (hasAbsorption && pct >= 0.99f) {
            return absorptionHp
        }
        return if (pct < 0.5f) {
            palette.error.interpolateTo(palette.tertiary, (pct * 2f).toDouble())
        } else {
            palette.tertiary.interpolateTo(palette.primary, ((pct - 0.5f) * 2f).toDouble())
        }
    }

    fun shouldHideVanillaTag(entity: Entity): Boolean {
        if (!isEnabled() || entity !is Player) return false
        if (entity === mc.player) {
            return !mc.options.cameraType.isFirstPerson && self
        }
        return true
    }
}
