package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Role
import com.breachline.game.core.World
import com.breachline.game.core.dist

/** A tutorial tip: shown once (with the game paused) the first time its moment comes. */
class Tip(val id: String, val title: String, val body: String)

/**
 * The tutorial: what to know, said at the moment it matters, once. Enemy types the first time one is
 * close and in sight, a surrender, a takedown or a mark on offer, the freed hostage, a squadmate or you
 * going down, the dark, the intel, the radio, the alarm, the charges, a uniform, a keycard. All can be turned off
 * in OPTIONS (TUTORIAL TIPS); turning them back on shows them all again.
 */
object Tips {
    val MISSION = Tip("mission", "YOUR MISSION",
        "Top left: what to do now. The gold arrow points the way, with how far. " +
            "Tap the minimap (top right) for the whole map and the checklist: MISSION steps win it, " +
            "BONUS jobs only earn points. Every mission ends with the exfil: get out alive.")

    private val ENEMIES = mapOf(
        Role.RIFLEMAN to Tip("enemy_rifleman", "RIFLEMAN",
            "The common guard: patrols and posts. If he sees you he shouts, and the nearest ones come to look. " +
                "Shoot first, or slip past while he looks away. Crouch to stay quiet."),
        Role.SHOTGUNNER to Tip("enemy_shotgunner", "SHOTGUNNER",
            "Deadly up close, weak at range. Keep your distance, and don't rush round a corner into him."),
        Role.HEAVY to Tip("enemy_heavy", "HEAVY GUNNER",
            "Armoured, slow, with a machine gun. He takes many hits before his armour goes: aim for the head, " +
                "throw a frag, set fire to him, or have the squad flank him while you keep his attention."),
        Role.SNIPER to Tip("enemy_sniper", "SNIPER",
            "His red laser shows where he aims. When it settles on you, he fires: break his line of sight. " +
                "Get close out of his view, or take him from cover with a long gun."),
        Role.HANDLER to Tip("enemy_handler", "DOG HANDLER",
            "His dog smells you through cover and runs you down. Kill the dog quickly; the handler follows it."),
        Role.DOG to Tip("enemy_dog", "GUARD DOG",
            "It smells you even behind walls and runs straight at you. Take it down fast, before it reaches you."),
        Role.HVT to Tip("enemy_hvt", "HIGH-VALUE TARGET",
            "The man you're after. Hold him in your sights a moment to be sure it's him. Taking him alive is worth " +
                "far more than killing him: with his guards gone, aim at him up close and he gives up. Don't let him get away."),
        Role.SCIENTIST to Tip("enemy_scientist", "SCIENTIST",
            "Unarmed. Don't shoot: killing one costs points. Walk up and they give up; some know what you need."),
    )

    val NIGHT = Tip("night", "NIGHT",
        "In the dark a guard only sees you up close, unless you're lit. Your weapon light (LIGHT) shows you the way " +
            "but gives you away: switch it off to sneak. Keep out of the lamps and the searchlight beams, or shoot " +
            "them out or cut their power.")

    val CIVILIAN = Tip("civilian", "CIVILIANS",
        "Townspeople, unarmed. Don't shoot: killing one costs 600 points. If they see you armed they scream and run, " +
            "and guards nearby come to look. Point your gun at one up close and they freeze in fear.")
    val SURRENDER = Tip("surrender", "HE'S GIVEN UP",
        "Hands up means he's surrendering. DON'T SHOOT HIM: killing a prisoner costs 500 points. " +
            "Walk up to him to tie him up: capturing him is worth 300.")
    val TAKEDOWN = Tip("takedown", "TAKEDOWN",
        "You're behind a guard who hasn't seen you. Tap TAKEDOWN for a silent kill: nobody hears it.")
    val MARK = Tip("mark", "MARK FOR THE SQUAD",
        "A red bracket shows the hostile you're looking towards (within 25 m). Tap MARK (top left) and a squadmate " +
            "sneaks up and takes him down quietly. Tap MARK again to switch to another one in front of you.")
    val HOSTAGE = Tip("hostage", "THE HOSTAGE",
        "She's free and follows you now: keep her alive and get her to the exfil. To keep her safe while you " +
            "fight, open SQUAD and tap GUARD HER (HOSTAGE). A squadmate stays with her; " +
            "tap it again to have her brought back to you.")
    val DOORS = Tip("doors", "DOORS: FLANK OR BREACH",
        "A building with doors ahead. Open SQUAD: FLANK DOOR sends a squadmate round to another way in, to come in " +
            "from his side when you go in. At a closed door, BREACH: the squad stacks up, kicks it, throws a flashbang " +
            "in and goes in first.")
    val LOOT = Tip("loot", "AMMO AND GUNS OFF THE DEAD",
        "Walk over a body to take its spare rounds, if they fit a gun you carry (shotgun shells only if you've a shotgun). " +
            "Out of ammo, or want his gun? Tap TAKE GUN: it replaces the gun in your hands, and yours stays on the body.")
    val SQUAD_DOWN = Tip("squad_down", "SQUADMATE DOWN",
        "He's bleeding out: the timer shows how long he has. Get to him and stay close to revive him. " +
            "The others will try to drag him to cover. If he dies, he's gone for good: no retry brings him back.")
    val YOU_DOWN = Tip("you_down", "YOU'RE DOWN",
        "Hold on: a squadmate is coming to drag you out and patch you up. Keep your head down until they reach you.")
    val INTEL = Tip("intel", "THE INTEL",
        "Stand close to it until the download finishes. Moving away pauses it; guards may come while you wait.")
    val RADIO = Tip("radio", "THE RADIO",
        "Stand at it to cut it (BONUS). Then nobody can call for help, and the alarm can't bring more of them.")
    val ALARM = Tip("alarm", "ALARM RAISED",
        "They know you're here: every guard is searching, and more may come. Keep moving on the mission, use cover, " +
            "and let the squad watch your back.")
    val CHARGES = Tip("charges", "DEMOLITION CHARGES",
        "Stand at each marked container to set a charge. When they're all set and you're clear, DETONATE appears.")
    val UNIFORM = Tip("uniform", "TAKE HIS UNIFORM",
        "Dressed as a guard you can walk among them: walk (don't run), keep your gun down and your distance. " +
            "Shoot, sprint or get too close and they see through it.")
    val KEYCARD = Tip("keycard", "KEYCARD",
        "Doors and lifts with this card's colour now open for you. The cards you hold are shown top left.")

    /** The tip this moment calls for, if there is one not [seen] yet. */
    fun check(w: World, seen: Set<String>, started: Boolean): Tip? {
        fun fresh(t: Tip) = t.id !in seen
        val pl = w.player
        if (!pl.alive) return null
        if (!started && fresh(MISSION)) return MISSION
        if (pl.downed && fresh(YOU_DOWN)) return YOU_DOWN
        if (started && w.level.night && fresh(NIGHT)) return NIGHT
        // Someone near and in sight, of a kind not met before.
        for (a in w.actors) {
            if (!a.alive || a.team == w.playerTeam) continue
            if (!near(w, a, 20f)) continue
            if (a.surrendered && fresh(SURRENDER)) return SURRENDER
            val t = (if (a.role == Role.SCIENTIST && w.level.civilians) CIVILIAN else ENEMIES[a.role]) ?: continue
            if (fresh(t) && !a.surrendered) return t
        }
        w.actors.firstOrNull { it.role == Role.TEAMMATE && it.alive && it.downed }?.let { if (fresh(SQUAD_DOWN)) return SQUAD_DOWN }
        if (w.ops.hostageFreed && fresh(HOSTAGE)) return HOSTAGE
        if (w.takedownTarget() != null && fresh(TAKEDOWN)) return TAKEDOWN
        if (w.markPreview() != null && w.squadmates().isNotEmpty() && fresh(MARK)) return MARK
        if (w.squadmates().any { it.active } && (w.breachDoor() != null || w.flankPlan() != null) && fresh(DOORS)) return DOORS
        if (w.gunCandidate() != null && fresh(LOOT)) return LOOT
        if (w.facility.uniformCandidate() != null && fresh(UNIFORM)) return UNIFORM
        if (w.score.count(com.breachline.game.core.Merit.KEYCARD) > 0 && fresh(KEYCARD)) return KEYCARD
        if (w.alarm && fresh(ALARM)) return ALARM
        val m = w.map
        if (m.hasIntel && !w.intelTaken && dist(pl.x, pl.y, m.intelX, m.intelY) < 7f && fresh(INTEL)) return INTEL
        if (w.radioUp && m.radioX >= 0f && dist(pl.x, pl.y, m.radioX, m.radioY) < 8f && fresh(RADIO)) return RADIO
        if (w.ops.charges.any { !it.planted && dist(pl.x, pl.y, it.x, it.y) < 8f } && fresh(CHARGES)) return CHARGES
        return null
    }

    private fun near(w: World, a: Actor, r: Float) =
        dist(a.x, a.y, w.player.x, w.player.y) < r && w.sightClear(w.player.x, w.player.y, a.x, a.y)
}
