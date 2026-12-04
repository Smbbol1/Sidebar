# Smart Edge Sidebar: servicio y reactivación al encender la pantalla

## Límite importante de Android

No es posible garantizar que Android reactive la superposición exactamente cinco minutos después de apagar la pantalla ni que una app reinicie el servicio en todos los casos. `ACTION_SCREEN_ON` debe tratarse como un broadcast dinámico, no como un receptor estático fiable en el manifiesto. Android 8+ limita muchos broadcasts implícitos registrados en el manifiesto; además, Android 14 puede diferir `ACTION_SCREEN_ON` mientras el proceso está en estado cacheado. [1]

Tampoco es seguro llamar a `startForegroundService()` desde ese evento para resucitar un servicio detenido. Desde Android 12, iniciar un foreground service desde segundo plano está restringido salvo excepciones definidas; `ACTION_SCREEN_ON` no aparece entre ellas. Puede producir `ForegroundServiceStartNotAllowedException`. [2]

La solución práctica es mantener el `SidebarService` foreground ya existente, usar `START_STICKY` como mejor esfuerzo y registrar `ACTION_SCREEN_ON` dinámicamente mientras el servicio vive. El callback solo verifica/repara la vista flotante; no vuelve a iniciar el servicio ni crea una segunda ventana. Si el usuario fuerza la detención desde Ajustes, Android no ejecutará el servicio ni el receptor hasta que vuelva a abrir la aplicación.

## 1. Receptor dinámico

Crea `ScreenOnReceiver.kt`. No lo declares en el manifiesto: se instancia con un callback y se registra desde el servicio.

```kotlin
package com.example.smartedgesidebar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ScreenOnReceiver(
    private val onScreenOn: () -> Unit
) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_SCREEN_ON) {
            onScreenOn()
        }
    }
}
```

## 2. Integración con el `SidebarService` que ya dibuja el botón

La aplicación ya tiene `SidebarService`, su notificación persistente, `START_STICKY` y `addFloatingHandle()`. Conserva esa lógica; no agregues un segundo servicio paralelo. Añade estos imports y propiedad a la clase existente:

```kotlin
import android.content.IntentFilter
import androidx.core.content.ContextCompat

private var screenOnReceiver: ScreenOnReceiver? = null
```

En `onCreate()`, después de configurar el canal de notificación, registra el receptor:

```kotlin
private fun registerScreenOnReceiver() {
    if (screenOnReceiver != null) return

    val receiver = ScreenOnReceiver {
        ensureFloatingHandle()
    }
    ContextCompat.registerReceiver(
        this,
        receiver,
        IntentFilter(Intent.ACTION_SCREEN_ON),
        ContextCompat.RECEIVER_NOT_EXPORTED
    )
    screenOnReceiver = receiver
}

private fun ensureFloatingHandle() {
    if (!android.provider.Settings.canDrawOverlays(this)) return

    if (handleView == null) {
        addFloatingHandle()
    } else {
        updateHandleLayout()
    }
}
```

Integra la llamada en el `onCreate()` existente:

```kotlin
override fun onCreate() {
    super.onCreate()
    // Conserva aquí la inicialización actual de WindowManager,
    // preferencias, Lifecycle/SavedState y el canal de notificación.
    registerScreenOnReceiver()
}
```

El `onStartCommand()` debe continuar mostrando la notificación antes de operar y devolver `START_STICKY` cuando el inicio tuvo éxito. En este proyecto ya existe el equivalente; el flujo esencial es:

```kotlin
override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    super.onStartCommand(intent, flags, startId)

    if (intent?.action == ACTION_STOP) {
        stopSelf()
        return START_NOT_STICKY
    }

    try {
        startAsForegroundService() // Debe publicar la notificación enseguida.
        ensureFloatingHandle()    // Solo agrega el asa si aún no existe.
    } catch (error: RuntimeException) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelfResult(startId)
        return START_NOT_STICKY
    }
    return START_STICKY
}
```

En `onDestroy()`, desregistra el receptor antes de limpiar las vistas:

```kotlin
screenOnReceiver?.let { receiver ->
    try {
        unregisterReceiver(receiver)
    } catch (_: IllegalArgumentException) {
        // Ya estaba desregistrado.
    }
}
screenOnReceiver = null
removePanel()
removeHandle()
super.onDestroy()
```

No se adquiere ningún `PARTIAL_WAKE_LOCK`. Tampoco añadas `FLAG_KEEP_SCREEN_ON`: el asa es una superposición pasiva y no debe impedir que la pantalla se apague. El receptor solo funciona mientras exista el proceso/contexto que lo registró; si Android elimina el servicio, `START_STICKY` es una petición de reinicio, no una garantía de plazo.

## 3. Manifest

Para el proyecto actual, cuyo `targetSdk` es 35, la declaración es:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />

    <application ...>
        <service
            android:name=".SidebarService"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="Panel lateral de acceso rápido a aplicaciones mediante un botón flotante solicitado por el usuario" />
        </service>
    </application>
</manifest>
```

**No añadas** un `<receiver>` manifest-declarado para `ACTION_SCREEN_ON`. `specialUse` y `FOREGROUND_SERVICE_SPECIAL_USE` son los requisitos para un servicio de uso especial en Android 14/API 34+; el proyecto ya selecciona `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` solo desde API 34 y pasa tipo `0` en Android 13. No existe un tipo FGS llamado `specialUse` en Android 13 que haya que pasar allí. Android 14+ exige tipo y permiso adecuados para cada foreground service. [4]

## 4. Solicitud de notificaciones en `MainActivity`

La app ya declara `POST_NOTIFICATIONS` y tiene una solicitud en su `MainActivity`. Un ejemplo independiente para el botón de activación es:

Imports necesarios si todavía no están en `MainActivity.kt`:

```kotlin
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
```

```kotlin
private val notificationPermissionRequest =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            startSidebarService()
        } else {
            // Decisión de producto: se puede exigir para conservar visible
            // la notificación persistente y su acción Detener.
            Toast.makeText(
                this,
                "Permite las notificaciones para ver y detener Smart Edge desde la notificación.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

private fun requestPermissionAndStart() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        startSidebarService()
    }
}

private fun startSidebarService() {
    // Llama aquí solo después de que se haya concedido también el permiso
    // de superposición SYSTEM_ALERT_WINDOW.
    ContextCompat.startForegroundService(
        this,
        Intent(this, SidebarService::class.java)
    )
}
```

Matiz: en Android 13, `POST_NOTIFICATIONS` **no es requisito para crear/iniciar** un foreground service. El servicio debe publicar una notificación igualmente. Si el usuario niega el permiso, la notificación FGS no aparece en el panel normal de notificaciones, aunque el aviso sigue disponible en el administrador de tareas de Android. Por eso, la app puede optar por esperar el permiso para que el usuario tenga a la vista el aviso persistente, pero no debe afirmar que Android matará el servicio por la sola denegación. [3]

## 5. Comprobar y solicitar la exclusión de optimización de batería

La comprobación funciona desde `MainActivity`:

```kotlin
private fun isIgnoringBatteryOptimizations(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val powerManager = getSystemService(POWER_SERVICE) as PowerManager
    return powerManager.isIgnoringBatteryOptimizations(packageName)
}
```

Para ofrecer una acción explícita dentro de Ajustes —no al abrir la app— el intent de solicitud directa es:

```kotlin
private fun requestBatteryExemption() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return

    if (isIgnoringBatteryOptimizations()) {
        Toast.makeText(this, "Smart Edge ya está excluida de la optimización de batería.", Toast.LENGTH_SHORT).show()
        return
    }

    try {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Alternativa: abre la pantalla general para que el usuario la gestione.
        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}
```

Imports de ese bloque:

```kotlin
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
```

La solicitud directa necesita `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` en el manifiesto. No la dispares automáticamente. Android recomienda la exención directa solo para casos de uso aceptables; la política de Google Play la restringe si la función principal de la app no resulta afectada. Si no corresponde solicitar la exención directa, ofrece `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` para que el usuario gestione la lista general manualmente. La exención puede reducir restricciones de Doze, pero tampoco garantiza que el fabricante mantenga siempre el servicio. [5]

## Si el servicio sigue deteniéndose

Comprueba primero que la notificación **Smart Edge está activo** siga visible y que Android permita las notificaciones de la app. En Ajustes del teléfono, selecciona Smart Edge como **Sin restricciones** o **No optimizar** si esa opción está disponible. Algunos fabricantes añaden controles de inicio automático o suspensión de apps; revisa también esos ajustes y permite Smart Edge allí si el dispositivo los ofrece.

Si Android muestra que la app se detuvo, abre Smart Edge manualmente y vuelve a activar el servicio. Una app forzada a detenerse desde Ajustes no puede autoarrancarse con `ACTION_SCREEN_ON`. No añadas un WakeLock para intentar resolverlo: mantendría CPU activa y aumentaría consumo sin hacer legal un inicio FGS bloqueado.

## Referencias oficiales

[1]: https://developer.android.com/develop/background-work/background-tasks/broadcasts "Broadcasts overview y restricciones de receptores"
[2]: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start "Restrictions on starting a foreground service from the background"
[3]: https://developer.android.com/develop/ui/views/notifications/notification-permission "Notification runtime permission"
[4]: https://developer.android.com/develop/background-work/services/fgs/service-types "Foreground service types"
[5]: https://developer.android.com/training/monitoring-device-state/doze-standby "Optimize for Doze and App Standby"
