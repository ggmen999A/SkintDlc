package com.sixeyes.client.extensions

enum class SubCategory(val parent: Category, val displayName: String) {
    // Combat
    ATTACK(Category.COMBAT, "Attack"),
    LEGIT(Category.COMBAT, "Legit"),
    PROTECT(Category.COMBAT, "Protect"),

    // Movement
    BASIC(Category.MOVEMENT, "Basic"),
    RAGE(Category.MOVEMENT, "Rage"),

    // Render
    COSMETIC(Category.RENDER, "Cosmetic"),
    ESP(Category.RENDER, "ESP"),
    CLIENT(Category.RENDER, "Client"),

    // Player
    WORLD(Category.PLAYER, "World"),
    PLAYER_ACTION(Category.PLAYER, "Player"),

    // Other
    MISC(Category.OTHER, "Misc"),
    DEBUG(Category.OTHER, "Debug");

    override fun toString(): String = displayName
}

enum class Category(val displayName: String, val icon: String) {
    COMBAT("Combat", "⚔"),
    MOVEMENT("Movement", "⚡"),
    RENDER("Render", "👁"),
    PLAYER("Player", "👤"),
    OTHER("Other", "⚙");

    val subCategories: List<SubCategory> by lazy {
        SubCategory.entries.filter { it.parent == this }
    }

    val defaultSubCategory: SubCategory
        get() = subCategories.first()

    override fun toString(): String = displayName
}

val COMBAT = Category.COMBAT
val MOVEMENT = Category.MOVEMENT
val RENDER = Category.RENDER
val PLAYER = Category.PLAYER
val OTHER = Category.OTHER

val categories: List<Category> = Category.entries
