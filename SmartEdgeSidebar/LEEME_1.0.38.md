# Smart Edge Sidebar 1.0.38

Esta versión corrige la captura y edición de Lápiz sin cambiar la gestión de batería, el indicador de porcentaje o días restantes ni las funciones no relacionadas.

## Cambios de Lápiz

Se añadió `android:canTakeScreenshot="true"` a la configuración XML del servicio de Accesibilidad. Antes de llamar a `takeScreenshot()`, la app ahora comprueba que el servicio esté conectado y que `serviceInfo.capabilities` contenga `CAPABILITY_CAN_TAKE_SCREENSHOT`. Si la capacidad aún no está activa, o Android lanza `SecurityException`, se informa al usuario y se usa el consentimiento de captura del sistema como respaldo; el error no cierra la aplicación.

En Android 13, después de instalar esta actualización, puede ser necesario ir a **Ajustes → Accesibilidad → Smart Edge**, desactivar el servicio y volver a activarlo. Esto permite que Android vuelva a cargar los metadatos y la capacidad nueva. La autorización de MediaProjection continúa siendo una decisión del sistema y no se puede conceder automáticamente.

El lienzo distingue los trazos completados del trazo actual y procesa el contacto desde el inicio hasta que se levanta el dedo. Un contador Compose observable se actualiza durante cada movimiento para invalidar y redibujar inmediatamente el lienzo. Deshacer elimina primero el trazo activo, si existe, y luego permite deshacer los trazos finalizados.

La cápsula contiene exactamente cinco elementos, de arriba hacia abajo: asa de tres puntos, guardar, deshacer, ajustes y X. X descarta sin guardar y cierra el editor; también se apaga el estado persistido del interruptor Lápiz. El botón Atrás conserva la confirmación para descartar.

## Verificación y entrega

- `./gradlew assembleDebug testDebugUnitTest`: compilación y pruebas unitarias completadas correctamente.
- El APK se verificó con `apksigner`; metadatos `versionName=1.0.38`, `versionCode=39`, `minSdk=26` y `targetSdk=35`.
- El certificado de firma debug coincide con el APK debug 1.0.37 entregado previamente, por lo que debería poder instalarse como actualización sobre esa versión sin desinstalarla.
- No se ejecutó una prueba en un Samsung SM-A226BR ni en emulador; la verificación del flujo de permisos en el dispositivo sigue pendiente.
