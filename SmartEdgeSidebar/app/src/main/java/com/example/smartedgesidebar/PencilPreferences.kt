package com.example.smartedgesidebar

import android.content.Context
import android.net.Uri

internal object PencilPreferences {
    private const val FILE = "smart_edge_pencil"
    private const val KEY_ENABLED = "pencil_enabled"
    private const val KEY_COLOR = "pencil_color"
    private const val KEY_WIDTH = "pencil_width_dp"
    private const val KEY_TREE_URI = "pencil_tree_uri"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)
    fun setEnabled(context: Context, enabled: Boolean) = prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    fun color(context: Context): Long = prefs(context).getLong(KEY_COLOR, 0xFFFF3B30)
    fun setColor(context: Context, color: Long) = prefs(context).edit().putLong(KEY_COLOR, color).apply()
    fun width(context: Context): Float = prefs(context).getFloat(KEY_WIDTH, 5f).coerceIn(1f, 24f)
    fun setWidth(context: Context, width: Float) = prefs(context).edit().putFloat(KEY_WIDTH, width.coerceIn(1f, 24f)).apply()
    fun folder(context: Context): Uri? = prefs(context).getString(KEY_TREE_URI, null)?.let(Uri::parse)
    fun setFolder(context: Context, uri: Uri?) = prefs(context).edit().putString(KEY_TREE_URI, uri?.toString()).apply()
}
