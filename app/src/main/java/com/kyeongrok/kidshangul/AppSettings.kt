package com.kyeongrok.kidshangul

import android.content.Context

object AppSettings {
    private const val FILE_NAME = "settings"
    private const val KEY_LAST_SCREEN = "lastScreen"

    /** 마지막으로 연 화면의 이름이다. 처음 켜면 null이다. */
    fun loadLastScreen(context: Context): String? = preferences(context).getString(KEY_LAST_SCREEN, null)

    fun saveLastScreen(context: Context, name: String) {
        preferences(context).edit().putString(KEY_LAST_SCREEN, name).apply()
    }

    private fun preferences(context: Context) = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
}
