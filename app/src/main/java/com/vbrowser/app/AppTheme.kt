package com.vbrowser.app

import androidx.appcompat.app.AppCompatDelegate

object AppTheme {

    fun apply(mode: String) {
        val nightMode = when (mode) {
            BrowserSettings.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            BrowserSettings.THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
            AppCompatDelegate.setDefaultNightMode(nightMode)
        }
    }
}
