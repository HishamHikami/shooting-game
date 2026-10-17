package com.breachline.game.core

/**
 * Recorded voice lines. Files live in assets/voice as {s|h}{m|f}_{key}.mp3:
 * s = friendly squad lines, h = hostile lines, m/f = male/female speaker.
 */
enum class VoiceLine(val key: String, val text: String, val hostile: Boolean = false) {
    CONTACT("contact", "Contact! Enemy spotted!"),
    ROGER("roger", "Roger that, I'm with you."),
    RELOADING("reloading", "Reloading! Cover me!"),
    TANGO_DOWN("tango_down", "Tango down."),
    FRAG_OUT("frag_out", "Frag out!"),
    FLASH_OUT("flash_out", "Flashbang out!"),
    GRENADE("grenade", "Grenade! Get back!"),
    HIT("hit", "I'm hit!"),
    MAN_DOWN("man_down", "Man down!"),
    MOVING("moving", "Moving up."),
    CLEAR("clear", "Room clear."),
    NICE_SHOT("nice_shot", "Nice shot."),
    INTEL("intel", "Intel secured. Let's move!"),
    COVERING("covering", "I've got your back."),

    SPOTTED("spotted", "There they are! Open fire!", true),
    INTRUDERS("intruders", "Intruders! Alert everyone!", true),
    H_RELOADING("reloading", "Reloading!", true),
    H_GRENADE("grenade", "Grenade! Move!", true),
    H_HIT("hit", "I'm hit!", true),
    SEARCH("search", "Where did they go?", true),
    NOISE("noise", "I heard something.", true),
    COVER_ME("cover_me", "Cover me!", true),
    H_MAN_DOWN("man_down", "Man down!", true);

    fun file(female: Boolean) = (if (hostile) "h" else "s") + (if (female) "f" else "m") + "_" + key
}

class VoiceEvent(val speaker: Actor, val line: VoiceLine)
