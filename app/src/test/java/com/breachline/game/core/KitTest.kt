package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KitTest {
    @Test
    fun everyGunHasItsOwnList() {
        for (g in Arsenal.all) assertTrue(g.name, Arsenal.kits[g.id]?.isNotEmpty() == true)
        for (m in Arsenal.secondaries.filter { it.melee }) assertTrue(Attachment.values().none { m.accepts(it) })
    }

    @Test
    fun builtInPartsCantBeFittedAgain() {
        // Both LMGs and the LANCE come with a bipod.
        for (g in listOf(Arsenal.ANVIL_60, Arsenal.BRUTE_249, Arsenal.LANCE_50)) {
            assertTrue(g.name, g.bipod)
            assertFalse(g.name, g.accepts(Attachment.BIPOD))
        }
        // Built-in scopes and sights.
        for (g in listOf(Arsenal.HALCYON_338, Arsenal.LANCE_50, Arsenal.ANVIL_60, Arsenal.WARDEN_PDW))
            assertTrue(g.name, Attachment.values().none { it.slot == AttachSlot.OPTIC && g.accepts(it) })
        assertFalse(Arsenal.TALON_7.accepts(Attachment.VERTICAL_GRIP))
    }

    @Test
    fun oldShotgunsTakeOnlyAChoke() {
        for (g in listOf(Arsenal.MAUL_8, Arsenal.COACH_SXS)) {
            assertFalse(g.name, g.accepts(Attachment.EXTENDED_MAG))
            assertEquals(g.name, setOf(Attachment.CHOKE), Arsenal.kits[g.id])
        }
        // Belt-fed: no bigger magazine.
        assertFalse(Arsenal.ANVIL_60.accepts(Attachment.EXTENDED_MAG))
        assertFalse(Arsenal.BRUTE_249.accepts(Attachment.EXTENDED_MAG))
    }

    @Test
    fun aSavedBuildLosesPartsThatNoLongerFit() {
        val b = Build.decode("COACH_SXS:EXTENDED_MAG,CHOKE,RED_DOT")!!
        assertEquals(2, b.spec.magSize)
        assertEquals(listOf(Attachment.CHOKE), b.spec.attachments)
        assertEquals(b, b.toggle(Attachment.EXTENDED_MAG))
    }
}
