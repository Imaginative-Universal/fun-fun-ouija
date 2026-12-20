package com.jamesashley.ouija.kit

import android.content.Context
import android.content.SharedPreferences

/**
 * The game's small save file (progress, best scores, settings): plain keys in the app's private preferences. The host
 * opens it before the scene is built. [reset] wipes progress for Restart but keeps the settings (keys starting "set.").
 */
object Save {
    private var prefs: SharedPreferences? = null

    fun open(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences("save", Context.MODE_PRIVATE)
    }

    fun int(key: String, default: Int = 0) = prefs?.getInt(key, default) ?: default
    fun float(key: String, default: Float = 0f) = prefs?.getFloat(key, default) ?: default
    fun bool(key: String, default: Boolean = false) = prefs?.getBoolean(key, default) ?: default
    fun string(key: String, default: String = "") = prefs?.getString(key, default) ?: default
    fun put(key: String, v: Int) { prefs?.edit()?.putInt(key, v)?.apply() }
    fun put(key: String, v: Float) { prefs?.edit()?.putFloat(key, v)?.apply() }
    fun put(key: String, v: Boolean) { prefs?.edit()?.putBoolean(key, v)?.apply() }
    fun put(key: String, v: String) { prefs?.edit()?.putString(key, v)?.apply() }

    /** Back to first launch: every key goes except the settings ("set.…"). */
    fun reset() {
        val p = prefs ?: return
        val e = p.edit()
        for (k in p.all.keys) if (!k.startsWith("set.")) e.remove(k)
        e.apply()
    }
}
