# Smart Edge Sidebar 1.0.37

## Cambios incluidos

- Se agregó **Lápiz** al menú desplegable superior, con icono y switch en el estilo oscuro actual.
- Al activarlo, el panel se cierra y se captura la pantalla para abrir un lienzo de dibujo a pantalla completa.
- En Android 11 o posterior, si el servicio de Accesibilidad de Smart Edge ya está habilitado, se intenta la captura puntual mediante ese servicio para evitar un aviso de proyección en cada uso. Si el servicio no está disponible o Android rechaza la captura, se utiliza la autorización de MediaProjection del sistema.
- Se añadió una cápsula vertical flotante, movible desde el asa de tres puntos, con guardar, deshacer y ajustes.
- El editor permite elegir colores, ajustar el grosor (1–24 dp) con muestra previa y seleccionar una carpeta persistente con el selector de directorios de Android.
- El guardado predeterminado usa `Pictures/CapturasLapiz`. En Android 10 o posterior se usa almacenamiento con ámbito; en Android 9 o anterior se solicita permiso de escritura solo al guardar.
- Atrás solicita confirmación para descartar. Al guardar o descartar, el editor se cierra y el switch Lápiz queda apagado.
- El servicio foreground de MediaProjection es de una sola captura y se detiene al terminarla; no queda un servicio de captura ejecutándose mientras se dibuja ni después de salir.
- Se preservaron los servicios y ajustes existentes de batería; el código de Lápiz no adquiere WakeLock.

## Limitación impuesta por Android

Android no permite conceder el permiso de captura de pantalla durante la instalación ni conservar una autorización de MediaProjection para capturas futuras. El consentimiento de MediaProjection lo controla el sistema y debe mostrarse en las sesiones en que se usa esa vía. La alternativa implementada en Android 11+ utiliza el permiso de Accesibilidad que el usuario ya haya otorgado a Smart Edge; si ese servicio no está habilitado, se recurre al aviso del sistema. No se solicita ni se puede otorgar silenciosamente ninguno de esos permisos.

El permiso de almacenamiento tampoco se necesita en Android 10+ para guardar en la galería o mediante el directorio SAF elegido. En Android 9 o anterior, el permiso se solicita en el momento de guardar, cuando hace falta.

Algunas aplicaciones y ventanas marcadas como seguras por su desarrollador pueden aparecer en negro en una captura; Android bloquea ese contenido y Smart Edge no puede eludirlo.

## Verificación de esta entrega

- `./gradlew assembleDebug`: compilación completada correctamente.
- `./gradlew testDebugUnitTest`: pruebas unitarias existentes completadas correctamente.
- Se verificó el APK con `apksigner` y se comprobó que declara `versionName=1.0.37`, `versionCode=38`, `minSdk=26` y `targetSdk=35`.
- No se ejecutó una prueba en un dispositivo físico o emulador en esta entrega.

## Instalación y firma

Se entrega una compilación **debug firmada**, instalable en Android compatible. El entorno de compilación restaurado generó una clave debug distinta de la que firmó el APK 1.0.36. Por ello, Android no permitirá instalarla encima de aquella instalación como actualización: habría que desinstalar la anterior antes, lo cual elimina sus datos locales. Para una actualización conservando los datos se necesita firmar con el mismo keystore privado de release/debug usado en la instalación previa; ese keystore no está disponible en el proyecto restaurado.

El código fuente adjunto contiene el wrapper Gradle y omite `local.properties`, cachés y salidas de compilación. Para compilarlo se requiere Android SDK 35.
