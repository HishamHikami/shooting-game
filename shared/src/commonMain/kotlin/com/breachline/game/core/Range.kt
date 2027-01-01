package com.breachline.game.core

/**
 * The Base's firing range, as somewhere you go in and shoot: the same controls, guns, recoil, scopes and
 * damage as an operation, with nobody shooting back. You stand at the firing line on the west and the
 * range runs east: targets at marked distances, an armoured target, targets behind a door, a crate and a
 * thin wall (to see which rounds go through what), and one that walks back and forth. A target that
 * drops stands up again. Every hit is logged ([World.rangeHits]) so the screen can show what each shot did.
 */
object RangeLevel {
    const val W = 72
    const val H = 30
    /** The firing line (x) and where you start on it. */
    const val LINE_X = 6
    const val START_X = LINE_X - 0.5f
    const val START_Y = 12.5f

    enum class Kind(val label: String) { PLAIN("TARGET"), ARMOURED("ARMOURED"), COVER("BEHIND COVER"), MOVING("MOVING") }

    /** A target: where it stands, what it is, and what's in front of it (for the behind-cover ones). */
    class Target(val x: Float, val y: Float, val kind: Kind, val note: String = "")

    private val g = Array(H) { CharArray(W) { 'd' } }
    private val furn = ArrayList<Furnishing>()
    private val targetList = ArrayList<Target>()

    private fun fill(l: Int, t: Int, r: Int, b: Int, c: Char) { for (y in t..b) for (x in l..r) g[y][x] = c }

    /** Distance lanes: one target at each of these, from the firing line. */
    val DISTANCES = listOf(5, 10, 15, 20, 30, 40, 55)

    init {
        // Earth berms all round; a concrete firing line with benches; the lanes are dirt.
        fill(0, 0, W - 1, H - 1, 'u')
        fill(1, 1, W - 2, H - 2, 'd')
        fill(1, 1, LINE_X, H - 2, '.')
        // The distance lanes (north half): one target per lane, staggered so none hides another.
        DISTANCES.forEachIndexed { i, d ->
            val y = 3f + i * 1.3f
            // Measured from where you stand on the line.
            targetList += Target(START_X + d, y + 0.5f, Kind.PLAIN, "$d m")
            furn += Furnishing(Furn.TARGET, START_X + d - 0.5f, y - 0.6f, 1f, 0.5f, solid = false)
        }
        // A berm between the lanes and the rest.
        fill(LINE_X + 3, 13, W - 2, 13, 'u')
        // The armoured target and the walker (south half).
        targetList += Target(START_X + 15f, 16.5f, Kind.ARMOURED, "15 m · body armour")
        targetList += Target(START_X + 20f, 19.5f, Kind.MOVING, "20 m · walking")
        // Behind cover, 12 m out: a door, a crate, a thin wall, each with a target close behind it.
        val cx = LINE_X + 12
        g[22][cx] = 'D'; g[21][cx] = '#'; g[23][cx] = '#'
        targetList += Target(cx + 1.6f, 22.5f, Kind.COVER, "behind a door")
        g[25][cx] = 'c'
        targetList += Target(cx + 1.6f, 25.5f, Kind.COVER, "behind a crate")
        g[27][cx] = '%'; g[28][cx] = '%'
        targetList += Target(cx + 1.6f, 27.5f, Kind.COVER, "behind a thin wall")
        // The firing line: benches, the gun rack, ammo.
        for (y in listOf(3, 7, 11, 17, 22, 26)) furn += Furnishing(Furn.SHOOTING_BENCH, LINE_X - 0.2f, y.toFloat(), 1f, 2f, rot = 1, solid = false)
        furn += Furnishing(Furn.RACK, 1f, 14f, 1f, 3f, rot = 1)
        furn += Furnishing(Furn.AMMO, 1f, 18f, 1f, 2f)
        g[START_Y.toInt()][START_X.toInt()] = 'P'
    }

    val targets: List<Target> get() = targetList

    val level = Level(
        number = -1,
        operation = "THE RANGE",
        location = "The Base · firing range",
        briefing = emptyList(),
        rows = g.map { String(it) },
        theme = Theme.DESERT,
        intelGoal = "",
        extractGoal = "",
        intro = "",
        intelDone = "",
        titleView = START_X to START_Y,
        furniture = furn,
        practice = true,
    )
}

/** One of your rounds landing on a range target: how far, where, what it did. */
class RangeHit(val at: Float, val target: Int, val distance: Float, val zone: HitZone?, val damage: Float, val soaked: Float, val killed: Boolean, val weapon: String, /** Which shot of the session it was (1 = the first). */ val shot: Int = 0)
