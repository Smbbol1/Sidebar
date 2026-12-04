# Smart Edge Sidebar 1.0.36

## Aplicaciones en segundo plano

- Acceso en el menú de Herramientas y en las opciones rápidas del rayo.
- Reúne el uso de aplicaciones de usuario de los últimos 30 minutos mediante UsageStats. Si falta Acceso a datos de uso, muestra una explicación y el acceso a Ajustes.
- Muestra RAM libre/usada con `ActivityManager.MemoryInfo`, orden por último uso y una etiqueta heurística para apps con permisos de ubicación o nombres de navegadores/mapas. La etiqueta no mide consumo real de batería.
- Incluye selector, cierre individual y por lote mediante el servicio de accesibilidad existente, una confirmación de la app antes de iniciar un lote y progreso del servicio. Android/OEM pueden limitar qué procesos se detienen o hacer que se reinicien.
- Excluye siempre Smart Edge, Google Play Services, System UI, teclado predeterminado, apps persistentes y las protecciones/excepciones ya existentes. WhatsApp se añade a la lista de protegidas solo la primera vez que se inicializa esta función.
- Permite abrir los detalles Android de batería por app, administrar las apps protegidas y guardar la opción «Apagar pantalla al terminar». Si se activa, el bloqueo de pantalla se ejecuta dos segundos después de finalizar correctamente una cola de cierre; requiere el servicio de accesibilidad habilitado.
- Tras volver de la cola muestra número de apps detenidas y variación observada de RAM disponible. El delta es orientativo y puede cambiar por otros procesos Android; no se afirma como RAM recuperada garantizada.

## Modo Banco

El acceso **Modo Banco: Optimización y Blindaje Total** abre un flujo guiado. Cierra apps recientes elegibles solamente después de confirmar; al volver, permite abrir la auditoría. No revoca automáticamente accesibilidad/superposición de otras apps ni borra caché como parte de un proceso silencioso. La revisión de permisos se realiza en Ajustes del sistema; la limpieza de caché continúa disponible en su herramienta existente. Esto evita desactivar silenciosamente apps bancarias, autenticadores u otras funciones del teléfono.

## Mostrar presiones global

La opción escribe `Settings.System.show_touches` para que Android marque toques sobre otras apps. Requiere `WRITE_SETTINGS`; si no está autorizado, abre la pantalla especial «Modificar ajustes del sistema». Si la ROM bloquea el cambio, la app informa que no pudo aplicarlo.

## Toolbar y preservación

Los cinco iconos superiores y sus celdas usan dimensiones proporcionales al ancho configurado y distribución uniforme. Se conservan package ID, target SDK, servicios existentes, ajuste de batería y autoinicio; el nuevo gestor añade preferencias independientes.

## Firma y compilación

- Versión: `versionCode 37`, `versionName 1.0.36`, `applicationId com.example.smartedgesidebar`.
- El proyecto no contiene `signingConfigs` release ni un keystore release. El APK de esta entrega se compila como debug y se firma con la clave debug local. No puedo afirmar que sea instalable como actualización de un APK release firmado con otra clave.
- Compilación directa ejecutada: `./gradlew :app:assembleDebug`. No se ejecutaron emuladores ni tests.
