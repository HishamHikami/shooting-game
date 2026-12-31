package com.breachline.game.core

/** How a line sounds: the babble is made from this (no real words, like the Sims). */
enum class Mood { CHAT, ALERT, QUESTION, HURT, URGENT, CHEER }

/** The picture in the bubble over someone's head when they say something or notice something. */
enum class Emote { ALERT, QUESTION, TALK, GRENADE, DOWN, OK, ORDER, SURRENDER }

/**
 * Things soldiers say. Each is a bubble over the speaker's head and a recorded line from that soldier's
 * own voice for the [key] situation (voice/lines in the repo; see Audio), or, with real voices off, a
 * burst of made-up babble in the right tone.
 */
enum class VoiceLine(val text: String, val mood: Mood, val emote: Emote, val hostile: Boolean = false, key: String? = null) {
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

    /** A squadmate taking someone out quietly (knife or suppressed) while the squad is silent. */
    QUIET_KILL("Down.", Mood.CHAT, Emote.OK),
    /** The lights go out and the squad is silent: good, they can't see. */
    LIGHTS_OUT("Lights out.", Mood.CHAT, Emote.TALK),
    /** Holding still while a guard goes by (the WAIT bubble). */
    WHISPER_WAIT("Wait.", Mood.CHAT, Emote.QUESTION),
    /** The base knows we're here. */
    ALARM("They know. Get ready.", Mood.ALERT, Emote.ALERT),
    /** Telling someone to give up. */
    SURRENDER("Hands up!", Mood.URGENT, Emote.ORDER),
    /** A civilian in the way. */
    CIVILIAN("Get down! Stay down!", Mood.URGENT, Emote.TALK),
    MISSION_START("Let's go.", Mood.CHAT, Emote.TALK),
    EXTRACT("Way out. Let's go.", Mood.CHEER, Emote.OK),
    MISSION_DONE("Done. Good work.", Mood.CHEER, Emote.OK),
    /** A squadmate is gone for good. */
    KIA("They're gone.", Mood.HURT, Emote.DOWN),
    /** Talk in a quiet moment. */
    IDLE("...", Mood.CHAT, Emote.TALK),
    /** A guard talking to himself on patrol. */
    H_IDLE("...", Mood.CHAT, Emote.TALK, true, "idle"),
    /** The squad's own talk (see [SquadTalk]): the words are in the event's [VoiceEvent.talk]. */
    TALK("...", Mood.CHAT, Emote.TALK),
    /** You, Command, saying something (voice/lines/command.txt): [VoiceEvent.situation] is the moment. */
    COMMAND("...", Mood.URGENT, Emote.ORDER);

    /** The situation in the voice sheets this line is recorded under. */
    val key: String = key ?: name.removePrefix("H_").lowercase()

    /** Whether it cuts in over a squad line that's still playing. */
    val urgent get() = this == GRENADE || this == MAN_DOWN || this == HIT || this == CONTACT || this == KIA || this == ALARM
}

/** One thing said. [situation] is the sheet it comes from: the line's own, or an order's reply ("order_hold"). */
class VoiceEvent(val speaker: Actor, val line: VoiceLine, val situation: String = line.key, val talk: TalkLine? = null) {
    /** How it sounds, for babble: from the talk line's delivery tag, else the line's own. */
    val mood: Mood get() = talk?.let { moodOf(it.tag) } ?: line.mood
}

/** A delivery tag from the sheets ("whispers", "urgent", "pained") as a babble mood. */
fun moodOf(tag: String): Mood = when (tag) {
    "urgent", "firm", "shouts", "angry", "annoyed" -> Mood.URGENT
    "pained", "weak", "quiet", "breaking", "sad", "tired" -> Mood.HURT
    "cheerful", "excited", "laughs", "amused", "warm", "confident", "proud" -> Mood.CHEER
    "curious", "nervous", "confused" -> Mood.QUESTION
    else -> Mood.CHAT
}
