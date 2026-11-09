package com.breachline.game.core

/**
 * A checkpoint: enough of a mission to put it back the way it was. Who's alive and where, what's
 * been smashed, burnt or blown open, your gear and ammo, and how far through the objectives you
 * are. Fires, smoke and flying things aren't kept: a checkpoint is only taken when things are quiet.
 * It's stored as plain text so it survives closing the app.
 */
class Save(
    val level: Int,
    val name: String,
    val seed: Long,
    val loadout: String,
    val time: Float,
    val player: ActorState,
    val weaponIndex: Int,
    /** mag, reserve and fire mode of each weapon you carry. */
    val weapons: List<Triple<Int, Int, Int>>,
    val tactical1Left: Int,
    val tactical2Left: Int,
    val intelTaken: Boolean,
    val intelProgress: Float,
    val radioUp: Boolean,
    val alarm: Boolean,
    val reached: Set<Int>,
    /** Everyone else, by actor id. */
    val actors: List<ActorState>,
    val props: List<PropState>,
    /** Tiles that differ from the level as built (index to tile). */
    val tiles: List<Pair<Int, Tile>>,
    /** Door index, how far open, and burnt or blown off. */
    val doors: List<Triple<Int, Float, Boolean>>,
    val burnt: List<Int>,
    val stats: IntArray,
    /** Each fuse box: on, and smashed. */
    val power: List<Pair<Boolean, Boolean>> = emptyList(),
    /** How many of each merit so far. */
    val score: List<Int> = emptyList(),
    /** The mission's other jobs (see [Ops.state]) and which searchlights are shot out. */
    val ops: List<Int> = emptyList(),
    val searchlights: List<Boolean> = emptyList(),
    /** The convoy (see [Convoy.state]). */
    val convoy: List<Float> = emptyList(),
    /** A facility's security (see [Facility.encode]). */
    val facility: String = "",
    /** A silo's warhead (see [Silo.encode]). */
    val silo: String = "",
    /** The gun in each of your slots, by id (one you picked up off a body may not be your loadout's). */
    val guns: List<String> = emptyList(),
    /** The roster soldiers you brought (see [Roster]), by id; empty for a squad made up on the spot. */
    val squad: List<Int> = emptyList(),
) {
    /** [flags]: 1 leg wound, 2 arm wound, 4 surrendered, 8 tied up, 16 held captive, 32 light on, 64 out of sight (in a truck, not here yet). */
    class ActorState(val id: Int, val alive: Boolean, val x: Float, val y: Float, val facing: Float, val hp: Float, val flags: Int = 0)
    class PropState(val kind: PropKind, val x: Float, val y: Float, val rot: Float, val hp: Float)

    fun encode(): String {
        fun a(s: ActorState) = "${s.id},${if (s.alive) 1 else 0},${s.x},${s.y},${s.facing},${s.hp},${s.flags}"
        return listOf(
            "v=1",
            "level=$level",
            "name=$name",
            "seed=$seed",
            "loadout=$loadout",
            "time=$time",
            "player=${a(player)}",
            "weapon=$weaponIndex",
            "weapons=" + weapons.joinToString(";") { "${it.first},${it.second},${it.third}" },
            "tac=$tactical1Left,$tactical2Left",
            "intel=${if (intelTaken) 1 else 0},$intelProgress",
            "radio=${if (radioUp) 1 else 0},${if (alarm) 1 else 0}",
            "reached=" + reached.joinToString(","),
            "actors=" + actors.joinToString(";") { a(it) },
            "props=" + props.joinToString(";") { "${it.kind.ordinal},${it.x},${it.y},${it.rot},${it.hp}" },
            "tiles=" + tiles.joinToString(";") { "${it.first},${it.second.ordinal}" },
            "doors=" + doors.joinToString(";") { "${it.first},${it.second},${if (it.third) 1 else 0}" },
            "burnt=" + burnt.joinToString(","),
            "stats=" + stats.joinToString(","),
            "power=" + power.joinToString(";") { "${if (it.first) 1 else 0},${if (it.second) 1 else 0}" },
            "score=" + score.joinToString(","),
            "ops=" + ops.joinToString(","),
            "lights=" + searchlights.joinToString(",") { if (it) "1" else "0" },
            "convoy=" + convoy.joinToString(","),
            "facility=$facility",
            "silo=$silo",
            "guns=" + guns.joinToString(";"),
            "squad=" + squad.joinToString(","),
        ).joinToString("\n")
    }

    companion object {
        /** Reads a saved checkpoint back; null if there's none or it can't be read. */
        fun decode(text: String?): Save? {
            if (text.isNullOrBlank()) return null
            return try {
                val m = text.split("\n").associate { it.substringBefore('=') to it.substringAfter('=', "") }
                if (m["v"] != "1") return null
                fun list(k: String) = m[k].orEmpty().split(';').filter { it.isNotEmpty() }.map { it.split(',') }
                fun actor(f: List<String>) = ActorState(f[0].toInt(), f[1] == "1", f[2].toFloat(), f[3].toFloat(), f[4].toFloat(), f[5].toFloat(),
                    f.getOrNull(6)?.toIntOrNull() ?: 0)
                val tac = m["tac"]!!.split(',')
                val intel = m["intel"]!!.split(',')
                val radio = m["radio"]!!.split(',')
                Save(
                    level = m["level"]!!.toInt(),
                    name = m["name"]!!,
                    seed = m["seed"]!!.toLong(),
                    loadout = m["loadout"]!!,
                    time = m["time"]!!.toFloat(),
                    player = actor(m["player"]!!.split(',')),
                    weaponIndex = m["weapon"]!!.toInt(),
                    weapons = list("weapons").map { Triple(it[0].toInt(), it[1].toInt(), it[2].toInt()) },
                    tactical1Left = tac[0].toInt(),
                    tactical2Left = tac[1].toInt(),
                    intelTaken = intel[0] == "1",
                    intelProgress = intel[1].toFloat(),
                    radioUp = radio[0] == "1",
                    alarm = radio[1] == "1",
                    reached = m["reached"].orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet(),
                    actors = list("actors").map { actor(it) },
                    props = list("props").map { PropState(PropKind.values()[it[0].toInt()], it[1].toFloat(), it[2].toFloat(), it[3].toFloat(), it[4].toFloat()) },
                    tiles = list("tiles").map { it[0].toInt() to Tile.values()[it[1].toInt()] },
                    doors = list("doors").map { Triple(it[0].toInt(), it[1].toFloat(), it[2] == "1") },
                    burnt = m["burnt"].orEmpty().split(',').mapNotNull { it.toIntOrNull() },
                    stats = m["stats"]!!.split(',').map { it.toInt() }.toIntArray(),
                    power = list("power").map { (it[0] == "1") to (it[1] == "1") },
                    score = m["score"].orEmpty().split(',').mapNotNull { it.toIntOrNull() },
                    ops = m["ops"].orEmpty().split(',').mapNotNull { it.toIntOrNull() },
                    searchlights = m["lights"].orEmpty().split(',').filter { it.isNotEmpty() }.map { it == "1" },
                    convoy = m["convoy"].orEmpty().split(',').mapNotNull { it.toFloatOrNull() },
                    facility = m["facility"].orEmpty(),
                    silo = m["silo"].orEmpty(),
                    guns = m["guns"].orEmpty().split(';').filter { it.isNotEmpty() },
                    squad = m["squad"].orEmpty().split(',').mapNotNull { it.toIntOrNull() },
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
