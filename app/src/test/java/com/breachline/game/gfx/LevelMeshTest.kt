package com.breachline.game.gfx

import com.breachline.game.core.GameMap
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelMeshTest {
    @Test
    fun buildsQuicklyAndLightsRoomsAndOutside() {
        val map = GameMap(GameMap.KESTREL_EMBASSY)
        val t0 = System.nanoTime()
        val level = LevelMesh(map)
        val ms = (System.nanoTime() - t0) / 1e6
        val verts = level.opaque.size / MeshBuilder.STRIDE
        println("level: $verts vertices, built in ${ms.toInt()} ms")
        assertTrue(verts in 10_000..400_000)
        val out = FloatArray(3)
        level.lightAt(12.5f, 35.5f, out) // garden in the sun
        val garden = out[0]
        level.lightAt(4.5f, 3.5f, out) // intel room, lamp-lit
        assertTrue("garden=$garden room=${out[0]}", garden > 0.6f && out[0] > 0.6f)
        level.lightAt(12.5f, 9.5f, out) // corridor between rooms: still lit, not black
        assertTrue("corridor=${out[0]}", out[0] > 0.3f)
    }
}
