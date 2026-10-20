package com.breachline.game.core

/** How a location looks: walls, ground and sky. */
enum class Theme { CITY, DESERT }

/**
 * One campaign mission: its map, where the patrols walk, what to do there and the briefing.
 * Map markers: P you, T teammates, E/S guards on a post (rifleman/shotgunner), I the intel,
 * R the radio (optional sabotage), X the extraction zone; b fuel barrel, q gas cylinder, k wooden box,
 * f spilled fuel, ~ water (see [GameMap]).
 */
class Level(
    val number: Int,
    /** Operation name, shown big. */
    val operation: String,
    val location: String,
    /** A few short lines for the title screen. */
    val briefing: List<String>,
    val rows: List<String>,
    val theme: Theme,
    /** Patrol routes (tile coordinates); a guard walks each one round and round, starting at its first point. */
    val routes: List<List<Pair<Int, Int>>> = emptyList(),
    /** What the objective says while you go for the intel, and once you have it. */
    val intelGoal: String,
    val extractGoal: String,
    /** The first message, and the one once the intel is yours. */
    val intro: String,
    val intelDone: String,
    /** Seconds of standing at the intel to download it (0 = pick it up at once). */
    val intelTime: Float = 0f,
    /** Where the title screen's map backdrop is centred. */
    val titleView: Pair<Float, Float>,
    /**
     * Checkpoints along the way (tile x, tile y, name): reach one and, once nobody is shooting at you,
     * the game saves there. Die, and you go back to the last one instead of the start.
     */
    val checkpoints: List<Triple<Int, Int, String>> = emptyList(),
)

object Campaign {
    /**
     * Level 1, Operation Dust Gate: a walled desert compound used by an Ash Meridian courier cell.
     * Get in (open main gate, or the collapsed west wall), download the ledger in the commander's office
     * in the headquarters, and leave by the back gate to the landing zone. Cutting the radio in the
     * comms shed first means nobody can call the alarm in.
     */
    val DUST_GATE = Level(
        number = 1,
        operation = "DUST GATE",
        location = "Courier compound · desert, day",
        briefing = listOf(
            "An Ash Meridian courier cell runs this compound. Their ledger is on the",
            "commander's laptop in the headquarters: download it, then leave by the",
            "back gate to the helicopter. Optional: cut the radio in the comms shed",
            "first, and no guard can call the alarm in. Fuel drums, gas bottles",
            "and dry scrub burn: use them, and keep clear of them.",
        ),
        rows = listOf(
            "################################################################",
            "#ssssssssssssssssssssssssssssssssssssssssssssssssssssssssssssss#",
            "#ssssssssssssssssssssssssssssshhsssssssssssssssssssXXXXXsssssss#",
            "#ssssssssssshhsssssssssssssssssssssssssssssssssssssXXXXXsssssss#",
            "#ssssssssssssssssssssssssssssssssssssssssshssssssssssssssshssss#",
            "#ssssssssssssssssssssssssssssssssssssssssssssssssssssssssssssss#",
            "#sss#############################################DD#########sss#",
            "#sss#dddddddddddddddddddddddddddddddddddddddddEdddddddddddd#sss#",
            "#sss#d########dddd###w######w######w###ddd##########D#####d#sss#",
            "#sss#d#....c.#dddd#::::::%.....#::::::#ddd#.F............#d#sss#",
            "#sss#d#.R....#dddd#:c::::%..E..#:::Ic:#ddd#.cc..ccc....cc#d#sss#",
            "#sss#dw...E..Ddddd#::::::%.ccc.#:S::::wdddw.cc..ccc....cc#d#sss#",
            "#sss#d#......#ddddD::::::%.ccc.#::::::#dddw...o......o.cc#d#sss#",
            "#sss#d#c.ff.q#dddd#::::c:%.....#:c::::#ddd#.....E......cc#d#sss#",
            "#sss#d###ww###dddd#::::::%.....#::::::#ddd#..............#d#sss#",
            "#sss#ddddddddddddd####D#####D#####D####ddd#.cc..cc.......#d#sss#",
            "#sss#ddddddddddccd#===================#dddD.cc..cc.......#d#sss#",
            "#sss#ddddddddddddd#F==================#ddd#............cc#d#sss#",
            "#sss#dddddddddddddw===o=H=========o===Dddd#...o......o.cc#d#sss#",
            "#sss#d#######ddddd#===================#ddd#............cc#d#sss#",
            "#shs#d#cc..c#ddddd#===================#dddw........cc....#d#sss#",
            "#sss#d#cc...#ddddd###ww##w##DD##w##ww##dddw.ccc....cc.S..#d#sss#",
            "#sss#d#..E..Ddddddddddddddddd__ddddddddddd#.ccc....cc....#d#sss#",
            "#sss#d#.....#dddddddddddddddd__ddddddddddd#............cc#d#sss#",
            "#sss#d#cc...#dddddddddddddddd__ddddddddddd#..............#d#sss#",
            "#sss#d#######dddddddddddddddd__ddddddddddd#######DD#######d#sss#",
            "#sss#ddddddddkkdddddhhddddddd__ddNddddddddddddddddddddddddd#sss#",
            "#ssc#cdddddddkddddddddddddddd__ddddddddddhddddddddddddddddd#sss#",
            "#sssddddddddddddddddddddccddd__ddddccdddddddddddddddddddddd#sss#",
            "#sssddddddddddddhdddddddcdddd__dddddcdddddddddddddddddddddd#sss#",
            "#ssc#ddddddddddddddddddddkddd__dddddddddccddddddddddddddddd#shs#",
            "#sss#dddddddddddddddddddKdkdd__cddddddddddddddddddddddddddd#shs#",
            "#sss#dddddddddddddddddddddddd__dddddddddddddddddddddddddddd#sss#",
            "#sss#d##w#D#######ww###dddddd__ddddddddhddddaaaaaaaaaaaaabb#sss#",
            "#sss#d#F,,,,,q%,,,,,,,#dddddd__ddddddddhddddaaaaaaaacaaffaa#sss#",
            "#sss#d#cc,,cc,%,cc,,cc#dddddd__dddddddddddddaaaaaaaaaaaffab#sss#",
            "#sss#d#,,E,,,,%,,,,,,,wdddddd__dddddddddddddaavvaavvaaafaaa#sss#",
            "#sss#d#,,,,,,,%,,,,,,,#dddddd__dddddddddddddaavvaavvaavvaaa#sss#",
            "#sss#d#cc,,cc,D,cc,,,,#dddddd__dddddddddddddaavvaavvaavvaaa#sss#",
            "#sss#d#,,,,,,,%,,,,,,,Ddddddd__ddccddddddcddaavvaavvaavvaaa#sss#",
            "#shs#d#,,,,,,,%,,,S,,q#ddddddaaaaddddddddcddaaaaaaaaaavvaaa#sss#",
            "#shs#d#cc,,cc,%,cc,,cc#ddddddaaaadddddddddddaaaaaaaaaavvaaa#sss#",
            "#sss#d#,,,,,,,%,,,,,,,wddddddaaaad###ww##dddaaaaaaaaaaaaaaa#sss#",
            "#sss#d#,,,,,,,%,,,,,,,#dbbccdaaaad#c....#dddaaaacaaaEaaaaaa#sss#",
            "#sss#d#################dffdddaaaadD..E..#dddaaaaaaaaaaaaacc#sss#",
            "#sss#ddd~~~zzdddccdddddddddEdaaaad#....c#dddccaaz~~aaaaaacc#sss#",
            "#sss#dddd~~ddddddddddddddddddaaaad#######dddccaaaa~~aaaaaaq#sss#",
            "#sss#########################aaaa###########################sss#",
            "#ssssssssssssssssssssssssssssaaaassssssssssssssssssssssssssssss#",
            "#sssssshhssssssssssssssssssssaaaassssssshssssssssssssssssssssss#",
            "#ssssssssssssssssssshhsssssssaaaassssssssssssssssssssssssssssss#",
            "#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#",
            "#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#",
            "#ssssvvvvssPsTsssssssssssssssssssssssssssssssssssssssssssssssss#",
            "#ssssvvvvsTsTssssssssssssssssssssssssssssssssssssssssssssssssss#",
            "################################################################",
        ),
        theme = Theme.DESERT,
        routes = listOf(
            listOf(5 to 8, 5 to 26, 16 to 30, 16 to 17),
            listOf(20 to 23, 41 to 23, 41 to 38, 24 to 38),
            listOf(43 to 27, 58 to 27, 58 to 32, 43 to 32),
            listOf(5 to 4, 40 to 4, 48 to 2, 58 to 5),
            listOf(43 to 34, 57 to 34, 57 to 46, 46 to 46),
        ),
        intelGoal = "DOWNLOAD THE LEDGER · HQ",
        extractGoal = "EXTRACT · LANDING ZONE, NORTH",
        intro = "Get into the compound: the ledger is in the HQ",
        intelDone = "Ledger downloaded. Extract at the landing zone, north",
        intelTime = 4f,
        titleView = 44f to 38f,
        checkpoints = listOf(
            Triple(30, 45, "SOUTH GATE"),
            Triple(29, 31, "COURTYARD"),
            Triple(29, 23, "HQ STEPS"),
            Triple(50, 7, "NORTH ROAD"),
        ),
    )

    /** Level 2, Operation Glass Ledger: the Kestrel Embassy, which the ledger points to. */
    val GLASS_LEDGER = Level(
        number = 2,
        operation = "GLASS LEDGER",
        location = "Kestrel Embassy · city, day",
        briefing = listOf(
            "The ledger names the Kestrel Embassy as the network's drop. Their",
            "buyer list is on the top floor. Take it and get back to the van.",
        ),
        rows = GameMap.KESTREL_EMBASSY,
        theme = Theme.CITY,
        intelGoal = "SECURE THE INTEL · TOP FLOOR",
        extractGoal = "EXTRACT · BACK TO THE VAN",
        intro = "Secure the intel on the top floor",
        intelDone = "Intel secured. Extract at the van",
        titleView = 12.5f to 35f,
        checkpoints = listOf(
            Triple(12, 35, "GARDEN"),
            Triple(12, 25, "LOBBY"),
            Triple(12, 20, "FIRST FLOOR"),
            Triple(12, 9, "TOP FLOOR"),
        ),
    )

    val levels = listOf(DUST_GATE, GLASS_LEDGER)

    fun level(number: Int) = levels.firstOrNull { it.number == number } ?: levels.first()
}
