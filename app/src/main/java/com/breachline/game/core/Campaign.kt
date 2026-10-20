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
    /** What the briefing tells you to do, in order. */
    val tasks: List<Task> = emptyList(),
    /**
     * What recon thinks is where, for the briefing's satellite map: rough circles, never the exact
     * spot (and the map shows no one: you find the guards yourself).
     */
    val hints: List<Hint> = emptyList(),
    /** Night: dark outdoors but for lamps and searchlights (see [Lights]); rain muffles footsteps. */
    val night: Boolean = false,
    val rain: Boolean = false,
    /** Out by boat from a jetty instead of by helicopter. */
    val boatExfil: Boolean = false,
    /** Is the intel (marker I) needed to leave? If not, it's a bonus (the manifest). */
    val intelRequired: Boolean = true,
    /** Scores for the second and third star. */
    val silver: Int = Score.SILVER,
    val gold: Int = Score.GOLD,
    /** Career points (your best scores on every mission, added up) it takes to open this mission. */
    val unlockScore: Int = 0,
)

/** One line of the mission's orders; [optional] ones aren't needed to win, but they help. */
class Task(val text: String, val optional: Boolean = false)

/** A rough area on the briefing map (tile coordinates, radius in metres) and what might be there. */
class Hint(val x: Float, val y: Float, val r: Float, val label: String, val danger: Boolean = false)

object Campaign {
    /**
     * Level 1, Operation Dust Gate: a walled desert compound used by an Ash Meridian courier cell, with
     * a small town outside its south-east corner and a dry riverbed to the west. The ledger is in the
     * commander's office in the headquarters; the helicopter waits on the pad north of the walls.
     *
     * Many ways in: the main south gate (watched from the gate tower), the collapsed stretch of the
     * west wall hidden in the scrub, the storm drain from the riverbed (its water is live until the
     * pump house breaker is pulled), or a breaching charge through the mud brick: the barracks' back
     * wall, the east wall from the town, the HQ's east offices, and the north wall by the motor pool.
     */
    val DUST_GATE = Level(
        number = 1,
        operation = "DUST GATE",
        location = "Courier compound · desert, day",
        briefing = listOf(
            "An Ash Meridian courier cell holds this compound. Their ledger is on the",
            "commander's laptop in the HQ: download it, then get to the helicopter",
            "on the pad north of the walls. The main gate is watched from the tower.",
            "Other ways in: a collapsed stretch of the west wall in the scrub; the",
            "storm drain from the riverbed (cut the pump house power first, the",
            "water's live); or blow a hole in the mud brick. Cut the radio in the",
            "comms shed and nobody can call the alarm in.",
        ),
        rows = listOf(
            "############################################################################################################################################",
            "#sssssssssssddddddsssssssssssssssssssssddssssssssssssssssssssssssssssssssssssssssssssssdsssssssssssssssssssssssssdssdssssssssssssssssssssss#",
            "#ssssssssssssdddddsssssssssssssssssssssdsrdrssssssssdsss####s##sssssssssssssssssssssssssssssssaaaaaaaaaaaaaaassssssssssshssssssssssssssssss#",
            "#sdsssssdsssdd~~ddssssssssssdssssssssssrssrrrds#s#s#sssdsdrdrd#ssssssssssssssssssssd#####sssssaaaaaaaaaaaaaaasssssssssuuuuuuhsrsdssssssssss#",
            "#ssdssssssssssd~~ddssdsssssdsssssssssssrssrrrs#dddddkssssddrddssssshsssssshssssddsss#cdd#shsssaaaaXXXXXXXaaaasssssssrrrdsssushrssssdsssssss#",
            "#sssssssssssssdddddrrrsssssssssssssssssdsssssd#ddkdhd#ss#ddddd#dsssddsssssssssssssds#dddwsssssaaaaXXXXXXXaaaasssdsssrrrsccshhhsssssssssssss#",
            "#sssssssssssssdddddrrrsshhssssssssrrrsssdsssss#ddkddd#sssdddddrrsssshsdsssssssdsssss#ddd#sssssaaaaXXXXXXXaaaassssssrrrrsdskuhhssssssssssdss#",
            "#ssssssssssdsssdddddrrrshhssssssssrrsssssshsss#dddddd#sss#s##rrrrsshhssssssssdssssss##D##sshhhaaaaXXXXXXXaaaassssssrdsussssussdsssssdssssss#",
            "#sssdsshdssssssdddddsssssssssssssdrsssssssssss#dddddd#sssssssdrrrsddsssssssssssssssssdssssssssaaaaaaaaaaaaaaasssssssssuussuudssssssssssssss#",
            "#ssssssssssdsssdddddsssssssssssssssssrssrsshss##s###sssssssssrrrsdssssssssssssssssssssssssssssaaaaaaaaaaaaaaasdsssssssssssssssssrsssssssdss#",
            "#ssssssssssssssdddddssssssssssssssdrrrrrrssssssssssssddsssssssrsssssssssssssssssssssssssssssdsssssssaaasdssssssssdsssrssssrsssssrrssssssshh#",
            "#sdsssdsdssssssdddddsssssssdsssssssshrrsrsssdsssssdssssssssssddssssssdsssssssssssssssssddsssssssssssaaasssssssssssssrrrrrrrrssssssssdsssssd#",
            "#sssssshhhsssssdddddssssssssssssssssrrrssssdhssssssssddssssssssssssdsssssssssssssssssssssssrrdsssssdaaasssssssssssssrrrrrdrrdssssshhsssssss#",
            "#ssssssssssssssdddddssshsssssssssssssrsdsssdsssssssssssssssssssssssssssssssssdssssssssssdssrrsssssssaaassssdssssssdssrdrrsssshdssssssssssss#",
            "#ssssssssssssssdddddsshhhsssssdsss##################################################################aaa#######%%%%###########dshsssssssssss#",
            "#sshsssssssssssdddddssdhhsssssssss#ddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#####################shdsssssssssss#",
            "#ssssssssssssssdddddsssssdssssssss#dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddaaaaaaaa#F.................##shdssdssssssss#",
            "#ssssssrrrsssssdddddssssssssssssss#dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddaaaaaaaa#.........q........##ssssssdsssdsss#",
            "#ssssssssrsssssdddddssssssssssssss#ddd###w########w######dddddddddddddddddddddddddddddddddddddddacaaaaaa#..bb...........b..##dsssssssssssss#",
            "#ssssdsssssssssdddddsdssssssdhsdss#ddd#F,,,,,,,%,,,,,,,,#dddddddddddddddddddddddddddddddddddddddacaaaaaa#..................##ssssshhssssssd#",
            "#ssssdsssssssssd~~ddsss#s######sss#ddd#cc,,,cc,%,cc,,,cc#ddddddddddddddddddddddEddddddddddddddddaaaaaaaa#...E..............##ssssssrsssssds#",
            "#dssssdssssssssd~~ddssssdddddd#sds#ddd#,,,,,,,,%,,,,,E,,#dddddddddddddddddddddddddddddddddddddddaaaaaaaa#..................##sssssrrrssssss#",
            "#ssdhsssssssssdddddssdssdddddd#sss#ddd#,,,E,,,,%,,,,,,,,#ddddddddd#############D#############dddaaaaaaca#..........ff......##ssssssrrssdsss#",
            "#sssssssssssssdddddsssssddddrd#sss#ddd#cc,,,cc,%,cc,,,cc#ddddddddd#,,,,,,,#:::::::::%:::::::#dddaaaaaaaa#..................##sssssdssssssss#",
            "#sssssssssssssdddddssss#kddddd#shs#ddd%,,,,,,,,%,,,,,,,,#ddddddddd#,cc,,,,#:::::::::%:cc::::#dddaaaaaaaa#..................##ssshssssssssss#",
            "#dssssssssssssdddddshsssdddddcrsss#ddd%,,,,,,,,%,,,,,,,,#ddddddddd#,cc,,,,#:::::::::%:::::::#dddaaaaaaaa######DD#####D#######ssssssssssssss#",
            "#ssshhsssssssdddddsssss#ddddddrrss#ddd%,,,,,,,,D,,,,,,,,#ddddddddd#,,,E,,,#:cc:::cc:%:::S:::%ddduuuaaaaaaaaaaaaaaaaaaaaaaaaa#sssssssdssssss#",
            "#sssshsssssssdddddsssss##hs#rdrrsd#ddd%,,,,,,,,%,,,,,,,,#ddddddddd#,,,,,,,#::::I::::%::::cc:%dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#ssssssssssssss#",
            "#ssssdsrrrrssdddddssshhsssssrrrrss#ddd#,,,,,,,,%,,,,,,,,#ddddddddd#,ccccc,#:::::::::%:::::::%dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#sssdssssssssss#",
            "#sssdssrrrsssdddddssssssssssssrshh#ddd#cc,,,cc,%,cc,,,cc#ddddddddd#,,,,,,,#::::E::::%:::::::%dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#ssssshhdsssdss#",
            "#ss##hrrrrsssdddddsssssssssdssssss#ddd#,,,,,,,,%,,,S,,,,#ddddddddd#,,,,,,,#:::::::::%:::::::#dddaaavvvvaavvvvaavvvvaaaaaacaa#dssdssvvvvsrss#",
            "#rrrcddrd#shsdddddsssrrrssssssssss#ddd#,,,,,,,,%,,,,,,,,#ddddddddd####D########D########D####dddaaavvvvaavvvvaavvvvaaaaaacaa#ssssssvvvrrrrr#",
            "#srrrrddd#ssdddddsssrrrrsssrrsdsss#ddd#cc,,,cc,%,cc,,,cc#ddddddddd#.....E...................#dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#hssssssssrrrrr#",
            "#srrrrrdd#ssdddddsssrrhhrrrrsrrsss#ddd#,,,,,,,,%,,,,,,,,#ddddddddd#.........................#dddaaaaaaaaaaaaaaaaaaaaaEaaaaaa#ssssssssssrdrs#",
            "#ssrrrdddsssdddddssssrdrrrrrssrsss#ddd#####D########D####ddddddddd####D########D#############dddaaaaaaaaaaaaaaaaaaaaaabbaaaa#ssssssssssrrss#",
            "#ssrrrddh#sdddddsssssssssrrrssssss#ddddddddddddddddddddddddddddddd#=========================#dddaaaaaaaaaaaaaaaaaHaaaaaaaaaa#ssssdsssssssss#",
            "#ddrrrrd#ssdddddssssssssssssssssss#ddddddddddddddddddddddddddddddd#F========================#dddacaaaaaffaaaaaaaaaaaaqaaaaaa#ssssssssssssss#",
            "#srrrssssshd~~ddsssssssssdssssssss#dddddddddddddddddddddddddddddddw====o===============o====wdddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#sssssssssssssd#",
            "#drsssssdssd~~ddhssdsshhhsssssssss#ddddddddddddddddddddddddddddddd#=========================#dddaaavvvvaaaaaaaavvvvaaaaaaaaa#ssssssssssssss#",
            "#ssssssssdsdddddssdsssshhsssdsssss#dddd#########dddddddddddddddddd#=========================#dddaaavvvvaaaaaaaavvvvaaaaaaaaa#ssssrrsssdssds#",
            "#ssssssssssdddddsssssssssssssssssd#dddd#cc.....#ddddddddddddddddddw============H============wdddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#ssssrrrsssdsss#",
            "#sssssdsssddddddsssssssdssssshhhss#dddd#.......#dddddddddddddddddd#====o===============o====#dddaaaaaaaaaaaaaaaaaaaaaabaaaaa#sssssrdssdssds#",
            "#dsssssssshdddddsssssssssssssshsss#dddd#...R...Ddddddddddddddddddd#=========================#dddaaaaaaEaaaaaaaaaaaz~~aaaaaaa#ssssssssshdsss#",
            "#sshhsdssssdddddsssshshsssshsssssr#dddd#..E....#dddddddddddddddddd#=========================#dddaaaaaaaaaaaaaaaaaaa~~aaaaaaa#sssshsssssssss#",
            "#sssshsssssdddddsssshhhssssssdssrr#dddd#.......#dddddddddddddddddd###w##w#####DD######w##w###dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#ssssssssssssss#",
            "#dsssssssssdddddsssshhssssssssssrr#dddd####w####ddddddddddddaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaadddddddddddddddddddddddddddddddd#shssssssssssss#",
            "#sssssssdssdddddsssssdsssssdhhhhhh#dddddddddddddddddddddddddaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaadddddddddddddddddddddddddddddddd#ssdsssssssssss#",
            "#ssssssssssdddddsssssssssssshhhhhh#ddcddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#sdssssssssdddddssssssssdhhshhhhhh#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddd########################dd#sssshsssssssss#",
            "#sssssdssssdddddssdsssshsssshhhhhh#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddd#F.....................#dd#hhsshsssssssss#",
            "#sssssdsssssdddddssssssssdsshhhhhh#ddd####################ddaaaadddddddddddddddddddddddddddddddddd#.cc..cc..........cc...#dd#ssssssdsssssss#",
            "#sssssdsssssdddddsssshhdsssshhhhhddddd#F.....%...........#ddaaaadddddddddddddddddddddddddddddddddd#......................#dd#sssssssssdssss#",
            "#sssssssssssdddddssssssssssshhhhdddddd#.q..q.%...........#ddaaaaddccddcccccdddddddddccddddddddddddw......................wdd#ssss###s#s#sss#",
            "#ssssssssssddddddssssssssssshhhddh#dddw......%..ccc..ccc.#ddaaaaddddddcccccddddddddddddddddddddddd#.cc..cc..cc..cc..cc...#dd#sss#ddddddssss#",
            "#sssssrrdssssd~~ddsssssssssshhddhh#ddd#......%....E......#ddaaaaddddddddddddbddddddddddddduuuddddd#......................#dd#ssshddddddssss#",
            "#dssrrsssssssd~~dddsdsssshsshddhhh#ddd#......%...........Dddaaaadddddddddddddddddddddddddduddddddd#.....E................#dd#ssssdddddd#sss#",
            "#ssssssssssssdddddssssssssssddhhhh#ddd#...S..%..ccc..ccc.#ddaaaadduuuudddddddddddddddddddddddddddd#.cc......cc......cc...#dd#sss#ddddhd#sdd#",
            "#ssssdsssdsssdddddsssshsssssssssss#ddd#......D...........#ddaaaadduddddddddddddddddddddddddddddddd#......................#dd#sss#ddkdddssss#",
            "#sssssssssssddddddsdssssssssssssss#dddw......%...........#ddaaaaddddddddddddddccddddddddddddddddddD......................#dd#shh#dcddddsssd#",
            "#ssssssssssssdddddssssddssssssssss#ddd#......%..ccc..ccc.#ddaaaadddddddddddddddddddddddddddddddddd#.cc..cc..cc..cc..cc...#dd#ssd###ss##ssss#",
            "#s###s#shsssssddddvvvvssssssshhdss#ddd#......%...........Dddaaaadddddddddddddddddddduuuudddddddcdd#......................#dd#srrrssrsssssss#",
            "#s#ddddcssssssddddvvvvdsrsssssssss#ddd#b.....%...........#ddaaaadddddddddddddddddddduddddddddddcdd#.........S............#dd#rrrrsrrsssssss#",
            "#s#ddddd#sssssdddddsssrrrrrsssssss#ddd#......%..ccc..ccc.#ddaaaaddddccddddddddddddddddddkddddddddd#.........cc......cc...Ddd#rrrssrrrrsssss#",
            "#s#dddkd#sssssdddddsssrrrrrssssrsr#ddd#......%...........#ddaaaaddddcddddddddddddddddddddddddddddd#......................#dd#sssssrrrrrshss#",
            "#s#ddddr#ssssssdddddssrrrrrdsssdrr#ddd###D################ddaaaaddddddoddodddddddkddddddddddcdddddw......................wdd#ssssssrrrrdsss#",
            "#s#dddddsssssssdddddhhssrrsssdssrs#ddddddzddddddddddddddddddaaaaddddddd~~dddddddddddddddddddcddddd#.....cc......cc..cc...#dd#ssssssrrrrrsss#",
            "#ss###s##ssssssddddhhhssssssssssss#dcddd~~~dddddddddddddddddaaaaddddddd~Nd~dddddddddddddEddddddddd#................E.....#dd#ssssssssrhrdss#",
            "#ssssssssssssssdddddhsssdsssssssss#dcdddddddddddd%%%%%%%ddddaaaaddddddoddodddddddddddddddddddddddd#......................#dd#ssssssdsrrrsss#",
            "#shhsssssshhsssdddddsshhssssssdsss#dddddddddddddd%c,,,c%ddddaaaadddddddddddddddddddddddddddddddddd#.cc..cc..cc..cc..cc...#dd#ssrrrrsrrrrsss#",
            "#ssssdsssssssdsdddddsrrrssssssssss#ddddddddddddddd,,,,,%ddddaaaaddddddddddddddddddddddccdddddddddd#......................#dd#dsdrhrsrsrssss#",
            "#sssssdsshsssssdddddsdshsssssdssss#dddddddddddddddc,,,c%ddddaaEadddddddddddkddddddccddccddcddddddd###########DD###########dd#sssrhsrrrsss#s#",
            "#sssssssrrdssssd~~ddssshssssssssss#ddddddddddddddd%%D%%%ddddaaaaddddddddddddddddddddddccdddddddddddddddddddddddddddddddddddd#ssssss#rdddd#s#",
            "#shssssrrrdssssd~~d#########dsssss#dddddddddddddddddddddddddaaaaddddddddddddddccddddddccddddddddddddddddddddddddddddddcddddd#ddssss#dcddk#s#",
            "#ssssssrsrsssssdddd#F.....b#ssssss#dddddddddddddddddddddddddaaaaddddddddddddddccdddddddddddddddddddddddddddddddddddddddddddd#ssdssssdddddss#",
            "#dssssssssssrrrddddD.......#ssssss#ddccddddkddddd%%%D%%%ddddaaaaddccddddddddddccdddddddddkddddddddddduuuuuuuuuuuuddddddddddd#sssssssddddrss#",
            "#sssssssssrsrrrdddd#....E..#ssssss#dddddddddddddd%,,,,,%ddddaaaaddddddddddudddccdddddddddddddbdddddddddddddddddddddddddddddd#ssssss#ddddd#s#",
            "#shssssrsrrrrrrdddd#.......#ssssss#dddddddddddddd%,,,,,%ddddaaaadddddddddduuuuddddddddddddddduuuuuddddodddodddodddddccdddddd#sssssss##s###s#",
            "#sssssssrhhssssdddd####.###########ddddddccdddddd%,,,,,%ddddaaaadddddddddddddddddddddddddddddddddudddddddddddddddddddddddddd#ssssssssssdshs#",
            "#sssssssdssssssddddd.......~~~~z...dddddddddddddd%%%%%%%ddddaaaaddddddddddddddddddddccddddddddbbduddddddccdddddddddddddddddd%ssssssrsssssss#",
            "#sssssssssssssddddds###############ddddkddddddddddddddddddddaaaadddkddddddddddddddddddddddddddbdquddddddcddddddddddddddkdddd%sssssrrssdssss#",
            "#sssssssssshssdddddhssddssssdrrsss#dddddddddddddddddddddddddaaaaddccckcdddddddddccdddddddddddddfdudddddddddddddddddddddddddd%sssssssssshsss#",
            "#sssssssssssssdddddsssssrrssrrrsss#ddcddddddddddddddddddddddaaaaddcccccdddddddddddddddddudddduuuuudddddddddddddddddddddddddd%sssssdsdssssss#",
            "#ssrsssssssssdddddssssrrrsssssssss#dddddddddddddddddddddddddaaaadddddddddddddddddddddddduuuuddddddddddodddoddddddddddddddddd#ssssdsssddsshs#",
            "#srrrrsssssrrdddddssssrsrdssssssss#dddddddddccddddddddddddddaaaaddddddddddddEddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#srrrssdssdrrdddddssssrdsssshsssss#ddddddddddddddddddddEddddaaaaddddddddddddddddddddddddddddddddddddddddddddddddKdddddddcddd#ssss#####sssss#",
            "#rrrrssssssrrdddddsssssssdsssssssh#dddddcdddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#hhss#cdd#ssshs#",
            "#ssrssdssssssdddddsssshsssssssdsss#dddddddddddddddddddddddddaaaauuudddcdddddddddddddddddddccdddddddddddddduuuudddddddddddddd#hsss#dddwsssss#",
            "#sssssssssdssdddddssssssssssdsssss#ddddddddddddddd########ddaaaauddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssss#ddd#sssss#",
            "#sssssssssssd~~ddsdsssssshssssssss#dcddddddddddddd#......#ddaaaadddddddddddddddd##D###ddddddddddddddddddddddddccdddddddddddd#ssss##D##ssdss#",
            "#ssdssssssdsd~~ddssshhhssssssshsss#ddddddddddddddd#......#ddaaaadddddddddddddddd#....#dddddddddddddddddddddddddddddddddddddd#sssssssddhhdsd#",
            "#sssshrhhsssdddddsssshssssssssssss#ddddddddddddddd#......Dddaaaaddddddccdddddddd#....#cddddddddddddddddddddddddddddcdddddddd#ssssssssssssss#",
            "#ssssshrrdhhdddddsssssssssssshhsss#ddddddddddddddd#......#ddaaaadddddddddddddddd#....#dddddddddddddddddddddddddddddddddddddd#sssdssssdsssss#",
            "#ssssdhssrhdddddssssssssssssdsssds#ddddddddddddddd#......#ddaaaad######ddddddddd######dddddddddddddddddddddddddddddddddddddd#sssrsrrssssssd#",
            "#ssssdsssssddddddssssssssssssshsss#ddddddddddddddd#......#ddaaaad#....#ddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssrrrsssssss#",
            "#ssssssssssdddddsrssssssssdsssssss#ddddddddddddddd###w####ddaaaad#....#ddddddddddddddddddddddddddddddddddddddddddddddddddddd#sssdsrssssssss#",
            "#sssssssrrsdddddrrsssshhssssdshhss#dddddddddddddddddddddddddaaaadD.N..#ddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssdssdssssds#",
            "#sssssshhrrdddddrdssshhhsdssssssss##########################aaaa##....#######################################################ssKssdssddssss#",
            "#ssssssrrrrdddddrrsssshhssssssssssssssssssssssssssssssssssshaaaasw....#ssssssssssssssssssdssdsssssssssssshhsssssssssshsssssssssssssssssssss#",
            "#ssssssddssdddddrsshhssssdshhssssdsssssssssssssssshsssssssssaaaas#www##ssssssssssssdssssssssssssssssshhssssssssdsssssssssssssssssssssssssss#",
            "#sssdssssssdddddsssshsssssssssssdsssssssssssssdsssssssssssEsaaaasssssdssssssdddddddddddddddddddddddddddddddddddddddddddddddddddddddsshsssss#",
            "#sd####s##sdddddsshhssshhssssssdssssssssssssssssssssssshhsssaaaasSssssssssdssssssssssssssssssssssssssssssssssssssssssssshssssssdsdsssssrrsr#",
            "#sssddddd#sdddddsssssdssssssssssdssssssssssssdsssssssdbsssssaaaassssssrrrrhsss#########sss#########srd#########ssd#########s###sssdssssrrrs#",
            "#ss#ddddk#sdddddsssssssssssssssssssssssdsssssssdsssssuuuuussaaaasdssurrrrsssss#c......#sss#c,,,,,,#srr#c......#rss#c,,,,,,#hsDsssrdssssshhs#",
            "#ss#cdddd#sdddddssssssssssssssssssssssdsssssssshhdsssssssusdaaaassusdsrrrrssssw.......#sssw,,,,,,,#srrw.......#rdrw,,,,,,,#sssssrrrssssssss#",
            "#ss#ddddd#sdddddsssssssssssssssdsssssssshsshssssssssssssssssaaaassssrrsssssssu#.......wsss#,,,E,,,wsss#.......wrrr#,,,,,,,wssssrrrrssssssss#",
            "#ss#ddddd#sd~~ddsdsdssssdssssTsTdsssssssshssssshhsssssssssssaaaasssrrrssssshhs#.......#sss#,,,,,,,#sss#.......#srr#,,,,,,,#ssssrrrrssshssss#",
            "#ds##h##s#sd~~ddssssssssssssaaaaaTaaaaaaaaaaaaaaaaaaaaaaaaaaaaaasssrrrsddsshss#.......#sss#,,,,,,,#sss#.......#sss#,,,,,,,#ssssruusssshhrss#",
            "#sssshsdssssdddddssshhhsssssaaPaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaasssdrrsssssssh####D####ssd####D####sss####D####sss####D####ssssssssssshsshh#",
            "#sssssssssssdddddssshhhdssssaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaasssrrrssssssdddddddddddbdddddddddddddcdddddddddbdddddddddddddddddddssssssss#",
            "#ssssssssshsddddddssshhsshhssssssssssssssssssssssssssshhssssaaaassrrrsssssssdddddddccddddddddddddddddddddddddddddccdddddddddddddddddsssssss#",
            "#sssssssssssdddddssssssssssssssvvvvssvvvvssssssssshhsssssdssaaaassrrrsssssssssssrrrs####D####sssss####D####sssss####D####rrsdsdssrrssssssss#",
            "#sssssdssssssdddddsrrrsssssssssvvvvssvvvvsssssdssssssssdssssaaaasrsrrsssdhhssssdrrrs#c......#ssdss#c,,,,,,#sssss#c......#rrrsssrrrrssssssss#",
            "#sssssssssshsdddddrrrrhdshssssssssdsssssss##s#svvvvssssrdsssaaaassssssvvvvsssssssssrw.......#sssssw,,,,,,,#sssssw.......#rrssssdrrrsssssssd#",
            "#sssssssdssssdddddsrrrhhssdsssdssssssssssddkc#svvvvssssrrrssaaaasssdssvvvvssdsssssrr#...S...wsssss#,,,,,,,wsssss#...E...wrrscsssssssssssshs#",
            "#ssssssssssssdddddhhssssssssssdsssdssssssrdddsssssdsssrrrrssaaaasssssssdssssssssssrr#.......#sssss#,,,,,,,#sssss#.......#shhsssrrrssssssssd#",
            "#shsssssrssssdddddshhsssssssshhsssssshhhhddddsssssssssrrhsssaaaassssssssssssssscssss#.......#sssss#,,,,,,,#ssssd#.......#ssssssrrrrssdssshs#",
            "#ssssdssrssssdddddhhhssssssssssssssdssss#dddd#ssssssdsrrrsssaaaasssssdssssssssssssss#########sssss#########sssss#########sbssshsrrsssssssss#",
            "#sssssssrsrsssdddddhhsssssdssssssssssssdsss###ssssssssssssssaaaassshsssssssssssssssssss~~~ssssssssssssdssssssdsdsssssssssssssssssshsdssssss#",
            "#sssssssssssssdddddssssdssssssssdssssssssssssssssssdssssssssaaaasssssssssssssssssdsdsss~~~ssssssssdssssssssssssssssssssssssssssssssssssssss#",
            "############################################################################################################################################",
        ),
        theme = Theme.DESERT,
        routes = listOf(
            listOf(60 to 50, 95 to 50, 95 to 88, 60 to 88),
            listOf(127 to 97, 127 to 12, 112 to 10, 127 to 40),
            listOf(80 to 108, 126 to 108, 126 to 117, 80 to 117),
            listOf(98 to 28, 122 to 28, 122 to 43, 98 to 43),
            listOf(99 to 73, 122 to 73, 122 to 92, 99 to 92),
            listOf(36 to 36, 36 to 92, 48 to 92, 48 to 70),
        ),
        intelGoal = "DOWNLOAD THE LEDGER · HQ",
        extractGoal = "EXTRACT · HELIPAD, NORTH",
        intro = "Get into the compound: the ledger is in the HQ",
        intelDone = "Ledger downloaded. Extract at the helipad, north",
        intelTime = 4f,
        titleView = 79f to 60f,
        checkpoints = listOf(
            Triple(16, 90, "THE WADI"),
            Triple(61, 99, "SOUTH GATE"),
            Triple(75, 60, "PARADE GROUND"),
            Triple(79, 46, "HQ STEPS"),
            Triple(101, 15, "NORTH GATE"),
        ),
        tasks = listOf(
            Task("Get inside the compound walls"),
            Task("Download the ledger from the commander's laptop in the HQ"),
            Task("Cut the radio, so they can't call for help", optional = true),
            Task("Pull the pump house breaker before you use the storm drain", optional = true),
            Task("Exfil: board the helicopter at the LZ, north of the walls"),
        ),
        hints = listOf(
            Hint(75f, 31f, 10f, "LEDGER · somewhere in the HQ"),
            Hint(45f, 40f, 7f, "RADIO · a shed, west side"),
            Hint(25f, 76f, 7f, "PUMP HOUSE · drain power"),
            Hint(30f, 51f, 7f, "OLD WALL DAMAGE?"),
            Hint(112f, 12f, 6f, "WEAK WALL · breach it"),
            Hint(64f, 94f, 6f, "SNIPER · gate tower", danger = true),
            Hint(74f, 63f, 7f, "OVERWATCH?", danger = true),
            Hint(109f, 34f, 9f, "HEAVY GUNNER · motor pool", danger = true),
            Hint(119f, 91f, 12f, "DOG PATROLS", danger = true),
        ),
    )

    /**
     * Level 2, Operation Night Tide: Port Harrow, a container harbour, at night, in the rain. The ledger
     * named the broker who ships Ash Meridian's guns; he's here tonight, loading a shipment onto a
     * freighter, and his people are holding a journalist who got too close.
     *
     * Three jobs, in any order: free the hostage from the warehouse office and keep him alive; find the
     * broker (he moves between the harbour office and the ship, with two bodyguards) and take him alive;
     * set charges on the three weapons containers in the crane yard and blow them from a safe distance.
     * Then everyone out on the boat at the east jetty. Searchlights sweep the yards (shoot them out or
     * cut the substation); the ship's manifest on the bridge is a bonus.
     */
    val NIGHT_TIDE = Level(
        number = 2,
        operation = "NIGHT TIDE",
        location = "Port Harrow · harbour, night, rain",
        briefing = listOf(
            "The ledger named the broker who ships Ash Meridian's guns. He's at",
            "Port Harrow tonight, loading a shipment onto a freighter, and his men",
            "are holding a journalist who got too close. Free her, take the broker",
            "alive, and blow the weapons containers before they're loaded. It's",
            "dark and raining: the rain hides your footsteps, the lamps and two",
            "searchlights don't. A boat takes you off from the east jetty.",
        ),
        rows = listOf(
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW#####################################################################WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW#mmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmm###w##w###w##w##mm#WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW#mmmmmmmmmmmkkmmmmmmmmmEmmmmmmmmmmmmkkmmmmmmmmmmmm#.ccc..........#mm#WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW#mmmmmccccccmmmmccccccmmmmmmmmccccccmmmmccccccmmmm#...........I..#mm#WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW#mmmmmccccccmmmmccccccmmmmmmmmccccccmmmmccccccNmmmD..............#mm#WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW#mmmmmccccccmmmmccccccmmmmmmmmccccccmmmmccccccmmmmw..............#mm#WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW#mmmmmccccccmmmmccccccmmmmmmmmccccccmmmmccccccmmmm#..........ccc.#mm#WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW#mmmmmmmmmmmmmmmmmmmmmmmmYmkmmmmmmEmmmmmmmmmmmmmmm#..............#mm#WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW#mmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmm#######D########mm#WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW########################mm###########################################WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWmmWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW",
            "#.........................................................................................................................................WWWWWWWWWWWW",
            "#aaaoaaaaaaaaoaaaaaaaaoaaaaaaaaoaaaaaaaaoaaaaaaaaoaaaaaaaaoaaaaaaaaoaaaaaaaaoaaaaaaaaoaaaaaa~aoaaaaaaaaoaaaaaaaaoaaaaaaaaoaaaaaaaaoaaaaaaaWWWWWWWWWWWW",
            "#aaaaaaaaaaaaaaaaa~~aaaaoaaa~aoaaaaaaaaaaaaaaaaaaaaaaaaaaaaaHaaaaaaaaaaaaaoaaaaaoaaaaaaaaaaaaaaaaa~~~aaaaaaaaaaaaaaaoaaaEaoaaaaaaaaaaa~~aaWWWWWWWWWWWW",
            "#aaaaaaaaaaaaaaaaaaaaaaaaaaaaavvvvaa~~aaaaaaaaaaaaaaaaaauuuaaauuaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaacaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaWWWWWWWWWWWW",
            "#aaaaaaaaaaaaacaaaaaaaaa~aaaaavvvvaaaaaaaaaaaccaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaavvvvaaaa~~aaaaaaaaaaaaa~aaaaaaaaaaaaaavvvvaaaaaaaaWWWWWWWWWWWW",
            "#aaaaaaaaaaaaaaaaaaaaa~~aaaaaaEaaaaaaaaabaaaaaaaaaaaaaaaaaccaaaaaaaaaaaaaaaaaaaaaaaaaaaavvvvaaaEaaaaaaaaaabaaaaaaaaaaaaaaaaaaavvvvaaaaaaaaWWWWWWWWWWWW",
            "#aaaaaaaaaLaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaaaaaaaWWWWWWWWWWWW",
            "#aaaaaaaaaaaaaaaaaaaaaaaoaaaaaoaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaoaaaaaoaaaaaaaaaaaaaaaaaaaaa~a~aaaaaaaaaaaoaaaaaoaaaaaaaaa~aaaaaWWWWWWWWWWWW",
            "#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alllllllaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaauaaaaaaaaaaaaaaaaaaaaaaaQaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaannnnnnaaauaaannnnnnaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaa~~aaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnna~annnnaaaaLaaaaaaaaaaannnnnnaaaaaaannnnnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaannnnnna~~aaaannnnnnaaEaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaa~~a~aaaaaannnnaaaaaaaaaaaaaaaaaaaaaaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaannnnnnaaaaaaannnnnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaCaaaaaaaaaaaaCaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaEaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaa~~aaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaSaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaannnnnnaaaaaaannnnnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaaaaaaaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaannnnnnaaaaaaannnnnnaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnn~~annnnaaannnnaaannnnaaaaaaaaaannnna~~nnnnaaannnnaaaaaaaaaaaaaaaannnnnnaaaaaaannnnnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaannnnnnaaaaaaannnnnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaaaaaaaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaCaaaaaaaaaaaaaaaEaaaaa~aaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnna~~nnnnaaannnnaaannnnaa~~aaaaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaEannnnaaannnn~aaaaaaaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaauaaaaaaaaaaauaaaa~~~~auaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaa~aaaaaaaaaaaaaaaa~~aa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaLaaaaaaaaaaSaaaaaaaaaaaaaaa~~z~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaa~aaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaa~aa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa###w####D#######w####w###aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaa#,,,,,,,,,,,#,,,,,,,,,,,#aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaQaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#F,,,,,,,,,,#,cccc,,,,,,#aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaa~a~aaaaaaa~aaaaaaaaaaaaaaaa~~aaaaaaaa#,,,,,,,,,,,#,,,,,,,,,,,waaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaD,,,,,,,,,,,#,,,,,,,,,,,#aaaaaEaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaa#,,,,,,,,,,,#,,,,,,,,,,,#aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaEaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#,,,E,,,,,,,D,,,,,,,V,,,#aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaa#,,,,,,,,,,,#,,,,,G,,,,,#aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnn~~annnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#,,,,,,,,,,,#,,,,,,,,,G,#aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaaaaaaaaannnnaaannnnaaannnnaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaa#,,,,,,,,,,,#,,,,,,,,,,,#aaaaaaaa.oWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#%%%%%D%%%%%#,,,,,,,,,,,#aaaaaaaammmmmmmmmmWWW",
            "#alaaaaannnnaaannnnaa~nnnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaa~~aaaaaaaa~~a~aaaaaaaaaaa#,,,,,,,,,,,#,,,,,,,,,,,#aa~~aaaammmmmXXXXXWWW",
            "#alaaaa~nnnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaLaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#,,,,,E,,,,,#,,,,,,,,,,,waaLaaaaammmmmXXXXXWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#,,,,,,,,,,,#,,,,,,,,,,,#aaaaa~~ammmmmXXXXXWWW",
            "#alaaaaaaaaaaaEaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaa~~aaaaaaaa#,,,,,,,,,,,D,,,,,,,,,,,#aaaaaaaammmmmXXXXXWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#,,,,,,,,,,,#,,,,,,cccc,#aaaaaaaammmmmmmmmmWWW",
            "#ala~aaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaD,,,,,,,,,,,#,,,,,,,,,,,#aaaaaaaa.oWWWWWWWWWWW",
            "#alaaaaannnnaa~nnnnaaannnnaaannnnaaannnnaaannnnaaannnna~~nnnnaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaa#,ccc,,,,,,,#,,,,,,,,,,,waaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnn~aannnnaaannnnaaaaaaaaaannnnaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaa#,,,,,,,,,,,#,,,,,,,,,,,#aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaa~aaaaaa#,,,,,,,,,,,#,,,,,,,,,,,#aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaa~nnnnaaannnnaaannnnaaannnnaaannnnaEannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa##################D######aaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaannnnaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaa~a~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaa~aa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaa~aaaaaaaaaa~aaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaEaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaa~a~~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaa~aaaaaaaaaaLa~~aaaaaaaaaaaaaaaaLa~~aaaaaaaaaaaaaa~~LaaaaaaaaL~~aaaaaaaaLaaaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaLaH~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaLaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaa~aa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa##################DD#################aaaaaaaaaaaaa~aaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#...................................#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaa~a#.F.........................q.......#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaoooaaaaaaaaoooaaaaaaaaooo~~aaaaa~a.WWWWWWWWWWWW",
            "#alaaaaaa~~aaaaa#...cccccc.ccccccc.cccccc...........#~aaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaoooooa~aaaaoooooaaaaaaoooooaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#...................................Daaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaoooooa~~aaaoooooaaaaaaoooooaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#...................................#aaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaa~aaaaaaaaaaoooooaaa~aaoooooaaaaaaoooooaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaa~aaa#............................S......%aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaoooaaaaaaaaoooaaaaaaaaoooaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#...cccccc.ccccccc.cccccc...........%aaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~a.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#...................................%aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#................E..................%aaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaabaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaa~~aaaaaaa#...................................#aaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaabbaffffaaaKaqaaaaaabbaaaaaaaaa~~~aaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#...cccccc.ccccccc.cccccc...........#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#.........................#####D#####aaaaaaaaaa~aLaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaabaaaaa.WWWWWWWWWWWW",
            "#ala~~aaaaaaaaaa#.........................#,,,,,,,,,#aaaaaaaaaaaa~aaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaoooaaaaaaaaaoooaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaD.......E.................#,,,,,,,,,#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaoooooaaaaaaaoooooaaaaaa~aaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaa~#.....................kk..D,,,,,,,,,#aaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaoooooaaaa~aaoooooaaaaaaaa~~aa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaa~#.........................#,,,,E,,,,#~a~aaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaoooooaaaaaaaoooooaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#.....kk..................#,,,,,,,,,waaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaoooaaaaaaaaaoooaaaaaaaa~aaaa.WWWWWWWWWWWW",
            "#alaaaa~~aaaaaaa#..b..........k...........#,,,,,,,J,#aaa###D###aaaaaaaaaaaLaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~aaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#.........................#,,,,,,,,,#aaa#F....#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaafffaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaa#####################################aaa#.....#aaaaaaaaaaaa~a##D###aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaqaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#.....#aaaaaaaaaSaaaa#....#aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaabaaaaaaaaEaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaa~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa#.....#aaaaaaaaaaaaaaw....#aaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa~~a#######aaaaaaaaaaaEaa#....#aaaaa~aaaaaaaaaa~~aaaaaaaaaaaaaaaaaaaaaaaaaa~~aa~aaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaa~~aaaaaEaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa######aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#alaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.WWWWWWWWWWWW",
            "#allllllllaallllllllllllllllllllllllllllllllllllllllllllllllllllllllllaaaaaalllllllllllllllllllllllllllllllllllllllllllllllllllllllllllll.WWWWWWWWWWWW",
            "#shhhhhshhsssssshsshsssssshhssssssshshsssssssssshsssssshssssssshhsaaaaaaaaaaaaaahsssssshssssssssssshssssshsshssssssssssssssshsssssssssssssWWWWWWWWWWWW",
            "#aaaaaaaTaaaTaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaassssshssssssssshssshssssssssssssssshhhsssssshssssssssshsssWWWWWWWWWWWW",
            "#aaaaaaaaaPaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaahsssssssssssssshsssssssssssssssssshhsshssshssshsssssssssssWWWWWWWWWWWW",
            "#aaaaaaaaTaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaasssshsssssssssssshsssshssssssssssssshssshsssssssssssssssssWWWWWWWWWWWW",
            "##########################################################################################################################################WWWWWWWWWWWW",
        ),
        theme = Theme.CITY,
        routes = listOf(
            listOf(5 to 16, 135 to 16, 135 to 19, 5 to 19),
            listOf(14 to 30, 14 to 66, 63 to 66, 63 to 30),
            listOf(100 to 78, 132 to 78, 132 to 100, 100 to 100),
            listOf(6 to 102, 65 to 102, 65 to 76, 6 to 76),
            listOf(75 to 23, 101 to 23, 101 to 45, 75 to 45),
        ),
        intelGoal = "OPTIONAL: THE MANIFEST · SHIP'S BRIDGE",
        extractGoal = "EXFIL · THE BOAT, EAST JETTY",
        intro = "Find the hostage, the broker and the shipment",
        intelDone = "Manifest downloaded",
        intelTime = 4f,
        titleView = 70f to 40f,
        checkpoints = listOf(
            Triple(10, 100, "THE FENCE"),
            Triple(30, 74, "WAREHOUSE YARD"),
            Triple(67, 50, "CONTAINER YARD"),
            Triple(87, 46, "CRANE YARD"),
            Triple(60, 17, "THE QUAY"),
            Triple(132, 59, "THE JETTY"),
        ),
        tasks = listOf(
            Task("Cut through the fence and get into the port"),
            Task("Free the hostage in the warehouse office, and keep her alive"),
            Task("Find the arms broker and take him alive: he moves between the harbour office and the ship"),
            Task("Set charges on the three weapons containers, get clear and DETONATE"),
            Task("Kill the searchlights: shoot them out, or cut their power", optional = true),
            Task("Download the ship's manifest from the bridge", optional = true),
            Task("Exfil: everyone onto the boat at the east jetty"),
        ),
        hints = listOf(
            Hint(46f, 91f, 8f, "HOSTAGE · warehouse?"),
            Hint(117f, 55f, 10f, "BROKER · office ↔ ship"),
            Hint(87f, 33f, 11f, "SHIPMENT · crane yard"),
            Hint(95f, 7f, 6f, "MANIFEST"),
            Hint(60f, 99f, 5f, "SUBSTATION"),
            Hint(54f, 86f, 4f, "THIN WALL"),
            Hint(72f, 46f, 5f, "SEARCHLIGHT", danger = true),
            Hint(108f, 26f, 5f, "SEARCHLIGHT", danger = true),
            Hint(85f, 9f, 6f, "SNIPER", danger = true),
            Hint(63f, 16f, 7f, "HEAVY · quay", danger = true),
            Hint(115f, 90f, 12f, "DOGS · fuel tanks", danger = true),
        ),
        night = true,
        rain = true,
        boatExfil = true,
        intelRequired = false,
        silver = 3800,
        gold = 5400,
        unlockScore = 2000,
    )

    val levels = listOf(DUST_GATE, NIGHT_TIDE)

    /**
     * While missions are still being built, every one is open. Set false for release: then a mission
     * opens once your career points (best scores, added up) reach its [Level.unlockScore].
     */
    const val ALL_OPEN = true

    fun careerScore(best: Map<Int, Int>) = best.values.sumOf { it.coerceAtLeast(0) }

    fun unlocked(lv: Level, career: Int, allOpen: Boolean = ALL_OPEN) = allOpen || career >= lv.unlockScore

    fun level(number: Int) = levels.firstOrNull { it.number == number } ?: levels.first()
}
