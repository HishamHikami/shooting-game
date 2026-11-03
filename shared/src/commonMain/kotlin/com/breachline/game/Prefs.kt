package com.breachline.game

/** A little key-value store that survives the app closing (SharedPreferences on Android, NSUserDefaults on iPhone). */
interface Prefs {
    fun getString(key: String, def: String?): String?
    fun getInt(key: String, def: Int): Int
    fun getFloat(key: String, def: Float): Float
    fun getBoolean(key: String, def: Boolean): Boolean
    fun edit(): Editor

    interface Editor {
        fun putString(key: String, v: String): Editor
        fun putInt(key: String, v: Int): Editor
        fun putFloat(key: String, v: Float): Editor
        fun putBoolean(key: String, v: Boolean): Editor
        fun apply()
    }
}

/** Kept in memory only (tests, and before a platform store is wired). */
class MemoryPrefs : Prefs {
    private val m = HashMap<String, Any>()
    override fun getString(key: String, def: String?) = m[key] as? String ?: def
    override fun getInt(key: String, def: Int) = m[key] as? Int ?: def
    override fun getFloat(key: String, def: Float) = m[key] as? Float ?: def
    override fun getBoolean(key: String, def: Boolean) = m[key] as? Boolean ?: def
    override fun edit() = object : Prefs.Editor {
        override fun putString(key: String, v: String) = apply { m[key] = v }
        override fun putInt(key: String, v: Int) = apply { m[key] = v }
        override fun putFloat(key: String, v: Float) = apply { m[key] = v }
        override fun putBoolean(key: String, v: Boolean) = apply { m[key] = v }
        override fun apply() {}
    }
}
