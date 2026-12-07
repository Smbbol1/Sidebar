package com.example.smartedgesidebar

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

internal data class LaunchableApp(
    val packageName: String,
    val label: String,
    val icon: Drawable,
    val imageBitmap: ImageBitmap
)

internal object LaunchableAppsRepository {
    private const val CACHED_ICON_PX = 96

    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "SmartEdge-app-catalog").apply { isDaemon = true }
    }

    @Volatile
    private var cachedApps: List<LaunchableApp>? = null

    fun preload(context: Context) {
        if (cachedApps != null) return
        val appContext = context.applicationContext
        Handler(Looper.getMainLooper()).postDelayed({
            if (cachedApps == null) {
                executor.execute {
                    if (cachedApps == null) cachedApps = query(appContext)
                }
            }
        }, 1_200L)
    }

    fun get(context: Context): List<LaunchableApp> {
        cachedApps?.let { return it }
        return synchronized(this) {
            cachedApps ?: query(context.applicationContext).also { cachedApps = it }
        }
    }

    fun refresh(context: Context, onRefreshed: (List<LaunchableApp>) -> Unit) {
        val applicationContext = context.applicationContext
        executor.execute {
            val refreshed = query(applicationContext)
            cachedApps = refreshed
            Handler(Looper.getMainLooper()).post { onRefreshed(refreshed) }
        }
    }

    private fun Drawable.toRasterImageBitmap(sizePx: Int): ImageBitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        setBounds(0, 0, sizePx, sizePx)
        draw(canvas)
        return bmp.asImageBitmap()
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
                val drawable = info.loadIcon(context.packageManager)
                LaunchableApp(
                    packageName = info.activityInfo.packageName,
                    label = info.loadLabel(context.packageManager).toString(),
                    icon = drawable,
                    imageBitmap = drawable.toRasterImageBitmap(CACHED_ICON_PX)
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}
