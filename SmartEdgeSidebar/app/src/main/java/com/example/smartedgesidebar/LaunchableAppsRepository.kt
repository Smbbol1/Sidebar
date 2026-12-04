package com.example.smartedgesidebar

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

internal data class LaunchableApp(
    val packageName: String,
    val label: String,
    val icon: Drawable
)

/** Loads launcher labels and icons away from the main thread and shares the result with the overlay. */
internal object LaunchableAppsRepository {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "SmartEdge-app-catalog").apply { isDaemon = true }
    }

    @Volatile
    private var cachedApps: List<LaunchableApp>? = null

    fun preload(context: Context) {
        if (cachedApps != null) return
        executor.execute {
            if (cachedApps == null) {
                cachedApps = query(context.applicationContext)
            }
        }
    }

    fun get(context: Context): List<LaunchableApp> {
        cachedApps?.let { return it }
        // Cold-start fallback only. Normal activity and boot paths start preload in Application.onCreate.
        return synchronized(this) {
            cachedApps ?: query(context.applicationContext).also { cachedApps = it }
        }
    }

    /** Performs a fresh package-manager query only when an explicit UI refresh button calls this method. */
    fun refresh(context: Context, onRefreshed: (List<LaunchableApp>) -> Unit) {
        val applicationContext = context.applicationContext
        executor.execute {
            val refreshed = query(applicationContext)
            cachedApps = refreshed
            Handler(Looper.getMainLooper()).post { onRefreshed(refreshed) }
        }
    }

    private fun query(context: Context): List<LaunchableApp> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(launcherIntent, 0)
        }
        return resolved.distinctBy { it.activityInfo.packageName }
            .map { info ->
                LaunchableApp(
                    packageName = info.activityInfo.packageName,
                    label = info.loadLabel(context.packageManager).toString(),
                    icon = info.loadIcon(context.packageManager)
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}
