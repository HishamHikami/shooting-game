package com.breachline.game.gfx

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CharacterTest {
    private val bls = Bls.parse(File("src/main/assets/models/soldier.bls").readBytes())

    private fun posed(clip: String, t: Float): Pose {
        val sk = bls.skeleton
        val p = Pose(sk.n)
        Anim.sample(sk, bls.clips[clip]!!, t, false, p)
        Anim.globals(sk, p)
        return p
    }

    @Test
    fun theSoldierHasEveryClipAndStandsUpright() {
        for (c in listOf("idle", "walk", "crouch", "run", "death_back", "death_fwd")) assertTrue(c, c in bls.clips)
        val sk = bls.skeleton
        val head = sk.find("Head")
        val idle = posed("idle", 0f)
        println("idle head y=${idle.gp[head * 3 + 1]} hips y=${idle.gp[1]}")
        assertTrue(idle.gp[head * 3 + 1] in 1.4f..1.8f)
        val crouch = posed("crouch", 0.3f)
        assertTrue("crouched head lower", crouch.gp[head * 3 + 1] < idle.gp[head * 3 + 1] - 0.2f)
    }

    @Test
    fun deathsEndLyingOnTheFloor() {
        val sk = bls.skeleton
        val head = sk.find("Head")
        for (c in listOf("death_back", "death_fwd")) {
            val p = posed(c, 99f)
            println("$c head y=${p.gp[head * 3 + 1]} hips y=${p.gp[1]}")
            assertTrue(c, p.gp[head * 3 + 1] in -0.05f..0.5f)
        }
    }

    @Test
    fun armsReachTheWeapon() {
        val sk = bls.skeleton
        val p = posed("walk", 0.5f)
        val arm = sk.find("RightArm"); val fore = sk.find("RightForeArm"); val hand = sk.find("RightHand")
        // Within reach: the chest, in front of the shoulder.
        val tx = p.gp[arm * 3] + 0.05f; val ty = p.gp[arm * 3 + 1] - 0.2f; val tz = p.gp[arm * 3 + 2] + 0.2f
        val palm = floatArrayOf(0f, 0.15f, 0f)
        Anim.reach(sk, p, arm, fore, hand, palm, tx, ty, tz, -0.7f, -1f, -0.3f)
        val h = Anim.end(p, hand, palm)
        val dx = h[0] - tx; val dy = h[1] - ty; val dz = h[2] - tz
        assertTrue("hand on target", dx * dx + dy * dy + dz * dz < 0.02f * 0.02f)
    }
}
