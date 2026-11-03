package com.breachline.game.core

/** How a line sounds: the babble is made from this (no real words, like the Sims). */
enum class Mood { CHAT, ALERT, QUESTION, HURT, URGENT, CHEER }

/** The picture in the bubble over someone's head when they say something or notice something. */
enum class Emote { ALERT, QUESTION, TALK, GRENADE, DOWN, OK, ORDER, SURRENDER }

/**
 * Things soldiers say. Nobody speaks real words: each line is a bubble over the speaker's head and a
 * burst of made-up babble in the right tone (see Audio).
 */
enum class VoiceLine(val text: String, val mood: Mood, val emote: Emote, val hostile: Boolean = false) {
    CONTACT("Contact! Enemy spotted!", Mood.ALERT, Emote.ALERT),
    ROGER("Roger that, I'm with you.", Mood.CHAT, Emote.OK),
    /** You giving an order (the bubble shows the order itself). */
    ORDER("Listen up.", Mood.URGENT, Emote.ORDER),
    RELOADING("Reloading! Cover me!", Mood.URGENT, Emote.TALK),
    TANGO_DOWN("Tango down.", Mood.CHEER, Emote.OK),
    FRAG_OUT("Frag out!", Mood.URGENT, Emote.GRENADE),
    FLASH_OUT("Flashbang out!", Mood.URGENT, Emote.GRENADE),
    BREACHING("Charge set! Stand clear!", Mood.URGENT, Emote.GRENADE),
    GRENADE("Grenade! Get back!", Mood.ALERT, Emote.GRENADE),
    HIT("I'm hit!", Mood.HURT, Emote.DOWN),
    MAN_DOWN("Man down!", Mood.ALERT, Emote.DOWN),
    MOVING("Moving up.", Mood.CHAT, Emote.TALK),
    CLEAR("Room clear.", Mood.CHAT, Emote.OK),
    NICE_SHOT("Nice shot.", Mood.CHEER, Emote.OK),
    INTEL("Intel secured. Let's move!", Mood.CHEER, Emote.OK),
    COVERING("I've got your back.", Mood.CHAT, Emote.TALK),
    PULLING("Got you! Pulling you out!", Mood.URGENT, Emote.TALK),
    ON_IT("On it.", Mood.CHAT, Emote.OK),
    CANT_REACH("Can't get to him.", Mood.CHAT, Emote.TALK),
    PATCHING("Hang on, patching you up.", Mood.CHAT, Emote.TALK),
    BACK_UP("Thanks. I'm back in it.", Mood.CHEER, Emote.OK),

    SPOTTED("There they are! Open fire!", Mood.ALERT, Emote.ALERT, true),
    INTRUDERS("Intruders! Alert everyone!", Mood.ALERT, Emote.ALERT, true),
    H_RELOADING("Reloading!", Mood.URGENT, Emote.TALK, true),
    H_GRENADE("Grenade! Move!", Mood.ALERT, Emote.GRENADE, true),
    H_HIT("I'm hit!", Mood.HURT, Emote.DOWN, true),
    SEARCH("Where did they go?", Mood.QUESTION, Emote.QUESTION, true),
    NOISE("I heard something.", Mood.QUESTION, Emote.QUESTION, true),
    LIGHTS("Hey! Who killed the lights?", Mood.QUESTION, Emote.QUESTION, true),
    COVER_ME("Cover me!", Mood.URGENT, Emote.TALK, true),
    H_SURRENDER("Don't shoot! I give up!", Mood.HURT, Emote.SURRENDER, true),
    /** Going round the side (the bubble says FLANK). */
    H_FLANKING("Flanking! Keep them busy!", Mood.URGENT, Emote.ORDER, true),
    H_SUPPRESS("Keep their heads down!", Mood.URGENT, Emote.TALK, true),
    H_MAN_DOWN("Man down!", Mood.ALERT, Emote.DOWN, true),
}

class VoiceEvent(val speaker: Actor, val line: VoiceLine)
