package com.breachline.game

import android.content.Context

/** What the game remembers between sessions: the chosen mission, missions finished, and the loadout. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** The loadout, encoded (see Loadout.encode). */
    var loadout = prefs.getString("loadout", "") ?: ""
    /** Each weapon's attachments, as customized, whether or not it's equipped (see Build.encode). */
    var builds = prefs.getString("builds", "") ?: ""
    /** The campaign mission chosen on the title screen, and the ones finished. */
    var level = prefs.getInt("level", 1)
    val completed = HashSet<Int>().apply {
        prefs.getString("completed", "")!!.split(',').mapNotNull { it.toIntOrNull() }.forEach { add(it) }
    }

    fun save() {
        prefs.edit()
            .putString("loadout", loadout).putString("builds", builds)
            .putInt("level", level).putString("completed", completed.joinToString(","))
            .apply()
    }
}
