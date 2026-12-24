package io.legado.app.ui.main.bookshelf

import android.content.Context

/** 记住书架当前显示的是作品还是人物。 */
object BookshelfContentMode {
    private const val PREFS_NAME = "bookshelf_content_mode"
    private const val KEY_SHOW_PROFILES = "show_profiles"

    fun showProfiles(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_PROFILES, false)

    fun setShowProfiles(context: Context, show: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_PROFILES, show)
            .apply()
    }
}
