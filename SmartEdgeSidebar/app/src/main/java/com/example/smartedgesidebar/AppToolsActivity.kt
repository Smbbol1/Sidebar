package com.example.smartedgesidebar

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import java.io.File
import java.text.Normalizer
import java.util.Locale

internal const val APP_TOOLS_EXTRA_MODE = "app_tools_mode"
internal const val APP_TOOLS_MODE_UNINSTALL = "uninstall"
internal const val APP_TOOLS_MODE_HIDDEN = "hidden"
internal const val APP_TOOLS_MODE_SUSPICIOUS = "suspicious"

private data class ToolApp(
    val packageName: String,
    val label: String,
    val info: ApplicationInfo,
    val sizeBytes: Long = 0L,
    val risks: List<String> = emptyList()
) {
    val highRisk: Boolean get() = risks.any { it in CONTROL_RISKS } && risks.any { it in DATA_RISKS }
}

private val CONTROL_RISKS = setOf("Accesibilidad", "Superposición", "Modificar ajustes", "Administrador de dispositivo", "Instalar apps")
private val DATA_RISKS = setOf("Cámara/Video", "Micrófono", "Ubicación 2do plano", "SMS", "Registro de llamadas", "Contactos")

class AppToolsActivity : ComponentActivity() {
    private var mode by mutableStateOf(APP_TOOLS_MODE_UNINSTALL)
    private var apps by mutableStateOf<List<ToolApp>>(emptyList())
    private var selected by mutableStateOf(setOf<String>())
    private var search by mutableStateOf("")
    private var highRiskOnly by mutableStateOf(false)
    private var scanning by mutableStateOf(false)
    private var scanProgress by mutableStateOf(0)
    private var scanComplete by mutableStateOf(false)
    private var uninstallQueue = emptyList<String>()
    private var uninstallIndex = 0
    private var uninstallCurrent: String? = null
    private var uninstallProgress by mutableStateOf<String?>(null)

    private val uninstallRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val stillInstalled = uninstallCurrent?.let { isPackageInstalled(it) } ?: false
        uninstallCurrent = null
        if (stillInstalled) {
            uninstallQueue = emptyList()
            uninstallProgress = null
            Toast.makeText(this, "Desinstalación cancelada; se detuvo la cola para no abrir más confirmaciones.", Toast.LENGTH_LONG).show()
        } else {
            continueUninstallQueue()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getStringExtra(APP_TOOLS_EXTRA_MODE) ?: APP_TOOLS_MODE_UNINSTALL
        if (mode == APP_TOOLS_MODE_UNINSTALL) loadApps()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Mint, secondary = Mint, background = Background, surface = CardColor, onBackground = White, onSurface = White)) {
                when (mode) {
                    APP_TOOLS_MODE_UNINSTALL -> UninstallScreen()
                    APP_TOOLS_MODE_HIDDEN -> ScannerScreen(title = "Aplicaciones ocultas", hiddenMode = true)
                    else -> ScannerScreen(title = "Apps sospechosas", hiddenMode = false)
                }
            }
        }
        if (mode != APP_TOOLS_MODE_UNINSTALL) runScan()
    }

    private fun loadApps() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val pm = packageManager
                installedApplications().asSequence()
                    .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
                    .mapNotNull { info ->
                        val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                        if (CloseAppsStore.isHardExcluded(this@AppToolsActivity, info.packageName, label)) return@mapNotNull null
                        ToolApp(info.packageName, label, info, sizeBytes = runCatching { File(info.sourceDir).length() }.getOrDefault(0L))
                    }
                    .sortedBy { it.label.lowercase(Locale.ROOT) }
                    .toList()
            }
            apps = loaded
        }
    }

    private fun installedApplications(): List<ApplicationInfo> = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstalledApplications(0)
        }
    } catch (_: RuntimeException) { emptyList() }

    private fun runScan() {
        if (scanning) return
        scanning = true
        scanComplete = false
        scanProgress = 0
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val candidates = installedApplications().filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
                val hidden = mutableListOf<ToolApp>()
                val suspicious = mutableListOf<ToolApp>()
                val accessibilityPackages = enabledAccessibilityPackages()
                candidates.forEachIndexed { index, info ->
                    val label = runCatching { packageManager.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                    if (!CloseAppsStore.isHardExcluded(this@AppToolsActivity, info.packageName, label)) {
                        val app = ToolApp(info.packageName, label, info, sizeBytes = runCatching { File(info.sourceDir).length() }.getOrDefault(0L))
                        if (isHidden(info.packageName)) hidden += app
                        val risks = inspectRisks(info, accessibilityPackages)
                        if (risks.isNotEmpty()) suspicious += app.copy(risks = risks)
                    }
                    if (index % 8 == 0 || index == candidates.lastIndex) {
                        val progress = if (candidates.isEmpty()) 100 else ((index + 1) * 100 / candidates.size)
                        withContext(Dispatchers.Main) { scanProgress = progress }
                    }
                }
                if (mode == APP_TOOLS_MODE_HIDDEN) hidden.sortedBy { it.label.lowercase(Locale.ROOT) }
                else suspicious.sortedWith(compareByDescending<ToolApp> { it.highRisk }.thenBy { it.label.lowercase(Locale.ROOT) })
            }
            apps = result
            scanProgress = 100
            scanning = false
            scanComplete = true
        }
    }

    private fun isHidden(packageName: String): Boolean {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName)
        val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_DISABLED_COMPONENTS)
        }
        return matches.isEmpty() || matches.none { it.activityInfo?.enabled == true }
    }

    private fun enabledAccessibilityPackages(): Set<String> {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        return runCatching {
            manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .mapNotNull { it.resolveInfo?.serviceInfo?.packageName }
                .toSet()
        }.getOrDefault(emptySet())
    }

    private fun inspectRisks(info: ApplicationInfo, accessibilityPackages: Set<String>): List<String> {
        val found = linkedSetOf<String>()
        val packageName = info.packageName
        if (packageName in accessibilityPackages) found += "Accesibilidad"
        val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        fun opAllowed(op: String): Boolean = runCatching {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(op, info.uid, packageName) == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
        if (opAllowed(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW)) found += "Superposición"
        if (opAllowed(AppOpsManager.OPSTR_WRITE_SETTINGS)) found += "Modificar ajustes"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && opAllowed("android:request_install_packages")) found += "Instalar apps"
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        if (runCatching { dpm.activeAdmins.orEmpty().any { it.packageName == packageName } }.getOrDefault(false)) found += "Administrador de dispositivo"
        val grantedPermissions = packagePermissions(packageName)
        val permissionNames = mapOf(
            "android.permission.CAMERA" to "Cámara/Video",
            "android.permission.RECORD_AUDIO" to "Micrófono",
            "android.permission.ACCESS_BACKGROUND_LOCATION" to "Ubicación 2do plano",
            "android.permission.READ_SMS" to "SMS",
            "android.permission.READ_CALL_LOG" to "Registro de llamadas",
            "android.permission.READ_CONTACTS" to "Contactos"
        )
        grantedPermissions.forEach { permission -> permissionNames[permission]?.let(found::add) }
        return found.toList()
    }

    private fun packagePermissions(packageName: String): Set<String> {
        val pkg = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
            }
        } catch (_: RuntimeException) { return emptySet() }
        val requested = pkg.requestedPermissions ?: return emptySet()
        val flags = pkg.requestedPermissionsFlags ?: IntArray(requested.size)
        return requested.indices.filter { i -> flags.getOrElse(i) { 0 } and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }
            .map { requested[it] }.toSet()
    }

    private fun beginUninstall(packages: Set<String>) {
        uninstallQueue = packages.toList()
        uninstallIndex = 0
        continueUninstallQueue()
    }

    private fun startCacheSelected(packages: Set<String>) {
        if (packages.isEmpty()) return
        SmartEdgeAccessibilityService.startCacheForPackages(
            this,
            packages.toList(),
            returnToCloseApps = false,
            returnToAppTools = true
        )
    }

    private fun continueUninstallQueue() {
        if (uninstallIndex >= uninstallQueue.size) {
            uninstallQueue = emptyList()
            uninstallProgress = null
            loadApps()
            Toast.makeText(this, "Se completó la revisión de desinstalación. Android pudo requerir confirmación para cada app.", Toast.LENGTH_LONG).show()
            return
        }
        val target = uninstallQueue[uninstallIndex++]
        if (CloseAppsStore.isHardExcluded(this, target)) {
            continueUninstallQueue()
            return
        }
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$target"))
        try {
            uninstallCurrent = target
            uninstallProgress = "Confirmación del sistema $uninstallIndex de ${uninstallQueue.size}: ${apps.firstOrNull { it.packageName == target }?.label ?: target}"
            uninstallRequest.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Android no permitió abrir la confirmación de desinstalación.", Toast.LENGTH_LONG).show()
            continueUninstallQueue()
        }
    }

    private fun isPackageInstalled(target: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getApplicationInfo(target, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getApplicationInfo(target, 0)
        }
        true
    }.getOrDefault(false)

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable
    private fun UninstallScreen() {
        var query by androidx.compose.runtime.remember { mutableStateOf("") }
        val filtered = apps.filter { query.isBlank() || normalize(it.label).contains(normalize(query)) || normalize(it.packageName).contains(normalize(query)) }
        Column(Modifier.fillMaxSize().background(Background).padding(16.dp)) {
            Header("Desinstalar aplicaciones")
            Text("Selecciona apps de usuario para limpiar su caché o solicitar su desinstalación. Android confirma cada desinstalación; no se borran datos personales.", color = Muted, fontSize = 12.sp)
            uninstallProgress?.let { status ->
                Card(Modifier.fillMaxWidth().padding(top = 8.dp), colors = CardDefaults.cardColors(containerColor = CardColor)) {
                    Text(status, color = Mint, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
            }
            OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), singleLine = true, label = { Text("Buscar aplicación o paquete") })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = filtered.isNotEmpty() && filtered.all { it.packageName in selected }, onCheckedChange = { checked -> selected = if (checked) selected + filtered.map { it.packageName } else selected - filtered.map { it.packageName }.toSet() })
                Text("Todas", color = White)
                Spacer(Modifier.weight(1f))
                Text("${selected.size} seleccionadas", color = Muted, fontSize = 12.sp)
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    ToolAppRow(app, selected = app.packageName in selected, showCheckbox = true, onClick = {
                        selected = if (app.packageName in selected) selected - app.packageName else selected + app.packageName
                    }, onInfo = { openDetails(app.packageName) }, onUninstall = { beginUninstall(setOf(app.packageName)) })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { startCacheSelected(selected); selected = emptySet() }, enabled = selected.isNotEmpty(), modifier = Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF071A18), disabledContainerColor = CardColor), shape = RoundedCornerShape(15.dp)) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("CACHÉ (${selected.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Button(onClick = { beginUninstall(selected); selected = emptySet() }, enabled = selected.isNotEmpty(), modifier = Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF071A18), disabledContainerColor = CardColor), shape = RoundedCornerShape(15.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("DESINSTALAR (${selected.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable
    private fun ScannerScreen(title: String, hiddenMode: Boolean) {
        val filtered = if (highRiskOnly && !hiddenMode) apps.filter { it.highRisk } else apps
        Column(Modifier.fillMaxSize().background(Background).padding(16.dp)) {
            Header(title)
            if (scanning) {
                Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(progress = { scanProgress / 100f }, modifier = Modifier.fillMaxSize(), color = Mint, strokeWidth = 8.dp)
                        Text("$scanProgress%", color = Mint, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("Analizando apps...", color = White)
                }
            } else {
                if (!hiddenMode) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !highRiskOnly, onClick = { highRiskOnly = false }, label = { Text("Todas") })
                        FilterChip(selected = highRiskOnly, onClick = { highRiskOnly = true }, label = { Text("Riesgo Alto") })
                    }
                }
                Text(if (hiddenMode) "${filtered.size} aplicaciones sin componente lanzador visible." else "${filtered.size} aplicaciones con permisos sensibles concedidos o controles activos.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        ToolAppRow(app, selected = false, showCheckbox = false, onClick = { openDetails(app.packageName) }, onInfo = { openDetails(app.packageName) }, onUninstall = { beginUninstall(setOf(app.packageName)) }, hiddenMode = hiddenMode)
                    }
                    if (filtered.isEmpty()) item {
                        Card(colors = CardDefaults.cardColors(containerColor = CardColor), shape = RoundedCornerShape(15.dp)) {
                            Text(if (hiddenMode) "No se encontraron aplicaciones ocultas" else "No se detectaron apps con esos permisos.", color = White, modifier = Modifier.fillMaxWidth().padding(22.dp))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = ::runScan, modifier = Modifier.weight(1f)) { Text("ANALIZAR DE NUEVO", color = Mint, fontSize = 12.sp) }
                    Button(onClick = { finish() }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF071A18))) { Text("ACEPTAR") }
                }
            }
        }
    }

    @Composable
    private fun Header(title: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { finish() }) { Icon(Icons.Default.ArrowBack, contentDescription = "Volver", tint = White) }
            Text(title, color = Mint, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        }
    }

    private fun openDetails(packageName: String) {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
    }
}

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun ToolAppRow(
    app: ToolApp,
    selected: Boolean,
    showCheckbox: Boolean,
    onClick: () -> Unit,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    hiddenMode: Boolean = false
) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = CardColor), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.ui.viewinterop.AndroidView(factory = { ImageView(it).apply { setImageDrawable(runCatching { app.info.loadIcon(context.packageManager) }.getOrNull()) } }, modifier = Modifier.size(38.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.label, color = White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (showCheckbox) "${app.packageName} · ${formatSize(app.sizeBytes)}" else app.packageName, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (showCheckbox) Checkbox(checked = selected, onCheckedChange = { onClick() })
            }
            if (app.risks.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(if (app.highRisk) "Riesgo Alto" else "Riesgo Medio", color = if (app.highRisk) Color(0xFFFF8A80) else Color(0xFFFFD180), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 5.dp)) {
                    app.risks.forEach { risk ->
                        Text(risk, color = Mint, fontSize = 10.sp, modifier = Modifier.clip(CircleShape).background(Color(0x332BB99A)).padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onInfo) { Text("Información", color = Muted, fontSize = 11.sp) }
                TextButton(onClick = onUninstall) { Text("Desinstalar", color = Mint, fontSize = 11.sp) }
            }
        }
    }
}

private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace("\\p{Mn}+".toRegex(), "").lowercase(Locale.ROOT).trim()

private fun formatSize(bytes: Long): String = if (bytes >= 1_000_000) "%.1f MB".format(Locale.ROOT, bytes / 1_000_000.0) else "${bytes / 1_000} KB"

internal val Background = Color(0xFF121518)
internal val CardColor = Color(0xFF1B2026)
internal val White = Color(0xFFF1F5F9)
internal val Muted = Color(0xFFA5AFBC)
internal val Mint = Color(0xFF4EE2C0)
