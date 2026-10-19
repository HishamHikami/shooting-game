package com.breachline.game.core

/**
 * Orders you give your squad (you lead, they follow). Labels are kept short: they're the buttons, and
 * what shows in the bubble over your head when you give one.
 *  - SILENT / LOUD: hold fire unless the enemy already knows you're there (and move crouched), or fire at will.
 *  - ON ME / SPREAD / HOLD / PUSH: stay close; fan out wide and fight from cover; stay put and defend
 *    from cover; go after the enemy.
 */
enum class Order(val label: String) {
    SILENT("SILENT"), LOUD("LOUD"), ON_ME("ON ME"), SPREAD("SPREAD"), HOLD("HOLD"), PUSH("PUSH");

    /** Whether this sets how the squad moves (the others set how it shoots). */
    val movement get() = this != SILENT && this != LOUD
}
