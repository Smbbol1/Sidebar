# Smart Edge Sidebar 1.0.33

## Cambios implementados

1. **Cierre secuencial desatendido:** al pulsar «CERRAR APLICACIONES», el cierre empieza directamente, sin un diálogo adicional de confirmación dentro de Smart Edge. El servicio abre los detalles de cada app, intenta tocar «Forzar detención» y confirma el diálogo del sistema por texto reconocido o `android:id/button1`. Usa pausas breves y pasa a la siguiente aplicación al completarse o agotarse el límite de 2 segundos.
2. **Servicio de accesibilidad único:** atajos del sistema, limpieza de caché y cierre de apps usan `SmartEdgeAccessibilityService`, visible como «Smart Edge». La recepción de eventos de ventana se activa solo mientras se ejecuta una automatización y se desactiva al finalizar o cancelar. En reposo puede ejecutar atajos globales, sin mantener colas, temporizadores ni lecturas periódicas.
3. **Cierre rápido de iniciadas:** dentro de la tarjeta de RAM aparece «Cerrar iniciadas · N». Usa los paquetes con actividad de uso detectada en las últimas 24 horas y excluye aplicaciones protegidas, excepciones y apps no cerrables conocidas; inicia inmediatamente el mismo flujo y overlay.
4. **Exclusión fija:** la propia aplicación y paquetes cuyo nombre contiene `smartedgesidebar`, además de apps cuyo nombre visible es exactamente `smartedgesidebar`, se excluyen del catálogo de cierre, cierre rápido, limpieza y filtro final de seguridad del servicio.
5. **Overlay de progreso:** reemplaza la píldora por una vista opaca a pantalla completa con lista desplazable, iconos, estados pendiente/en curso/completada/omitida o ya detenida, auto-scroll a la aplicación actual y botón «CANCELAR».
6. **Búsqueda de excepciones:** filtra al instante por nombre visible o paquete, sin diferenciar mayúsculas ni tildes; los cambios de casillas se guardan inmediatamente.

## Primera activación tras instalar esta versión

La identidad del servicio cambió al consolidar las dos entradas anteriores. En Android, abre **Ajustes > Accesibilidad > Aplicaciones instaladas**, habilita **Smart Edge** y confirma el aviso de Android. No hace falta habilitar entradas antiguas de Smart Edge; ya no se declaran en el APK. Sin esta activación, Android no permite ejecutar los atajos ni automatizar el cierre. Para Usage Access, el permiso es opcional para estadísticas y para el cierre rápido de apps iniciadas.

## Compatibilidad y seguridad

Los textos e identificadores del panel de información y del diálogo de confirmación varían entre Android y fabricantes. El servicio actúa solo en la cola iniciada expresamente, no borra datos, usa la etiqueta del botón del sistema o el botón positivo de diálogo (`button1`) y omite la aplicación si no reconoce el control a tiempo. La ejecución se puede cancelar desde el overlay. Se recomienda probar primero con una lista pequeña; no se puede garantizar un flujo idéntico en todas las interfaces OEM.

El servicio declara recepción de `TYPE_WINDOW_STATE_CHANGED` y `TYPE_WINDOW_CONTENT_CHANGED` sin limitar nombres de paquete; al quedar inactivo cambia dinámicamente a cero tipos de evento. No se añadieron WakeLocks, WorkManager, tareas persistentes ni cambios a la gestión de batería, al foreground service del botón flotante o al autoinicio.

## Validación

Compilación, Android lint y pruebas unitarias:

```bash
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

El archivo APK entregado es una compilación debug. Para compilar desde el ZIP se requiere el Android SDK 35 y configurar `ANDROID_HOME`.
