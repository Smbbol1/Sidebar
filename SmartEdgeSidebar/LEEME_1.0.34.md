# Smart Edge Sidebar 1.0.34

## Cambios de esta versión

1. **Automatización rápida del flujo de cierre:** la automatización de accesibilidad procesa una cola de apps de una en una, despacha de inmediato el siguiente elemento al detectar el resultado y usa un límite de seguridad de 550 ms para avanzar si la interfaz del fabricante no presenta el control esperado. Ya no se añaden pausas deliberadas entre apps ni una confirmación extra de Smart Edge. Se mantiene el botón de cancelación. La interfaz de Android puede variar y el servicio omite controles que no consigue reconocer.
2. **Acciones rápidas junto a las estadísticas de RAM:** la tarjeta ahora tiene botones contiguos «Cerrar» y «Caché», con el número de apps recientes elegibles. Ambos usan apps detectadas en las últimas 24 horas y excluyen la app Smart Edge, aplicaciones protegidas y excepciones. Para estimar apps recientes debe concederse opcionalmente Acceso a datos de uso. La limpieza/cierre requiere tener habilitado el servicio Smart Edge en Accesibilidad.
3. **Ancho del panel:** Ajustes incluye un deslizador persistente de 160 a 360 dp, ubicado tras columnas. El panel aplica el ancho al instante; la cuadrícula reduce el tamaño de iconos y etiquetas al tamaño real de sus celdas, y los botones superiores se comprimen si el panel es estrecho.
4. **Indicador «Mostrar presiones»:** el menú que reemplaza la X permite activar un círculo visible mientras se toca y arrastra **dentro del panel Smart Edge**. Android no permite que una app ordinaria intercepte pasivamente los toques de otras aplicaciones mediante una superposición no táctil; por eso este APK no afirma mostrar toques a nivel global ni solicita ese acceso.
5. **Caché y desinstalación de apps de usuario:** el menú Herramientas incluye Desinstalar y permite buscar/seleccionar aplicaciones de usuario, ver su tamaño aproximado y escoger CACHÉ o DESINSTALAR. La caché seleccionada usa el servicio secuencial bajo demanda y regresa a la lista al terminar. **Android muestra su confirmación del sistema por cada desinstalación.** Si el usuario cancela una, se detiene la cola. El botón no se salta la confirmación ni borra datos de usuario.
6. **Aplicaciones ocultas:** escanea paquetes de usuario que no presentan actividad de lanzador habilitada y permite abrir la ficha de información del sistema. No todos los paquetes sin icono son maliciosos; algunos son componentes auxiliares.
7. **Apps sospechosas:** informe heurístico de apps de usuario con controles sensibles activos (por ejemplo, Accesibilidad, superposición, administración del dispositivo, instalación de APKs) o permisos sensibles concedidos (cámara, micrófono, SMS, contactos, ubicación en segundo plano). «Riesgo Alto» indica combinación de capacidades de control y acceso sensible; no equivale a una detección antivirus ni confirma malware. La pantalla permite revisar la ficha del sistema y desinstalar mediante la confirmación Android.

## Activación y uso

- Abre Herramientas (llave inglesa) para Caché, Cerrar aplicaciones, Desinstalar, Aplicaciones ocultas o Apps sospechosas.
- Para ver el contador de aplicaciones recientes concede Usage Access desde el propio aviso «Permitir» en la pantalla de cierre.
- Para caché y cierre secuenciales habilita «Smart Edge» en **Ajustes > Accesibilidad > Aplicaciones instaladas**.
- Las operaciones destructivas de desinstalación siempre pasan por el instalador del sistema. No hay limpieza automatizada de datos personales, modo root, ADB ni bypass de las protecciones Android.

## Compatibilidad y límites

La interfaz de Accesibilidad de Ajustes cambia entre Android y fabricantes, por lo que ni la limpieza de caché ni Forzar detención pueden garantizar el mismo resultado en todos los teléfonos. Si el botón o diálogo no se identifica dentro del límite, la app pasa a la siguiente o termina el lote, según el estado del servicio. No se añadieron WakeLocks, tareas persistentes ni cambios a optimización de batería, autoinicio o servicio en segundo plano del botón flotante.

## Validación

La compilación debug, Android lint y pruebas unitarias se validaron con:

```bash
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

Resultado: compilación correcta, **0 errores de lint** y pruebas unitarias ejecutadas correctamente; permanecen advertencias lint ya conocidas/no bloqueantes.

El APK es debug. Para compilar el código se requiere Android SDK 35 y configurar `ANDROID_HOME`.
