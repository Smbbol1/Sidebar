package com.example.smartedgesidebar

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri

/** Preferencias aisladas para que el administrador de tareas no altere ajustes existentes. */
internal object CloseAppsStore {
    private const val FILE = "smart_edge_close_apps"
    private const val KEY_EXCEPTIONS = "exceptions"
    private const val KEY_NOT_CLOSABLE = "not_closable"
    private const val KEY_LIST_NAMES = "custom_list_names"
    private const val KEY_LIST_PREFIX = "custom_list_"

    // Componentes esenciales del sistema y la propia aplicación nunca se envían a Forzar detención.
    private val criticalPackages = setOf(
        "com.android.systemui",
        "com.android.settings",
        "com.google.android.gms",
        "com.android.phone",
        "com.android.providers.settings",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.server.telecom"
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun exceptions(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_EXCEPTIONS, emptySet())?.toSet() ?: emptySet()

    fun setException(context: Context, packageName: String, ignored: Boolean) {
        val updated = exceptions(context).toMutableSet()
        if (ignored) updated.add(packageName) else updated.remove(packageName)
        prefs(context).edit().putStringSet(KEY_EXCEPTIONS, updated).apply()
    }

    fun notClosable(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_NOT_CLOSABLE, emptySet())?.toSet() ?: emptySet()

    fun markNotClosable(context: Context, packageName: String) {
        prefs(context).edit().putStringSet(KEY_NOT_CLOSABLE, notClosable(context) + packageName).apply()
    }

    fun clearNotClosable(context: Context) {
        prefs(context).edit().remove(KEY_NOT_CLOSABLE).apply()
    }

    fun isProtected(context: Context, info: ApplicationInfo): Boolean =
        BackgroundAppsStore.isNeverClose(context, info.packageName) ||
            info.packageName in criticalPackages ||
            info.flags and ApplicationInfo.FLAG_PERSISTENT != 0

    fun isHardExcluded(context: Context, packageName: String, visibleName: String = ""): Boolean =
        packageName.equals(context.packageName, ignoreCase = true) ||
            packageName.contains("smartedgesidebar", ignoreCase = true) ||
            visibleName.trim().equals("smartedgesidebar", ignoreCase = true)

    fun customLists(context: Context): Map<String, Set<String>> {
        val p = prefs(context)
        val names = p.getStringSet(KEY_LIST_NAMES, emptySet())?.toList().orEmpty().sorted()
        return names.associateWith { name ->
            p.getString(KEY_LIST_PREFIX + Uri.encode(name), "")
                .orEmpty().split('\n').filter { it.isNotBlank() }.toSet()
        }
    }

    fun saveCustomList(context: Context, name: String, packages: Set<String>) {
        val cleanName = name.trim().take(48)
        if (cleanName.isBlank() || packages.isEmpty()) return
        val p = prefs(context)
        val names = p.getStringSet(KEY_LIST_NAMES, emptySet())?.toMutableSet() ?: mutableSetOf()
        names.add(cleanName)
        p.edit()
            .putStringSet(KEY_LIST_NAMES, names.toSet())
            .putString(KEY_LIST_PREFIX + Uri.encode(cleanName), packages.filter { it.isNotBlank() }.distinct().joinToString("\n"))
            .apply()
    }

    fun deleteCustomList(context: Context, name: String) {
        val p = prefs(context)
        val names = p.getStringSet(KEY_LIST_NAMES, emptySet())?.toMutableSet() ?: return
        names.remove(name)
        p.edit().putStringSet(KEY_LIST_NAMES, names.toSet())
            .remove(KEY_LIST_PREFIX + Uri.encode(name)).apply()
    }
}
