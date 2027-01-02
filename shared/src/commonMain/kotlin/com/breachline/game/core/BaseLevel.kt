package com.breachline.game.core

/**
 * The Base as a place you walk round, from above, like an operation's map: the compound inside its wall
 * (the ops room, your quarters, the mess hall, the range, the barracks, the armory, the tower's rooftop, the
 * med bay, the gym, the garage, the parade ground and the gate) and the town outside it (the street, the
 * bar, the market and its café, the riverbank). Every room is furnished; step inside and its roof comes off.
 *
 * Built here from rooms and furniture rather than drawn by hand, so a room can move without redrawing the
 * map. [areas] say which tiles are which place, [spots] where people stand or sit in each (in groups: the
 * first few together, then the next few), [uses] what you can use (the map table, your bed, the wardrobe).
 */
object BaseLevel {
    const val W = 132
    const val H = 106

    /** A place's floor, in tiles (inclusive). */
    class Area(val place: Place, val l: Int, val t: Int, val r: Int, val b: Int) {
        fun contains(x: Float, y: Float) = x >= l && x < r + 1 && y >= t && y < b + 1
        val cx get() = (l + r + 1) / 2f
        val cy get() = (t + b + 1) / 2f
    }

    /** Somewhere to stand or sit, facing [face] (radians: 0 east, π/2 south). */
    class Spot(val x: Float, val y: Float, val face: Float)

    /** What you can use at the Base, and where you stand to use it. */
    enum class Use(val label: String) {
        OPS_TABLE("OPERATIONS"), BED("SLEEP"), WARDROBE("CHANGE CLOTHES"), DESK("SQUAD FILES"), RACK("LOADOUT"),
        POOL("PLAY POOL"), RANGE("SHOOT"),
    }
    class UsePoint(val use: Use, val place: Place, val x: Float, val y: Float)

    /**
     * A room in the fortress: whose it is ([owner], a callsign in lower case, or empty for the shared rooms),
     * what it's called, a line about it, its floor (inclusive) and where people stand or sit in it (the owner
     * first; a friend visiting gets the next).
     */
    class Room(val owner: String, val label: String, val blurb: String, val l: Int, val t: Int, val r: Int, val b: Int) {
        val spots = ArrayList<Spot>()
        fun contains(x: Float, y: Float) = x >= l && x < r + 1 && y >= t && y < b + 1
    }

    private const val E = 0f
    private const val S = 1.5708f
    private const val Wst = 3.1416f
    private const val N = -1.5708f

    private val g = Array(H) { CharArray(W) { 's' } }
    private val furn = ArrayList<Furnishing>()
    private val areaList = ArrayList<Area>()
    private val spotMap = HashMap<Place, ArrayList<Spot>>()
    private val useList = ArrayList<UsePoint>()
    private val roomList = ArrayList<Room>()
    private var current: Room? = null

    /**
     * A fortress room (walls round [l]..[r], [t]..[b], [floor] inside); what follows is furnished into it.
     * Laid out for [l]..[r] but built at [nl]..[nr]: what follows is squeezed to fit (the keep took two more
     * rooms when the roster went to twelve, so each room gave up a little).
     */
    private fun keepRoom(owner: String, label: String, blurb: String, l: Int, t: Int, r: Int, b: Int, floor: Char, nl: Int = l, nr: Int = r) {
        squeeze = null
        room(nl, t, nr, b, floor)
        squeeze = if (nl != l || nr != r) intArrayOf(l, r, nl, nr) else null
        val rm = Room(owner, label, blurb, nl + 1, t + 1, nr - 1, b - 1)
        roomList += rm
        current = rm
    }
    /** The room being furnished was laid out wider: (l, r, nl, nr). */
    private var squeeze: IntArray? = null
    private fun sx(x: Double): Double {
        val q = squeeze ?: return x
        return q[2] + (x - q[0]) * (q[3] - q[2]) / (q[1] - q[0]).toDouble()
    }
    private fun sxi(x: Int): Int = squeeze?.let { q -> if (x < q[0] || x > q[1]) x else kotlin.math.round(sx(x.toDouble())).toInt() } ?: x
    /** Somewhere to be in the room just started. */
    private fun at(x: Number, y: Number, face: Float) {
        val q = squeeze
        val sxv = if (q == null) x.toFloat() else sx(x.toDouble()).toFloat().coerceIn(q[2] + 1.4f, q[3] - 0.4f)
        val s = Spot(sxv, y.toFloat(), face)
        current!!.spots += s
        spotMap.getOrPut(Place.KEEP) { ArrayList() } += s
    }

    private fun fill(l: Int, t: Int, r: Int, b: Int, c: Char) { for (y in t..b) for (x in sxi(l)..sxi(r)) g[y][x] = c }
    private fun set(x: Int, y: Int, c: Char) { g[y][sxi(x)] = c }
    /** A building: walls round [l]..[r], [t]..[b], [floor] inside. */
    private fun room(l: Int, t: Int, r: Int, b: Int, floor: Char) { fill(l, t, r, b, '#'); fill(l + 1, t + 1, r - 1, b - 1, floor) }
    private fun f(k: Furn, x: Number, y: Number, w: Number, h: Number, rot: Int = 0, solid: Boolean = true, tint: Int = 0) {
        val q = squeeze
        val fx = if (q == null) x.toFloat() else sx(x.toDouble()).toFloat().coerceIn(q[2] + 1f, maxOf(q[2] + 1f, q[3] - w.toFloat()))
        furn += Furnishing(k, fx, y.toFloat(), w.toFloat(), h.toFloat(), rot, solid, tint)
    }
    private fun area(p: Place, l: Int, t: Int, r: Int, b: Int) { areaList += Area(p, l, t, r, b) }
    private fun spot(p: Place, x: Number, y: Number, face: Float) { spotMap.getOrPut(p) { ArrayList() } += Spot(x.toFloat(), y.toFloat(), face) }
    private fun use(u: Use, p: Place, x: Number, y: Number) { useList += UsePoint(u, p, x.toFloat(), y.toFloat()) }

    init {
        build()
    }

    private fun build() {
        // The ground: sand in the compound, dirt in town, the map's edge.
        fill(91, 1, W - 2, H - 2, 'd')
        fill(0, 0, W - 1, 0, '#'); fill(0, H - 1, W - 1, H - 1, '#'); fill(0, 0, 0, H - 1, '#'); fill(W - 1, 0, W - 1, H - 1, '#')
        // The compound's east wall, the gate in it.
        fill(90, 0, 90, H - 1, '#')
        fill(90, 36, 90, 42, 'a')
        // Paths across the yard: the avenue from the gate, the lanes to the doors.
        fill(1, 37, 89, 42, 'd')
        fill(52, 18, 53, 78, 'd')
        fill(22, 16, 36, 18, 'd')
        fill(2, 16, 62, 17, 'd')
        fill(1, 43, 47, 44, 'd')
        fill(76, 43, 89, 78, 'd')

        ops(); quarters(); mess(); range(); barracks(); armory(); roof(); parade(); medbay(); gym(); garage(); gate()
        // The helipad out past the garage, where Knox's walk along the wall turns round.
        fill(80, 67, 87, 75, 'a')
        town(); bar(); market(); river()
        fortress()
    }

    /** The ops room: the map table, the radios, the screens, your desk. */
    private fun ops() {
        room(1, 1, 21, 15, '.')
        set(11, 15, 'D'); set(5, 15, 'w'); set(17, 15, 'w')
        area(Place.OPS, 2, 2, 20, 14)
        f(Furn.MAP_TABLE, 8, 6, 6, 3)
        f(Furn.SCREENS, 8, 2, 7, 1)
        f(Furn.RADIO, 2, 2, 4, 1)
        f(Furn.CHAIR, 3, 3, 1, 1, rot = 0, solid = false)
        f(Furn.CHAIR, 4.5, 3, 1, 1, rot = 0, solid = false)
        f(Furn.DESK, 16, 3, 3, 2)
        f(Furn.CHAIR, 17, 5, 1, 1, rot = 0, solid = false)
        f(Furn.FILES, 20, 9, 1, 3)
        f(Furn.FILES, 2, 7, 1, 2)
        f(Furn.PLANT, 2, 13, 1, 1)
        f(Furn.PLANT, 20, 13, 1, 1)
        for (cx in listOf(8.5, 10.5, 12.5)) f(Furn.CHAIR, cx, 5, 1, 1, rot = 2, solid = false)
        f(Furn.CHAIR, 7, 6.8, 1, 1, rot = 1, solid = false)
        f(Furn.CHAIR, 14, 6.8, 1, 1, rot = 3, solid = false)
        use(Use.OPS_TABLE, Place.OPS, 11, 9.8)
        spot(Place.OPS, 7.5, 7.3, E); spot(Place.OPS, 9, 5.5, S); spot(Place.OPS, 14.5, 7.3, Wst)
        spot(Place.OPS, 11, 5.5, S); spot(Place.OPS, 13, 5.5, S); spot(Place.OPS, 3.5, 3.5, N)
        spot(Place.OPS, 5, 3.5, N); spot(Place.OPS, 17.5, 5.6, N); spot(Place.OPS, 8.5, 9.8, N); spot(Place.OPS, 13.5, 9.8, N)
    }

    /** Your quarters, next door to the ops room: the bed, the wardrobe, the desk, the shower. */
    private fun quarters() {
        room(21, 1, 35, 15, ',')
        set(28, 15, 'D'); set(21, 11, 'D'); set(33, 15, 'w')
        // The washroom in the corner.
        fill(30, 2, 30, 7, '#'); fill(30, 7, 34, 7, '#'); set(30, 5, 'D')
        fill(31, 2, 34, 6, '.')
        area(Place.QUARTERS, 22, 2, 34, 14)
        f(Furn.BED, 22, 2, 2, 3, rot = 2)
        f(Furn.NIGHTSTAND, 24, 2, 1, 1)
        f(Furn.FOOTLOCKER, 22, 5, 2, 1)
        f(Furn.WARDROBE, 26, 2, 3, 1)
        f(Furn.RUG, 23, 7, 4, 3, solid = false)
        f(Furn.DESK, 22, 12, 3, 2)
        f(Furn.CHAIR, 23, 11, 1, 1, rot = 2, solid = false)
        f(Furn.SHELF, 29, 13, 2, 1)
        f(Furn.ARMCHAIR, 33, 10, 1, 1, rot = 3, solid = false)
        f(Furn.ARMCHAIR, 33, 12, 1, 1, rot = 3, solid = false)
        f(Furn.ROUND_TABLE, 32, 11, 1, 1)
        f(Furn.SHOWER, 33, 2, 2, 2)
        f(Furn.TOILET, 31, 2, 1, 1)
        f(Furn.SINK, 31, 5, 1, 1)
        f(Furn.PLANT, 29, 8, 1, 1)
        use(Use.BED, Place.QUARTERS, 24.6, 4.4)
        use(Use.WARDROBE, Place.QUARTERS, 27.5, 3.6)
        use(Use.DESK, Place.QUARTERS, 23.5, 11.5)
        spot(Place.QUARTERS, 33.5, 10.5, Wst); spot(Place.QUARTERS, 33.5, 12.5, Wst); spot(Place.QUARTERS, 25, 8.5, N)
    }

    /** The mess hall: the kitchen, the serving line, the long tables, the card table. */
    private fun mess() {
        room(37, 1, 62, 17, '.')
        set(49, 17, 'D'); set(37, 10, 'D'); set(42, 17, 'w'); set(57, 17, 'w')
        area(Place.MESS, 38, 2, 61, 16)
        f(Furn.STOVE, 38, 2, 2, 1)
        f(Furn.COUNTER, 40, 2, 5, 1)
        f(Furn.SINK, 45, 2, 1, 1)
        f(Furn.FRIDGE, 46, 2, 2, 1)
        f(Furn.COFFEE, 48, 2, 1, 1)
        f(Furn.SHELF, 54, 2, 7, 1)
        f(Furn.COUNTER, 38, 5, 9, 1)
        f(Furn.LONG_TABLE, 40, 9, 7, 1)
        f(Furn.BENCH, 40, 8, 7, 1, solid = false); f(Furn.BENCH, 40, 10, 7, 1, solid = false)
        f(Furn.LONG_TABLE, 40, 13, 7, 1)
        f(Furn.BENCH, 40, 12, 7, 1, solid = false); f(Furn.BENCH, 40, 14, 7, 1, solid = false)
        f(Furn.LONG_TABLE, 50, 9, 7, 1)
        f(Furn.BENCH, 50, 8, 7, 1, solid = false); f(Furn.BENCH, 50, 10, 7, 1, solid = false)
        f(Furn.ROUND_TABLE, 57, 13, 2, 2)
        f(Furn.CHAIR, 56, 13.5, 1, 1, rot = 1, solid = false); f(Furn.CHAIR, 59, 13.5, 1, 1, rot = 3, solid = false)
        f(Furn.CHAIR, 57.5, 12, 1, 1, rot = 2, solid = false); f(Furn.CHAIR, 57.5, 15, 1, 1, rot = 0, solid = false)
        f(Furn.PLANT, 61, 16, 1, 1)
        f(Furn.TV, 54, 16, 3, 1)
        // Bishop at the stove first (see [BaseDay]), then pairs along the benches, then the card table.
        spot(Place.MESS, 41, 3.6, N); spot(Place.MESS, 43, 3.6, N)
        spot(Place.MESS, 41.5, 8.5, S); spot(Place.MESS, 41.5, 10.5, N); spot(Place.MESS, 43.5, 8.5, S)
        spot(Place.MESS, 56.5, 14, E); spot(Place.MESS, 59.5, 14, Wst); spot(Place.MESS, 58, 12.5, S)
        spot(Place.MESS, 51.5, 8.5, S); spot(Place.MESS, 51.5, 10.5, N); spot(Place.MESS, 44.5, 12.5, S); spot(Place.MESS, 44.5, 14.5, N)
    }

    /** The range: lanes, targets at the far end, the firing line behind sandbags. */
    private fun range() {
        fill(64, 1, 89, 19, 'd')
        fill(64, 19, 89, 19, 'u'); fill(74, 19, 77, 19, 'd')
        fill(64, 1, 64, 18, 'u')
        fill(65, 1, 89, 2, 'u')
        fill(65, 12, 89, 18, 'a')
        area(Place.RANGE, 65, 3, 89, 18)
        for (k in 0 until 6) {
            val x = 66 + k * 4
            f(Furn.TARGET, x + 0.5, 4, 1, 1)
            f(Furn.SHOOTING_BENCH, x, 12, 2, 1)
        }
        f(Furn.AMMO, 88, 14, 1, 2)
        f(Furn.BENCH, 79, 17, 4, 1, solid = false)
        // Two at the line, side by side; the next pair a lane over; a crowd on the bench.
        spot(Place.RANGE, 67, 13.6, N); spot(Place.RANGE, 71, 13.6, N); spot(Place.RANGE, 75, 13.6, N)
        spot(Place.RANGE, 79, 13.6, N); spot(Place.RANGE, 83, 13.6, N); spot(Place.RANGE, 87, 13.6, N)
        spot(Place.RANGE, 80, 17.5, N); spot(Place.RANGE, 82, 17.5, N)
        // The middle lane: step up to it and you're on the range proper (see RangeLevel).
        use(Use.RANGE, Place.RANGE, 77, 13.4)
    }

    /** The barracks: ten bunks with lockers, the table in the middle, a TV and a sofa. */
    private fun barracks() {
        room(1, 19, 21, 42, '.')
        set(21, 30, 'D'); set(11, 42, 'D'); set(21, 23, 'w'); set(21, 37, 'w')
        area(Place.BARRACKS, 2, 20, 20, 41)
        for (y in listOf(21, 25, 29, 33, 37)) {
            f(Furn.BUNK, 2, y, 2, 1, rot = 1)
            f(Furn.LOCKER, 2, y + 1, 1, 1)
        }
        for (y in listOf(21, 25, 32, 36, 40)) {
            f(Furn.BUNK, 19, y, 2, 1, rot = 3)
            if (y < 40) f(Furn.LOCKER, 20, y + 1, 1, 1)
        }
        f(Furn.TV, 9, 20, 4, 1)
        f(Furn.SOFA, 9, 23, 4, 1, rot = 0, solid = false)
        f(Furn.TABLE, 9, 29, 4, 2)
        for (cx in listOf(9.5, 11.5)) { f(Furn.CHAIR, cx, 28, 1, 1, rot = 2, solid = false); f(Furn.CHAIR, cx, 31, 1, 1, rot = 0, solid = false) }
        f(Furn.RUG, 7, 34, 7, 4, solid = false)
        f(Furn.PLANT, 2, 41, 1, 1)
        spot(Place.BARRACKS, 4.6, 21.5, Wst); spot(Place.BARRACKS, 4.6, 25.5, Wst)
        spot(Place.BARRACKS, 10, 23.5, N); spot(Place.BARRACKS, 12, 23.5, N)
        spot(Place.BARRACKS, 10, 28.4, S); spot(Place.BARRACKS, 12, 31.6, N); spot(Place.BARRACKS, 13.6, 29.8, Wst)
        spot(Place.BARRACKS, 18.4, 32.5, E); spot(Place.BARRACKS, 4.6, 33.5, Wst); spot(Place.BARRACKS, 18.4, 36.5, E)
    }

    /** The armory: the racks, the cleaning bench, the ammo. */
    private fun armory() {
        room(24, 19, 35, 30, '.')
        set(29, 30, 'D')
        area(Place.ARMORY, 25, 20, 34, 29)
        f(Furn.RACK, 25, 20, 10, 1)
        f(Furn.RACK, 25, 22, 1, 5, rot = 1)
        f(Furn.AMMO, 34, 22, 1, 3)
        f(Furn.WORKBENCH, 28, 24, 4, 2)
        f(Furn.STOOL, 27, 24.5, 1, 1, solid = false); f(Furn.STOOL, 32, 24.5, 1, 1, solid = false)
        f(Furn.CRATES, 33, 27, 2, 2)
        use(Use.RACK, Place.ARMORY, 29.5, 21.6)
        spot(Place.ARMORY, 27.5, 25, E); spot(Place.ARMORY, 32.5, 25, Wst); spot(Place.ARMORY, 30, 26.6, N)
    }

    /** The tower's rooftop: up the stairs, the water tank, two plastic chairs, the whole sky. */
    private fun roof() {
        fill(38, 21, 50, 33, 'm')
        fill(38, 21, 50, 21, 'l'); fill(38, 33, 50, 33, 'l'); fill(38, 21, 38, 33, 'l'); fill(50, 21, 50, 33, 'l')
        fill(43, 33, 45, 33, 'm')
        area(Place.ROOF, 39, 22, 49, 33)
        f(Furn.WATER_TANK, 39, 22, 3, 3)
        f(Furn.ANTENNA, 48, 22, 1, 1)
        f(Furn.STAIRS, 43, 31, 3, 3, rot = 2, solid = false)
        f(Furn.PLASTIC_CHAIR, 44, 25, 1, 1, rot = 3, solid = false)
        f(Furn.PLASTIC_CHAIR, 46, 25, 1, 1, rot = 3, solid = false)
        f(Furn.COOLER, 45, 26.2, 1, 1)
        f(Furn.GENERATOR, 47, 29, 2, 2)
        spot(Place.ROOF, 44.5, 25.5, Wst); spot(Place.ROOF, 46.5, 25.5, Wst)
        spot(Place.ROOF, 39.6, 28, Wst); spot(Place.ROOF, 39.6, 30, Wst); spot(Place.ROOF, 48.4, 25, E); spot(Place.ROOF, 42, 27, S)
    }

    /** The parade ground, the flag, a jeep parked by the garage. */
    private fun parade() {
        fill(55, 21, 87, 34, 'a')
        f(Furn.FLAGPOLE, 70, 27, 1, 1)
        f(Furn.JEEP, 79, 23, 2, 4)
        for ((x, y) in listOf(2 to 17, 36 to 2, 63 to 6, 23 to 44, 47 to 36, 88 to 21, 51 to 44, 75 to 45, 88 to 60))
            f(Furn.PALM, x, y, 1, 1)
        for ((x, y) in listOf(33 to 16, 52 to 21, 54 to 36, 74 to 42, 46 to 72, 88 to 35))
            f(Furn.LAMP, x, y, 1, 1)
    }

    /** The med bay: four beds with curtains, the cabinets, the doctor's desk. */
    private fun medbay() {
        room(1, 45, 21, 62, '=')
        set(11, 45, 'D'); set(5, 45, 'w'); set(17, 45, 'w')
        area(Place.MEDBAY, 2, 46, 20, 61)
        for ((i, y) in listOf(47, 51, 55, 59).withIndex()) {
            f(Furn.MED_BED, 2, y, 3, 1, rot = 1)
            f(Furn.IV_STAND, 5, y - 1, 1, 1, solid = false)
            if (i < 3) f(Furn.CURTAIN, 2, y + 2, 5, 1, solid = false)
        }
        f(Furn.OP_LIGHT, 2.5, 46.5, 2, 2, solid = false)
        f(Furn.CABINET, 20, 47, 1, 4)
        f(Furn.SINK, 20, 52, 1, 1)
        f(Furn.DESK, 15, 58, 3, 2)
        f(Furn.CHAIR, 16, 57, 1, 1, rot = 2, solid = false)
        f(Furn.CHAIR, 10, 57, 1, 1, solid = false); f(Furn.CHAIR, 11.5, 57, 1, 1, solid = false)
        f(Furn.PLANT, 20, 61, 1, 1)
        spot(Place.MEDBAY, 6.6, 47.5, Wst); spot(Place.MEDBAY, 6.6, 51.5, Wst)
        spot(Place.MEDBAY, 16.5, 56.6, S); spot(Place.MEDBAY, 18.4, 58.5, Wst)
        spot(Place.MEDBAY, 6.6, 55.5, Wst); spot(Place.MEDBAY, 10.5, 57.5, N); spot(Place.MEDBAY, 12, 57.5, N)
    }

    /** The gym: the ring, the bags, the weights, the treadmills. */
    private fun gym() {
        room(24, 45, 46, 64, ',')
        set(35, 45, 'D'); set(30, 45, 'w'); set(41, 45, 'w')
        area(Place.GYM, 25, 46, 45, 63)
        f(Furn.RING, 33, 53, 9, 9, solid = false)
        for ((x, y) in listOf(33 to 53, 41 to 53, 33 to 61, 41 to 61)) f(Furn.POST, x, y, 1, 1)
        f(Furn.WEIGHTS, 25, 46, 1, 6)
        f(Furn.BENCH_PRESS, 27, 48, 2, 1)
        f(Furn.DUMBBELLS, 28, 46, 3, 1)
        f(Furn.PUNCH_BAG, 27, 55, 1, 1); f(Furn.PUNCH_BAG, 27, 58, 1, 1)
        f(Furn.TREADMILL, 44, 47, 1, 2); f(Furn.TREADMILL, 44, 50, 1, 2)
        f(Furn.MAT, 26, 61, 5, 2, solid = false)
        f(Furn.BENCH, 36, 47, 4, 1, solid = false)
        // Two in the ring, facing off; then the bags, the bench, the mats.
        spot(Place.GYM, 35.5, 57.5, E); spot(Place.GYM, 39.5, 57.5, Wst)
        spot(Place.GYM, 28.6, 55.5, Wst); spot(Place.GYM, 28.6, 58.5, Wst); spot(Place.GYM, 29, 49.6, N)
        spot(Place.GYM, 27.5, 62, N); spot(Place.GYM, 37, 47.5, S); spot(Place.GYM, 38.5, 47.5, S)
    }

    /** The garage: two trucks, the workbench and tools, drums and tyres, whatever Drake is building. */
    private fun garage() {
        room(48, 46, 74, 70, '.')
        fill(57, 46, 63, 46, '.')
        set(74, 60, 'D')
        area(Place.GARAGE, 49, 47, 73, 69)
        f(Furn.TRUCK, 50, 49, 3, 7, rot = 0)
        f(Furn.TRUCK, 67, 49, 3, 7, rot = 0, tint = 1)
        f(Furn.WORKBENCH, 50, 68, 6, 1)
        f(Furn.TOOL_WALL, 57, 69, 6, 1)
        f(Furn.DRUMS, 72, 64, 1, 3)
        f(Furn.TYRES, 72, 48, 1, 3)
        f(Furn.HOIST, 61, 60, 2, 2)
        f(Furn.PROJECT, 64, 65, 3, 2)
        f(Furn.STOOL, 65, 64, 1, 1, solid = false)
        f(Furn.CRATES, 49, 58, 2, 3)
        spot(Place.GARAGE, 65.5, 64.5, S); spot(Place.GARAGE, 67.6, 66, Wst)
        spot(Place.GARAGE, 52, 67.4, S); spot(Place.GARAGE, 54, 67.4, S)
        spot(Place.GARAGE, 53.6, 52, E); spot(Place.GARAGE, 66.4, 52, Wst); spot(Place.GARAGE, 60, 62.5, N)
    }

    /** The gate: the guard booth and the barrier. */
    private fun gate() {
        f(Furn.GUARD_BOOTH, 86, 31, 3, 3)
        f(Furn.BARRIER, 89.6, 36, 0.8, 7, solid = false)
        fill(80, 30, 85, 30, 'u'); fill(80, 44, 85, 44, 'u')
        f(Furn.GENERATOR, 84, 47, 2, 2)
        f(Furn.CRATES, 79, 50, 3, 2)
    }

    /** The town outside the gate: the road, the street, houses between the bar and the market. */
    private fun town() {
        fill(91, 37, 99, 42, 'a')
        fill(95, 1, 99, H - 2, 'a')
        fill(94, 1, 94, H - 2, '_'); fill(100, 1, 100, H - 2, '_')
        room(102, 24, 111, 32, '.'); set(106, 32, 'w'); set(102, 28, 'w'); set(109, 24, 'w')
        room(113, 24, 119, 34, '.'); set(116, 34, 'w'); set(113, 29, 'w')
        room(102, 36, 110, 45, '.'); set(102, 40, 'w'); set(106, 45, 'w')
        room(112, 38, 119, 46, '.'); set(115, 38, 'w'); set(112, 42, 'w')
        for ((x, y) in listOf(92 to 10, 92 to 30, 92 to 56, 92 to 70, 101 to 47)) f(Furn.TREE, x, y, 1, 1)
        for ((x, y) in listOf(100 to 22, 100 to 48, 94 to 44)) f(Furn.LAMP, x, y, 1, 1)
        f(Furn.JEEP, 96, 60, 2, 4, tint = 1)
    }

    /** The bar: the counter and stools, bottles behind it, the pool table, booths, a jukebox, darts. */
    private fun bar() {
        room(101, 3, 122, 20, ',')
        set(101, 11, 'D'); set(101, 6, 'w'); set(101, 16, 'w')
        area(Place.BAR, 102, 4, 121, 19)
        f(Furn.BOTTLES, 105, 4, 11, 1)
        f(Furn.BAR_COUNTER, 105, 6, 11, 1)
        for (k in 0 until 6) f(Furn.STOOL, 105.5 + k * 1.9, 7.2, 1, 1, solid = false)
        f(Furn.POOL_TABLE, 109, 12, 4, 2)
        use(Use.POOL, Place.BAR, 111, 11.3)
        for (y in listOf(8, 12, 16)) f(Furn.BOOTH, 119, y, 2, 3)
        f(Furn.JUKEBOX, 121, 4, 1, 1)
        f(Furn.DARTBOARD, 102, 18, 1, 1)
        f(Furn.ROUND_TABLE, 104, 14, 1, 1); f(Furn.ROUND_TABLE, 105, 17, 1, 1)
        f(Furn.CHAIR, 103, 14, 1, 1, rot = 1, solid = false); f(Furn.CHAIR, 104, 16, 1, 1, rot = 1, solid = false)
        spot(Place.BAR, 106, 7.7, N); spot(Place.BAR, 107.9, 7.7, N)
        spot(Place.BAR, 108.4, 13, E); spot(Place.BAR, 113.6, 13, Wst)
        spot(Place.BAR, 118.4, 9.5, E); spot(Place.BAR, 118.4, 13.5, E); spot(Place.BAR, 109.8, 7.7, N)
        spot(Place.BAR, 103.6, 14.5, E); spot(Place.BAR, 104.6, 16.5, E); spot(Place.BAR, 103.5, 18.4, Wst)
    }

    /** The market: stalls under awnings, the fountain, the café's tables and the phone home. */
    private fun market() {
        fill(101, 48, 120, 77, '_')
        area(Place.MARKET, 101, 48, 120, 77)
        for (row in 0 until 2) for (k in 0 until 3) f(Furn.STALL, 103 + k * 6, 50 + row * 7, 4, 2, tint = (row * 3 + k) % 4)
        f(Furn.FOUNTAIN, 109, 64, 3, 3)
        for ((x, y) in listOf(103 to 68, 106 to 68, 103 to 72, 106 to 72)) {
            f(Furn.CAFE_TABLE, x, y, 1, 1)
            f(Furn.CHAIR, x - 1, y, 1, 1, rot = 1, solid = false); f(Furn.CHAIR, x + 1, y, 1, 1, rot = 3, solid = false)
        }
        f(Furn.PHONE, 117, 70, 1, 2)
        f(Furn.CRATES, 118, 52, 2, 2)
        spot(Place.MARKET, 104.5, 52.6, N); spot(Place.MARKET, 106, 52.6, N)
        spot(Place.MARKET, 116.4, 71, E); spot(Place.MARKET, 102.5, 68.5, E); spot(Place.MARKET, 104.5, 68.5, Wst)
        spot(Place.MARKET, 110.5, 59.6, N); spot(Place.MARKET, 112, 59.6, N); spot(Place.MARKET, 108.5, 63.5, E)
    }

    /** The riverbank: the river, the grass, benches under the trees, the little jetty. */
    private fun river() {
        fill(123, 1, 125, H - 2, 'g')
        fill(123, 1, 123, H - 2, '_')
        fill(126, 1, W - 2, H - 2, 'W')
        fill(126, 44, 128, 46, 'm')
        area(Place.RIVER, 123, 22, 130, 76)
        for (y in listOf(30, 52, 66)) f(Furn.PARK_BENCH, 124, y, 1, 2, rot = 1, solid = false)
        for ((x, y) in listOf(125 to 26, 125 to 40, 125 to 58, 125 to 72, 125 to 36)) f(Furn.TREE, x, y, 1, 1)
        f(Furn.BOAT, 129, 42, 1, 3)
        spot(Place.RIVER, 124.5, 30.5, E); spot(Place.RIVER, 124.5, 31.5, E)
        spot(Place.RIVER, 127.5, 45, E); spot(Place.RIVER, 126.5, 45.6, E)
        spot(Place.RIVER, 124.5, 52.5, E); spot(Place.RIVER, 123.5, 60, S)
    }

    /**
     * The fortress at the back of the compound: thick walls, a tower at each corner, the gatehouse, and inside,
     * the great hall with a room off it for each of the twelve, each their own: what they brought from home, how
     * they keep it (Knox's like a barracks inspection, Rook's like a laundry exploded), their country's flag.
     * Off the hall too: the entrance hall and the common room.
     */
    private fun fortress() {
        // The way there from the yard, past the garage.
        fill(52, 71, 53, 78, 'd'); fill(37, 72, 53, 74, 'd'); fill(37, 72, 39, 78, 'd')
        // The walls, two thick, and the towers.
        fill(4, 79, 86, 104, '#')
        fill(1, 75, 6, 80, '#'); fill(84, 75, 89, 80, '#'); fill(1, 99, 5, 104, '#'); fill(85, 99, 89, 104, '#')
        fill(33, 75, 36, 80, '#'); fill(40, 75, 43, 80, '#')
        for ((l, t, r, b) in listOf(listOf(1, 75, 6, 80), listOf(84, 75, 89, 80), listOf(1, 99, 5, 104), listOf(85, 99, 89, 104), listOf(33, 75, 36, 80), listOf(40, 75, 43, 80)))
            f(Furn.TOWER, l, t, r - l + 1, b - t + 1, solid = false)
        f(Furn.FLAGPOLE, 34, 76, 1, 1, solid = false); f(Furn.FLAGPOLE, 41, 76, 1, 1, solid = false)
        f(Furn.LAMP, 36, 72, 1, 1); f(Furn.LAMP, 40, 72, 1, 1)
        f(Furn.PALM, 30, 73, 1, 1); f(Furn.PALM, 46, 73, 1, 1)
        // The great hall, end to end, a runner down it.
        fill(6, 91, 84, 93, '=')
        area(Place.KEEP, 6, 79, 84, 102)
        f(Furn.RUG, 8, 91.6, 75, 1.8, solid = false, tint = 0xFF5A1E22.toInt())
        f(Furn.PLANT, 6, 91, 1, 1); f(Furn.PLANT, 6, 93, 1, 1); f(Furn.PLANT, 84, 91, 1, 1); f(Furn.PLANT, 84, 93, 1, 1)

        // North side, left to right.
        keepRoom("knox", "KNOX'S ROOM", "Bed made tight enough to bounce a coin. Boots in a row. Nothing out of place.", 5, 80, 18, 90, '.')
        set(11, 90, 'D')
        f(Furn.BED, 6, 81, 1, 2, rot = 2, tint = 0xFF4E5A34.toInt())
        f(Furn.FOOTLOCKER, 6, 83, 1, 1)
        f(Furn.BOOTS, 8, 81, 2, 1, solid = false)
        f(Furn.LOCKER, 16, 81, 2, 1)
        f(Furn.FLAG, 11.5, 80.1, 2, 0.8, solid = false, tint = 0)
        f(Furn.PHOTOS, 14, 80.1, 1.8, 0.8, solid = false, tint = 2)
        f(Furn.MAT, 12, 85, 3, 2, solid = false)
        f(Furn.DUMBBELLS, 15, 85, 1, 1)
        f(Furn.TABLE, 6, 87, 2, 1)
        f(Furn.CHAIR, 8, 87, 1, 1, rot = 3, solid = false)
        at(8.5, 87.5, Wst); at(13.5, 86, S); at(7.5, 84.5, Wst)

        keepRoom("vega", "VEGA'S ROOM", "Her medals on a shelf, the rifle on the wall, a red blanket from home.", 18, 80, 31, 90, ',', 18, 32)
        set(24, 90, 'D')
        f(Furn.BED, 28, 81, 2, 3, rot = 2, tint = 0xFF8A2A2E.toInt())
        f(Furn.NIGHTSTAND, 27, 81, 1, 1)
        f(Furn.TROPHIES, 19, 81, 4, 1)
        f(Furn.RACK, 23, 81, 2, 1)
        f(Furn.RUG, 21, 84, 4, 3, solid = false, tint = 0xFF9A5A2A.toInt())
        f(Furn.DESK, 19, 87, 2, 2)
        f(Furn.CHAIR, 21, 87.5, 1, 1, rot = 3, solid = false)
        f(Furn.ARMCHAIR, 28, 86, 1, 1, rot = 3, solid = false, tint = 0xFF8A3A2A.toInt())
        f(Furn.PLANT, 29, 88, 1, 1)
        f(Furn.FLAG, 25, 80.1, 2, 0.8, solid = false, tint = 1)
        at(21.5, 88, Wst); at(28.5, 86.5, Wst); at(23, 85.5, N)

        // The entrance hall, through the gatehouse.
        keepRoom("", "ENTRANCE HALL", "Under the gatehouse: stone floor, a bench for boots, the way into the hall.", 31, 80, 45, 90, '=', 32, 44)
        fill(37, 79, 39, 80, '='); fill(35, 90, 41, 90, '=')
        f(Furn.RUG, 36, 81, 5, 9, solid = false, tint = 0xFF6A1E1E.toInt())
        f(Furn.DESK, 32, 82, 2, 1); f(Furn.CHAIR, 32.5, 83, 1, 1, rot = 0, solid = false)
        f(Furn.BENCH, 43, 82, 1, 3, rot = 3, solid = false)
        f(Furn.PLANT, 32, 88, 1, 1); f(Furn.PLANT, 44, 88, 1, 1)
        f(Furn.PHOTOS, 41.2, 80.1, 3.5, 0.8, solid = false, tint = 1)
        at(43.5, 83.5, Wst); at(33, 83.5, N); at(43.5, 85, Wst)

        keepRoom("rook", "ROOK'S ROOM", "The TV on, the cooler full, the laundry everywhere it isn't in the basket.", 45, 80, 58, 90, '.', 44, 54)
        set(51, 90, 'D')
        f(Furn.BED, 46, 81, 2, 3, rot = 2, tint = 0xFF5A6670.toInt())
        f(Furn.LAUNDRY, 48, 84, 2, 1, solid = false); f(Furn.LAUNDRY, 54, 88, 2, 1, solid = false); f(Furn.LAUNDRY, 46.5, 88, 1.6, 1, solid = false)
        f(Furn.TV, 52, 81, 2, 1, rot = 2)
        f(Furn.SOFA, 51, 85, 3, 1, rot = 0, solid = false, tint = 0xFF6A5A3A.toInt())
        f(Furn.COOLER, 55, 85, 1, 1)
        f(Furn.DUMBBELLS, 56, 81, 1, 1)
        f(Furn.ROUND_TABLE, 48, 86, 1, 1)
        f(Furn.FLAG, 49, 80.1, 2, 0.8, solid = false, tint = 2)
        at(52.5, 85.5, N); at(53.5, 85.5, N); at(47.5, 86.5, E)

        keepRoom("nova", "NOVA'S ROOM", "Bare and bright: a mat, a low table, books, a bonsai she talks to.", 58, 80, 72, 90, ',', 54, 64)
        set(65, 90, 'D')
        f(Furn.BED, 69, 81, 2, 3, rot = 2, tint = 0xFFE8E2D4.toInt())
        f(Furn.NIGHTSTAND, 68, 81, 1, 1); f(Furn.CANDLES, 68, 81, 1, 1, solid = false)
        f(Furn.MAT, 60, 84, 4, 3, solid = false)
        f(Furn.TABLE, 61, 85, 2, 1)
        f(Furn.BOOKCASE, 59, 81, 3, 1, tint = 2)
        f(Furn.PLANT, 63, 81, 1, 1); f(Furn.PLANT, 70, 88, 1, 1)
        f(Furn.CABINET, 66, 81, 1, 1)
        f(Furn.FLAG, 64, 80.1, 2, 0.8, solid = false, tint = 3)
        at(61.5, 84.4, S); at(62.5, 86.6, N); at(67.5, 85.5, Wst)

        keepRoom("hawk", "HAWK'S ROOM", "Photos of mountains, a telescope at the window, a blanket that smells of woodsmoke.", 72, 80, 85, 90, ':', 64, 75)
        set(78, 90, 'D')
        f(Furn.BED, 73, 81, 2, 3, rot = 2, tint = 0xFF6A4A2A.toInt())
        f(Furn.NIGHTSTAND, 75, 81, 1, 1)
        f(Furn.PHOTOS, 76.5, 80.1, 3.5, 0.8, solid = false, tint = 0)
        f(Furn.WARDROBE, 80, 81, 3, 1, tint = 0xFF8A6A44.toInt())
        f(Furn.TELESCOPE, 83, 84, 1, 1)
        f(Furn.RUG, 77, 84, 4, 3, solid = false, tint = 0xFFB8682A.toInt())
        f(Furn.DESK, 82, 87, 2, 2)
        f(Furn.CHAIR, 81, 87.5, 1, 1, rot = 1, solid = false)
        f(Furn.PLANT, 73, 88, 1, 1)
        f(Furn.FLAG, 73.5, 90.1, 2, 0.8, solid = false, tint = 4)
        at(79, 88, E); at(83.5, 85.6, N); at(78.5, 85.5, N)

        keepRoom("flint", "FLINT'S ROOM", "Neat as a blueprint: a drafting desk, coffee cups on a brass tray, a prayer rug by the window.", 75, 80, 85, 90, '.')
        set(80, 90, 'D'); set(85, 84, 'w'); set(86, 84, 'w')
        f(Furn.BED, 83, 81, 2, 3, rot = 2, tint = 0xFF3A5A3A.toInt())
        f(Furn.DESK, 76, 81, 2, 2)
        f(Furn.CHAIR, 77, 83, 1, 1, rot = 0, solid = false)
        f(Furn.COFFEE, 80, 81, 1, 1)
        f(Furn.RUG, 82, 86, 2, 3, solid = false, tint = 0xFF8A2A2A.toInt())
        f(Furn.FOOTLOCKER, 76, 88, 1, 1)
        f(Furn.PLANT, 79, 88, 1, 1)
        f(Furn.FLAG, 76.5, 90.1, 2, 0.8, solid = false, tint = 10)
        at(77.5, 84.5, N); at(80.5, 86, Wst); at(78, 86.5, E)

        // South side, left to right.
        keepRoom("sable", "SABLE'S ROOM", "Dark and quiet. A hammock, plants everywhere, a heavy bag in the corner.", 5, 94, 20, 103, ':', 5, 17)
        set(13, 94, 'D')
        f(Furn.HAMMOCK, 6, 96, 3, 1, rot = 1, solid = false)
        f(Furn.BED, 17, 100, 2, 3, rot = 0, tint = 0xFF2A2A30.toInt())
        f(Furn.PUNCH_BAG, 12, 100, 1, 1)
        f(Furn.PLANT, 6, 101, 1, 1); f(Furn.PLANT, 19, 95, 1, 1); f(Furn.PLANT, 15, 101, 1, 1); f(Furn.PLANT, 9, 95, 1, 1)
        f(Furn.CANDLES, 8, 100, 1, 1, solid = false)
        f(Furn.RUG, 10, 97, 3, 2, solid = false, tint = 0xFF1E5A3A.toInt())
        f(Furn.ROUND_TABLE, 16, 96, 1, 1)
        f(Furn.FLAG, 15, 103.1, 2, 0.8, solid = false, tint = 5)
        at(7.5, 96.5, S); at(11.5, 98, S); at(15.5, 97.5, E)

        keepRoom("drake", "DRAKE'S ROOM", "Half workshop, half bedroom, and the half that's workshop is winning.", 20, 94, 34, 103, '.', 17, 28)
        set(27, 94, 'D')
        f(Furn.BED, 21, 100, 2, 3, rot = 0, tint = 0xFF56613A.toInt())
        f(Furn.WORKBENCH, 28, 101, 4, 1, rot = 0)
        f(Furn.TOOL_WALL, 28, 103.1, 4, 0.8, solid = false)
        f(Furn.CRATES, 32, 96, 2, 2)
        f(Furn.PROJECT, 24, 96, 2, 2)
        f(Furn.DRUMS, 21, 96, 1, 1)
        f(Furn.STOOL, 29, 100, 1, 1, solid = false)
        f(Furn.FLAG, 22, 94.1, 2, 0.8, solid = false, tint = 6)
        at(29.5, 100.5, S); at(25, 98.6, N); at(25.1, 101, Wst)

        // The common room, across the hall from the entrance, with the washroom off it.
        keepRoom("", "COMMON ROOM", "Everyone's: a sofa, the chessboard, the washroom with the good shower.", 34, 94, 46, 103, '=', 28, 39)
        fill(37, 94, 43, 94, '=')
        fill(43, 95, 43, 102, '#'); set(43, 98, 'D'); fill(44, 95, 45, 102, '.')
        f(Furn.TOILET, 44, 95, 1, 1); f(Furn.SINK, 45, 95, 1, 1); f(Furn.SHOWER, 44, 101, 2, 2)
        f(Furn.SOFA, 36, 101, 4, 1, rot = 0, solid = false, tint = 0xFF4A3A5A.toInt())
        f(Furn.CHESS, 38, 97, 2, 2)
        f(Furn.CHAIR, 37, 97.5, 1, 1, rot = 1, solid = false); f(Furn.CHAIR, 40, 97.5, 1, 1, rot = 3, solid = false)
        f(Furn.PLANT, 35, 95, 1, 1); f(Furn.BOOKCASE, 35, 102, 1, 1, tint = 3)
        at(36.5, 98, E); at(41.1, 98, Wst); at(37.5, 101.5, N)

        keepRoom("wren", "WREN'S ROOM", "Pale wood, a lamp, candles, wool and needles. It feels warmer than the rest.", 46, 94, 58, 103, ',', 39, 51)
        set(52, 94, 'D')
        f(Furn.BED, 55, 100, 2, 3, rot = 0, tint = 0xFF7AA0C8.toInt())
        f(Furn.RUG, 49, 97, 4, 3, solid = false, tint = 0xFF6A8AB0.toInt())
        f(Furn.ARMCHAIR, 48, 100, 1, 1, rot = 1, solid = false, tint = 0xFFB8A888.toInt())
        f(Furn.BOOKCASE, 47, 102, 3, 1, tint = 5)
        f(Furn.PLANT, 47, 95, 1, 1); f(Furn.PLANT, 57, 95, 1, 1); f(Furn.PLANT, 53, 101, 1, 1)
        f(Furn.CANDLES, 50, 101, 1, 1, solid = false)
        f(Furn.WARDROBE, 54, 95, 2, 1, tint = 0xFFC8B08A.toInt())
        f(Furn.FLAG, 48, 94.1, 2, 0.8, solid = false, tint = 7)
        at(48.5, 100.5, E); at(51, 98.5, S); at(54.5, 99.5, E)

        keepRoom("bishop", "BISHOP'S ROOM", "Smells of chilli. A hotplate he shouldn't have, a guitar, his family on the wall.", 58, 94, 71, 103, '.', 51, 62)
        set(64, 94, 'D')
        f(Furn.BED, 59, 100, 2, 3, rot = 0, tint = 0xFF8A3A2A.toInt())
        f(Furn.HOTPLATE, 66, 101, 2, 1)
        f(Furn.FRIDGE, 68, 101, 1, 1)
        f(Furn.TABLE, 63, 97, 2, 2)
        f(Furn.CHAIR, 62, 97.5, 1, 1, rot = 1, solid = false); f(Furn.CHAIR, 65, 97.5, 1, 1, rot = 3, solid = false)
        f(Furn.PHOTOS, 59, 94.1, 4, 0.8, solid = false, tint = 1)
        f(Furn.GUITAR, 62, 100, 1, 2, rot = 2, solid = false)
        f(Furn.PLANT, 70, 95, 1, 1)
        f(Furn.FLAG, 66, 94.1, 2, 0.8, solid = false, tint = 8)
        at(62.5, 98, E); at(65.5, 98, Wst); at(67, 100.4, S)

        keepRoom("echo", "ECHO'S ROOM", "Books in six languages, a radio tuned to the news, a rug from Beirut.", 71, 94, 85, 103, ':', 62, 74)
        set(77, 94, 'D')
        f(Furn.BED, 82, 100, 2, 3, rot = 0, tint = 0xFF5A3A5A.toInt())
        f(Furn.BOOKCASE, 72, 95, 3, 1, tint = 1); f(Furn.BOOKCASE, 80, 95, 3, 1, tint = 4)
        f(Furn.DESK, 72, 101, 2, 2)
        f(Furn.CHAIR, 72.5, 100, 1, 1, rot = 2, solid = false)
        f(Furn.RADIO, 74, 102, 1, 1)
        f(Furn.RUG, 76, 97, 4, 3, solid = false, tint = 0xFF8A2A26.toInt())
        f(Furn.ARMCHAIR, 79, 100, 1, 1, rot = 0, solid = false, tint = 0xFF4A5A3A.toInt())
        f(Furn.PLANT, 84, 95, 1, 1)
        f(Furn.FLAG, 74, 94.1, 2, 0.8, solid = false, tint = 9)
        at(73, 100.4, S); at(79.5, 100.5, N); at(78, 98.5, S)

        keepRoom("juno", "JUNO'S ROOM", "Fairy lights, a karaoke mic, a shelf of snacks from home, a basketball on the bed.", 74, 94, 85, 103, ',')
        set(79, 94, 'D')
        f(Furn.BED, 82, 100, 2, 3, rot = 0, tint = 0xFF2A5A9A.toInt())
        f(Furn.SHELF, 75, 95, 3, 1)
        f(Furn.TV, 80, 95, 2, 1, rot = 0)
        f(Furn.RUG, 77, 97, 3, 3, solid = false, tint = 0xFFC8A030.toInt())
        f(Furn.ARMCHAIR, 75, 100, 1, 1, rot = 1, solid = false, tint = 0xFFB83A3A.toInt())
        f(Furn.COOLER, 76, 102, 1, 1)
        f(Furn.PLANT, 84, 95, 1, 1)
        f(Furn.FLAG, 80, 103.1, 2, 0.8, solid = false, tint = 11)
        at(76.5, 100.5, E); at(79.5, 98.5, S); at(80, 101, N)
        current = null
        squeeze = null
    }

    /** Where you come in on a new visit: the ops room, by the door. */
    const val START_X = 11.5f
    const val START_Y = 12.5f

    val rows: List<String> = g.mapIndexed { y, r ->
        val s = String(r)
        if (y == START_Y.toInt()) s.substring(0, START_X.toInt()) + 'P' + s.substring(START_X.toInt() + 1) else s
    }
    val furniture: List<Furnishing> get() = furn
    val areas: List<Area> get() = areaList
    val spots: Map<Place, List<Spot>> get() = spotMap
    val uses: List<UsePoint> get() = useList

    /** The place at (x, y), or null out in the yard or the street. */
    fun placeAt(x: Float, y: Float): Place? = areaList.firstOrNull { it.contains(x, y) }?.place

    fun area(p: Place): Area = areaList.first { it.place == p }

    /** The fortress's rooms. */
    val rooms: List<Room> get() = roomList
    /** The fortress room at (x, y), if any. */
    fun roomAt(x: Float, y: Float): Room? = roomList.firstOrNull { it.contains(x, y) }
    /** [owner]'s room. */
    fun roomOf(owner: String): Room? = roomList.firstOrNull { it.owner == owner }

    /** Spot [i] in [owner]'s room (a visitor gets the next one along). */
    fun roomSpot(owner: String, i: Int): Spot {
        val rm = roomOf(owner) ?: return spot(Place.KEEP, i)
        val s = rm.spots[i % rm.spots.size]
        return if (i < rm.spots.size) s else Spot(s.x + 0.6f * (i / rm.spots.size), s.y, s.face)
    }

    /** Spot [i] in [p] (past the last, round again a step to the side). */
    fun spot(p: Place, i: Int): Spot {
        val list = spotMap[p] ?: return area(p).let { Spot(it.cx, it.cy, S) }
        val s = list[i % list.size]
        return if (i < list.size) s else Spot(s.x + 0.6f * (i / list.size), s.y, s.face)
    }

    /** Where the town begins: the far side of the gate. */
    const val GATE_X = 92f
    const val GATE_Y = 39.5f

    val level = Level(
        number = 0,
        operation = "THE BASE",
        location = "Home · the compound and the town",
        briefing = emptyList(),
        rows = rows,
        theme = Theme.DESERT,
        intelGoal = "",
        extractGoal = "",
        intro = "",
        intelDone = "",
        titleView = START_X to START_Y,
        home = true,
        furniture = furn,
    )
}
