package com.example.smartedgesidebar

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

/** Preferencias aisladas para la lista de procesos recientes y su protección. */
internal object BackgroundAppsStore {
    private const val FILE = "smart_edge_background_apps"
    private const val KEY_PROTECTED = "protected_packages"
    private const val KEY_INITIALIZED = "protection_initialized"
    private const val KEY_LOCK_AFTER_CLOSE = "lock_after_close"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun initializeDefaults(context: Context) {
        val preferences = prefs(context)
        if (preferences.getBoolean(KEY_INITIALIZED, false)) return
        preferences.edit()
            .putStringSet(KEY_PROTECTED, setOf("com.whatsapp"))
            .putBoolean(KEY_INITIALIZED, true)
            .apply()
    }

    fun protectedPackages(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_PROTECTED, emptySet())?.toSet() ?: emptySet()

    fun setProtected(context: Context, packageName: String, protected: Boolean) {
        val updated = protectedPackages(context).toMutableSet()
        if (protected) updated += packageName else updated -= packageName
        prefs(context).edit().putStringSet(KEY_PROTECTED, updated.toSet()).apply()
    }

    fun isProtected(context: Context, packageName: String): Boolean = packageName in protectedPackages(context)

    fun lockAfterClose(context: Context): Boolean = prefs(context).getBoolean(KEY_LOCK_AFTER_CLOSE, false)

    fun setLockAfterClose(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOCK_AFTER_CLOSE, enabled).apply()
    }

    fun activeKeyboardPackage(context: Context): String? = runCatching {
        val value = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        value?.let(ComponentName::unflattenFromString)?.packageName
    }.getOrNull()

    fun isNeverClose(context: Context, packageName: String): Boolean =
        packageName == context.packageName ||
            packageName == "com.google.android.gms" ||
            packageName == "com.android.systemui" ||
            packageName == activeKeyboardPackage(context)
}
