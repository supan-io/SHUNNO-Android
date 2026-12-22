package com.shunno.app

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

object ThemeManager {
    private const val PREFS = "shunno_prefs"
    private const val KEY_THEME = "theme"
    private const val KEY_SEARCH = "web_search"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isNight(context: Context): Boolean =
        prefs(context).getString(KEY_THEME, "day") == "night"

    fun applySavedTheme(context: Context) {
        AppCompatDelegate.setDefaultNightMode(
            if (isNight(context)) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
        )
    }

    fun toggleTheme(context: Context) {
        val next = if (isNight(context)) "day" else "night"
        prefs(context).edit().putString(KEY_THEME, next).apply()
        applySavedTheme(context)
    }

    fun isSearchEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SEARCH, true)

    fun setSearchEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SEARCH, enabled).apply()
    }
}
