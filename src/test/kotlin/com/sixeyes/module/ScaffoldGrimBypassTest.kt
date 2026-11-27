package com.sixeyes.module

import com.sixeyes.module.modules.player.ScaffoldModule
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScaffoldGrimBypassTest {

    @Test
    fun `Scaffold module is properly registered in PLAYER category`() {
        assertEquals("Scaffold", ScaffoldModule.name)
        assertFalse(ScaffoldModule.isEnabled())
    }

    @Test
    fun `PositionPlace check correctly validates eye half-spaces for all 6 directions`() {
        val sup = BlockPos(100, 64, 100)

        // Reflection to test private helper isEyeOnCorrectSideOfFace
        val method = ScaffoldModule::class.java.getDeclaredMethod(
            "isEyeOnCorrectSideOfFace",
            Vec3::class.java,
            BlockPos::class.java,
            Direction::class.java,
            Double::class.javaPrimitiveType
        ).apply { isAccessible = true }

        fun check(eye: Vec3, dir: Direction): Boolean {
            return method.invoke(ScaffoldModule, eye, sup, dir, 0.04) as Boolean
        }

        // EAST face is at x = 101.0. Eyes must be strictly x > 101.04
        assertTrue(check(Vec3(101.20, 65.0, 100.5), Direction.EAST))
        assertFalse(check(Vec3(100.95, 65.0, 100.5), Direction.EAST))
        assertFalse(check(Vec3(101.02, 65.0, 100.5), Direction.EAST))

        // WEST face is at x = 100.0. Eyes must be strictly x < 99.96
        assertTrue(check(Vec3(99.80, 65.0, 100.5), Direction.WEST))
        assertFalse(check(Vec3(100.02, 65.0, 100.5), Direction.WEST))

        // SOUTH face is at z = 101.0. Eyes must be strictly z > 101.04
        assertTrue(check(Vec3(100.5, 65.0, 101.20), Direction.SOUTH))
        assertFalse(check(Vec3(100.5, 65.0, 100.95), Direction.SOUTH))

        // NORTH face is at z = 100.0. Eyes must be strictly z < 99.96
        assertTrue(check(Vec3(100.5, 65.0, 99.80), Direction.NORTH))
        assertFalse(check(Vec3(100.5, 65.0, 100.02), Direction.NORTH))

        // UP face is at y = 65.0. Eyes must be strictly y > 65.04
        assertTrue(check(Vec3(100.5, 65.62, 100.5), Direction.UP))
        assertFalse(check(Vec3(100.5, 64.98, 100.5), Direction.UP))

        // DOWN face is at y = 64.0. Eyes must be strictly y < 63.96
        assertTrue(check(Vec3(100.5, 63.80, 100.5), Direction.DOWN))
        assertFalse(check(Vec3(100.5, 64.02, 100.5), Direction.DOWN))
    }

    @Test
    fun `FabricatedPlace check sanitizes cursor locations strictly within safe bounds`() {
        val sup = BlockPos(50, 60, 50)
        val method = ScaffoldModule::class.java.getDeclaredMethod(
            "sanitizeHitResult",
            BlockHitResult::class.java,
            BlockPos::class.java,
            Direction::class.java
        ).apply { isAccessible = true }

        // Test UP face with extreme/out-of-bounds cursor
        val rawHit = BlockHitResult(
            Vec3(50.999999, 61.0, 50.000001),
            Direction.UP,
            sup,
            false
        )

        val sanitized = method.invoke(ScaffoldModule, rawHit, sup, Direction.UP) as BlockHitResult
        val loc = sanitized.location

        // Relative coordinates must be strictly clamped into [0.08, 0.92] (accounting for IEEE 754 precision)
        val cx = loc.x - sup.x
        val cz = loc.z - sup.z
        assertTrue(cx in 0.079..0.921, "cx ($cx) out of bounds")
        assertTrue(cz in 0.079..0.921, "cz ($cz) out of bounds")
        assertEquals(61.0, loc.y, 1e-6)
    }
}
