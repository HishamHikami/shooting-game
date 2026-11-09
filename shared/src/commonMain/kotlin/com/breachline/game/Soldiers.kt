package com.breachline.game

import com.breachline.game.core.Look
import com.breachline.game.core.SquadRole
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Color
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import kotlin.math.min
import kotlin.math.sin

/**
 * The soldiers as characters: short, chunky and a little blocky (a big squarish head on a small body),
 * drawn from shapes so they stay crisp at any size and can breathe and blink. Used for the squad screen,
 * the briefing, the debrief and the fallen.
 */
object Soldiers {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The commander (you): a balaclava under the helmet, so it could be anyone. */
    val COMMANDER = Look.COMMANDER

    /**
     * Draws a soldier standing, feet on the bottom of [box], as big as fits. [time] drives the idle
     * breathing and blinking ([seed] keeps each soldier out of step with the others); [kia] draws them
     * greyed out, eyes shut.
     */
    fun draw(c: Canvas, look: Look, role: SquadRole?, box: RectF, time: Float, seed: Int, kia: Boolean = false,
             commander: Boolean = false) {
        // Designed 120 units tall, 100 wide, feet at y = 0.
        val k = min(box.width() / 100f, box.height() / 124f)
        c.save()
        c.translate(box.centerX(), box.bottom - 2f * k)
        c.scale(k, k)
        val breathe = if (kia) 0f else sin(time * 2.1f + seed * 1.7f) * 0.9f
        val blink = kia || ((time + seed * 0.83f) % 3.7f) < 0.13f
        fun col(c0: Int) = if (kia) grey(c0) else c0

        // Shadow.
        p.color = 0x55000000
        c.drawOval(-30f, -4f, 30f, 4f, p)

        // Legs and boots.
        p.color = col(shade(look.uniform, -14))
        c.drawRoundRect(-16f, -26f, -2f, -3f, 3f, 3f, p)
        c.drawRoundRect(2f, -26f, 16f, -3f, 3f, 3f, p)
        p.color = col(0xFF2A2622.toInt())
        c.drawRoundRect(-17f, -8f, -1f, 0f, 3f, 3f, p)
        c.drawRoundRect(1f, -8f, 17f, 0f, 3f, 3f, p)

        c.save()
        c.translate(0f, breathe * 0.4f)
        // Backpack peeking out at the sides.
        if (look.backpack) {
            p.color = col(shade(look.vest, -18))
            c.drawRoundRect(-25f, -58f, 25f, -30f, 5f, 5f, p)
        }
        // Body: uniform, vest, belt.
        p.color = col(look.uniform)
        c.drawRoundRect(-20f, -60f, 20f, -22f, 6f, 6f, p)
        p.color = col(look.vest)
        c.drawRoundRect(-16f, -58f, 16f, -27f, 4f, 4f, p)
        p.color = col(shade(look.vest, -16))
        c.drawRect(-14f, -50f, -4f, -42f, p)
        c.drawRect(4f, -50f, 14f, -42f, p)
        p.color = col(0xFF2A2622.toInt())
        c.drawRect(-20f, -29f, 20f, -24f, p)
        p.color = col(0xFFB89A50.toInt())
        c.drawRect(-3f, -29f, 3f, -24f, p)
        // Arms, and the role's kit.
        p.color = col(look.uniform)
        c.drawRoundRect(-28f, -58f, -19f, -32f, 4f, 4f, p)
        c.drawRoundRect(19f, -58f, 28f, -32f, 4f, 4f, p)
        p.color = col(0xFF4A90E2.toInt())
        c.drawRect(-28f, -52f, -19f, -48f, p) // team armband
        if (role == SquadRole.MEDIC) {
            p.color = col(0xFFF2F2F2.toInt())
            c.drawRect(19f, -55f, 28f, -45f, p)
            p.color = col(0xFFD03A30.toInt())
            c.drawRect(22.5f, -54f, 24.5f, -46f, p)
            c.drawRect(20f, -51f, 27f, -49f, p)
        }
        gun(c, role, ::col)
        // Hands.
        p.color = col(look.skin)
        c.drawRoundRect(-28f, -36f, -19f, -28f, 3f, 3f, p)
        c.drawRoundRect(19f, -36f, 28f, -28f, 3f, 3f, p)
        c.restore()

        // Head, bobbing a touch more than the body.
        c.save()
        c.translate(0f, breathe * 0.8f)
        hairBehind(c, look, ::col)
        p.color = col(look.skin)
        c.drawRoundRect(-22f, -102f, 22f, -58f, 10f, 10f, p)
        // Ears.
        c.drawRoundRect(-25f, -84f, -20f, -74f, 2f, 2f, p)
        c.drawRoundRect(20f, -84f, 25f, -74f, 2f, 2f, p)
        face(c, look, blink, commander, ::col)
        headgear(c, look, role, ::col)
        c.restore()

        c.restore()
        p.alpha = 255
    }

    private fun face(c: Canvas, look: Look, blink: Boolean, commander: Boolean, col: (Int) -> Int) {
        if (commander) {
            // Balaclava: only the eyes show.
            p.color = col(0xFF2B2E2A.toInt())
            c.drawRoundRect(-22f, -90f, 22f, -58f, 9f, 9f, p)
            p.color = col(look.skin)
            c.drawRoundRect(-17f, -86f, 17f, -74f, 4f, 4f, p)
        }
        val eyeY = -80f
        p.color = col(0xFF1C1A18.toInt())
        if (blink) {
            c.drawRect(-14f, eyeY + 1f, -7f, eyeY + 3f, p)
            c.drawRect(7f, eyeY + 1f, 14f, eyeY + 3f, p)
        } else {
            c.drawRoundRect(-13f, eyeY - 3f, -7f, eyeY + 4f, 1.5f, 1.5f, p)
            c.drawRoundRect(7f, eyeY - 3f, 13f, eyeY + 4f, 1.5f, 1.5f, p)
            p.color = col(Color.WHITE)
            c.drawRect(-12f, eyeY - 2f, -10f, eyeY, p)
            c.drawRect(8f, eyeY - 2f, 10f, eyeY, p)
        }
        if (commander) return
        // Brows.
        p.color = col(shade(look.hair, -10))
        c.drawRect(-15f, eyeY - 8f, -6f, eyeY - 5.5f, p)
        c.drawRect(6f, eyeY - 8f, 15f, eyeY - 5.5f, p)
        // Cheeks, mouth.
        p.color = col(shade(look.skin, -22))
        c.drawRect(-2f, -73f, 2f, -70f, p) // nose shadow
        p.color = col(shade(look.skin, -55))
        c.drawRoundRect(-5f, -66f, 5f, -64f, 1f, 1f, p)
        when (look.beard) {
            1 -> { // stubble
                p.color = col(look.hair); p.alpha = 70
                c.drawRoundRect(-20f, -72f, 20f, -58f, 8f, 8f, p)
                p.alpha = 255
            }
            2 -> { // beard, with the mouth showing
                p.color = col(look.hair)
                c.drawRoundRect(-21f, -72f, 21f, -57f, 9f, 9f, p)
                c.drawRect(-22f, -78f, -17f, -66f, p)
                c.drawRect(17f, -78f, 22f, -66f, p)
                p.color = col(shade(look.skin, -55))
                c.drawRoundRect(-5f, -67f, 5f, -64f, 1f, 1f, p)
            }
            3 -> { // moustache
                p.color = col(look.hair)
                c.drawRoundRect(-8f, -70f, 8f, -67f, 1.5f, 1.5f, p)
            }
        }
    }

    private fun hairBehind(c: Canvas, look: Look, col: (Int) -> Int) {
        p.color = col(look.hair)
        when (look.hairStyle) {
            2 -> c.drawRoundRect(17f, -86f, 29f, -60f, 5f, 5f, p) // ponytail over the shoulder
            3 -> c.drawRoundRect(-9f, -112f, 9f, -98f, 7f, 7f, p) // bun on top
            4 -> { // curls round the head
                for (i in -2..2) c.drawCircle(i * 10f, -101f, 7f, p)
                c.drawCircle(-23f, -90f, 6f, p); c.drawCircle(23f, -90f, 6f, p)
            }
        }
    }

    private fun headgear(c: Canvas, look: Look, role: SquadRole?, col: (Int) -> Int) {
        // Hair showing under the headgear (or all of it, bare-headed).
        p.color = col(look.hair)
        if (look.hairStyle != 1) {
            c.drawRect(-22f, -96f, -17f, -80f, p)
            c.drawRect(17f, -96f, 22f, -80f, p)
        }
        when (look.headgear) {
            0 -> { // helmet with a strap
                p.color = col(look.helmet)
                c.drawRoundRect(-26f, -110f, 26f, -86f, 11f, 11f, p)
                p.color = col(shade(look.helmet, -18))
                c.drawRect(-27f, -90f, 27f, -85f, p)
                c.drawRect(-23f, -86f, -21f, -66f, p)
                c.drawRect(21f, -86f, 23f, -66f, p)
                if (role == SquadRole.BREACHER) {
                    // Goggles up on the helmet.
                    p.color = col(0xFF22262B.toInt())
                    c.drawRect(-22f, -101f, 22f, -95f, p)
                    p.color = col(0xFF6FB0D8.toInt())
                    c.drawRoundRect(-15f, -103f, -4f, -93f, 3f, 3f, p)
                    c.drawRoundRect(4f, -103f, 15f, -93f, 3f, 3f, p)
                }
            }
            1 -> { // cap, brim forward
                p.color = col(look.helmet)
                c.drawRoundRect(-23f, -108f, 23f, -88f, 9f, 9f, p)
                p.color = col(shade(look.helmet, -15))
                c.drawRoundRect(-25f, -92f, 25f, -86f, 3f, 3f, p)
            }
            2 -> { // beanie with a fold
                p.color = col(shade(look.uniform, -22))
                c.drawRoundRect(-23f, -110f, 23f, -88f, 10f, 10f, p)
                p.color = col(shade(look.uniform, -8))
                c.drawRect(-23f, -94f, 23f, -87f, p)
            }
            else -> { // bare: the hair on top
                p.color = col(look.hair)
                when (look.hairStyle) {
                    1 -> c.drawRoundRect(-22f, -104f, 22f, -94f, 8f, 8f, p) // buzz
                    4 -> c.drawRoundRect(-23f, -106f, 23f, -92f, 9f, 9f, p)
                    else -> {
                        c.drawRoundRect(-23f, -106f, 23f, -91f, 10f, 10f, p)
                        c.drawRect(-23f, -96f, 3f, -88f, p) // a fringe
                    }
                }
            }
        }
    }

    /** The role's gun, held across the body. */
    private fun gun(c: Canvas, role: SquadRole?, col: (Int) -> Int) {
        val dark = col(0xFF1E2023.toInt())
        val mid = col(0xFF3A3F45.toInt())
        c.save()
        when (role) {
            SquadRole.SNIPER -> {
                c.rotate(-24f, 0f, -40f)
                p.color = dark; c.drawRect(-36f, -43f, 40f, -38f, p)
                p.color = mid; c.drawRoundRect(-6f, -49f, 18f, -43f, 2f, 2f, p)
                p.color = col(0xFF6B5A3E.toInt()); c.drawRoundRect(-38f, -44f, -18f, -36f, 2f, 2f, p)
            }
            SquadRole.GUNNER -> {
                p.color = col(0xFFB8963A.toInt())
                for (i in 0..5) c.drawRect(-16f + i * 6f, -58f + i * 4f, -12f + i * 6f, -54f + i * 4f, p) // ammo belt
                p.color = dark; c.drawRect(-30f, -38f, 38f, -31f, p)
                p.color = mid; c.drawRoundRect(-6f, -42f, 12f, -27f, 2f, 2f, p)
                p.color = dark; c.drawRect(30f, -37f, 44f, -33f, p)
            }
            SquadRole.BREACHER -> {
                c.rotate(-12f, 0f, -36f)
                p.color = dark; c.drawRect(-26f, -38f, 32f, -32f, p)
                p.color = col(0xFF6B5A3E.toInt()); c.drawRoundRect(-6f, -40f, 10f, -30f, 2f, 2f, p)
            }
            null -> {
                c.rotate(-16f, 0f, -36f)
                p.color = dark; c.drawRect(-26f, -38f, 32f, -33f, p)
                p.color = mid; c.drawRoundRect(-4f, -42f, 8f, -33f, 2f, 2f, p)
            }
            else -> { // pointman and medic: a compact carbine
                c.rotate(-16f, 0f, -36f)
                p.color = dark; c.drawRect(-22f, -38f, 30f, -33f, p)
                p.color = mid; c.drawRect(-2f, -33f, 4f, -26f, p)
            }
        }
        c.restore()
    }

    private fun Canvas.rotate(deg: Float, px: Float, py: Float) {
        translate(px, py); rotate(deg); translate(-px, -py)
    }

    fun shade(c: Int, d: Int): Int {
        fun ch(v: Int) = (v + d).coerceIn(0, 255)
        return Color.argb(Color.alpha(c), ch(Color.red(c)), ch(Color.green(c)), ch(Color.blue(c)))
    }

    private fun grey(c: Int): Int {
        val g = (Color.red(c) * 0.3f + Color.green(c) * 0.59f + Color.blue(c) * 0.11f).toInt()
        val v = (g * 0.55f + 30).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(c), v, v, v)
    }
}
