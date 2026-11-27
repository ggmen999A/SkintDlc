package com.sixeyes.module.modules.player

import com.sixeyes.client.extensions.PLAYER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.currentScreen
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.other.TimerUtil
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import com.sixeyes.module.modules.combat.AutoArmorModule
import com.sixeyes.module.modules.other.AuctionHelperModule
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.tags.ItemTags
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando
import java.util.Locale

object ChestStealerModule : Module(
    name = "ChestStealer",
    category = PLAYER,
    description = "Automatically loots containers with smart item filters and auto-close",
    subCategory = SubCategory.PLAYER_ACTION
) {
    val delay by number(
        name = "Delay",
        value = 25.0,
        min = 0.0,
        max = 200.0,
        step = 5.0,
        precision = 0,
        unit = "ms",
        description = "Cooldown between taking item slots"
    )

    val mode by mode(
        name = "Filter Mode",
        value = "Smart",
        modes = listOf("Smart", "SkyWars", "Valuables", "All"),
        description = "Which items to steal from container"
    )

    val priorityLoot by boolean(
        name = "Priority Loot",
        value = true,
        description = "Loot weapons, pearls, and armor first before blocks and utility"
    )

    val maxBlocks by number(
        name = "Max Blocks",
        value = 128.0,
        min = 16.0,
        max = 256.0,
        step = 16.0,
        precision = 0,
        unit = "blocks",
        description = "Maximum building blocks to loot in SkyWars mode",
        isVisible = { mode == "SkyWars" }
    )

    val autoEquipArmor by boolean(
        name = "Auto Equip Armor",
        value = true,
        description = "Equip superior armor pieces immediately when looted",
        isVisible = { mode == "SkyWars" || mode == "Smart" }
    )

    val ignoreTrash by boolean(
        name = "Ignore Trash",
        value = true,
        description = "Skip useless junk and unwanted items"
    )

    val autoClose by boolean(
        name = "Auto Close",
        value = true,
        description = "Automatically close container when all desired items are looted"
    )

    val closeDelay by number(
        name = "Close Delay",
        value = 50.0,
        min = 0.0,
        max = 300.0,
        step = 10.0,
        precision = 0,
        unit = "ms",
        description = "Delay before closing container",
        isVisible = { autoClose }
    )

    private val stealTimer = TimerUtil()
    private val closeTimer = TimerUtil()
    private var hasStolenAny = false

    override fun onEnable() {
        super.onEnable()
        stealTimer.reset()
        closeTimer.reset()
        hasStolenAny = false
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            val screen = currentScreen as? AbstractContainerScreen<*> ?: run {
                hasStolenAny = false
                return@safeRun
            }

            val title = screen.title.string
            // Never steal from auction house or confirmation dialogs
            if (AuctionHelperModule.isAuctionScreenTitle(title)) return@safeRun

            val menu = screen.menu
            val slotsList = menu.slots

            // Determine container capacity
            val containerSize = when (menu) {
                is ChestMenu -> menu.rowCount * 9
                else -> if (slotsList.size > 36) slotsList.size - 36 else return@safeRun
            }
            if (containerSize <= 0) return@safeRun

            // Check if player has empty space
            val playerInv = player.inventory.nonEquipmentItems
            val hasInventorySpace = playerInv.any { it.isEmpty }

            if (!hasInventorySpace) {
                if (autoClose && hasStolenAny && closeTimer.hasElapsed(closeDelay.toLong())) {
                    player.closeContainer()
                }
                return@safeRun
            }

            if (!stealTimer.hasElapsed(delay.toLong())) return@safeRun

            var stolenThisTick = false

            // Gather eligible slots and sort by priority if enabled
            val candidates = mutableListOf<Pair<Int, Int>>()
            for (i in 0 until containerSize) {
                val slot = slotsList[i]
                if (!slot.isActive || !slot.hasItem()) continue

                val stack = slot.item
                if (shouldSteal(stack)) {
                    val prio = if (priorityLoot) getItemPriority(stack) else (containerSize - i)
                    candidates.add(Pair(i, prio))
                }
            }

            if (priorityLoot) {
                candidates.sortByDescending { it.second }
            }

            val targetPair = candidates.firstOrNull()
            if (targetPair != null) {
                val targetSlotIndex = targetPair.first
                val targetStack = slotsList[targetSlotIndex].item
                val gameMode = mc.gameMode ?: return@safeRun
                val isArmor = AutoArmorModule.getEquipmentSlot(targetStack) != null
                val isBetter = isArmor && isBetterArmor(targetStack)

                gameMode.handleContainerInput(menu.containerId, targetSlotIndex, 0, ContainerInput.QUICK_MOVE, player)
                stealTimer.reset()
                closeTimer.reset()
                hasStolenAny = true
                stolenThisTick = true

                // Auto equip armor trigger
                if (autoEquipArmor && isBetter) {
                    AutoArmorModule.onUpdate(event)
                }
            }

            // If no target items remain in container, auto-close
            if (!stolenThisTick && hasStolenAny && autoClose) {
                if (closeTimer.hasElapsed(closeDelay.toLong())) {
                    player.closeContainer()
                    hasStolenAny = false
                }
            }
        }
    }

    fun shouldSteal(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false

        if (ignoreTrash && isTrash(stack)) {
            return false
        }

        return when (mode) {
            "All" -> true
            "SkyWars" -> isSkyWarsItem(stack)
            "Valuables" -> isValuable(stack)
            else -> !isTrash(stack) // "Smart"
        }
    }

    private fun isSkyWarsItem(stack: ItemStack): Boolean {
        val item = stack.item

        // Combat & movement gear
        if (item == Items.ENDER_PEARL ||
            item == Items.GOLDEN_APPLE ||
            item == Items.ENCHANTED_GOLDEN_APPLE ||
            item == Items.WATER_BUCKET ||
            item == Items.LAVA_BUCKET ||
            item == Items.FLINT_AND_STEEL ||
            item == Items.BOW ||
            item == Items.CROSSBOW ||
            item == Items.ARROW ||
            item == Items.SPECTRAL_ARROW ||
            item == Items.SNOWBALL ||
            item == Items.EGG ||
            item == Items.FISHING_ROD ||
            item == Items.TNT ||
            item == Items.WIND_CHARGE
        ) {
            return true
        }

        // Weapons, tools and armor
        if (stack.`is`(ItemTags.SWORDS) ||
            stack.`is`(ItemTags.AXES) ||
            stack.`is`(ItemTags.PICKAXES) ||
            stack.`is`(ItemTags.ARMOR_ENCHANTABLE)
        ) {
            return true
        }

        // Potions
        if (item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION) {
            return true
        }

        // Building blocks (up to maxBlocks)
        if (isBuildingBlock(stack)) {
            val currentBlockCount = countInventoryBlocks()
            return currentBlockCount < maxBlocks.toInt()
        }

        return isValuable(stack)
    }

    private fun getItemPriority(stack: ItemStack): Int {
        if (stack.isEmpty) return -1
        val item = stack.item

        // 1. Pearls & Top tier escape
        if (item == Items.ENDER_PEARL) return 1000

        // 2. Weapons (Swords / Axes)
        if (stack.`is`(ItemTags.SWORDS)) {
            return 950 + getMaterialWeight(stack)
        }

        // 3. Superior Armor
        if (isBetterArmor(stack)) {
            return 900 + getMaterialWeight(stack)
        }

        // 4. Golden Apples / Regens
        if (item == Items.ENCHANTED_GOLDEN_APPLE) return 880
        if (item == Items.GOLDEN_APPLE) return 850

        // 5. Utility / Buckets
        if (item == Items.WATER_BUCKET || item == Items.LAVA_BUCKET) return 800

        // 6. Building Blocks
        if (isBuildingBlock(stack)) return 750

        // 7. Projectiles (Bow, Arrows, Snowballs)
        if (item == Items.BOW || item == Items.CROSSBOW || item == Items.ARROW) return 700
        if (item == Items.SNOWBALL || item == Items.EGG || item == Items.FISHING_ROD) return 650

        // 8. Mining Tools (Pickaxes, Axes)
        if (stack.`is`(ItemTags.PICKAXES) || stack.`is`(ItemTags.AXES)) return 600

        // 9. Potions
        if (item == Items.SPLASH_POTION || item == Items.POTION) return 550

        // 10. Other valuables
        if (isValuable(stack)) return 400

        return 100
    }

    private fun isBetterArmor(stack: ItemStack): Boolean {
        val player = mc.player ?: return false
        val slot = AutoArmorModule.getEquipmentSlot(stack) ?: return false
        val currentStack = player.getItemBySlot(slot)
        val currentScore = if (currentStack.isEmpty) -1.0 else AutoArmorModule.calculateScore(
            currentStack,
            blastPriority = false,
            saveLowDurability = false,
            minDurabilityPercent = 0.0
        )
        val newScore = AutoArmorModule.calculateScore(
            stack,
            blastPriority = false,
            saveLowDurability = false,
            minDurabilityPercent = 0.0
        )
        return newScore > currentScore
    }

    private fun getMaterialWeight(stack: ItemStack): Int {
        val id = stack.item.descriptionId.lowercase(Locale.ROOT)
        return when {
            id.contains("netherite") -> 40
            id.contains("diamond") -> 30
            id.contains("iron") -> 20
            id.contains("stone") -> 10
            id.contains("golden") -> 5
            else -> 0
        }
    }

    private fun isBuildingBlock(stack: ItemStack): Boolean {
        val item = stack.item
        if (item !is BlockItem) return false
        val block = item.block
        if (item == Items.SAND || item == Items.GRAVEL || item == Items.ANVIL) return false
        if (item == Items.TORCH || item == Items.REDSTONE_TORCH) return false
        return true
    }

    private fun countInventoryBlocks(): Int {
        val player = mc.player ?: return 0
        var total = 0
        for (stack in player.inventory.nonEquipmentItems) {
            if (isBuildingBlock(stack)) {
                total += stack.count
            }
        }
        return total
    }

    private fun isTrash(stack: ItemStack): Boolean {
        val item = stack.item

        // If in SkyWars mode, building blocks are NOT trash!
        if (mode == "SkyWars" && isBuildingBlock(stack)) {
            return false
        }

        // Generic trash
        return (mode != "SkyWars" && (item == Items.DIRT ||
            item == Items.COBBLESTONE ||
            item == Items.STONE ||
            item == Items.COBBLED_DEEPSLATE)) ||
            item == Items.ROTTEN_FLESH ||
            item == Items.POISONOUS_POTATO ||
            item == Items.WHEAT_SEEDS ||
            item == Items.PUMPKIN_SEEDS ||
            item == Items.MELON_SEEDS ||
            item == Items.BEETROOT_SEEDS ||
            item == Items.STICK ||
            item == Items.GRAVEL ||
            item == Items.SAND ||
            item == Items.GLASS_BOTTLE ||
            item == Items.BOWL
    }

    private fun isValuable(stack: ItemStack): Boolean {
        val item = stack.item
        val name = stack.hoverName.string.lowercase(Locale.ROOT)

        // FunTime / HolyWorld / FillCube server custom items
        if (name.contains("сфер") ||
            name.contains("талисман") ||
            name.contains("трапк") ||
            name.contains("дезориентаци") ||
            name.contains("фантомк") ||
            name.contains("амулет") ||
            name.contains("помогатор") ||
            name.contains("бур")
        ) {
            return true
        }

        // Valuables & combat items
        return item == Items.TOTEM_OF_UNDYING ||
            item == Items.ENCHANTED_GOLDEN_APPLE ||
            item == Items.GOLDEN_APPLE ||
            item == Items.ENDER_PEARL ||
            item == Items.CHORUS_FRUIT ||
            item == Items.NETHERITE_INGOT ||
            item == Items.NETHERITE_SCRAP ||
            item == Items.NETHERITE_BLOCK ||
            item == Items.DIAMOND ||
            item == Items.DIAMOND_BLOCK ||
            item == Items.EMERALD ||
            item == Items.EMERALD_BLOCK ||
            item == Items.EXPERIENCE_BOTTLE ||
            item == Items.END_CRYSTAL ||
            item == Items.RESPAWN_ANCHOR ||
            item == Items.GLOWSTONE ||
            item == Items.OBSIDIAN ||
            item == Items.CRYING_OBSIDIAN ||
            item == Items.POTION ||
            item == Items.SPLASH_POTION ||
            item == Items.LINGERING_POTION ||
            item == Items.MACE ||
            item == Items.ELYTRA ||
            stack.isEnchanted ||
            stack.`is`(ItemTags.SWORDS) ||
            stack.`is`(ItemTags.AXES) ||
            stack.`is`(ItemTags.ARMOR_ENCHANTABLE)
    }
}

