package com.sixeyes.module.modules.other.autobuy.filter.presets

import com.sixeyes.module.modules.other.autobuy.filter.AutoBuyServer
import com.sixeyes.module.modules.other.autobuy.filter.AutoBuyTarget
import com.sixeyes.module.modules.other.autobuy.filter.ItemSpecification

object ServerPresets {

    fun getFunTimePresets(): List<AutoBuyTarget> {
        return listOf(
            AutoBuyTarget(
                name = "Сфера Афины",
                maxTotalPrice = 4_000_000.0,
                maxUnitPrice = 4_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Сфера"),
                    requiredLoreKeywords = listOf("Афин")
                )
            ),
            AutoBuyTarget(
                name = "Сфера Титана",
                maxTotalPrice = 3_500_000.0,
                maxUnitPrice = 3_500_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Сфера"),
                    requiredLoreKeywords = listOf("Титан")
                )
            ),
            AutoBuyTarget(
                name = "Сфера Хаоса",
                maxTotalPrice = 3_000_000.0,
                maxUnitPrice = 3_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Сфера"),
                    requiredLoreKeywords = listOf("Хаос")
                )
            ),
            AutoBuyTarget(
                name = "Сфера Ареса",
                maxTotalPrice = 3_200_000.0,
                maxUnitPrice = 3_200_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Сфера"),
                    requiredLoreKeywords = listOf("Арес")
                )
            ),
            AutoBuyTarget(
                name = "Сфера Сатира",
                maxTotalPrice = 2_800_000.0,
                maxUnitPrice = 2_800_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Сфера"),
                    requiredLoreKeywords = listOf("Сатир")
                )
            ),
            AutoBuyTarget(
                name = "Сфера Бестия",
                maxTotalPrice = 3_000_000.0,
                maxUnitPrice = 3_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Сфера"),
                    requiredLoreKeywords = listOf("Бести")
                )
            ),
            AutoBuyTarget(
                name = "Сфера Зевса",
                maxTotalPrice = 3_500_000.0,
                maxUnitPrice = 3_500_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Сфера"),
                    requiredLoreKeywords = listOf("Зевс")
                )
            ),
            AutoBuyTarget(
                name = "Талисман Крушителя",
                maxTotalPrice = 2_500_000.0,
                maxUnitPrice = 2_500_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "totem_of_undying",
                    requiredNameKeywords = listOf("Талисман"),
                    requiredLoreKeywords = listOf("Крушител")
                )
            ),
            AutoBuyTarget(
                name = "Талисман Титана",
                maxTotalPrice = 2_600_000.0,
                maxUnitPrice = 2_600_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "totem_of_undying",
                    requiredNameKeywords = listOf("Талисман"),
                    requiredLoreKeywords = listOf("Титан")
                )
            ),
            AutoBuyTarget(
                name = "Талисман Демона",
                maxTotalPrice = 2_800_000.0,
                maxUnitPrice = 2_800_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "totem_of_undying",
                    requiredNameKeywords = listOf("Талисман"),
                    requiredLoreKeywords = listOf("Демон")
                )
            ),
            AutoBuyTarget(
                name = "Талисман Гармонии",
                maxTotalPrice = 2_400_000.0,
                maxUnitPrice = 2_400_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "totem_of_undying",
                    requiredNameKeywords = listOf("Талисман"),
                    requiredLoreKeywords = listOf("Гармони")
                )
            ),
            AutoBuyTarget(
                name = "Талисман Скорости",
                maxTotalPrice = 2_200_000.0,
                maxUnitPrice = 2_200_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "totem_of_undying",
                    requiredNameKeywords = listOf("Талисман"),
                    requiredLoreKeywords = listOf("Скорост")
                )
            ),
            AutoBuyTarget(
                name = "Трапка",
                maxTotalPrice = 600_000.0,
                maxUnitPrice = 300_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "netherite_scrap",
                    requiredNameKeywords = listOf("Трапк")
                )
            ),
            AutoBuyTarget(
                name = "Дезориентация",
                maxTotalPrice = 400_000.0,
                maxUnitPrice = 200_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "ender_eye",
                    requiredNameKeywords = listOf("Дезориентаци")
                )
            ),
            AutoBuyTarget(
                name = "Фантомка",
                maxTotalPrice = 250_000.0,
                maxUnitPrice = 250_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "phantom_membrane",
                    requiredNameKeywords = listOf("Фантомк")
                )
            ),
            AutoBuyTarget(
                name = "Снежок ошеломления",
                maxTotalPrice = 300_000.0,
                maxUnitPrice = 150_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "snowball",
                    requiredNameKeywords = listOf("ошеломлен")
                )
            ),
            AutoBuyTarget(
                name = "Порох очищения",
                maxTotalPrice = 350_000.0,
                maxUnitPrice = 175_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "gunpowder",
                    requiredNameKeywords = listOf("очищен")
                )
            ),
            AutoBuyTarget(
                name = "Меч Крушителя",
                maxTotalPrice = 4_500_000.0,
                maxUnitPrice = 4_500_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "netherite_sword",
                    requiredLoreKeywords = listOf("Крушител"),
                    checkDamage = true,
                    minDurabilityPercent = 80.0
                )
            ),
            AutoBuyTarget(
                name = "Бур 3x3",
                maxTotalPrice = 3_000_000.0,
                maxUnitPrice = 3_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FUNTIME,
                    expectedItemId = "netherite_pickaxe",
                    requiredLoreKeywords = listOf("3x3"),
                    checkDamage = true,
                    minDurabilityPercent = 80.0
                )
            )
        )
    }

    fun getHolyWorldPresets(): List<AutoBuyTarget> {
        return listOf(
            AutoBuyTarget(
                name = "Сфера Stinger",
                maxTotalPrice = 5_000_000.0,
                maxUnitPrice = 5_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.HOLYWORLD,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Сфера"),
                    requiredLoreKeywords = listOf("Stinger")
                )
            ),
            AutoBuyTarget(
                name = "Сфера Cerber",
                maxTotalPrice = 4_500_000.0,
                maxUnitPrice = 4_500_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.HOLYWORLD,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Сфера"),
                    requiredLoreKeywords = listOf("Cerber")
                )
            ),
            AutoBuyTarget(
                name = "Талисман Infinity",
                maxTotalPrice = 3_000_000.0,
                maxUnitPrice = 3_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.HOLYWORLD,
                    expectedItemId = "totem_of_undying",
                    requiredNameKeywords = listOf("Талисман"),
                    requiredLoreKeywords = listOf("Infinity")
                )
            ),
            AutoBuyTarget(
                name = "Динамитный бур",
                maxTotalPrice = 2_000_000.0,
                maxUnitPrice = 2_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.HOLYWORLD,
                    requiredNameKeywords = listOf("Динамитный бур")
                )
            ),
            AutoBuyTarget(
                name = "Удлиненный динамит",
                maxTotalPrice = 500_000.0,
                maxUnitPrice = 50_000.0,
                maxCount = 64,
                specification = ItemSpecification(
                    server = AutoBuyServer.HOLYWORLD,
                    expectedItemId = "tnt",
                    requiredNameKeywords = listOf("Удлиненный динамит")
                )
            ),
            AutoBuyTarget(
                name = "Кирка с Буром",
                maxTotalPrice = 3_000_000.0,
                maxUnitPrice = 3_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.HOLYWORLD,
                    expectedItemId = "netherite_pickaxe",
                    requiredLoreKeywords = listOf("Бур"),
                    checkDamage = true,
                    minDurabilityPercent = 85.0
                )
            )
        )
    }

    fun getFillCubePresets(): List<AutoBuyTarget> {
        return listOf(
            AutoBuyTarget(
                name = "Талисман призрака",
                maxTotalPrice = 3_000_000.0,
                maxUnitPrice = 3_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FILLCUBE,
                    expectedItemId = "totem_of_undying",
                    requiredNameKeywords = listOf("Талисман"),
                    requiredLoreKeywords = listOf("призрак")
                )
            ),
            AutoBuyTarget(
                name = "Безумие кролика",
                maxTotalPrice = 1_500_000.0,
                maxUnitPrice = 1_500_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FILLCUBE,
                    expectedItemId = "rabbit_foot",
                    requiredNameKeywords = listOf("Безумие кролика")
                )
            ),
            AutoBuyTarget(
                name = "Амулет защиты",
                maxTotalPrice = 2_000_000.0,
                maxUnitPrice = 2_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FILLCUBE,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Амулет защиты")
                )
            ),
            AutoBuyTarget(
                name = "Амулет сопротивления",
                maxTotalPrice = 2_200_000.0,
                maxUnitPrice = 2_200_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FILLCUBE,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Амулет сопротивления")
                )
            ),
            AutoBuyTarget(
                name = "Амулет поглощения",
                maxTotalPrice = 2_400_000.0,
                maxUnitPrice = 2_400_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FILLCUBE,
                    expectedItemId = "player_head",
                    requiredNameKeywords = listOf("Амулет поглощения")
                )
            ),
            AutoBuyTarget(
                name = "Осколочный самородок",
                maxTotalPrice = 500_000.0,
                maxUnitPrice = 25_000.0,
                maxCount = 64,
                specification = ItemSpecification(
                    server = AutoBuyServer.FILLCUBE,
                    expectedItemId = "gold_nugget",
                    requiredNameKeywords = listOf("Осколочн")
                )
            ),
            AutoBuyTarget(
                name = "Спавнер",
                maxTotalPrice = 10_000_000.0,
                maxUnitPrice = 10_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FILLCUBE,
                    expectedItemId = "spawner"
                )
            ),
            AutoBuyTarget(
                name = "Свиток усиления",
                maxTotalPrice = 1_000_000.0,
                maxUnitPrice = 1_000_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FILLCUBE,
                    expectedItemId = "paper",
                    requiredNameKeywords = listOf("Свиток")
                )
            ),
            AutoBuyTarget(
                name = "Зелье силы",
                maxTotalPrice = 250_000.0,
                maxUnitPrice = 250_000.0,
                specification = ItemSpecification(
                    server = AutoBuyServer.FILLCUBE,
                    expectedItemId = "potion",
                    requiredNameKeywords = listOf("Сила")
                )
            )
        )
    }

    fun getPresetsForServer(server: AutoBuyServer): List<AutoBuyTarget> {
        return when (server) {
            AutoBuyServer.FUNTIME -> getFunTimePresets()
            AutoBuyServer.HOLYWORLD -> getHolyWorldPresets()
            AutoBuyServer.FILLCUBE -> getFillCubePresets()
            else -> getFunTimePresets() + getHolyWorldPresets() + getFillCubePresets()
        }
    }
}
