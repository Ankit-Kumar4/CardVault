package com.ankit.cardvault.ui

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate

/** Persisted light/dark choice for the app. */
object ThemeMode {

    private const val PREFS = "cardvault"
    private const val KEY = "night_mode"

    fun apply(context: Context) {
        AppCompatDelegate.setDefaultNightMode(delegateMode(context))
    }

    fun toggle(context: Context) {
        val isDark = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        val next = if (isDark) "light" else "dark"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, next)
            .apply()

        AppCompatDelegate.setDefaultNightMode(
            if (next == "dark") AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
        )
    }

    private fun delegateMode(context: Context): Int {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "system")
        return when (saved) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    }
}
