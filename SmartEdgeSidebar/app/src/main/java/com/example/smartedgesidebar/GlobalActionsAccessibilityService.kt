package com.example.smartedgesidebar

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Servicio opcional que solo ejecuta acciones globales iniciadas expresamente
 * por el usuario. No inspecciona ventanas ni procesa eventos de otras apps.
 */
class GlobalActionsAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No se solicitan ni procesan eventos de accesibilidad.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var activeService: GlobalActionsAccessibilityService? = null

        fun perform(context: android.content.Context, action: String): Boolean {
            val globalAction = when (action) {
                SidebarPreferences.ACTION_SCREENSHOT -> {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                        Toast.makeText(context, "La captura por accesibilidad requiere Android 9 o posterior.", Toast.LENGTH_LONG).show()
                        return false
                    }
                    AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
                }
                SidebarPreferences.ACTION_NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                SidebarPreferences.ACTION_QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                SidebarPreferences.ACTION_HOME -> AccessibilityService.GLOBAL_ACTION_HOME
                SidebarPreferences.ACTION_RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
                SidebarPreferences.ACTION_LOCK_SCREEN -> {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                        Toast.makeText(context, "Apagar pantalla mediante Accesibilidad requiere Android 9 o posterior.", Toast.LENGTH_LONG).show()
                        return false
                    }
                    AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
                }
                else -> return false
            }

            val service = activeService
            if (service == null) {
                openAccessibilitySettings(context)
                return false
            }

            val completed = try {
                service.performGlobalAction(globalAction)
            } catch (error: RuntimeException) {
                CrashDiagnostics.record(context, "Acción global $action", error)
                false
            }
            if (!completed) {
                Toast.makeText(context, "Android no pudo ejecutar esta acción del sistema.", Toast.LENGTH_SHORT).show()
            }
            return completed
        }

        fun isEnabled(context: Context): Boolean {
            val accessibilityEnabled = runCatching {
                Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
            }.getOrDefault(false)
            if (!accessibilityEnabled) return false

            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val expected = ComponentName(context, GlobalActionsAccessibilityService::class.java)
            return enabledServices.split(':').any { flattened ->
                ComponentName.unflattenFromString(flattened)?.let { it == expected } == true
            }
        }

        fun openAccessibilitySettings(context: Context) {
            Toast.makeText(context, "Activa Smart Edge en los ajustes de Accesibilidad para usar este atajo.", Toast.LENGTH_LONG).show()
            try {
                context.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (error: Exception) {
                CrashDiagnostics.record(context, "Abrir ajustes de Accesibilidad", error)
            }
        }
    }
}
