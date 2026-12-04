package com.example.smartedgesidebar

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap

class SettingsActivity : ComponentActivity() {
    private var config by mutableStateOf(SidebarPreferences.Config())
    private var batteryExempt by mutableStateOf(false)
    private var touchGuideVisible by mutableStateOf(false)
    private var autoStartEnabled by mutableStateOf(false)
    private var waitingForBootOverlayPermission = false
    private var apps by mutableStateOf<List<LaunchableApp>>(emptyList())
    private var favoriteSearchVisible by mutableStateOf(false)
    private var favoriteSearchQuery by mutableStateOf("")
    private var refreshingApps by mutableStateOf(false)

    private val autoStartNotificationRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) continueEnableAutoStart()
            else Toast.makeText(this, "Concede notificaciones para habilitar el arranque automático de Smart Edge.", Toast.LENGTH_LONG).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = SidebarPreferences.load(this)
        apps = LaunchableAppsRepository.get(this)
        batteryExempt = isIgnoringBatteryOptimizations()
        autoStartEnabled = SidebarPreferences.load(this).autoStartOnBoot

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF197765),
                    background = Color(0xFF171719),
                    surface = Color(0xFF242427),
                    onPrimary = Color.White,
                    onBackground = Color(0xFFF4F4F5),
                    onSurface = Color(0xFFF4F4F5)
                )
                ) {
                Surface(Modifier.fillMaxSize(), color = Color(0xFF171719)) {
                    val filteredFavoriteApps = if (favoriteSearchQuery.isBlank()) apps else apps.filter {
                        it.label.contains(favoriteSearchQuery, ignoreCase = true) ||
                            it.packageName.contains(favoriteSearchQuery, ignoreCase = true)
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Ajustes", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                                    Text("Personaliza el panel y sus gestos", color = Color.LightGray)
                                }
                                OutlinedButton(onClick = { finish() }) { Text("Listo") }
                            }
                        }

                        item { SectionTitle("Panel de aplicaciones") }
                        item {
                            Text("Tamaño de iconos: ${config.iconSizeDp} dp", color = Color.White)
                            Slider(
                                value = config.iconSizeDp.toFloat(),
                                onValueChange = { saveIconSize(it.toInt()) },
                                valueRange = 36f..88f,
                                steps = 51
                            )
                            if (config.compactGrid) {
                                Text("En modo compacto el icono se limita a 44 dp.", color = Color(0xFFB7B7BD), fontSize = 12.sp)
                            }
                        }
                        item {
                            SettingSwitch(
                                title = "Iconos compactos",
                                subtitle = "Reduce el tamaño de iconos y etiquetas en Todas y Favoritos; la cuadrícula conserva tres columnas.",
                                checked = config.compactGrid,
                                onCheckedChange = {
                                    SidebarPreferences.setCompactGrid(this@SettingsActivity, it)
                                    refreshConfig()
                                }
                            )
                        }
                        item {
                            Text("Columnas de iconos: ${config.gridColumns}", color = Color.White)
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                (1..5).forEach { columns ->
                                    OutlinedButton(
                                        onClick = { saveGridColumns(columns) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp, vertical = 8.dp)
                                    ) {
                                        Text(if (config.gridColumns == columns) "$columns ✓" else "$columns")
                                    }
                                }
                            }
                            Text(
                                "De 1 a 5 columnas. El panel ajusta el ancho a los iconos y reduce su tamaño si el ancho de pantalla lo limita.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 12.sp
                            )
                        }
                        item {
                            Text("Ancho del panel: ${config.panelWidthDp} dp", color = Color.White)
                            Slider(
                                value = config.panelWidthDp.toFloat(),
                                onValueChange = { savePanelWidth(it.toInt()) },
                                valueRange = 160f..360f,
                                steps = 19
                            )
                            Text(
                                "El panel adapta el tamaño visual de iconos y etiquetas al espacio disponible.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 12.sp
                            )
                        }
                        item {
                            SettingSwitch(
                                title = "Ocultar etiquetas en Favoritos",
                                subtitle = "Solo afecta a la cuadrícula Favoritos.",
                                checked = config.hideFavoriteLabels,
                                onCheckedChange = { saveHideFavoriteLabels(it) }
                            )
                        }
                        item {
                            SettingSwitch(
                                title = "Ocultar etiquetas en Todas",
                                subtitle = "Solo afecta a la cuadrícula Todas.",
                                checked = config.hideAllLabels,
                                onCheckedChange = { saveHideAllLabels(it) }
                            )
                        }
                        item {
                            SettingSwitch(
                                title = "Mostrar solo favoritos",
                                subtitle = "El panel principal mostrará las apps marcadas abajo.",
                                checked = config.favoritesOnly,
                                onCheckedChange = {
                                    SidebarPreferences.setFavoritesOnly(this@SettingsActivity, it)
                                    refreshConfig()
                                }
                            )
                        }
                        item {
                            SettingSwitch(
                                title = "Habilitar vista completa",
                                subtitle = "Añade en el panel un acceso a todas las apps lanzables.",
                                checked = config.fullView,
                                onCheckedChange = {
                                    SidebarPreferences.setFullView(this@SettingsActivity, it)
                                    refreshConfig()
                                }
                            )
                        }

                        item { SectionTitle("Fondo del panel") }
                        item {
                            Text("Transparencia: ${config.panelBackgroundAlpha} / 255", color = Color.White)
                            Slider(
                                value = config.panelBackgroundAlpha.toFloat(),
                                onValueChange = { savePanelBackgroundAlpha(it.toInt()) },
                                valueRange = 0f..255f,
                                steps = 254
                            )
                            Text(
                                "0 = totalmente transparente · 255 = totalmente opaco. El cambio se aplica inmediatamente.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 12.sp
                            )
                        }
                        item {
                            Text("Color del fondo", color = Color.White)
                            Spacer(Modifier.height(8.dp))
                            val backgroundPalette = listOf(
                                0xFF101114L, 0xFF1B1B1DL, 0xFF263238L, 0xFF37474FL, 0xFF0D1B2AL, 0xFF102A43L,
                                0xFF0B3D3AL, 0xFF064E3BL, 0xFF1B4332L, 0xFF3D2C00L, 0xFF4E342EL, 0xFF3E2723L,
                                0xFF3C2A4DL, 0xFF311B4DL, 0xFF4A1C2AL, 0xFF4A2020L, 0xFF303F9FL, 0xFF263A5BL
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                backgroundPalette.chunked(6).forEach { colorRow ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                                    ) {
                                        colorRow.forEach { color ->
                                            val selected = config.panelBackgroundColor == color
                                            Surface(
                                                modifier = Modifier
                                                    .size(if (selected) 36.dp else 32.dp)
                                                    .clip(CircleShape)
                                                    .clickable { savePanelBackgroundColor(color) }
                                                    .then(if (selected) Modifier.border(2.dp, Color.White, CircleShape) else Modifier),
                                                color = Color(color.toInt()),
                                                tonalElevation = if (selected) 6.dp else 0.dp
                                            ) {}
                                        }
                                    }
                                }
                            }
                            Text(
                                "La paleta mantiene tonos oscuros para conservar la legibilidad del texto e iconos claros.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 12.sp
                            )
                        }

                        item { SectionTitle("Botón flotante") }
                        item {
                            Text("Ancho visible: ${config.handleVisibleWidthDp} dp", color = Color.White)
                            Slider(
                                value = config.handleVisibleWidthDp.toFloat(),
                                onValueChange = { saveVisibleWidth(it.toInt()) },
                                valueRange = 1f..72f,
                                steps = 70
                            )
                        }
                        item {
                            Text("Ancho táctil invisible: ${config.handleHitWidthDp} dp", color = Color.White)
                            Slider(
                                value = config.handleHitWidthDp.toFloat(),
                                onValueChange = {
                                    touchGuideVisible = true
                                    saveHitWidth(it.toInt())
                                },
                                onValueChangeFinished = { touchGuideVisible = false },
                                valueRange = 1f..100f,
                                steps = 98
                            )
                            if (touchGuideVisible) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(maxOf(112, config.handleHeightDp).dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(config.handleHitWidthDp.dp)
                                            .height(config.handleHeightDp.dp)
                                            .background(Color(0x3349C9A8))
                                            .border(1.dp, Color(0xFF9AD6C8))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .fillMaxHeight()
                                                .width(minOf(2, config.handleHitWidthDp).dp)
                                                .background(Color.White)
                                        )
                                    }
                                }
                                Text(
                                    "Guía temporal del área táctil: ${config.handleHitWidthDp} × ${config.handleHeightDp} dp",
                                    color = Color(0xFF9AD6C8),
                                    fontSize = 12.sp
                                )
                            }
                        }
                        item {
                            SettingSwitch(
                                title = "Permitir mover el botón arriba y abajo",
                                subtitle = "Con esta opción activa, arrastra la píldora verticalmente para cambiarla de posición.",
                                checked = config.handleMovable,
                                onCheckedChange = { saveHandleMovable(it) }
                            )
                        }
                        item {
                            Text("Altura del botón y del área táctil: ${config.handleHeightDp} dp", color = Color.White)
                            Slider(
                                value = config.handleHeightDp.toFloat(),
                                onValueChange = { saveHandleHeight(it.toInt()) },
                                valueRange = 1f..300f,
                                steps = 298
                            )
                        }
                        item {
                            Text("Separación horizontal y vertical: ${config.gridSpacingDp} dp", color = Color.White)
                            Slider(
                                value = config.gridSpacingDp.toFloat(),
                                onValueChange = { saveGridSpacing(it.toInt()) },
                                valueRange = 0f..18f,
                                steps = 17
                            )
                            Text(
                                "Se aplica por igual a Todas y Favoritos, en incrementos de 1 dp.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 12.sp
                            )
                        }
                        item {
                            Text("Color del botón", color = Color.White)
                            Spacer(Modifier.height(8.dp))
                            val palette = listOf(
                                0xFF155B4DL, 0xFF176B5BL, 0xFF1B8A72L, 0xFF00A88FL, 0xFF00695CL, 0xFF008577L,
                                0xFF0D47A1L, 0xFF1565C0L, 0xFF1E88E5L, 0xFF3949ABL, 0xFF315DA8L, 0xFF00ACC1L,
                                0xFF4A148CL, 0xFF6A1B9AL, 0xFF8E24AAL, 0xFF7C3AEDL, 0xFFAB47BCL, 0xFFEC407AL,
                                0xFFB71C1CL, 0xFFD32F2FL, 0xFFD04A52L, 0xFFE64A19L, 0xFFF4511EL, 0xFFF06292L,
                                0xFFE65100L, 0xFFFB8C00L, 0xFFF9A825L, 0xFF8D6E63L, 0xFF546E7AL, 0xFF27272AL
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                palette.chunked(6).forEach { colorRow ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                                    ) {
                                        colorRow.forEach { color ->
                                            val selected = config.handleColor == color
                                            Surface(
                                                modifier = Modifier
                                                    .size(if (selected) 36.dp else 32.dp)
                                                    .clip(CircleShape)
                                                    .clickable { saveColor(color) }
                                                    .then(if (selected) Modifier.border(2.dp, Color.White, CircleShape) else Modifier),
                                                color = Color(color),
                                                tonalElevation = if (selected) 6.dp else 0.dp
                                            ) {}
                                        }
                                    }
                                }
                            }
                        }
                        item { SectionTitle("Batería y continuidad del servicio") }
                        item {
                            SettingSwitch(
                                title = "Inicio automático (arranque y al abrir la app)",
                                subtitle = "Inicia el servicio tras BOOT_COMPLETED y, al abrir Smart Edge, si ya tiene superposición y notificaciones. No cambia los ajustes de batería.",
                                checked = autoStartEnabled,
                                onCheckedChange = { setAutoStartOnBoot(it) }
                            )
                        }
                        item {
                            Text(
                                if (batteryExempt) "Estado: Smart Edge está excluida de la optimización de batería."
                                else "Estado: Smart Edge está sujeta a la optimización de batería.",
                                color = if (batteryExempt) Color(0xFF9AD6C8) else Color.White
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = ::requestBatteryExemption,
                                enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !batteryExempt
                            ) { Text("Solicitar excepción de batería") }
                            Text(
                                "Opcional. Puede aumentar el consumo y no garantiza que el fabricante mantenga el servicio. Úsalo solo si Android interrumpe esta función.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                        item { SectionTitle("Acciones de los gestos") }
                        item {
                            Text("Espera para reconocer doble/triple toque: ${config.multiTapDelayMs} ms", color = Color.White)
                            Slider(
                                value = config.multiTapDelayMs.toFloat(),
                                onValueChange = { saveMultiTapDelay(it.toInt()) },
                                valueRange = 100f..300f
                            )
                            Text(
                                "Si doble y triple toque están en «Sin acción», el toque simple se ejecuta inmediatamente.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 12.sp
                            )
                        }
                        item { GestureActionSelector("Deslizar derecha a izquierda", SidebarPreferences.GESTURE_SWIPE_LEFT) }
                        item { GestureActionSelector("Deslizar de izquierda a derecha", SidebarPreferences.GESTURE_SWIPE_RIGHT) }
                        item { GestureActionSelector("Deslizar hacia arriba", SidebarPreferences.GESTURE_SWIPE_UP) }
                        item { GestureActionSelector("Deslizar hacia abajo", SidebarPreferences.GESTURE_SWIPE_DOWN) }
                        item { GestureActionSelector("Un toque", SidebarPreferences.GESTURE_TAP) }
                        item { GestureActionSelector("Doble toque", SidebarPreferences.GESTURE_DOUBLE_TAP) }
                        item { GestureActionSelector("Triple toque", SidebarPreferences.GESTURE_TRIPLE_TAP) }
                        item { TouchZoneAppearanceSelector() }
                        item { GestureActionSelector("Toque permanente", SidebarPreferences.GESTURE_LONG_PRESS) }
                        item {
                            Text(
                                "Un tiempo menor reduce la demora antes de ejecutar la acción, una vez reconocido el gesto.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                        item { SectionTitle("Tiempo de presión del menú contextual") }
                        item {
                            AppMenuLongPressSlider(
                                title = "Tiempo de presión en pestaña Todas (Smart Edge)",
                                value = config.appMenuLongPressAllMs,
                                onValueChange = ::saveAppMenuLongPressAll
                            )
                        }
                        item {
                            AppMenuLongPressSlider(
                                title = "Tiempo de presión en pestaña Favoritos (Smart Edge)",
                                value = config.appMenuLongPressFavoritesMs,
                                onValueChange = ::saveAppMenuLongPressFavorites
                            )
                        }
                        item {
                            Text(
                                "Atajos globales disponibles: captura, notificaciones/barra superior, Ajustes rápidos, Inicio y Recientes. La linterna ya estaba disponible. Inicio envía las apps a segundo plano; Android no ofrece a esta app una acción separada para minimizar cada ventana.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Para esos atajos, activa Smart Edge en Accesibilidad. El servicio no lee el contenido de las ventanas y solo envía la acción asignada cuando la solicitas.",
                                color = Color(0xFFB7B7BD),
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                            ) { Text("Configurar atajos globales") }
                        }

                        item { SectionTitle("Aplicación para el gesto «Abrir app seleccionada»") }
                        item {
                            val selected = apps.firstOrNull { it.packageName == config.selectedAppPackage }
                            var menuExpanded by androidx.compose.runtime.remember { mutableStateOf(false) }
                            Column {
                                OutlinedButton(onClick = { menuExpanded = true }) {
                                    Text(selected?.label ?: "Elegir aplicación")
                                }
                                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                    apps.forEach { app ->
                                        DropdownMenuItem(
                                            text = { Text(app.label) },
                                            onClick = {
                                                SidebarPreferences.setSelectedApp(this@SettingsActivity, app.packageName)
                                                refreshConfig()
                                                menuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Aplicaciones favoritas",
                                    modifier = Modifier.weight(1f),
                                    color = Color(0xFF9AD6C8),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                IconButton(onClick = ::refreshAppsManually, enabled = !refreshingApps) {
                                    if (refreshingApps) {
                                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar aplicaciones")
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        if (favoriteSearchVisible) favoriteSearchQuery = ""
                                        favoriteSearchVisible = !favoriteSearchVisible
                                    }
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = "Buscar aplicación favorita")
                                }
                            }
                            if (favoriteSearchVisible) {
                                OutlinedTextField(
                                    value = favoriteSearchQuery,
                                    onValueChange = { favoriteSearchQuery = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Buscar aplicación") }
                                )
                            }
                        }
                        if (apps.isEmpty()) {
                            item { Text("No se encontraron aplicaciones lanzables.", color = Color.LightGray) }
                        } else if (filteredFavoriteApps.isEmpty()) {
                            item { Text("No hay aplicaciones que coincidan con la búsqueda.", color = Color.LightGray) }
                        } else {
                            items(filteredFavoriteApps, key = { "favorite-${it.packageName}" }) { app ->
                                FavoriteAppRow(
                                    app = app,
                                    checked = app.packageName in config.favoritePackages,
                                    onCheckedChange = {
                                        SidebarPreferences.toggleFavorite(this@SettingsActivity, app.packageName)
                                        refreshConfig()
                                    }
                                )
                            }
                        }
                        item {
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { finish() },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF176B5B))
                            ) { Text("Guardar y volver") }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun GestureActionSelector(title: String, gesture: String) {
        var expanded by androidx.compose.runtime.remember { mutableStateOf(false) }
        val current = config.gestures[gesture] ?: SidebarPreferences.ACTION_NONE
        val delayMs = config.gestureActionDelaysMs[gesture] ?: SidebarPreferences.DEFAULT_GESTURE_ACTION_DELAY_MS
        Column(Modifier.fillMaxWidth()) {
            Text(title, color = Color.White, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = { expanded = true }) {
                Text(SidebarPreferences.actionLabel(current))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                SidebarPreferences.availableActions.forEach { (action, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            SidebarPreferences.setGesture(this@SettingsActivity, gesture, action)
                            refreshConfig()
                            expanded = false
                        }
                    )
                }
            }
            if (gesture in setOf(SidebarPreferences.GESTURE_TAP, SidebarPreferences.GESTURE_DOUBLE_TAP, SidebarPreferences.GESTURE_TRIPLE_TAP, SidebarPreferences.GESTURE_LONG_PRESS)) {
                Spacer(Modifier.height(8.dp))
                TouchZoneActionSelector(gesture, SidebarPreferences.TOUCH_ZONE_TOP, "Acción del borde superior")
                Text("Porcentaje superior: ${config.touchZoneTopPercent[gesture] ?: 20}%", color = Color(0xFFB7B7BD), fontSize = 12.sp)
                Slider(
                    value = (config.touchZoneTopPercent[gesture] ?: 20).toFloat(),
                    onValueChange = { saveTouchZonePercent(gesture, SidebarPreferences.TOUCH_ZONE_TOP, it.toInt()) },
                    valueRange = 0f..100f,
                    steps = 99
                )
                TouchZoneActionSelector(gesture, SidebarPreferences.TOUCH_ZONE_BOTTOM, "Acción del borde inferior")
                Text("Porcentaje inferior: ${config.touchZoneBottomPercent[gesture] ?: 20}%", color = Color(0xFFB7B7BD), fontSize = 12.sp)
                Slider(
                    value = (config.touchZoneBottomPercent[gesture] ?: 20).toFloat(),
                    onValueChange = { saveTouchZonePercent(gesture, SidebarPreferences.TOUCH_ZONE_BOTTOM, it.toInt()) },
                    valueRange = 0f..100f,
                    steps = 99
                )
                Text("Las zonas de borde tienen prioridad; fuera de ellas se ejecuta la acción general de arriba.", color = Color(0xFFB7B7BD), fontSize = 12.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text("Demora de ejecución: $delayMs ms", color = Color(0xFFB7B7BD), fontSize = 12.sp)
            Slider(
                value = delayMs.toFloat(),
                onValueChange = { saveGestureActionDelay(gesture, it.toInt()) },
                valueRange = 100f..3_000f,
                steps = 28
            )
        }
    }


    @Composable
    private fun TouchZoneActionSelector(gesture: String, zone: String, title: String) {
        var expanded by androidx.compose.runtime.remember(gesture, zone) { mutableStateOf(false) }
        val action = config.touchZoneActions[gesture]?.get(zone) ?: SidebarPreferences.ACTION_NONE
        Text(title, color = Color.White, fontSize = 13.sp)
        OutlinedButton(onClick = { expanded = true }) { Text(SidebarPreferences.actionLabel(action)) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SidebarPreferences.availableActions.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        SidebarPreferences.setTouchZoneAction(this@SettingsActivity, gesture, zone, value)
                        refreshConfig()
                        expanded = false
                    }
                )
            }
        }
    }

    @Composable
    private fun TouchZoneAppearanceSelector() {
        val previewOptions = listOf(
            SidebarPreferences.GESTURE_TAP to "Un toque",
            SidebarPreferences.GESTURE_DOUBLE_TAP to "Doble toque",
            SidebarPreferences.GESTURE_TRIPLE_TAP to "Triple toque",
            SidebarPreferences.GESTURE_LONG_PRESS to "Toque permanente"
        )
        var previewMenu by androidx.compose.runtime.remember { mutableStateOf(false) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Previsualización de zonas", color = Color.White, fontWeight = FontWeight.Medium)
            OutlinedButton(onClick = { previewMenu = true }) {
                Text(previewOptions.first { it.first == config.touchZonePreviewGesture }.second)
            }
            DropdownMenu(expanded = previewMenu, onDismissRequest = { previewMenu = false }) {
                previewOptions.forEach { (gesture, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = {
                        SidebarPreferences.setTouchZonePreviewGesture(this@SettingsActivity, gesture)
                        refreshConfig()
                        previewMenu = false
                    })
                }
            }
            Text("Colores de las tres zonas (la superficie central conserva el color del botón si no eliges otro).", color = Color(0xFFB7B7BD), fontSize = 12.sp)
            TouchZoneColorPalette("Borde superior", SidebarPreferences.TOUCH_ZONE_TOP, config.touchZoneTopColor)
            TouchZoneColorPalette("Borde inferior", SidebarPreferences.TOUCH_ZONE_BOTTOM, config.touchZoneBottomColor)
            TouchZoneColorPalette("Cualquier parte", "general", config.touchZoneGeneralColor)
        }
    }

    @Composable
    private fun TouchZoneColorPalette(title: String, zone: String, selectedColor: Long) {
        val palette = listOf(
            0xFF1565C0L, 0xFF1E88E5L, 0xFF00ACC1L, 0xFF008577L, 0xFF1B8A72L, 0xFF43A047L,
            0xFF8E24AAL, 0xFFAB47BCL, 0xFFEC407AL, 0xFFD32F2FL, 0xFFF4511EL, 0xFFFB8C00L,
            0xFFF9A825L, 0xFF8D6E63L, 0xFF546E7AL, 0xFF37474FL, 0xFF27272AL, 0xFF101114L
        )
        Text(title, color = Color.White, fontSize = 13.sp)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            palette.chunked(6).forEach { rowColors ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                    rowColors.forEach { color ->
                        val selected = selectedColor == color
                        Surface(
                            modifier = Modifier.size(if (selected) 34.dp else 30.dp)
                                .clip(CircleShape)
                                .clickable {
                                    SidebarPreferences.setTouchZoneColor(this@SettingsActivity, zone, color)
                                    refreshConfig()
                                }
                                .then(if (selected) Modifier.border(2.dp, Color.White, CircleShape) else Modifier),
                            color = Color(color.toInt())
                        ) {}
                    }
                }
            }
        }
    }

    @Composable
    private fun AppMenuLongPressSlider(title: String, value: Int, onValueChange: (Int) -> Unit) {
        Column(Modifier.fillMaxWidth()) {
            Text("$title: $value ms", color = Color.White, fontWeight = FontWeight.Medium)
            Slider(
                value = value.toFloat(),
                onValueChange = { onValueChange(it.toInt()) },
                valueRange = 100f..2_000f,
                steps = 18
            )
        }
    }

    override fun onResume() {
        super.onResume()
        batteryExempt = isIgnoringBatteryOptimizations()
        autoStartEnabled = SidebarPreferences.load(this).autoStartOnBoot
        if (waitingForBootOverlayPermission && Settings.canDrawOverlays(this)) {
            waitingForBootOverlayPermission = false
            enableAutoStartAfterPermissions()
        }
    }

    private fun refreshAppsManually() {
        if (refreshingApps) return
        refreshingApps = true
        LaunchableAppsRepository.refresh(applicationContext) { refreshedApps ->
            SidebarPreferences.rememberInstalledApps(
                applicationContext,
                refreshedApps.map { it.packageName }
            )
            if (isFinishing || isDestroyed) return@refresh
            apps = refreshedApps
            config = SidebarPreferences.load(this)
            refreshingApps = false
        }
    }

    private fun setAutoStartOnBoot(enabled: Boolean) {
        if (!enabled) {
            waitingForBootOverlayPermission = false
            SidebarPreferences.setAutoStartOnBoot(this, false)
            autoStartEnabled = false
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            autoStartNotificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        continueEnableAutoStart()
    }

    private fun continueEnableAutoStart() {
        if (!Settings.canDrawOverlays(this)) {
            waitingForBootOverlayPermission = true
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: ActivityNotFoundException) {
                waitingForBootOverlayPermission = false
                Toast.makeText(this, "Concede manualmente el permiso de superposición para activar el inicio automático.", Toast.LENGTH_LONG).show()
            }
            return
        }
        enableAutoStartAfterPermissions()
    }

    private fun enableAutoStartAfterPermissions() {
        val hasNotifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!hasNotifications || !Settings.canDrawOverlays(this)) {
            autoStartEnabled = false
            Toast.makeText(this, "Falta el permiso de notificaciones o de superposición; no se activó el autoarranque.", Toast.LENGTH_LONG).show()
            return
        }
        SidebarPreferences.setAutoStartOnBoot(this, true)
        autoStartEnabled = true
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        return powerManager.isIgnoringBatteryOptimizations(packageName)
    }

    private fun requestBatteryExemption() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || batteryExempt) return
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (_: ActivityNotFoundException) {
            openBatterySettingsFallback()
        } catch (_: SecurityException) {
            openBatterySettingsFallback()
        }
    }

    private fun openBatterySettingsFallback() {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No se pudo abrir la configuración de batería.", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveIconSize(value: Int) {
        SidebarPreferences.setIconSize(this, value)
        refreshConfig()
    }

    private fun saveGridColumns(value: Int) {
        SidebarPreferences.setGridColumns(this, value)
        refreshConfig()
    }

    private fun savePanelWidth(value: Int) {
        SidebarPreferences.setPanelWidth(this, value)
        refreshConfig()
    }

    private fun saveHideFavoriteLabels(value: Boolean) {
        SidebarPreferences.setHideFavoriteLabels(this, value)
        refreshConfig()
    }

    private fun saveHideAllLabels(value: Boolean) {
        SidebarPreferences.setHideAllLabels(this, value)
        refreshConfig()
    }

    private fun saveMultiTapDelay(value: Int) {
        SidebarPreferences.setMultiTapDelay(this, value)
        refreshConfig()
    }

    private fun saveGestureActionDelay(gesture: String, value: Int) {
        SidebarPreferences.setGestureActionDelay(this, gesture, value)
        refreshConfig()
    }
    private fun saveTouchZonePercent(gesture: String, zone: String, value: Int) {
        SidebarPreferences.setTouchZonePercentage(this, gesture, zone, value)
        refreshConfig()
    }


    private fun saveAppMenuLongPressAll(value: Int) {
        SidebarPreferences.setAppMenuLongPressAll(this, value)
        refreshConfig()
    }

    private fun saveAppMenuLongPressFavorites(value: Int) {
        SidebarPreferences.setAppMenuLongPressFavorites(this, value)
        refreshConfig()
    }

    private fun saveVisibleWidth(value: Int) {
        SidebarPreferences.setHandleVisibleWidth(this, value)
        refreshConfig()
    }

    private fun saveHitWidth(value: Int) {
        SidebarPreferences.setHandleHitWidth(this, value)
        refreshConfig()
    }

    private fun saveGridSpacing(value: Int) {
        SidebarPreferences.setGridSpacing(this, value)
        refreshConfig()
    }

    private fun saveHandleMovable(value: Boolean) {
        SidebarPreferences.setHandleMovable(this, value)
        refreshConfig()
    }

    private fun saveHandleHeight(value: Int) {
        SidebarPreferences.setHandleHeight(this, value)
        refreshConfig()
    }

    private fun saveColor(value: Long) {
        SidebarPreferences.setHandleColor(this, value)
        refreshConfig()
    }

    private fun savePanelBackgroundColor(value: Long) {
        SidebarPreferences.setPanelBackgroundColor(this, value)
        refreshConfig()
    }

    private fun savePanelBackgroundAlpha(value: Int) {
        SidebarPreferences.setPanelBackgroundAlpha(this, value)
        refreshConfig()
    }

    private fun refreshConfig() {
        config = SidebarPreferences.load(this)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Color(0xFF9AD6C8), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Color.White)
            Text(subtitle, color = Color(0xFFB7B7BD), fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun FavoriteAppRow(app: LaunchableApp, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            bitmap = app.icon.toBitmap(width = 96, height = 96).asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(38.dp)
        )
        Text(app.label, color = Color.White, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}
