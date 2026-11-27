package com.sixeyes.module.modules.combat.autoswap

enum class SwapItemType(val displayName: String, val shortName: String) {
    TOTEM("Totem", "TOTEM"),
    SPHERE("Sphere", "SPHERE"),
    SHIELD("Shield", "SHIELD"),
    GAPPLE("GApple", "GAP"),
    CRYSTAL("Crystal", "CRYSTAL"),
    ANCHOR("Anchor", "ANCHOR"),
    CROSSBOW("Crossbow", "XBOW");

    companion object {
        val ALL_NAMES = entries.map { it.displayName }

        fun fromString(str: String): SwapItemType {
            return entries.firstOrNull {
                it.name.equals(str, ignoreCase = true) ||
                it.displayName.equals(str, ignoreCase = true) ||
                it.shortName.equals(str, ignoreCase = true)
            } ?: TOTEM
        }
    }
}
