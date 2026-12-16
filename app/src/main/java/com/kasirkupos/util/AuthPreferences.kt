package com.kasirkupos.util

import android.content.Context

object AuthPreferences {
    private const val PREFS_NAME = "kasirku_auth_prefs"
    private const val KEY_AUTO_LOGIN = "auto_login_enabled"
    private const val KEY_LAST_USERNAME = "last_login_username"

    fun isAutoLoginEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_LOGIN, false)
    }

    fun setAutoLoginEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_LOGIN, enabled)
            .apply()
    }

    fun getLastUsername(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_USERNAME, "admin")
            ?.ifBlank { "admin" }
            ?: "admin"
    }

    fun setLastUsername(context: Context, username: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_USERNAME, username.trim())
            .apply()
    }
}
