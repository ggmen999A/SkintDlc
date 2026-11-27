package com.sixeyes.module

import com.sixeyes.module.modules.combat.AutoGAppleModule
import com.sixeyes.module.modules.combat.ClickWindChargeModule
import com.sixeyes.module.modules.combat.HoverTotemModule
import com.sixeyes.module.modules.combat.MaceKillerModule
import com.sixeyes.module.modules.combat.PlacementOptimizerModule
import com.sixeyes.module.modules.movement.ElytraFlyModule
import com.sixeyes.module.modules.other.HealthResolverModule
import com.sixeyes.module.modules.other.VanishDetectorModule
import com.sixeyes.module.modules.player.ChorusDelayModule
import com.sixeyes.module.modules.player.ClickPearlModule
import com.sixeyes.module.modules.player.SpeedMineModule
import com.sixeyes.module.modules.player.ChestStealerModule
import com.sixeyes.module.modules.player.MiddleClickFriendModule
import com.sixeyes.module.modules.player.FastExpModule
import com.sixeyes.module.modules.player.AutoToolModule
import com.sixeyes.module.modules.player.NoFallModule
import com.sixeyes.module.modules.render.AdvancedStashFinderModule
import com.sixeyes.module.modules.render.BloomModule
import com.sixeyes.module.modules.render.CameraClipModule
import com.sixeyes.module.modules.render.ColorGradingModule
import com.sixeyes.module.modules.render.HoleTunnelStairsESPModule
import com.sixeyes.module.modules.render.MotionBlurModule
import com.sixeyes.module.modules.render.PointersModule
import com.sixeyes.module.modules.render.PredictionsModule
import com.sixeyes.module.modules.render.SeeInvisiblesModule

import com.sixeyes.client.extensions.Category
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.interfaces.ILoadable
import java.util.EnumMap
import java.util.Collections
import com.sixeyes.module.modules.combat.AimAssistModule
import com.sixeyes.module.modules.combat.AutoArmorModule
import com.sixeyes.module.modules.combat.TriggerBotModule
import com.sixeyes.module.modules.combat.SurroundModule
import com.sixeyes.module.modules.combat.AntiBotModule
import com.sixeyes.module.modules.combat.AutoAnchorModule
import com.sixeyes.module.modules.combat.AutoCrystalModule
import com.sixeyes.module.modules.combat.AutoPotModule
import com.sixeyes.module.modules.combat.AutoShieldModule
import com.sixeyes.module.modules.combat.AutoSoupModule
import com.sixeyes.module.modules.combat.AutoTotemModule
import com.sixeyes.module.modules.combat.AutoSwapModule
import com.sixeyes.module.modules.combat.HitAuraModule
import com.sixeyes.module.modules.combat.legit.LegitAuraModule
import com.sixeyes.module.modules.combat.NeuroAIModule
import com.sixeyes.module.modules.combat.NoFriendDamageModule
import com.sixeyes.module.modules.combat.PvpTraiinerBot
import com.sixeyes.module.modules.combat.ReachModule
import com.sixeyes.module.modules.combat.ShieldBreakerModule
import com.sixeyes.module.modules.combat.VelocityModule
import com.sixeyes.module.modules.movement.AutoSprintModule
import com.sixeyes.module.modules.movement.ElytraMotionModule
import com.sixeyes.module.modules.movement.FlightModule
import com.sixeyes.module.modules.movement.InventoryMoveModule
import com.sixeyes.module.modules.movement.NoSlowModule
import com.sixeyes.module.modules.movement.NoWebModule
import com.sixeyes.module.modules.movement.SpeedModule
import com.sixeyes.module.modules.movement.SpiderModule
import com.sixeyes.module.modules.movement.StrafeModule
import com.sixeyes.module.modules.movement.StepModule
import com.sixeyes.module.modules.movement.SafeWalkModule
import com.sixeyes.module.modules.movement.SnapTapModule
import com.sixeyes.module.modules.other.AuctionHelperModule
import com.sixeyes.module.modules.other.autobuy.AutoBuyModule
import com.sixeyes.module.modules.other.AutoRespawnModule
import com.sixeyes.module.modules.other.NameProtectModule
import com.sixeyes.module.modules.other.OptimizerModule
import com.sixeyes.module.modules.other.AuraStatsModule
import com.sixeyes.module.modules.other.PacketLoggerModule
import com.sixeyes.module.modules.other.RotationStatsModule
import com.sixeyes.module.modules.other.TestModule
import com.sixeyes.module.modules.player.NoDelayModule
import com.sixeyes.module.modules.player.ScaffoldModule
import com.sixeyes.module.modules.player.ServerHelperModule
import com.sixeyes.module.modules.player.WardenHelperModule
import com.sixeyes.module.modules.player.VoidRescueModule
import com.sixeyes.module.modules.player.BedwarsShopModule
import com.sixeyes.module.modules.render.BoxESPModule
import com.sixeyes.module.modules.render.AmbienceModule
import com.sixeyes.module.modules.render.ClickGuiModule
import com.sixeyes.module.modules.render.ESPModule
import com.sixeyes.module.modules.render.FullbrightModule
import com.sixeyes.module.modules.render.HandShaderModule
import com.sixeyes.module.modules.render.HitParticlesModule
import com.sixeyes.module.modules.render.InterfaceModule
import com.sixeyes.module.modules.render.NoRenderModule
import com.sixeyes.module.modules.render.PauseMenuModule
import com.sixeyes.module.modules.render.ScreensModule
import com.sixeyes.module.modules.render.StorageESPModule
import com.sixeyes.module.modules.render.TagsModule
import com.sixeyes.module.modules.render.TargetESPModule
import com.sixeyes.module.modules.render.TracersModule
import com.sixeyes.module.modules.render.TrailsModule
import com.sixeyes.module.modules.render.ViewModelModule
import com.sixeyes.module.modules.render.WorldParticlesModule
import com.sixeyes.module.modules.render.DamageNumbersModule
import com.sixeyes.module.modules.render.KillEffectsModule
import com.sixeyes.module.modules.render.CrosshairModule
import com.sixeyes.module.modules.render.GlassHotbarModule
import com.sixeyes.module.modules.render.GlassScoreboardModule

object ModuleManager : ILoadable {
    private val _modules: MutableList<Module> = ArrayList()
    val modules: List<Module>
        get() = _modules

    private val categoryMap = EnumMap<Category, List<Module>>(Category::class.java)
    private val subCategoryMap = EnumMap<SubCategory, List<Module>>(SubCategory::class.java)

    override fun load() {
        _modules.clear()
        add(
            AimAssistModule,
            MaceKillerModule,
            AutoArmorModule,
            TriggerBotModule,
            SurroundModule,
            HitAuraModule,
            LegitAuraModule,
            NeuroAIModule,
            PvpTraiinerBot,
            ReachModule,
            ShieldBreakerModule,
            AutoShieldModule,
            VelocityModule,
            AntiBotModule,
            NoFriendDamageModule,
            AutoPotModule,
            AutoSoupModule,
            AutoGAppleModule,
            AutoTotemModule,
            HoverTotemModule,
            PlacementOptimizerModule,
            ClickWindChargeModule,
            AutoSwapModule,
            AutoCrystalModule,
            AutoAnchorModule,
            AutoSprintModule,
            ElytraFlyModule,
            ElytraMotionModule,
            FlightModule,
            InventoryMoveModule,
            NoSlowModule,
            NoWebModule,
            SpeedModule,
            SpiderModule,
            StrafeModule,
            StepModule,
            SafeWalkModule,
            SnapTapModule,
            NoFallModule,
            NoDelayModule,
            ScaffoldModule,
            VoidRescueModule,
            BedwarsShopModule,
            ClickPearlModule,
            ChorusDelayModule,
            ChestStealerModule,
            MiddleClickFriendModule,
            FastExpModule,
            AutoToolModule,
            SpeedMineModule,
            ServerHelperModule,
            WardenHelperModule,
            TestModule,
            PacketLoggerModule,
            RotationStatsModule,
            AuraStatsModule,
            HealthResolverModule,
            VanishDetectorModule,
            AuctionHelperModule,
            AutoBuyModule,
            AutoRespawnModule,
            NameProtectModule,
            OptimizerModule,
            ClickGuiModule,
            InterfaceModule,
            PauseMenuModule,
            ScreensModule,
            TagsModule,
            SeeInvisiblesModule,
            CameraClipModule,
            PointersModule,
            PredictionsModule,
            ESPModule,
            BoxESPModule,
            StorageESPModule,
            AdvancedStashFinderModule,
            HoleTunnelStairsESPModule,
            TargetESPModule,
            FullbrightModule,
            AmbienceModule,
            TracersModule,
            ViewModelModule,
            HandShaderModule,
            TrailsModule,
            HitParticlesModule,
            WorldParticlesModule,
            DamageNumbersModule,
            KillEffectsModule,
            CrosshairModule,
            GlassHotbarModule,
            GlassScoreboardModule,
            BloomModule,
            MotionBlurModule,
            ColorGradingModule,
            NoRenderModule
        )

        val alphabetical = compareBy(String.CASE_INSENSITIVE_ORDER) { module: Module -> module.name }
        _modules.sortWith(alphabetical)

        categoryMap.clear()
        for (category in Category.entries) {
            categoryMap[category] = Collections.unmodifiableList(
                _modules.filter { it.category == category }.sortedWith(alphabetical)
            )
        }

        subCategoryMap.clear()
        for (subCategory in SubCategory.entries) {
            subCategoryMap[subCategory] = Collections.unmodifiableList(
                _modules.filter { it.subCategory == subCategory }.sortedWith(alphabetical)
            )
        }
    }

    private fun add(vararg module: Module) {
        _modules.addAll(module)
    }

    fun getByCategory(category: Category): List<Module> =
        categoryMap[category] ?: emptyList()

    fun getBySubCategory(subCategory: SubCategory): List<Module> =
        subCategoryMap[subCategory] ?: emptyList()

    fun getByName(name: String): Module? =
        _modules.firstOrNull { it.name.equals(name, ignoreCase = true) }

    inline fun <reified T : Module> get(): T? =
        modules.firstOrNull { it is T } as? T

    fun onWorldChange() {
        for (module in _modules) {
            try {
                module.onWorldChange()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
