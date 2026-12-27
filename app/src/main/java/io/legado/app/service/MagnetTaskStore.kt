package io.legado.app.service

import android.content.Context

/** 磁力任务的轻量持久化索引，供前台服务和 UIDT Job 共用。 */
internal object MagnetTaskStore {

    private const val PREFERENCES = "magnet_download_service"
    private const val KEY_MAGNETS = "magnet_uris"
    private const val KEY_PAUSED = "magnet_paused"

    @Synchronized
    fun add(context: Context, magnetUri: String) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val magnets = preferences.getStringSet(KEY_MAGNETS, emptySet()).orEmpty().toMutableSet()
        if (magnets.add(magnetUri)) {
            preferences.edit().putStringSet(KEY_MAGNETS, magnets.toSet()).apply()
        }
    }

    @Synchronized
    fun remove(context: Context, magnetUri: String) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val magnets = preferences.getStringSet(KEY_MAGNETS, emptySet()).orEmpty().toMutableSet()
        magnets.remove(magnetUri)
        preferences.edit().putStringSet(KEY_MAGNETS, magnets.toSet()).apply()
    }

    @Synchronized
    fun clear(context: Context) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_MAGNETS)
            .putBoolean(KEY_PAUSED, false)
            .apply()
    }

    @Synchronized
    fun setPaused(context: Context, paused: Boolean) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PAUSED, paused).apply()
    }

    fun isPaused(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getBoolean(KEY_PAUSED, false)

    @Synchronized
    fun getAll(context: Context): List<String> {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getStringSet(KEY_MAGNETS, emptySet())
            .orEmpty()
            .toList()
    }
}