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
        tasks = listOf(
            Task("Get into the embassy from the garden"),
            Task("Secure the buyer list in an office on the top floor"),
            Task("Kill the lights to cover your way up", optional = true),
            Task("Exfil: back out to the van"),
        ),
        hints = listOf(
            Hint(6f, 5f, 5f, "INTEL · top-floor office"),
            Hint(4f, 10f, 4f, "HEAVY · top floor", danger = true),
            Hint(22f, 21f, 4f, "SNIPER · east side", danger = true),
            Hint(19f, 34f, 5f, "DOG · the garden", danger = true),
        ),
    )

    val levels = listOf(DUST_GATE, GLASS_LEDGER)

    fun level(number: Int) = levels.firstOrNull { it.number == number } ?: levels.first()
}
