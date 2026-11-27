package com.sixeyes.module

import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.module.modules.combat.NoFriendDamageModule
import com.sixeyes.module.setting.BooleanSetting
import net.minecraft.world.entity.Entity
import java.util.function.Predicate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NoFriendDamageModuleTest {

    private fun setting(name: String): BooleanSetting =
        NoFriendDamageModule.settings.first { it.name == name } as BooleanSetting

    @AfterTest
    fun tearDown() {
        NoFriendDamageModule.setEnabled(false, notify = false)
        setting("Cancel Swing").set(false)
        setting("Hit Through").set(false)
    }

    @Test
    fun `module metadata and default settings match expectations`() {
        assertEquals("NoFriendDamage", NoFriendDamageModule.name)
        assertEquals(COMBAT, NoFriendDamageModule.category)
        assertFalse(NoFriendDamageModule.isEnabled())
        assertFalse(NoFriendDamageModule.cancelSwing)
        assertFalse(NoFriendDamageModule.hitThrough)
        assertEquals(listOf("Cancel Swing", "Hit Through"), NoFriendDamageModule.settings.map { it.name })
    }

    @Test
    fun `protection and setting helpers respect enabled state`() {
        assertFalse(NoFriendDamageModule.shouldProtect(moduleEnabled = false, isFriendTarget = true))
        assertFalse(NoFriendDamageModule.shouldProtect(moduleEnabled = true, isFriendTarget = false))
        assertTrue(NoFriendDamageModule.shouldProtect(moduleEnabled = true, isFriendTarget = true))

        setting("Cancel Swing").set(true)
        setting("Hit Through").set(true)
        assertFalse(NoFriendDamageModule.shouldCancelSwing())
        assertFalse(NoFriendDamageModule.shouldHitThrough())

        NoFriendDamageModule.setEnabled(true, notify = false)
        assertTrue(NoFriendDamageModule.shouldCancelSwing())
        assertTrue(NoFriendDamageModule.shouldHitThrough())
    }

    @Test
    fun `filterPickPredicate returns original predicate unless enabled and hitThrough is active`() {
        val original = Predicate<Entity> { true }
        assertSame(original, NoFriendDamageModule.filterPickPredicate(original))

        NoFriendDamageModule.setEnabled(true, notify = false)
        assertSame(original, NoFriendDamageModule.filterPickPredicate(original))
    }
}
