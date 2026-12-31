package com.breachline.game.core

/**
 * The Base drawn from above: the compound inside its wall (ops room, barracks, mess hall, the tower with
 * the roof, med bay, gym, garage, the range), the gate on the east side, the road, and the town beyond it
 * (the bar, the market, the riverbank). Everyone walks between places along the yard and through the gate.
 * Map units; the screen scales it.
 */
object BaseMap {
    const val W = 160f
    const val H = 90f

    class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
        val cx get() = (l + r) / 2f
        val cy get() = (t + b) / 2f
        fun contains(x: Float, y: Float) = x in l..r && y in t..b
    }

    /** The compound's wall, and the gate in its east side. */
    val WALL = Box(3f, 3f, 101f, 87f)
    val GATE = 45f to 101f
    /** The middle of the yard, the gate, and the town's square: everyone's way between places. */
    val YARD = 64f to 45f
    val GATE_OUT = 108f to 45f
    val TOWN = 126f to 45f

    val BOX: Map<Place, Box> = mapOf(
        Place.OPS to Box(8f, 8f, 30f, 26f),
        Place.BARRACKS to Box(8f, 31f, 30f, 57f),
        Place.MEDBAY to Box(8f, 62f, 30f, 82f),
        Place.MESS to Box(36f, 8f, 62f, 26f),
        Place.ROOF to Box(38f, 33f, 54f, 51f),
        Place.GYM to Box(36f, 62f, 60f, 82f),
        Place.GARAGE to Box(66f, 62f, 96f, 82f),
        Place.RANGE to Box(68f, 8f, 96f, 28f),
        Place.BAR to Box(113f, 8f, 140f, 28f),
        Place.MARKET to Box(113f, 60f, 141f, 82f),
        Place.RIVER to Box(143f, 30f, 157f, 62f),
    )

    /** Where each place is entered from the yard (or the town's square). */
    fun door(p: Place): Pair<Float, Float> {
        val b = BOX.getValue(p)
        val hub = if (p.town) TOWN else YARD
        // The side of the building that faces the hub.
        return when {
            hub.first > b.r -> b.r to b.cy.coerceIn(b.t + 2f, b.b - 2f)
            hub.first < b.l -> b.l to b.cy
            hub.second > b.b -> b.cx to b.b
            else -> b.cx to b.t
        }
    }

    /** Spot [i] inside [p] for someone to stand or sit at: rows a body apart, so a group stands together. */
    fun spot(p: Place, i: Int): Pair<Float, Float> {
        val b = BOX.getValue(p)
        val gap = 3.8f
        val cols = maxOf(1, ((b.r - b.l - 4f) / gap).toInt())
        val rows = maxOf(1, ((b.b - b.t - 9f) / gap).toInt())
        val inRow = minOf(cols, 4)
        val x = b.cx + (i % inRow - (inRow - 1) / 2f) * gap
        val y = b.t + 7f + (i / inRow % rows) * gap
        return x to y
    }

    /** Where Command stands in [p]: just inside, by the door's corner. */
    fun mine(p: Place): Pair<Float, Float> {
        val b = BOX.getValue(p)
        return (b.l + 3f) to (b.t + 3.5f)
    }

    /** The way from where someone is to spot [i] in [to]: out of their place, through the yard (and the gate, for town), in. */
    fun route(fromX: Float, fromY: Float, from: Place?, to: Place, i: Int): List<Pair<Float, Float>> {
        val pts = ArrayList<Pair<Float, Float>>()
        if (from != null && from != to) pts += door(from)
        if (from != to) {
            val fromTown = from?.town ?: (fromX > GATE.second)
            if (fromTown && !to.town) { pts += TOWN; pts += GATE_OUT; pts += (GATE.second - 2f) to GATE.first; pts += YARD }
            else if (!fromTown && to.town) { pts += YARD; pts += (GATE.second - 2f) to GATE.first; pts += GATE_OUT; pts += TOWN }
            else pts += if (to.town) TOWN else YARD
            pts += door(to)
        }
        pts += spot(to, i)
        return pts
    }

    /** The place at a point of the map, if any. */
    fun placeAt(x: Float, y: Float): Place? = BOX.entries.firstOrNull { it.value.contains(x, y) }?.key
}
