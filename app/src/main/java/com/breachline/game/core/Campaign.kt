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
            "#ssssssssssssdddddsssssssssssssssssssssdssdsssssssssdsssssssssssssssssssssssssssssssssssssssssaaaaaaaaaaaaaaassssssssssshssssssssssssssssss#",
            "#sdsssssdsssdd~~ddssssssssssdssssssssssssssssdsssssssssdsssssssssssssssssssssssssssdssssssssssaaaaaaaaaaaaaaassssssssssddssshsssdssssssssss#",
            "#ssdssssssssssd~~ddssdsssssdssssssssssssssssssssssssssssssssssssssshsssssssssssddssssdsssshsssaaaaXXXXXXXaaaassssssssssdsssssssssssdsssssss#",
            "#sssssssssssssdddddssssssssssssssssssssdsssssdssssshssssdssssssdsssddsssssssssssssdssssdssssssaaaaXXXXXXXaaaasssdssssssssssssssssssssssssss#",
            "#sssssssssssssdddddsssssssssssssssssssssdsssssssssssssssssssssssssssssdsssssssdsssssssssssssssaaaaXXXXXXXaaaasssssssssssdssdssssssssssssdss#",
            "#ssssssssssdsssdddddsssssssssssssssssssssshsssssdsssssssssssssssssshhssssssssdsssssshddsssshhsaaaaXXXXXXXaaaasssssssdsssssssssdsssssdssssss#",
            "#sssdsshdssssssdddddsssssssssssssdsssssssssssssssssssssssssssdssssddsssssssssssssssssdssssssssaaaaaaaaaaaaaaasssssssssssdsssdssssssssssssss#",
            "#ssssssssssdsssdddddssssssssssssssssssssssshsssssssssssssssssssssdssssssssssssssssssssssssssssaaaaaaaaaaaaaaasdsssssssssssssssssssssssssdss#",
            "#ssssssssssssssdddddssssssssssssssdssssssssssssssssssddsssssssssssssssssssssssssssssssssssssdsssssssaaasdssssssssdssssssssssssssssssssssshh#",
            "#sdsssdsdssssssdddddsssssssdsssssssshsssssssdsssssdssssssssssddssssssdsssssssssssssssssddsssssssssssaaasssssssssssssssssssssssssssssdsssssd#",
            "#sssssshsssssssdddddsssssssssssssssssssssssdhssssssssddssssssssssssdsssssssssssssssssssssssssdsssssdaaassssssssssssssssssdssdssssshhsssssss#",
            "#ssssssssssssssdddddsssssssssssssssssssdsssdsssssssssssssssssssssssssssssssssdssssssssssdsssssssssssaaassssdssssssdsssdsssssssdssssssssssss#",
            "#ssssssssssssssdddddssssssssssdsss##################################################################aaa#######%%%%###########dsssssssssssss#",
            "#ssssssssssssssdddddssddssssssssss#ddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#####################ssdsssssssssss#",
            "#ssssssssssssssdddddsssssdssssssss#dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddaaaaaaaa#F.................##ssdssdssssssss#",
            "#ssssssssssssssdddddssssssssssssss#dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddaaaaaaaa#.........q........##ssssssdsssdsss#",
            "#ssssssssssssssdddddssssssssssssss#ddd###w########w######dddddddddddddddddddddddddddddddddddddddaaaaaaaa#..bb...........b..##dsssssssssssss#",
            "#ssssdsssssssssdddddsdssssssdhsdss#ddd#F,,,,,,,%,,,,,,,,#dddddddddddddddddddddddddddddddddddddddaaaaaaaa#..................##ssssshhssssssd#",
            "#ssssdsssssssssd~~ddssssssssssssss#ddd#cc,,,cc,%,cc,,,cc#ddddddddddddddddddddddEddddddddddddddddaaaaaaaa#...E..............##ssssssssssssds#",
            "#dssssdssssssssd~~ddssssssssssssds#ddd#,,,,,,,,%,,,,,E,,#dddddddddddddddddddddddddddddddddddddddaaaaaaaa#..................##ssssssssssssss#",
            "#ssdhsssssssssdddddssdssssssssssss#ddd#,,,E,,,,%,,,,,,,,#ddddddddd#############D#############dddaaaaaaaa#..........ff......##ssssssssssdsss#",
            "#sssssssssssssdddddsssssdsssssssss#ddd#cc,,,cc,%,cc,,,cc#ddddddddd#,,,,,,,#:::::::::%:::::::#dddaaaaaaaa#..................##sssssdssssssss#",
            "#sssssssssssssdddddssssdsssssssshs#ddd%,,,,,,,,%,,,,,,,,#ddddddddd#,cc,,,,#:::::::::%:cc::::#dddaaaaaaaa#..................##ssshssssssssss#",
            "#dssssssssssssdddddshsssssssssssss#ddd%,,,,,,,,%,,,,,,,,#ddddddddd#,cc,,,,#:::::::::%:::::::#dddaaaaaaaa######DD#####D#######ssssssssssssss#",
            "#ssssssssssssdddddssssssssssssssss#ddd%,,,,,,,,D,,,,,,,,#ddddddddd#,,,E,,,#:cc:::cc:%:::S:::%dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#sssssssdssssss#",
            "#ssssssssssssdddddssssssshsssdsssd#ddd%,,,,,,,,%,,,,,,,,#ddddddddd#,,,,,,,#::::I::::%::::cc:%dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#ssssssssssssss#",
            "#ssssdsssssssdddddssshhsssssssssss#ddd#,,,,,,,,%,,,,,,,,#ddddddddd#,ccccc,#:::::::::%:::::::%dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#sssdssssssssss#",
            "#sssdssssssssdddddsssssssssssssshh#ddd#cc,,,cc,%,cc,,,cc#ddddddddd#,,,,,,,#::::E::::%:::::::%dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#sssssssdsssdss#",
            "#sssshsssssssdddddsssssssssdssssss#ddd#,,,,,,,,%,,,S,,,,#ddddddddd#,,,,,,,#:::::::::%:::::::#dddaaavvvvaavvvvaavvvvaaaaaaaaa#dssdssssdsssss#",
            "#sssssssssshsdddddssssssssssssssss#ddd#,,,,,,,,%,,,,,,,,#ddddddddd####D########D########D####dddaaavvvvaavvvvaavvvvaaaaaaaaa#ssssssssssssss#",
            "#sssssssssssdddddsssssssssssssdsss#ddd#cc,,,cc,%,cc,,,cc#ddddddddd#.....E...................#dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#hsssssssssssss#",
            "#sssssssssssdddddssssssdssssssssss#ddd#,,,,,,,,%,,,,,,,,#ddddddddd#.........................#dddaaaaaaaaaaaaaaaaaaaaaEaaaaaa#sssssssssssdss#",
            "#sssssssssssdddddsssssdsssssssssss#ddd#####D########D####ddddddddd####D########D#############dddaaaaaaaaaaaaaaaaaaaaaabbaaaa#ssssssssssssss#",
            "#ssssssshssdddddssssssssssssssssss#ddddddddddddddddddddddddddddddd#=========================#dddaaaaaaaaaaaaaaaaaHaaaaaaaaaa#ssssdsssssssss#",
            "#ddssssdsssdddddssssssssssssssssss#ddddddddddddddddddddddddddddddd#F========================#dddaaaaaaaffaaaaaaaaaaaaqaaaaaa#ssssssssssssss#",
            "#ssssssssshd~~ddsssssssssdssssssss#dddddddddddddddddddddddddddddddw====o===============o====wdddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#sssssssssssssd#",
            "#dssssssdssd~~ddhssdssssssssssssss#ddddddddddddddddddddddddddddddd#=========================#dddaaavvvvaaaaaaaavvvvaaaaaaaaa#ssssssssssssss#",
            "#ssssssssdsdddddssdsssssssssdsssss#dddd#########dddddddddddddddddd#=========================#dddaaavvvvaaaaaaaavvvvaaaaaaaaa#sssssssssdssds#",
            "#ssssssssssdddddsssssssssssssssssd#dddd#cc.....#ddddddddddddddddddw============H============wdddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#ssssssssssdsss#",
            "#sssssdsssddddddsssssssdssssssssss#dddd#.......#dddddddddddddddddd#====o===============o====#dddaaaaaaaaaaaaaaaaaaaaaabaaaaa#ssssssdssdssds#",
            "#dsssssssshdddddssssssssssssssssss#dddd#...R...Ddddddddddddddddddd#=========================#dddaaaaaaEaaaaaaaaaaaz~~aaaaaaa#ssssssssssdsss#",
            "#sshhsdssssdddddssssssssssssssssss#dddd#..E....#dddddddddddddddddd#=========================#dddaaaaaaaaaaaaaaaaaaa~~aaaaaaa#sssshsssssssss#",
            "#ssssssssssdddddsssssssssssssdssss#dddd#.......#dddddddddddddddddd###w##w#####DD######w##w###dddaaaaaaaaaaaaaaaaaaaaaaaaaaaa#ssssssssssssss#",
            "#dsssssssssdddddssssssssssssssssss#dddd####w####ddddddddddddaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaadddddddddddddddddddddddddddddddd#shssssssssssss#",
            "#sssssssdssdddddsssssdsssssdhhhhhh#dddddddddddddddddddddddddaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaadddddddddddddddddddddddddddddddd#ssdsssssssssss#",
            "#ssssssssssdddddsssssssssssshhhhhh#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#sdssssssssdddddssssssssdhhshhhhhh#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddd########################dd#ssssssssssssss#",
            "#sssssdssssdddddssdssssssssshhhhhh#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddd#F.....................#dd#hhssssssssssss#",
            "#sssssdsssssdddddssssssssdsshhhhhh#ddd####################ddaaaadddddddddddddddddddddddddddddddddd#.cc..cc..........cc...#dd#ssssssdsssssss#",
            "#sssssdsssssdddddsssshhdsssshhhhhddddd#F.....%...........#ddaaaadddddddddddddddddddddddddddddddddd#......................#dd#sssssssssdssss#",
            "#sssssssssssdddddssssssssssshhhhdddddd#.q..q.%...........#ddaaaaddccddddddddddddddddccddddddddddddw......................wdd#ssssssssssssss#",
            "#ssssssssssddddddssssssssssshhhddh#dddw......%..ccc..ccc.#ddaaaadddddddddddddddddddddddddddddddddd#.cc..cc..cc..cc..cc...#dd#ssssssssssssss#",
            "#sssssssdssssd~~ddsssssssssshhddhh#ddd#......%....E......#ddaaaaddddddddddddbddddddddddddddddddddd#......................#dd#ssshssssssssss#",
            "#dsssssssssssd~~dddsdsssshsshddhhh#ddd#......%...........Dddaaaadddddddddddddddddddddddddddddddddd#.....E................#dd#ssssssssssssss#",
            "#ssssssssssssdddddssssssssssddhhhh#ddd#...S..%..ccc..ccc.#ddaaaadddddddddddddddddddddddddddddddddd#.cc......cc......cc...#dd#sssssssshsssdd#",
            "#ssssdsssdsssdddddsssshsssssssssss#ddd#......D...........#ddaaaadddddddddddddddddddddddddddddddddd#......................#dd#ssssssssssssss#",
            "#sssssssssssddddddsdssssssssssssss#dddw......%...........#ddaaaaddddddddddddddccddddddddddddddddddD......................#dd#shhssssssssssd#",
            "#ssssssssssssdddddssssddssssssssss#ddd#......%..ccc..ccc.#ddaaaadddddddddddddddddddddddddddddddddd#.cc..cc..cc..cc..cc...#dd#ssdsssssssssss#",
            "#ssssssshsssssdddddsssssssssshhdss#ddd#......%...........Dddaaaadddddddddddddddddddddddddddddddcdd#......................#dd#ssssssssssssss#",
            "#sssssssssssssdddddsssdsssssssssss#ddd#b.....%...........#ddaaaadddddddddddddddddddddddddddddddcdd#.........S............#dd#ssssssssssssss#",
            "#sdsssssssssssdddddsssssssssssssss#ddd#......%..ccc..ccc.#ddaaaaddddddddddddddddddddddddkddddddddd#.........cc......cc...Ddd#ssssssssssssss#",
            "#sssssssssssssdddddsssssssssssssss#ddd#......%...........#ddaaaadddddddddddddddddddddddddddddddddd#......................#dd#ssssssssssshss#",
            "#ssssdsssssssssdddddsssssssdsssdss#ddd###D################ddaaaaddddddoddoddddddddddddddddddddddddw......................wdd#ssssssssssdsss#",
            "#ssssssssssssssdddddsssssssssdssss#ddddddzddddddddddddddddddaaaaddddddd~~ddddddddddddddddddddddddd#.....cc......cc..cc...#dd#ssssssssssssss#",
            "#ssssssdsssssssdddddssssssssssssss#ddddd~~~dddddddddddddddddaaaaddddddd~Nd~dddddddddddddEddddddddd#................E.....#dd#ssssssssshsdss#",
            "#ssssssssssssssdddddssssdsssssssss#dddddddddddddddddddddddddaaaaddddddoddodddddddddddddddddddddddd#......................#dd#ssssssdsssssss#",
            "#shhsssssshhsssdddddsshhssssssdsss#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddd#.cc..cc..cc..cc..cc...#dd#ssssssssssssss#",
            "#ssssdsssssssdsdddddssssssssssssss#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddd#......................#dd#dsdsssssssssss#",
            "#sssssdsshsssssdddddsdsssssssdssss#dddddddddddddddddddddddddaaEadddddddddddkdddddddddddddddddddddd###########DD###########dd#ssssssssssssss#",
            "#sssssssssdssssd~~ddssssssssssssss#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#shsssssssdssssd~~d#########dsssss#dddddddddddddddddddddddddaaaaddddddddddddddddddddddccdddddddddddddddddddddddddddddddddddd#ddssssssssssss#",
            "#ssssssssssssssdddd#F.....b#ssssss#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssdsssssssssss#",
            "#dsssssssssssssddddD.......#ssssss#ddccddddkddddddddddddddddaaaaddccdddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#ssssssssssssssdddd#....E..#ssssss#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddbdddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#shssssssssssssdddd#.......#ssssss#dddddddddddddddddddddddddaaaaddddddddddddddddddddddddddddddddddddddddddddddddddddccdddddd#sssssssdssssss#",
            "#sssssssshhssssdddd####.###########ddddddccdddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssdshs#",
            "#sssssssdssssssddddd.......~~~~z...dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd%ssssssssssssss#",
            "#sssssssssssssddddds###############ddddkddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddkdddd%sssssssssdssss#",
            "#sssssssssshssdddddhssddssssdsssss#dddddddddddddddddddddddddaaaadddddkddddddddddccdddddddddddddddddddddddddddddddddddddddddd%sssssssssshsss#",
            "#sssssssssssssdddddsssssssssssssss#ddcddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd%sssssdsdssssss#",
            "#ssssssssssssdddddssssssssssssssss#dddddddddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssdsssddsshs#",
            "#ssssssssssssdddddsssssssdssssssss#dddddddddccddddddddddddddaaaaddddddddddddEddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#ssssssdssdssdddddsssssdsssshsssss#ddddddddddddddddddddEddddaaaaddddddddddddddddddddddddddddddddddddddddddddddddKdddddddcddd#ssssssssssssss#",
            "#ssssssssssssdddddsssssssdsssssssh#dddddcdddddddddddddddddddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssssshsssshs#",
            "#sssssdssssssdddddssssssssssssdsss#dddddddddddddddddddddddddaaaaddddddcdddddddddddddddddddccdddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#sssssssssdssdddddssssssssssdsssss#ddddddddddddddd########ddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#sssssssssssd~~ddsdsssssshssssssss#ddddddddddddddd#......#ddaaaaddddddddddddddddddddddddddddddddddddddddddddddccdddddddddddd#sssssssssssdss#",
            "#ssdssssssdsd~~ddssssssssssssshsss#ddddddddddddddd#......#ddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#sssssssddhhdsd#",
            "#sssssshhsssdddddsssssssssssssssss#ddddddddddddddd#......Dddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#ssssssssdssdddddsssssssssssshhsss#ddddddddddddddd#......#ddaaaadddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd#sssdssssdsssss#",
            "#ssssdsssssdddddssssssssssssdsssds#ddddddddddddddd#......#ddaaaad######ddddddddddddddddddddddddddddddddddddddddddddddddddddd#sssssssssssssd#",
            "#ssssdsssssddddddssssssssssssshsss#ddddddddddddddd#......#ddaaaad#....#ddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssssssssssss#",
            "#ssssssssssdddddssssssssssdsssssss#ddddddddddddddd###w####ddaaaad#....#ddddddddddddddddddddddddddddddddddddddddddddddddddddd#sssdssssssssss#",
            "#ssssssssssdddddssssssssssssdshhss#dddddddddddddddddddddddddaaaadD.N..#ddddddddddddddddddddddddddddddddddddddddddddddddddddd#ssssdssdssssds#",
            "#sssssshhssdddddsdsssssssdssssssss##########################aaaa##....#######################################################sssssdssddssss#",
            "#ssssssssssdddddssssssssssssssssssssssssssssssssssssssssssshaaaasw....#ssssssssssssssssssdssdsssssssssssssssssssssssshsssssssssssssssssssss#",
            "#ssssssddssdddddsssssssssdsssssssdssssssssssssssssssssssssssaaaas#www##ssssssssssssdssssssssssssssssshhssssssssdsssssssssssssssssssssssssss#",
            "#sssdssssssdddddssssssssssssssssdsssssssKsssssdsssssssssssEsaaaasssssdssssssdddddddddddddddddddddddddddddddddddddddddddddddddddddddsshsssss#",
            "#sdsdssssssdddddsshhssshhssssssdssssssssssssssssssssssshhsssaaaasSssssssssdssssssssssssssssssssssssssssssssssssssssssssshssssssdsdsssssssss#",
            "#ssssssssssdddddsssssdssssssssssdssssssssssssdsssssssdssssssaaaassssssssssssss#########sss#########ssd#########ssd#########s###sssdssssssss#",
            "#ssssssssssdddddsssssssssssssssssssssssdsssssssdssssssssssssaaaasdssssssssssss#c......#sss#c,,,,,,#sss#c......#sss#c,,,,,,#hsDssssdssssshhs#",
            "#ssssssssssdddddssssssssssssssssssssssdsssssssshhdsssssssssdaaaassssdsssssssssw.......#sssw,,,,,,,#sssw.......#sdsw,,,,,,,#ssssssssssssssss#",
            "#ssssssssssdddddsssssssssssssssdssssssssssshssssssssssssssssaaaassssssssssssss#.......wsss#,,,E,,,wsss#.......wsss#,,,,,,,wssssssssssssssss#",
            "#ssssssssssd~~ddsdsdssssdssssTsTdsssssssssssssssssssssssssssaaaassssssssssssss#.......#sss#,,,,,,,#sss#.......#sss#,,,,,,,#ssssssssssssssss#",
            "#dsssssssssd~~ddssssssssssssaaaaaTaaaaaaaaaaaaaaaaaaaaaaaaaaaaaasssssssddsssss#.......#sss#,,,,,,,#sss#.......#sss#,,,,,,,#ssssssssssssssss#",
            "#ssssssdssssdddddssshsssssssaaPaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaasssdssssssssss####D####ssd####D####sss####D####sss####D####sssssssssssssshh#",
            "#sssssssssssdddddsssdssdssssaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaassssssssssssdddddddddddddddddddddddddddddddddddddddddddddddddddddddssssssss#",
            "#ssssssssshsddddddssssssshhssssssssssssssssssssssssssshhssssaaaassssssssssssddddddddddddddddddddddddddddddddddddddddddddddddddddddddsssssss#",
            "#sssssssssssdddddssssssssssssssvvvvssvvvvssssssssshhsssssdssaaaassssssssssssssssssss####D####sssss####D####sssss####D####sssdsdssssssssssss#",
            "#sssssdssssssdddddsssssssssssssvvvvssvvvvsssssdssssssssdssssaaaassssssssdshssssdssss#c......#ssdss#c,,,,,,#sssss#c......#ssssssssssssssssss#",
            "#sssssssssshsdddddsssssdshssssssssdssssssssssssssdssssssdsssaaaassssssdsssssssssssssw.......#sssssw,,,,,,,#sssssw.......#ssssssdssssssssssd#",
            "#sssssssdssssdddddssssssssdsssdsssssssssssssdsssssssssssssssaaaasssdssssssssdsssssss#...S...wsssss#,,,,,,,wsssss#...E...wsssssssssssssssshs#",
            "#ssssssssssssdddddssssssssssssdsssdsssssssssssssssdsssssssssaaaasssssssdssssssssssss#.......#sssss#,,,,,,,#sssss#.......#shhssssssssssssssd#",
            "#shssssssssssdddddssssssssssshhsssssshhhhssssssssssssssshsssaaaassssssssssssssssssss#.......#sssss#,,,,,,,#ssssd#.......#ssssssssssssdssshs#",
            "#ssssdsssssssdddddsssssssssssssssssdssssssssssssssssdsssssssaaaasssssdssssssssssssss#########sssss#########sssss#########ssssshssssssssssss#",
            "#sssssssssssssdddddsssssssdssssssssssssdssssssssssssssssssssaaaassshsssssssssssssssssss~~~ssssssssssssdssssssdsdsssssssssssssssssshsdssssss#",
            "#sssssssssssssdddddssssdssssssssdssssssssssssssssssdssssssssaaaasssssssssssssssssdsdsss~~~ssssssssdssssssssssssssssssssssssssssssssssssssss#",
            "############################################################################################################################################",
        ),
        theme = Theme.DESERT,
        routes = listOf(
            listOf(60 to 50, 95 to 50, 95 to 88, 60 to 88),
            listOf(40 to 100, 128 to 100, 128 to 12, 112 to 10),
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
