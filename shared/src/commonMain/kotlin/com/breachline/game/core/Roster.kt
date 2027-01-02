package com.breachline.game.core

/**
 * One of the twelve soldiers you can bring: who they are, what they're for and how they look. You take
 * three on each operation. One who's killed is gone for good (until the campaign is reset).
 */
class Recruit(
    val id: Int,
    val callsign: String,
    val name: String,
    val country: String,
    val role: SquadRole,
    val female: Boolean,
    val look: Look,
    val bio: String,
)

object Roster {
    /** How many of them come with you. */
    const val SQUAD_SIZE = 3

    private const val SKIN_1 = 0xFFF0C8A8.toInt()
    private const val SKIN_2 = 0xFFE0B18E.toInt()
    private const val SKIN_3 = 0xFFC99A76.toInt()
    private const val SKIN_4 = 0xFFA87856.toInt()
    private const val SKIN_5 = 0xFF7A5238.toInt()
    private const val SKIN_6 = 0xFF5C3B27.toInt()
    private const val BLACK = 0xFF1E1A17.toInt()
    private const val BROWN = 0xFF4A3424.toInt()
    private const val GINGER = 0xFFA4522A.toInt()
    private const val BLOND = 0xFFD9B26A.toInt()

    private const val OLIVE = 0xFF5F6B44.toInt()
    private const val KHAKI = 0xFF8C7B5A.toInt()
    private const val GREY = 0xFF5A5F66.toInt()
    private const val NAVY = 0xFF46546A.toInt()
    private const val CHARCOAL = 0xFF3A3D42.toInt()
    private const val SAND = 0xFF9C8A66.toInt()

    val ALL = listOf(
        Recruit(1, "KNOX", "Daniel Okafor", "Nigeria", SquadRole.POINTMAN, false,
            Look(OLIVE, 0xFF3F4A35.toInt(), 0xFF3C4429.toInt(), SKIN_6, 0, false, BLACK, 1, 1),
            "Former border scout. Goes through doors first and never looks back."),
        Recruit(2, "VEGA", "Lucía Navarro", "Spain", SquadRole.SNIPER, true,
            Look(KHAKI, 0xFF5E5240.toInt(), 0xFF6B5D45.toInt(), SKIN_3, 1, false, BROWN, 3, 0),
            "Olympic reserve shooter turned marksman. Patient to a fault."),
        Recruit(3, "ROOK", "Tomasz Wójcik", "Poland", SquadRole.GUNNER, false,
            Look(GREY, 0xFF2E3136.toInt(), 0xFF2A2C30.toInt(), SKIN_1, 0, true, GINGER, 0, 2),
            "Carries the heaviest gun and the worst jokes."),
        Recruit(4, "NOVA", "Aiko Tanaka", "Japan", SquadRole.MEDIC, true,
            Look(NAVY, 0xFF3C4148.toInt(), 0xFF3D4650.toInt(), SKIN_2, 0, true, BLACK, 2, 0),
            "Field surgeon. Has patched up half the squad, twice."),
        Recruit(5, "HAWK", "Arjun Mehta", "India", SquadRole.SNIPER, false,
            Look(SAND, 0xFF6A5A3E.toInt(), 0xFF5B5446.toInt(), SKIN_4, 2, false, BLACK, 0, 2),
            "Mountain recon. He sees you before you see the ridge."),
        Recruit(6, "SABLE", "Amara Diallo", "Senegal", SquadRole.POINTMAN, true,
            Look(CHARCOAL, 0xFF2E3136.toInt(), 0xFF2A2C30.toInt(), SKIN_5, 3, false, BLACK, 4, 0),
            "Fast, quiet, and done before the guard turns round."),
        Recruit(7, "DRAKE", "Liam O'Connell", "Ireland", SquadRole.BREACHER, false,
            Look(OLIVE, 0xFF4D5835.toInt(), 0xFF2E3339.toInt(), SKIN_1, 0, true, BLOND, 1, 1),
            "Demolitions. Believes every wall is just a door nobody's made yet."),
        Recruit(8, "WREN", "Sofia Lindqvist", "Sweden", SquadRole.MEDIC, true,
            Look(GREY, 0xFF3C4148.toInt(), 0xFF5A5F66.toInt(), SKIN_1, 2, true, BLOND, 2, 0),
            "Paramedic from the far north. Calm when nothing else is."),
        Recruit(9, "BISHOP", "Mateo Ramírez", "Mexico", SquadRole.GUNNER, false,
            Look(KHAKI, 0xFF5E5240.toInt(), 0xFF4A4036.toInt(), SKIN_3, 0, true, BLACK, 0, 3),
            "Holds a corridor like it owes him money."),
        Recruit(10, "ECHO", "Layla Haddad", "Lebanon", SquadRole.POINTMAN, true,
            Look(NAVY, 0xFF46546A.toInt(), 0xFF3D4650.toInt(), SKIN_3, 1, false, BROWN, 2, 0),
            "Linguist and close-quarters specialist. She hears them coming."),
        Recruit(11, "FLINT", "Faisal Al-Harbi", "Saudi Arabia", SquadRole.BREACHER, false,
            Look(SAND, 0xFF6A5A3E.toInt(), 0xFF5B5446.toInt(), SKIN_4, 0, true, BLACK, 0, 2),
            "Combat engineer from Riyadh. Measures twice, blows it once."),
        Recruit(12, "JUNO", "Isabel Reyes", "Philippines", SquadRole.GUNNER, true,
            Look(OLIVE, 0xFF4D5835.toInt(), 0xFF3C4429.toInt(), SKIN_3, 2, true, BLACK, 2, 0),
            "Machine gunner from Cebu. Laughs on the radio, never misses her lane."),
    )

    /** The three who start picked on a fresh campaign. */
    val DEFAULT_PICK = listOf(1, 2, 4)

    fun byId(id: Int): Recruit? = ALL.firstOrNull { it.id == id }
}
