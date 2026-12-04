# Smart Edge Sidebar 1.0.32

## Cambios

- El menú de la llave inglesa ahora ofrece **Limpiar caché** (con sus tres grupos anteriores) y **Cerrar aplicaciones**.
- La nueva pantalla oscura muestra RAM usada/disponible, porcentaje circular, barras y recuento de apps usadas en las últimas 24 horas.
- La lista permite filtrar, buscar, seleccionar individualmente o marcar todas las visibles; tiene accesos a información de aplicación y a la gestión de excepciones.
- Se pueden guardar listas personalizadas. Los componentes esenciales y las apps en las que Android deshabilita **Forzar detención** quedan en **Aplicaciones no cerrables**.
- El cierre avanza app por app, confirma el cuadro del sistema, muestra progreso y permite cancelar.

## Uso

1. Instala el APK y abre el botón flotante de Smart Edge.
2. Entra en la llave inglesa y elige **Cerrar aplicaciones**.
3. El acceso a estadísticas de uso es opcional y solo se usa para el recuento de las últimas 24 horas; la medición de RAM y el cierre siguen disponibles si se omite.
4. Selecciona apps y pulsa **CERRAR APLICACIONES**. Si Android lo solicita, activa **Smart Edge: limpiador y cierre de apps** en Ajustes > Accesibilidad y vuelve atrás; la cola pendiente se inicia automáticamente.
5. La acción usa la pantalla de información de cada app y el botón del sistema **Forzar detención**. La disponibilidad y las etiquetas cambian entre fabricantes y versiones. Si el control está deshabilitado, se salta la app y se registra como no cerrable.

## Validación y compilación

La entrega se verificó con:

```bash
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

El SDK Android debe estar instalado y `ANDROID_HOME` configurado. El APK entregado es una compilación **debug**.
