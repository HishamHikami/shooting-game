package com.breachline.game.gfx

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GunModelsTest {
    private fun load(path: String) = Blm.parse(File("src/main/assets/$path").readBytes())

    @Test
    fun everyGeneratedModelLoadsAndPointsDownTheBarrel() {
        for ((id, g) in GunModels.weapons) {
            val m = load(g.file)
            val len = m.max[2] - m.min[2]
            // Muzzle along -Z: the length is the longest side, and it's a sensible size for a weapon.
            assertTrue("$id length $len", len > m.max[1] - m.min[1] && len > m.max[0] - m.min[0] && len in 0.15f..1.4f)
            assertTrue("$id has triangles", m.vertexCount > 300 && m.vertexCount % 3 == 0)
            for (f in listOf(g.gripZ, g.gripY, g.barrelY, g.railZ, g.railY, g.foreZ, g.foreY)) assertTrue(f in 0f..1f)
        }
        for (f in GunModels.attachments.values + listOf(GunModels.FRAG, GunModels.CANISTER)) {
            val m = load(f)
            assertTrue(f, m.vertexCount > 100 && m.texSize >= 64)
        }
    }
}
