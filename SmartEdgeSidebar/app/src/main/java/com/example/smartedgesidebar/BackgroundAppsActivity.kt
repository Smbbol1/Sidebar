package com.example.smartedgesidebar

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Locale

internal const val EXTRA_BACKGROUND_CLOSED_PACKAGES = "background_closed_packages"
internal const val EXTRA_OPEN_BANK_MODE = "open_bank_mode"
private const val APP_FLAG_STOPPED = 1 shl 21
private const val LOOKBACK_MS = 30L * 60L * 1000L

private data class BackgroundApp(
    val packageName: String,
    val label: String,
    val info: ApplicationInfo,
    val lastUsed: Long,
    val locationSensitive: Boolean
)

class BackgroundAppsActivity : ComponentActivity() {
    private var apps by mutableStateOf<List<BackgroundApp>>(emptyList())
    private var protectedApps by mutableStateOf(setOf<String>())
    private var selectedPackages by mutableStateOf(setOf<String>())
    private var isLoading by mutableStateOf(false)
    private var usageAccessGranted by mutableStateOf(false)
    private var search by mutableStateOf("")
    private var showProtectionManager by mutableStateOf(false)
    private var allUserApps by mutableStateOf<List<BackgroundApp>>(emptyList())
    private var lockAfterClose by mutableStateOf(false)
    private var bankDialog by mutableStateOf(false)
    private var forceStopConfirmDialog by mutableStateOf(false)
    private var accessibilityDialog by mutableStateOf(false)
    private var pendingClosePackages by mutableStateOf(emptyList<String>())
    private var closedSummary by mutableStateOf<String?>(null)
    private var availableRam by mutableStateOf(0L)
    private var totalRam by mutableStateOf(0L)
    private var availableRamBeforeClose by mutableStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BackgroundAppsStore.initializeDefaults(this)
        protectedApps = BackgroundAppsStore.protectedPackages(this)
        lockAfterClose = BackgroundAppsStore.lockAfterClose(this)
        bankDialog = intent.getBooleanExtra(EXTRA_OPEN_BANK_MODE, false)
        applyReturnedResult(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Mint, secondary = Mint, background = Color.Black, surface = Color(0xFF121212), onBackground = White, onSurface = White)) {
                BackgroundAppsScreen()
            }
        }
        refreshMemory()
        refreshApps()
        loadUserApps()
    }

    override fun onResume() {
        super.onResume()
        usageAccessGranted = hasUsageAccess()
        refreshMemory()
        if (usageAccessGranted && apps.isEmpty() && !isLoading) refreshApps()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyReturnedResult(intent)
        bankDialog = intent.getBooleanExtra(EXTRA_OPEN_BANK_MODE, false)
        refreshMemory()
        refreshApps()
    }

    private fun applyReturnedResult(intent: Intent?) {
        val closed = intent?.getStringArrayListExtra(EXTRA_BACKGROUND_CLOSED_PACKAGES).orEmpty()
        if (closed.isNotEmpty()) {
            refreshMemory()
            val deltaMb = if (availableRamBeforeClose > 0L) (availableRam - availableRamBeforeClose) / (1024L * 1024L) else 0L
            val ramMessage = if (availableRamBeforeClose > 0L) " RAM libre varió ${if (deltaMb >= 0) "+" else ""}$deltaMb MB; Android puede cambiarla por otros procesos." else ""
            closedSummary = "Cierre solicitado: ${closed.size} aplicación(es).$ramMessage Revisa los permisos sensibles antes de volver a usar tus apps bancarias."
            availableRamBeforeClose = 0L
        }
        selectedPackages = emptySet()
    }

    private fun hasUsageAccess(): Boolean = runCatching {
        @Suppress("DEPRECATION")
        (getSystemService(APP_OPS_SERVICE) as AppOpsManager).checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            applicationInfo.uid,
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private fun refreshMemory() {
        val memoryInfo = ActivityManager.MemoryInfo()
        (getSystemService(ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memoryInfo)
        availableRam = memoryInfo.availMem
        totalRam = memoryInfo.totalMem
    }

    private fun refreshApps() {
        if (isLoading) return
        isLoading = true
        usageAccessGranted = hasUsageAccess()
        lifecycleScope.launch {
            val recent = withContext(Dispatchers.IO) {
                if (!usageAccessGranted) return@withContext emptyList()
                val now = System.currentTimeMillis()
                val from = now - LOOKBACK_MS
                val stats = runCatching {
                    (getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager)
                        .queryUsageStats(UsageStatsManager.INTERVAL_DAILY, from, now)
                }.getOrDefault(emptyList())
                val latestByPackage = stats.groupBy { it.packageName }
                    .mapValues { (_, rows) -> rows.maxOfOrNull(UsageStats::getLastTimeUsed) ?: 0L }
                    .filterValues { it in from..now }
                val pm = packageManager
                val installed = installedApplications(pm)
                installed.asSequence()
                    .filter { info ->
                        info.packageName != packageName &&
                            info.packageName != "com.google.android.gms" &&
                            info.packageName != "com.android.systemui" &&
                            info.packageName != BackgroundAppsStore.activeKeyboardPackage(this@BackgroundAppsActivity) &&
                            info.flags and ApplicationInfo.FLAG_SYSTEM == 0 &&
                            info.flags and APP_FLAG_STOPPED == 0 &&
                            info.packageName in latestByPackage
                    }
                    .map { info ->
                        val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                        BackgroundApp(info.packageName, label, info, latestByPackage[info.packageName] ?: 0L, hasLocationPermission(pm, info.packageName))
                    }
                    .filterNot { CloseAppsStore.isHardExcluded(this@BackgroundAppsActivity, it.packageName, it.label) }
                    .sortedByDescending { it.lastUsed }
                    .toList()
            }
            apps = recent
            protectedApps = BackgroundAppsStore.protectedPackages(this@BackgroundAppsActivity)
            isLoading = false
        }
    }

    private fun loadUserApps() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val pm = packageManager
                installedApplications(pm).asSequence()
                    .filter { it.packageName != packageName && it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
                    .map { info ->
                        val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                        BackgroundApp(info.packageName, label, info, 0L, hasLocationPermission(pm, info.packageName))
                    }
                    .filterNot { CloseAppsStore.isHardExcluded(this@BackgroundAppsActivity, it.packageName, it.label) }
                    .sortedBy { it.label.lowercase(Locale.ROOT) }
                    .toList()
            }
            allUserApps = loaded
        }
    }

    private fun installedApplications(pm: PackageManager): List<ApplicationInfo> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }
    }.getOrDefault(emptyList())

    private fun hasLocationPermission(pm: PackageManager, target: String): Boolean = runCatching {
        val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(target, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(target, PackageManager.GET_PERMISSIONS)
        }
        val permissions = pkg.requestedPermissions.orEmpty()
        val flags = pkg.requestedPermissionsFlags ?: IntArray(permissions.size)
        permissions.indices.any { index ->
            permissions[index] in setOf(
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.ACCESS_BACKGROUND_LOCATION"
            ) && flags.getOrElse(index) { 0 } and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
        }
    }.getOrDefault(false)

    private fun toggleProtection(packageName: String) {
        val enabled = packageName !in protectedApps
        BackgroundAppsStore.setProtected(this, packageName, enabled)
        protectedApps = BackgroundAppsStore.protectedPackages(this)
        if (enabled) selectedPackages -= packageName
    }

    private fun closeApps(packages: List<String>) {
        val targets = packages.distinct().filter { target ->
            target !in protectedApps && !BackgroundAppsStore.isNeverClose(this, target) &&
                !CloseAppsStore.isHardExcluded(this, target) &&
                runCatching {
                    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        packageManager.getApplicationInfo(target, PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        packageManager.getApplicationInfo(target, 0)
                    }
                    !CloseAppsStore.isProtected(this, info)
                }.getOrDefault(false)
        }
        if (targets.isEmpty()) {
            Toast.makeText(this, "No hay apps seleccionadas que puedan cerrarse; las protegidas se omiten.", Toast.LENGTH_LONG).show()
            return
        }
        if (!SmartEdgeAccessibilityService.isEnabled(this)) {
            pendingClosePackages = targets
            accessibilityDialog = true
            return
        }
        bestEffortStopBackgroundProcesses(targets)
        SmartEdgeAccessibilityService.startForceStop(
            this,
            targets,
            returnToBackgroundApps = true,
            lockAfterCompletion = lockAfterClose
        )
    }

    private fun bestEffortStopBackgroundProcesses(packages: List<String>) {
        if (availableRamBeforeClose == 0L) availableRamBeforeClose = availableRam
        val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        packages.forEach { target ->
            if (target in protectedApps || BackgroundAppsStore.isNeverClose(this, target)) return@forEach
            runCatching { activityManager.killBackgroundProcesses(target) }
        }
    }

    private fun requestCloseApps(packages: List<String>) {
        val requested = packages.distinct().filter { it !in protectedApps && !BackgroundAppsStore.isNeverClose(this, it) }
        if (requested.isEmpty()) {
            Toast.makeText(this, "No hay apps elegibles seleccionadas.", Toast.LENGTH_SHORT).show()
            return
        }
        pendingClosePackages = requested
        forceStopConfirmDialog = true
    }

    private fun openUsageAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "No se pudieron abrir los ajustes de acceso de uso.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openBatterySettings() {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "Ajustes de batería no está disponible en este dispositivo.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppBatteryDetails(packageName: String) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            Toast.makeText(this, "No se pudo abrir el detalle de batería.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAudit() {
        startActivity(Intent(this, AuditAppsActivity::class.java))
    }

    @Composable
    private fun BackgroundAppsScreen() {
        val rows = if (showProtectionManager) {
            allUserApps.filter { search.isBlank() || normalizeBg(it.label).contains(normalizeBg(search)) || normalizeBg(it.packageName).contains(normalizeBg(search)) }
        } else {
            apps.filter { it.packageName !in protectedApps && (search.isBlank() || normalizeBg(it.label).contains(normalizeBg(search)) || normalizeBg(it.packageName).contains(normalizeBg(search))) }
        }
        if (bankDialog) {
            AlertDialog(
                onDismissRequest = { bankDialog = false },
                title = { Text("Modo Banco: revisión guiada") },
                text = { Text("Se puede solicitar el cierre de las aplicaciones recientes no protegidas y, después, abrir la auditoría para que revises permisos. Android y la interfaz del fabricante controlan los diálogos. Esta acción no revoca automáticamente Accesibilidad/Superposición ni limpia caché; esos pasos se revisan de forma separada.") },
                confirmButton = { TextButton(onClick = { bankDialog = false; closeApps(selectedPackages.ifEmpty { apps.filter { it.packageName !in protectedApps }.map { it.packageName } }.toList()) }) { Text("CONTINUAR") } },
                dismissButton = { TextButton(onClick = { bankDialog = false }) { Text("CANCELAR") } },
                containerColor = Color(0xFF121212), titleContentColor = White, textContentColor = Muted
            )
        }
        if (forceStopConfirmDialog) {
            AlertDialog(
                onDismissRequest = { forceStopConfirmDialog = false; pendingClosePackages = emptyList() },
                title = { Text("Confirmar cierre") },
                text = { Text("Se solicitará Forzar detención para ${pendingClosePackages.size} aplicación(es). No se borran datos personales; algunas apps podrían reiniciarse según Android y el fabricante.") },
                confirmButton = { TextButton(onClick = { forceStopConfirmDialog = false; val requested = pendingClosePackages; pendingClosePackages = emptyList(); closeApps(requested) }) { Text("FORZAR DETENCIÓN") } },
                dismissButton = { TextButton(onClick = { forceStopConfirmDialog = false; pendingClosePackages = emptyList() }) { Text("CANCELAR") } },
                containerColor = Color(0xFF121212), titleContentColor = White, textContentColor = Muted
            )
        }
        if (accessibilityDialog) {
            AlertDialog(
                onDismissRequest = { accessibilityDialog = false },
                title = { Text("Activa Smart Edge") },
                text = { Text("Para cerrar aplicaciones, Android necesita que el servicio Smart Edge esté habilitado. El sistema abrirá sus ajustes; al activarlo, puede ejecutarse la cola que acabas de solicitar.") },
                confirmButton = { TextButton(onClick = {
                    accessibilityDialog = false
                    val requested = pendingClosePackages
                    pendingClosePackages = emptyList()
                    bestEffortStopBackgroundProcesses(requested)
                    SmartEdgeAccessibilityService.startForceStop(this@BackgroundAppsActivity, requested, returnToBackgroundApps = true, lockAfterCompletion = lockAfterClose)
                }) { Text("ABRIR AJUSTES") } },
                dismissButton = { TextButton(onClick = { accessibilityDialog = false; pendingClosePackages = emptyList() }) { Text("CANCELAR") } },
                containerColor = Color(0xFF121212), titleContentColor = White, textContentColor = Muted
            )
        }
        Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (showProtectionManager) showProtectionManager = false else finish() }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Volver", tint = White)
                }
                Column(Modifier.weight(1f)) {
                    Text(if (showProtectionManager) "Apps protegidas" else "Aplicaciones en segundo plano", color = Mint, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(if (showProtectionManager) "No se incluirán en las colas de cierre" else "Uso detectado en los últimos 30 minutos", color = Muted, fontSize = 10.sp)
                }
                IconButton(onClick = ::openBatterySettings) { Icon(Icons.Default.BatteryChargingFull, contentDescription = "Ajustes de optimización de batería", tint = Mint) }
                IconButton(onClick = { showProtectionManager = true; search = "" }) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Shield, contentDescription = "Protegidas", tint = Mint)
                        Text(protectedApps.size.toString(), color = Color.Black, fontSize = 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 1.dp))
                    }
                }
            }
            if (!showProtectionManager) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { bankDialog = true }, modifier = Modifier.weight(1f).height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF153D36), contentColor = Mint), shape = RoundedCornerShape(13.dp)) {
                        Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Modo Banco: Optimización y Blindaje Total", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    }
                    IconButton(onClick = ::openAudit, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(13.dp)).background(Color(0xFF171717))) {
                        Icon(Icons.Default.Security, contentDescription = "Abrir auditoría de permisos", tint = Mint)
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF101010)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Apagar pantalla al terminar", color = White, fontSize = 12.sp)
                        Text("El bloqueo ocurre 2 s después de finalizar el cierre", color = Muted, fontSize = 9.sp)
                    }
                    Switch(checked = lockAfterClose, onCheckedChange = { enabled ->
                        lockAfterClose = enabled
                        BackgroundAppsStore.setLockAfterClose(this@BackgroundAppsActivity, enabled)
                    })
                }
                if (!usageAccessGranted) {
                    Card(Modifier.fillMaxWidth().padding(top = 8.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF111111)), shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Falta Acceso a datos de uso. Sin él no se pueden ordenar apps por actividad de los últimos 30 min.", color = Muted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = ::openUsageAccessSettings) { Text("PERMITIR", color = Mint, fontSize = 10.sp) }
                        }
                    }
                }
                MemoryAndCountsCard(apps.size, availableRam, totalRam)
                closedSummary?.let { summary ->
                    Card(Modifier.fillMaxWidth().padding(top = 6.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF10251F)), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(10.dp)) {
                            Text(summary, color = Mint, fontSize = 10.sp)
                            TextButton(onClick = ::openAudit) { Text("ABRIR AUDITORÍA DE PERMISOS", color = Mint, fontSize = 10.sp) }
                        }
                    }
                }
            }
            OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true, label = { Text(if (showProtectionManager) "Buscar app para proteger" else "Buscar") })
            if (isLoading && !showProtectionManager) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Mint) }
            } else if (!showProtectionManager && !usageAccessGranted) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { Text("Concede Acceso a datos de uso para ver la lista reciente.", color = Muted) }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(rows, key = { it.packageName }) { app ->
                        BackgroundAppRow(
                            app = app,
                            checked = app.packageName in selectedPackages,
                            protected = app.packageName in protectedApps,
                            protectionMode = showProtectionManager,
                            onCheck = { checked -> selectedPackages = if (checked) selectedPackages + app.packageName else selectedPackages - app.packageName },
                            onProtection = { toggleProtection(app.packageName) },
                            onBattery = { openAppBatteryDetails(app.packageName) },
                            onClose = { requestCloseApps(listOf(app.packageName)) }
                        )
                    }
                    if (rows.isEmpty() && !isLoading) item {
                        Text(if (showProtectionManager) "No hay apps de usuario coincidentes." else "No se detectaron apps usadas en los últimos 30 minutos.", color = Muted, modifier = Modifier.fillMaxWidth().padding(20.dp))
                    }
                }
            }
            if (!showProtectionManager) {
                Row(Modifier.fillMaxWidth().padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { requestCloseApps(selectedPackages.toList()) }, enabled = selectedPackages.isNotEmpty(), modifier = Modifier.weight(1f).height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF061613), disabledContainerColor = Color(0xFF1E1E1E)), shape = RoundedCornerShape(14.dp)) {
                        Text("Cerrar seleccionadas (${selectedPackages.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(onClick = { requestCloseApps(apps.filter { it.packageName !in protectedApps }.map { it.packageName }) }, enabled = apps.any { it.packageName !in protectedApps }, modifier = Modifier.weight(1f).height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF252525), contentColor = White), shape = RoundedCornerShape(14.dp)) {
                        Text("Cerrar todas", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryAndCountsCard(count: Int, available: Long, total: Long) {
    val used = (total - available).coerceAtLeast(0L)
    val fraction = if (total > 0L) used.toFloat() / total else 0f
    Card(Modifier.fillMaxWidth().padding(top = 7.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF101010)), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$count apps recientes", color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("RAM libre ${formatMemory(available)} · usada ${formatMemory(used)} / ${formatMemory(total)}", color = Muted, fontSize = 10.sp)
                }
                Text("${(fraction * 100).toInt()}%", color = Mint, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(6.dp).clip(CircleShape), color = Mint, trackColor = Color(0xFF303030))
        }
    }
}

@Composable
private fun BackgroundAppRow(
    app: BackgroundApp,
    checked: Boolean,
    protected: Boolean,
    protectionMode: Boolean,
    onCheck: (Boolean) -> Unit,
    onProtection: () -> Unit,
    onBattery: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val recentMinutes = ((System.currentTimeMillis() - app.lastUsed).coerceAtLeast(0L) / 60_000L).toInt()
    val status = if (recentMinutes < 10) "Usada <10 min" else "Reciente · ${recentMinutes} min"
    val highUseHints = listOf("map", "waze", "navegador", "browser", "chrome", "firefox", "brave", "opera")
    val gpsLabel = app.locationSensitive || highUseHints.any { hint -> app.label.contains(hint, true) || app.packageName.contains(hint, true) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF101010)), shape = RoundedCornerShape(15.dp)) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (protectionMode) {
                Checkbox(checked = protected, onCheckedChange = { onProtection() })
            } else {
                Checkbox(checked = checked, onCheckedChange = onCheck)
            }
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ImageView(it).apply { setImageDrawable(runCatching { app.info.loadIcon(context.packageManager) }.getOrNull()) } },
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, color = White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (recentMinutes < 10) Color(0xFF55D68B) else Color(0xFF8A929B)))
                    Spacer(Modifier.width(4.dp))
                    Text(status, color = Muted, fontSize = 9.sp, maxLines = 1)
                }
                if (gpsLabel) Text("GPS / alto uso potencial", color = Color(0xFFFFC857), fontSize = 9.sp, maxLines = 1)
            }
            IconButton(onClick = onBattery, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.BatteryChargingFull, contentDescription = "Abrir ajustes de batería", tint = Color(0xFFB8C4CD), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onProtection, modifier = Modifier.size(34.dp)) {
                Icon(if (protected) Icons.Default.Lock else Icons.Default.Shield, contentDescription = if (protected) "Desproteger app" else "Proteger app", tint = if (protected) Mint else Muted, modifier = Modifier.size(18.dp))
            }
            if (!protectionMode) {
                TextButton(onClick = onClose, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                    Text("Cerrar", color = Mint, fontSize = 10.sp)
                }
            }
        }
    }
}

private fun formatMemory(bytes: Long): String = String.format(Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))

private fun normalizeBg(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace("\\p{Mn}+".toRegex(), "")
    .lowercase(Locale.ROOT)
    .trim()
