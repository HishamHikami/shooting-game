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
        for (c in listOf("idle", "walk", "run", "death_back", "death_fwd")) assertTrue(c, c in bls.clips)
        val sk = bls.skeleton
        val head = sk.find("Head")
        val idle = posed("idle", 0f)
        println("idle head y=${idle.gp[head * 3 + 1]} hips y=${idle.gp[1]}")
        assertTrue(idle.gp[head * 3 + 1] in 1.4f..1.8f)
    }

    @Test
    fun crouchingBendsTheKneesAndKeepsTheFeetPlanted() {
        val sk = bls.skeleton
        val head = sk.find("Head")
        val hips = sk.find("Hips")
        val legs = intArrayOf(sk.find("LeftUpLeg"), sk.find("LeftLeg"), sk.find("LeftFoot"), sk.find("RightUpLeg"), sk.find("RightLeg"), sk.find("RightFoot"))
        for (clip in listOf("idle", "walk")) {
            val stand = posed(clip, 0.4f)
            val p = posed(clip, 0.4f)
            Anim.crouch(sk, p, hips, legs, 0.66f, 0.15f, 1f)
            println("$clip crouched head y=${p.gp[head * 3 + 1]} hips y=${p.gp[hips * 3 + 1]}")
            assertTrue("$clip: head lower", p.gp[head * 3 + 1] < stand.gp[head * 3 + 1] - 0.12f)
            assertTrue("$clip: still above 0.95 m", p.gp[head * 3 + 1] > 0.95f)
            for (f in listOf(legs[2], legs[5])) {
                var d = 0f
                for (c in 0 until 3) d += (p.gp[f * 3 + c] - stand.gp[f * 3 + c]).let { it * it }
                assertTrue("$clip: foot stays put", d < 0.01f * 0.01f)
            }
            // Knees bend forward, in front of the hips.
            assertTrue("$clip: knee forward", p.gp[legs[1] * 3 + 2] > p.gp[hips * 3 + 2])
        }
    }

    @Test
    fun everyCharacterVariantLoadsWithTheSameAnimations() {
        for ((_, files) in Renderer3D.CHARACTERS) for (f in files) {
            val b = Bls.parse(File("src/main/assets/$f").readBytes())
            for (c in listOf("idle", "walk", "run", "death_back", "death_fwd")) assertTrue("$f $c", c in b.clips)
            val sk = b.skeleton
            val head = sk.find("Head")
            val p = Pose(sk.n)
            Anim.sample(sk, b.clips["idle"]!!, 0f, true, p)
            Anim.globals(sk, p)
            println("$f: ${b.vertexCount / 3} tris, idle head y=${p.gp[head * 3 + 1]}")
            assertTrue(f, p.gp[head * 3 + 1] in 1.3f..1.85f)
            Anim.sample(sk, b.clips["death_back"]!!, 99f, false, p)
            Anim.globals(sk, p)
            assertTrue("$f lies down", p.gp[head * 3 + 1] < 0.5f)
        }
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
