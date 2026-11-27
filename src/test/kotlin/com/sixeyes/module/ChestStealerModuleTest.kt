package com.sixeyes.module

import com.sixeyes.client.extensions.Category
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.module.modules.combat.AutoCrystalModule
import com.sixeyes.module.modules.player.ChestStealerModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChestStealerModuleTest {

    @Test
    fun `ChestStealerModule has correct Player category and defaults`() {
        assertEquals(Category.PLAYER, ChestStealerModule.category)
        assertEquals(SubCategory.PLAYER_ACTION, ChestStealerModule.subCategory)
        assertEquals("ChestStealer", ChestStealerModule.name)

        assertEquals("Smart", ChestStealerModule.mode)
        assertTrue(ChestStealerModule.ignoreTrash)
        assertTrue(ChestStealerModule.autoClose)
        assertEquals(25.0, ChestStealerModule.delay, 1e-4)
    }

    @Test
    fun `AutoCrystalModule has BlackOut 0-tick packet break enabled`() {
        assertTrue(AutoCrystalModule.packetBreak)
        assertTrue(AutoCrystalModule.instantPacketBreak)
    }
}
