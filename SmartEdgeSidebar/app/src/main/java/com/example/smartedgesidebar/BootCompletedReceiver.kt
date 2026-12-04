package com.example.smartedgesidebar

import android.Manifest
import android.content.BroadcastReceiver
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.os.Build
import androidx.core.content.ContextCompat

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        val prefs = context.getSharedPreferences("smart_edge_preferences", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("auto_start_on_boot", false)) return
        if (!Settings.canDrawOverlays(context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val serviceIntent = Intent(context, SidebarService::class.java)
            .setAction(SidebarService.ACTION_START)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        } catch (error: RuntimeException) {
            CrashDiagnostics.record(context, "Inicio automático después del arranque", error)
        }
    }
}
