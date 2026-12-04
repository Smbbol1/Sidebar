# Smart Edge Sidebar 1.0.35

## Módulo nuevo: Auditoría de Apps

Se añadió **Auditoría de Apps** al final de Herramientas. El escaneo se ejecuta al abrir la pantalla o cuando el usuario solicita volver a analizar; no instala trabajos periódicos ni añade un servicio en segundo plano.

- Inventario de apps de usuario por defecto y opción para incluir apps del sistema.
- Detección local de accesibilidad activa, superposición, SMS, listeners de notificaciones, administradores de dispositivo, instalación de APKs y permisos de cámara, micrófono, almacenamiento, registro de llamadas y ubicación en segundo plano.
- Etiqueta de origen de instalación: Google Play, tienda oficial conocida, fuente externa u origen no identificado.
- Clasificación ordenada en riesgo alto, medio, moderado y bajo, más filtros para apps confiables. La app Smart Edge se excluye siempre del escaneo.
- Lista persistente de confianza guardada en SharedPreferences independiente.
- Matriz desplazable horizontalmente y accesos «Revisar» que abren Ajustes relevantes; el usuario debe revisar y confirmar allí cada cambio.
- «Desinstalar…» abre una solicitud individual al instalador del sistema y requiere la confirmación Android.

## Salvaguarda de acciones

No se añadieron clicks automatizados en Ajustes, desactivación automática de administradores, revocación en cadena ni aceptación automática del diálogo de desinstalación. Esas operaciones pueden bloquear apps bancarias/autenticadores o eliminar aplicaciones sin una confirmación humana real. La pantalla explica esta limitación y abre las pantallas oficiales para que el usuario realice cada cambio. La clasificación es una heurística local; no es un antivirus ni determina que una app sea maliciosa.

## Preservación del lanzador

Se mantuvo `applicationId = com.example.smartedgesidebar`, target SDK 35 y la arquitectura, servicios y preferencias existentes. El cambio de versión es `versionCode 36` / `versionName 1.0.35`. No se modificó la gestión de batería, autoinicio, foreground service, optimización en segundo plano ni los flujos existentes de caché/cierre.

El escaneo usa los permisos de visibilidad de paquetes ya declarados; no se añadió un nuevo servicio de fondo. QUERY_ALL_PACKAGES y REQUEST_DELETE_PACKAGES se conservan.

## Verificación

Comandos ejecutados:

```bash
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

La compilación y las tareas de verificación deben finalizar correctamente. El APK es de tipo debug; el código fuente se entrega sin cachés ni artefactos de compilación.
