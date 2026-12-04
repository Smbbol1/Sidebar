package com.example.smartedgesidebar

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.Settings.Secure
import android.view.accessibility.AccessibilityManager
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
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

private const val AUDIT_PREFS = "smart_edge_security_audit"
private const val AUDIT_TRUSTED = "trusted_packages"

private enum class AuditRisk(val title: String, val color: Color, val order: Int) {
    HIGH("Riesgo alto", Color(0xFFFF6B6B), 0),
    MEDIUM("Riesgo medio", Color(0xFFFFA45B), 1),
    MODERATE("Riesgo moderado", Color(0xFFFFD166), 2),
    LOW("Riesgo bajo", Color(0xFF65D69A), 3)
}

private enum class AuditPermission(val title: String, val short: String) {
    ACCESSIBILITY("Accesibilidad", "Accesibilidad"),
    OVERLAY("Superposición", "Superposición"),
    SMS("SMS", "SMS"),
    NOTIFICATIONS("Acceso a notificaciones", "Notificaciones"),
    DEVICE_ADMIN("Administrador de dispositivo", "Admin dispositivo"),
    INSTALL_UNKNOWN("Instalar apps desconocidas", "Instalar APK"),
    HARDWARE("Hardware / datos", "Hardware / datos")
}

private data class AuditedApp(
    val packageName: String,
    val label: String,
    val info: ApplicationInfo,
    val installerLabel: String,
    val externalInstall: Boolean,
    val active: Set<AuditPermission>,
    val hardwareLabels: List<String>,
    val risk: AuditRisk,
    val trusted: Boolean
)

class AuditAppsActivity : ComponentActivity() {
    private var appRows by mutableStateOf<List<AuditedApp>>(emptyList())
    private var isScanning by mutableStateOf(false)
    private var scanProgress by mutableStateOf(0)
    private var includeSystemApps by mutableStateOf(false)
    private var searchText by mutableStateOf("")
    private var selectedFilter by mutableStateOf("all")
    private var needsRefresh by mutableStateOf(false)
    private var trustedPackages = emptySet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        trustedPackages = getSharedPreferences(AUDIT_PREFS, MODE_PRIVATE)
            .getStringSet(AUDIT_TRUSTED, emptySet())?.toSet() ?: emptySet()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Mint, secondary = Mint, background = Background, surface = CardColor, onBackground = White, onSurface = White)) {
                AuditScreen()
            }
        }
        scanApps()
    }

    override fun onResume() {
        super.onResume()
        if (needsRefresh) {
            needsRefresh = false
            scanApps()
        }
    }

    private fun scanApps() {
        if (isScanning) return
        isScanning = true
        scanProgress = 0
        val showSystem = includeSystemApps
        lifecycleScope.launch {
            val results = withContext(Dispatchers.IO) {
                val pm = packageManager
                val installed = installedApplications(pm)
                val candidates = installed.filter { info ->
                    info.packageName != packageName &&
                        (showSystem || info.flags and ApplicationInfo.FLAG_SYSTEM == 0)
                }
                val accessibilityPkgs = enabledAccessibilityPackages()
                val notificationPkgs = enabledNotificationPackages()
                val admins = activeAdminPackages()
                val output = ArrayList<AuditedApp>(candidates.size)
                candidates.forEachIndexed { index, info ->
                    val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                    val granted = grantedPermissions(pm, info.packageName)
                    val active = linkedSetOf<AuditPermission>()
                    val hardware = mutableListOf<String>()
                    if (info.packageName in accessibilityPkgs) active += AuditPermission.ACCESSIBILITY
                    if (appOpAllowed(info, AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW)) active += AuditPermission.OVERLAY
                    if (info.packageName in notificationPkgs) active += AuditPermission.NOTIFICATIONS
                    if (info.packageName in admins) active += AuditPermission.DEVICE_ADMIN
                    val mayInstall = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        appOpAllowed(info, "android:request_install_packages")
                    if (mayInstall) active += AuditPermission.INSTALL_UNKNOWN
                    if ("android.permission.READ_SMS" in granted || "android.permission.RECEIVE_SMS" in granted) active += AuditPermission.SMS

                    val hardwareGroups = listOf(
                        "Cámara" to setOf("android.permission.CAMERA"),
                        "Micrófono" to setOf("android.permission.RECORD_AUDIO"),
                        "Memoria" to setOf(
                            "android.permission.READ_EXTERNAL_STORAGE",
                            "android.permission.READ_MEDIA_IMAGES",
                            "android.permission.READ_MEDIA_VIDEO",
                            "android.permission.READ_MEDIA_AUDIO",
                            "android.permission.MANAGE_EXTERNAL_STORAGE"
                        ),
                        "Registro de llamadas" to setOf("android.permission.READ_CALL_LOG"),
                        "Ubicación en segundo plano" to setOf("android.permission.ACCESS_BACKGROUND_LOCATION")
                    )
                    hardwareGroups.forEach { (label, permissions) -> if (granted.any { it in permissions }) hardware += label }
                    val storageActive = hardwareGroups.first { it.first == "Memoria" }.second.any { it in granted }
                    if (hardware.isNotEmpty()) active += AuditPermission.HARDWARE
                    val (installerLabel, external) = installerDetails(pm, info.packageName)
                    val risk = classifyRisk(active, hardware, external, storageActive)
                    output += AuditedApp(
                        packageName = info.packageName,
                        label = label,
                        info = info,
                        installerLabel = installerLabel,
                        externalInstall = external,
                        active = active,
                        hardwareLabels = hardware,
                        risk = risk,
                        trusted = info.packageName in trustedPackages
                    )
                    if (index % 10 == 0 || index == candidates.lastIndex) {
                        val progress = if (candidates.isEmpty()) 100 else ((index + 1) * 100 / candidates.size)
                        withContext(Dispatchers.Main) { scanProgress = progress }
                    }
                }
                output.sortedWith(compareBy<AuditedApp> { it.trusted }.thenBy { it.risk.order }.thenBy { it.label.lowercase(Locale.ROOT) })
            }
            appRows = results
            scanProgress = 100
            isScanning = false
        }
    }

    private fun installedApplications(pm: PackageManager): List<ApplicationInfo> = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }
    } catch (_: RuntimeException) { emptyList() }

    private fun enabledAccessibilityPackages(): Set<String> {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        return runCatching {
            manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .mapNotNull { it.resolveInfo?.serviceInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())
    }

    private fun enabledNotificationPackages(): Set<String> {
        val value = runCatching {
            Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        }.getOrDefault("")
        return value.split(':').mapNotNull { ComponentNameParser.packageName(it) }.toSet()
    }

    private fun activeAdminPackages(): Set<String> = runCatching {
        (getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager)
            .activeAdmins.orEmpty().map { it.packageName }.toSet()
    }.getOrDefault(emptySet())

    private fun appOpAllowed(info: ApplicationInfo, operation: String): Boolean = runCatching {
        @Suppress("DEPRECATION")
        (getSystemService(APP_OPS_SERVICE) as AppOpsManager)
            .checkOpNoThrow(operation, info.uid, info.packageName) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private fun grantedPermissions(pm: PackageManager, target: String): Set<String> = try {
        val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(target, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(target, PackageManager.GET_PERMISSIONS)
        }
        val requested = pkg.requestedPermissions ?: return emptySet()
        val flags = pkg.requestedPermissionsFlags ?: IntArray(requested.size)
        requested.indices.filter { index ->
            flags.getOrElse(index) { 0 } and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
        }.map { requested[it] }.toSet()
    } catch (_: RuntimeException) { emptySet() }

    private fun installerDetails(pm: PackageManager, target: String): Pair<String, Boolean> {
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(target).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(target)
            }
        }.getOrNull()
        val knownStores = setOf(
            "com.android.vending",
            "com.sec.android.app.samsungapps",
            "com.xiaomi.mipicks",
            "com.huawei.appmarket"
        )
        return when {
            installer == "com.android.vending" -> "Google Play" to false
            installer != null && installer in knownStores -> "Tienda oficial" to false
            installer.isNullOrBlank() -> "Origen no identificado" to false
            else -> "Fuente externa" to true
        }
    }

    private fun classifyRisk(
        active: Set<AuditPermission>,
        hardware: List<String>,
        externalInstall: Boolean,
        storageActive: Boolean
    ): AuditRisk {
        val activeControl = AuditPermission.OVERLAY in active || AuditPermission.INSTALL_UNKNOWN in active
        val sensitive = AuditPermission.SMS in active || AuditPermission.NOTIFICATIONS in active ||
            "Cámara" in hardware || "Micrófono" in hardware || storageActive
        if (AuditPermission.ACCESSIBILITY in active || AuditPermission.DEVICE_ADMIN in active) return AuditRisk.HIGH
        if (externalInstall && (AuditPermission.OVERLAY in active || AuditPermission.SMS in active || AuditPermission.NOTIFICATIONS in active)) return AuditRisk.HIGH
        if (activeControl && sensitive) return AuditRisk.HIGH
        if (AuditPermission.OVERLAY in active || AuditPermission.SMS in active ||
            AuditPermission.NOTIFICATIONS in active || AuditPermission.INSTALL_UNKNOWN in active ||
            "Registro de llamadas" in hardware) return AuditRisk.MEDIUM
        if (hardware.isNotEmpty()) return AuditRisk.MODERATE
        return AuditRisk.LOW
    }

    private fun toggleTrusted(row: AuditedApp) {
        trustedPackages = if (row.packageName in trustedPackages) trustedPackages - row.packageName else trustedPackages + row.packageName
        getSharedPreferences(AUDIT_PREFS, MODE_PRIVATE).edit().putStringSet(AUDIT_TRUSTED, trustedPackages).apply()
        appRows = appRows.map { it.copy(trusted = it.packageName in trustedPackages) }
    }

    private fun reviewPermission(row: AuditedApp, permission: AuditPermission) {
        val intent = when (permission) {
            AuditPermission.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            AuditPermission.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${row.packageName}"))
            AuditPermission.NOTIFICATIONS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            AuditPermission.DEVICE_ADMIN -> Intent("android.settings.DEVICE_ADMIN_SETTINGS")
            AuditPermission.INSTALL_UNKNOWN -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${row.packageName}"))
            } else appDetailsIntent(row.packageName)
            AuditPermission.SMS, AuditPermission.HARDWARE -> appDetailsIntent(row.packageName)
        }
        needsRefresh = true
        try {
            startActivity(intent)
        } catch (_: Exception) {
            try { startActivity(appDetailsIntent(row.packageName)) }
            catch (_: Exception) { Toast.makeText(this, "No se pudo abrir Ajustes para esta aplicación.", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun appDetailsIntent(target: String) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$target"))

    private fun requestUninstall(row: AuditedApp) {
        try {
            needsRefresh = true
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${row.packageName}")))
        } catch (_: Exception) {
            Toast.makeText(this, "Android no permitió abrir la confirmación del instalador.", Toast.LENGTH_SHORT).show()
        }
    }

    @Composable
    private fun AuditScreen() {
        val filtered = appRows.filter { row ->
            val matchesSearch = searchText.isBlank() || normalizeAudit(row.label).contains(normalizeAudit(searchText)) || normalizeAudit(row.packageName).contains(normalizeAudit(searchText))
            val matchesFilter = when (selectedFilter) {
                "trusted" -> row.trusted
                "all" -> !row.trusted
                "high" -> !row.trusted && row.risk == AuditRisk.HIGH
                "medium" -> !row.trusted && row.risk == AuditRisk.MEDIUM
                "moderate" -> !row.trusted && row.risk == AuditRisk.MODERATE
                "low" -> !row.trusted && row.risk == AuditRisk.LOW
                else -> true
            }
            matchesSearch && matchesFilter
        }
        Column(Modifier.fillMaxSize().background(Background).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { finish() }) { Icon(Icons.Default.ArrowBack, contentDescription = "Volver", tint = White) }
                Icon(Icons.Default.Security, contentDescription = null, tint = Mint, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Auditoría de Apps", color = Mint, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Revisión local de permisos y procedencia", color = Muted, fontSize = 11.sp)
                }
                IconButton(onClick = ::scanApps, enabled = !isScanning) { Icon(Icons.Default.Refresh, contentDescription = "Volver a analizar", tint = Mint) }
            }
            Text("La clasificación es orientativa. Para cambiar permisos, Ajustes del sistema solicitará tu intervención.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Checkbox(checked = includeSystemApps, onCheckedChange = { includeSystemApps = it; scanApps() })
                Text("Incluir apps del sistema", color = White, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text("${appRows.size} apps", color = Muted, fontSize = 11.sp)
            }
            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Buscar por nombre o paquete") }
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "Apps", "high" to "Alto", "medium" to "Medio", "moderate" to "Moderado", "low" to "Bajo", "trusted" to "Confiables").forEach { (id, title) ->
                    FilterChip(selected = selectedFilter == id, onClick = { selectedFilter = id }, label = { Text(title, fontSize = 11.sp) })
                }
            }
            PermissionLegend()
            if (isScanning) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(progress = { scanProgress / 100f }, color = Mint)
                    Spacer(Modifier.height(12.dp))
                    Text("Analizando permisos… $scanProgress%", color = White)
                }
            } else if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No hay aplicaciones en este filtro.", color = Muted)
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.packageName }) { row ->
                        AuditAppCard(
                            row = row,
                            onTrust = { toggleTrusted(row) },
                            onReview = { permission -> reviewPermission(row, permission) },
                            onUninstall = { requestUninstall(row) }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun PermissionLegend() {
        Text("Permisos activos: ✓ · — = no concedido. Desliza horizontalmente para ver las columnas.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp))
    }
}

@Composable
private fun AuditAppCard(
    row: AuditedApp,
    onTrust: () -> Unit,
    onReview: (AuditPermission) -> Unit,
    onUninstall: () -> Unit
) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = CardColor), shape = RoundedCornerShape(15.dp)) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ImageView(it).apply { setImageDrawable(runCatching { row.info.loadIcon(context.packageManager) }.getOrNull()) } },
                    modifier = Modifier.size(38.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.label, color = White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(row.packageName, color = Muted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(row.installerLabel, color = if (row.externalInstall) Color(0xFFFF8A80) else Muted, fontSize = 10.sp)
                }
                Text(row.risk.title, color = row.risk.color, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.clip(CircleShape).background(row.risk.color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 5.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onTrust) { Text(if (row.trusted) "Confiable ✓" else "Marcar confiable", color = if (row.trusted) Mint else Muted, fontSize = 10.sp) }
                TextButton(onClick = onUninstall) { Text("Desinstalar…", color = Color(0xFFFFB4AB), fontSize = 10.sp) }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                AuditPermission.entries.forEach { permission ->
                    val granted = permission in row.active
                    Column(
                        Modifier.width(if (permission == AuditPermission.HARDWARE) 112.dp else 82.dp)
                            .clip(RoundedCornerShape(9.dp)).background(Color(0xFF12171C)).padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(permission.short, color = Muted, fontSize = 9.sp, minLines = 2, maxLines = 2)
                        Text(if (granted) "✓" else "—", color = if (granted) Mint else Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        if (permission == AuditPermission.HARDWARE && granted) {
                            Text(row.hardwareLabels.joinToString(", "), color = White, fontSize = 8.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                        if (granted) TextButton(onClick = { onReview(permission) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 3.dp, vertical = 0.dp), modifier = Modifier.height(27.dp)) {
                            Text("Revisar", color = Mint, fontSize = 9.sp)
                        } else Spacer(Modifier.height(27.dp))
                    }
                }
            }
            Text("Neutralizar y revocar automáticamente están desactivados: revisa cada cambio en Ajustes del sistema.", color = Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private object ComponentNameParser {
    fun packageName(flattened: String): String? {
        val separator = flattened.indexOf('/')
        return if (separator > 0) flattened.substring(0, separator) else null
    }
}

private fun normalizeAudit(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace("\\p{Mn}+".toRegex(), "")
    .lowercase(Locale.ROOT)
    .trim()
