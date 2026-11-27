package com.sixeyes.client.util.inventory

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.ItemEnchantments
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Saves the client-visible description of a held item for local singleplayer testing.
 *
 * This is intentionally a diagnostic snapshot: server-only item logic is not copied.
 */
object PvpItemSnapshot {
    private val FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

    fun save(stack: ItemStack, directory: Path): Path? {
        if (stack.isEmpty) return null

        val root = JsonObject()
        root.addProperty("format", "sixeyes-pvp-item-snapshot-v1")
        root.addProperty("captured_at", LocalDateTime.now().toString())
        root.addProperty("singleplayer_testing_only", true)
        root.addProperty("item_id", itemId(stack))
        root.addProperty("count", stack.count)
        root.addProperty("display_name", stack.hoverName.string)
        root.addProperty("custom_name", stack.customName?.string ?: "")
        root.addProperty("damage", stack.damageValue)
        root.addProperty("max_damage", stack.maxDamage)
        root.addProperty("unbreakable", stack.has(DataComponents.UNBREAKABLE))
        root.addProperty("rarity", stack.rarity.name)
        root.addProperty("enchanted", stack.isEnchanted)

        val enchantments = JsonObject()
        val itemEnchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY)
        for (entry in itemEnchantments.entrySet()) {
            val key = entry.key.unwrapKey()
            val id = if (key.isPresent) key.get().identifier().toString() else entry.key.toString()
            enchantments.addProperty(id, entry.intValue)
        }
        root.add("enchantments", enchantments)

        val components = JsonObject()
        for (component in stack.components) {
            components.addProperty(component.type().toString(), component.value().toString())
        }
        root.add("client_visible_components", components)

        root.addProperty("give_hint", "minecraft:give <player> ${itemId(stack)} $stack.count")
        root.addProperty(
            "warning",
            "Server-side mechanics and custom effects are not copied; recreate those locally if needed."
        )

        Files.createDirectories(directory)
        val safeId = itemId(stack).replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val file = directory.resolve("${LocalDateTime.now().format(FILE_TIME)}_$safeId.json")
        Files.writeString(
            file,
            GsonBuilder().setPrettyPrinting().create().toJson(root),
            StandardCharsets.UTF_8
        )
        return file
    }

    private fun itemId(stack: ItemStack): String {
        return stack.typeHolder().unwrapKey()
            .map { it.identifier().toString() }
            .orElseGet { stack.item.toString() }
    }
}
