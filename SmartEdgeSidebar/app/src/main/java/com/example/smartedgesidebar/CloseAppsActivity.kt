package com.example.smartedgesidebar

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.app.ActivityManager
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.Normalizer
import java.util.Locale

internal const val EXTRA_STOPPED_PACKAGES = "extra_stopped_packages"

private data class CloseableApp(
    val packageName: String,
    val label: String,
    val system: Boolean,
    val info: ApplicationInfo
)

private data class MemorySnapshot(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val launchedApps: Int? = null,
    val recentPackages: Set<String> = emptySet()
) {
    val percentage: Int get() = if (totalBytes <= 0) 0 else ((usedBytes.toDouble() / totalBytes) * 100).toInt().coerceIn(0, 100)
}

private enum class AppFilter(val label: String) {
    ALL("Todas"), USER("Usuario"), SYSTEM("Sistema")
}

private enum class ManagerPage(val title: String) {
    EXCEPTIONS("Lista de excepciones"), CUSTOM("Listas personalizadas"), PROTECTED("Aplicaciones no cerrables")
}

class CloseAppsActivity : ComponentActivity() {
    private var installedApps by mutableStateOf<List<CloseableApp>>(emptyList())
    private var memory by mutableStateOf(MemorySnapshot())
    private var usageAccessGranted by mutableStateOf(false)
    private var completedPackages by mutableStateOf(setOf<String>())
    private var lastUsageQueryAt = 0L
    private val refreshHandler = Handler(Looper.getMainLooper())
    private val periodicRefresh = object : Runnable {
        override fun run() {
            if (!isFinishing) {
                refreshMemory()
                refreshHandler.postDelayed(this, 3_000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        completedPackages = intent.getStringArrayListExtra(EXTRA_STOPPED_PACKAGES).orEmpty().toSet()
        refreshCatalog()
        refreshMemory()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = CyanAccent,
                secondary = MintAccent,
                background = DeepBackground,
                surface = CardBackground,
                onBackground = TextPrimary,
                onSurface = TextPrimary
            )) {
                CloseAppsScreen(
                    apps = installedApps,
                    memory = memory,
                    usageAccessGranted = usageAccessGranted,
                    completedPackages = completedPackages,
                    onRequestUsageAccess = ::openUsageAccessSettings,
                    onStartClose = ::startCloseRequest,
                    onStartCache = ::startCacheRequest,
                    onCompletedApplied = { completedPackages = emptySet() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshMemory()
        refreshHandler.removeCallbacks(periodicRefresh)
        refreshHandler.postDelayed(periodicRefresh, 3_000L)
    }

    override fun onPause() {
        refreshHandler.removeCallbacks(periodicRefresh)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val stopped = intent.getStringArrayListExtra(EXTRA_STOPPED_PACKAGES).orEmpty().toSet()
        completedPackages = stopped
        refreshMemory()
    }

    private fun refreshCatalog() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val pm = packageManager
                val infos = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getInstalledApplications(0)
                    }
                } catch (_: RuntimeException) {
                    emptyList()
                }
                infos.asSequence()
                    .filter { info ->
                        val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.packageName)
                        !CloseAppsStore.isHardExcluded(this@CloseAppsActivity, info.packageName, label)
                    }
                    .map { info ->
                        val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.packageName)
                        CloseableApp(info.packageName, label, info.flags and ApplicationInfo.FLAG_SYSTEM != 0, info)
                    }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                    .toList()
            }
            installedApps = loaded
        }
    }

    private fun refreshMemory() {
        val manager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        val hasAccess = hasUsageAccess()
        var launchedCount = memory.launchedApps
        var recentPackages = memory.recentPackages
        val elapsed = SystemClock.elapsedRealtime()
        if (!hasAccess) {
            launchedCount = null
            recentPackages = emptySet()
            lastUsageQueryAt = 0L
        } else if (!usageAccessGranted || lastUsageQueryAt == 0L || elapsed - lastUsageQueryAt >= 30_000L) {
            val usageSnapshot = runCatching {
                val usageManager = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
                val end = System.currentTimeMillis()
                val begin = end - 24L * 60L * 60L * 1000L
                usageManager.queryAndAggregateUsageStats(begin, end).values
                    .filter { it.lastTimeUsed >= begin && it.totalTimeInForeground > 0L }
                    .map { it.packageName }
                    .filterNot { packageName ->
                        val label = installedApps.firstOrNull { it.packageName == packageName }?.label.orEmpty()
                        CloseAppsStore.isHardExcluded(this, packageName, label)
                    }
                    .toSet()
            }.getOrNull()
            recentPackages = usageSnapshot.orEmpty()
            launchedCount = recentPackages.size
            lastUsageQueryAt = elapsed
        }
        usageAccessGranted = hasAccess
        memory = MemorySnapshot(
            totalBytes = info.totalMem.coerceAtLeast(0L),
            usedBytes = (info.totalMem - info.availMem).coerceAtLeast(0L),
            availableBytes = info.availMem.coerceAtLeast(0L),
            launchedApps = launchedCount,
            recentPackages = recentPackages
        )
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        return try {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    private fun openUsageAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "No se pudieron abrir los ajustes de acceso al uso.", Toast.LENGTH_LONG).show()
        }
    }

    private fun startCloseRequest(packages: Set<String>) {
        if (packages.isEmpty()) return
        SmartEdgeAccessibilityService.startForceStop(this, packages.toList())
    }

    private fun startCacheRequest(packages: Set<String>) {
        if (packages.isEmpty()) return
        SmartEdgeAccessibilityService.startCacheForPackages(this, packages.toList(), returnToCloseApps = true)
    }

    companion object {
    }
}

@Composable
private fun CloseAppsScreen(
    apps: List<CloseableApp>,
    memory: MemorySnapshot,
    usageAccessGranted: Boolean,
    completedPackages: Set<String>,
    onRequestUsageAccess: () -> Unit,
    onStartClose: (Set<String>) -> Unit,
    onStartCache: (Set<String>) -> Unit,
    onCompletedApplied: () -> Unit
) {
    val context = LocalContext.current
    var selectedPackages by remember { mutableStateOf(setOf<String>()) }
    var filter by remember { mutableStateOf(AppFilter.ALL) }
    var filterMenu by remember { mutableStateOf(false) }
    var managerMenu by remember { mutableStateOf(false) }
    var managerPage by remember { mutableStateOf<ManagerPage?>(null) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var askUsageAccess by remember { mutableStateOf(!usageAccessGranted) }

    val exceptions = CloseAppsStore.exceptions(context)
    val notClosable = CloseAppsStore.notClosable(context)
    LaunchedEffect(completedPackages) {
        if (completedPackages.isNotEmpty()) {
            selectedPackages = selectedPackages - completedPackages
            onCompletedApplied()
        }
    }
    val allFiltered = remember(apps, filter, searchText, exceptions) {
        apps.filter { app ->
            val typeMatches = when (filter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.system
                AppFilter.SYSTEM -> app.system
            }
            typeMatches && (searchText.isBlank() || app.label.contains(searchText, true) || app.packageName.contains(searchText, true))
        }
    }
    val eligibleVisible = allFiltered.filter {
        !CloseAppsStore.isProtected(context, it.info) && it.packageName !in exceptions && it.packageName !in notClosable
    }
    val quickEligiblePackages = apps.asSequence()
        .filter { it.packageName in memory.recentPackages }
        .filter { app ->
            !CloseAppsStore.isHardExcluded(context, app.packageName, app.label) &&
                !CloseAppsStore.isProtected(context, app.info) && app.packageName !in exceptions
        }
        .map { it.packageName }
        .toSet()
    val quickClosePackages = quickEligiblePackages - notClosable

    if (askUsageAccess && !usageAccessGranted) {
        AlertDialog(
            onDismissRequest = { askUsageAccess = false },
            containerColor = CardBackground,
            title = { Text("Acceso a datos de uso", color = TextPrimary) },
            text = { Text("Para contar las aplicaciones utilizadas durante las últimas 24 horas, permite Acceso a datos de uso. La medición de RAM y el cierre de apps funcionan aunque lo omitas.", color = TextSecondary) },
            confirmButton = { TextButton(onClick = { askUsageAccess = false; onRequestUsageAccess() }) { Text("Abrir ajustes") } },
            dismissButton = { TextButton(onClick = { askUsageAccess = false }) { Text("Ahora no") } }
        )
    }

    managerPage?.let { page ->
        ManagerDialog(
            page = page,
            apps = apps,
            selectedPackages = selectedPackages,
            onSelectCustomList = { packages -> selectedPackages = packages.filter { pkg ->
                val app = apps.firstOrNull { it.packageName == pkg }
                app != null && !CloseAppsStore.isProtected(context, app.info) && pkg !in CloseAppsStore.exceptions(context) && pkg !in CloseAppsStore.notClosable(context)
            }.toSet() },
            onDismiss = { managerPage = null },
            onSelectionChanged = { selectedPackages = it }
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = DeepBackground) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Text(
                text = "Cerrar aplicaciones",
                color = CyanAccent,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 14.dp)
            )
            RamStatisticsCard(
                memory = memory,
                usageAccessGranted = usageAccessGranted,
                quickCloseCount = quickEligiblePackages.size,
                onRequestUsageAccess = { askUsageAccess = true },
                onQuickClose = { onStartClose(quickClosePackages) },
                onQuickCache = { onStartCache(quickEligiblePackages) }
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box {
                    TextButton(onClick = { filterMenu = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) {
                        Text(filter.label, color = TextPrimary, maxLines = 1)
                    }
                    DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }, modifier = Modifier.background(CardBackground)) {
                        AppFilter.entries.forEach { item ->
                            DropdownMenuItem(text = { Text(item.label, color = TextPrimary) }, onClick = { filter = item; filterMenu = false })
                        }
                    }
                }
                Box {
                    IconButton(onClick = { managerMenu = true }) {
                        Icon(Icons.Default.GridView, contentDescription = "Administrar listas", tint = TextPrimary)
                    }
                    DropdownMenu(expanded = managerMenu, onDismissRequest = { managerMenu = false }, modifier = Modifier.background(CardBackground)) {
                        listOf(ManagerPage.EXCEPTIONS, ManagerPage.CUSTOM, ManagerPage.PROTECTED).forEach { page ->
                            DropdownMenuItem(text = { Text(page.title, color = TextPrimary) }, onClick = { managerMenu = false; managerPage = page })
                        }
                    }
                }
                IconButton(onClick = { searchVisible = !searchVisible; if (!searchVisible) searchText = "" }) {
                    Icon(if (searchVisible) Icons.Default.Close else Icons.Default.Search, contentDescription = "Buscar", tint = TextPrimary)
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                    val allSelected = eligibleVisible.isNotEmpty() && eligibleVisible.all { it.packageName in selectedPackages }
                    selectedPackages = if (allSelected) selectedPackages - eligibleVisible.map { it.packageName }.toSet()
                    else selectedPackages + eligibleVisible.map { it.packageName }
                }) {
                    Checkbox(
                        checked = eligibleVisible.isNotEmpty() && eligibleVisible.all { it.packageName in selectedPackages },
                        onCheckedChange = {
                            val visible = eligibleVisible.map { it.packageName }.toSet()
                            selectedPackages = if (it) selectedPackages + visible else selectedPackages - visible
                        }
                    )
                    Text("Todas", color = TextSecondary, fontSize = 12.sp)
                }
            }
            if (searchVisible) {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    singleLine = true,
                    placeholder = { Text("Buscar aplicación", color = TextSecondary) },
                    textStyle = androidx.compose.ui.text.TextStyle(color = TextPrimary),
                    shape = RoundedCornerShape(12.dp)
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp, bottom = 12.dp)
            ) {
                items(allFiltered, key = { it.packageName }) { app ->
                    val protected = CloseAppsStore.isProtected(context, app.info)
                    val excluded = app.packageName in exceptions
                    val notSupported = app.packageName in notClosable
                    CloseAppRow(
                        app = app,
                        checked = app.packageName in selectedPackages,
                        disabled = protected || excluded || notSupported,
                        disabledHint = when {
                            protected -> "Protegida por Android"
                            excluded -> "En lista de excepciones"
                            notSupported -> "Android no permite detenerla"
                            else -> null
                        },
                        onCheckedChange = { checked -> selectedPackages = if (checked) selectedPackages + app.packageName else selectedPackages - app.packageName },
                        onDetails = { openAppDetails(context, app.packageName) },
                        onException = {
                            CloseAppsStore.setException(context, app.packageName, !excluded)
                            selectedPackages = selectedPackages - app.packageName
                        }
                    )
                }
                if (allFiltered.isEmpty()) item { Text("No se encontraron aplicaciones.", color = TextSecondary, modifier = Modifier.padding(20.dp)) }
            }
            if (selectedPackages.isNotEmpty()) {
                Button(
                    onClick = { onStartClose(selectedPackages.toSet()) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp).height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color(0xFF071A1A))
                ) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("CERRAR APLICACIONES (${selectedPackages.size})", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            } else {
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun RamStatisticsCard(
    memory: MemorySnapshot,
    usageAccessGranted: Boolean,
    quickCloseCount: Int,
    onRequestUsageAccess: () -> Unit,
    onQuickClose: () -> Unit,
    onQuickCache: () -> Unit
) {
    val used = memory.totalBytes.takeIf { it > 0L }?.let { memory.usedBytes.toFloat() / it }?.coerceIn(0f, 1f) ?: 0f
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text("Memoria RAM", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val strokeWidth = size.minDimension * 0.105f
                        drawArc(Color(0xFF343A43), -90f, 360f, false, style = Stroke(strokeWidth, cap = StrokeCap.Round))
                        if (used > 0f) drawArc(
                            Brush.sweepGradient(listOf(CyanAccent, MintAccent, Color(0xFF58C7E8), CyanAccent)),
                            -90f,
                            360f * used,
                            false,
                            style = Stroke(strokeWidth, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${memory.percentage}%", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("en uso", color = TextSecondary, fontSize = 11.sp)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    RamMetric("En uso", memory.usedBytes, used, CyanAccent)
                    RamMetric("Disponible", memory.availableBytes, 1f - used, MintAccent)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Apps, contentDescription = null, tint = Color(0xFF8EA0B5), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text("Aplicaciones iniciadas · últimas 24 h", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                if (usageAccessGranted) {
                    Text(memory.launchedApps?.toString() ?: "—", color = TextPrimary, fontWeight = FontWeight.Bold)
                } else {
                    TextButton(onClick = onRequestUsageAccess, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) {
                        Text("Permitir", color = CyanAccent, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onQuickClose,
                    enabled = quickCloseCount > 0,
                    modifier = Modifier.weight(1f).height(42.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MintAccent, contentColor = Color(0xFF071A18), disabledContainerColor = Color(0xFF353D43), disabledContentColor = Color(0xFF87929D))
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Cerrar · $quickCloseCount", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Button(
                    onClick = onQuickCache,
                    enabled = quickCloseCount > 0,
                    modifier = Modifier.weight(1f).height(42.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MintAccent, contentColor = Color(0xFF071A18), disabledContainerColor = Color(0xFF353D43), disabledContentColor = Color(0xFF87929D))
                ) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Caché · $quickCloseCount", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun RamMetric(label: String, bytes: Long, fraction: Float, color: Color) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(formatGb(bytes), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            color = color,
            trackColor = Color(0xFF343A43)
        )
    }
}

@Composable
private fun CloseAppRow(
    app: CloseableApp,
    checked: Boolean,
    disabled: Boolean,
    disabledHint: String?,
    onCheckedChange: (Boolean) -> Unit,
    onDetails: () -> Unit,
    onException: () -> Unit
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF22272E))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { viewContext -> ImageView(viewContext).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageDrawable(runCatching { app.info.loadIcon(viewContext.packageManager) }.getOrNull())
                } },
                modifier = Modifier.size(38.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(disabledHint ?: app.packageName, color = if (disabled) Color(0xFF8E98A6) else TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Más opciones para ${app.label}", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, modifier = Modifier.background(CardBackground)) {
                    DropdownMenuItem(text = { Text("Información de la aplicación", color = TextPrimary) }, onClick = { menuExpanded = false; onDetails() })
                    DropdownMenuItem(text = { Text(if (app.packageName in CloseAppsStore.exceptions(context)) "Quitar de excepciones" else "Añadir a excepciones", color = TextPrimary) }, onClick = { menuExpanded = false; onException() })
                }
            }
            Checkbox(checked = checked, onCheckedChange = onCheckedChange, enabled = !disabled)
        }
    }
}

@Composable
private fun ManagerDialog(
    page: ManagerPage,
    apps: List<CloseableApp>,
    selectedPackages: Set<String>,
    onSelectCustomList: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    onSelectionChanged: (Set<String>) -> Unit
) {
    val context = LocalContext.current
    var exceptionPackages by remember { mutableStateOf(CloseAppsStore.exceptions(context)) }
    var savedLists by remember { mutableStateOf(CloseAppsStore.customLists(context)) }
    var listName by remember { mutableStateOf("") }
    var exceptionSearch by remember { mutableStateOf("") }
    var notClosablePackages by remember { mutableStateOf(CloseAppsStore.notClosable(context)) }
    val protectedApps = apps.filter { CloseAppsStore.isProtected(context, it.info) || it.packageName in notClosablePackages }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardBackground,
        title = { Text(page.title, color = TextPrimary, fontSize = 19.sp) },
        text = {
            when (page) {
                ManagerPage.EXCEPTIONS -> {
                    Column {
                        Text("Marca las aplicaciones que nunca deben incluirse en un cierre.", color = TextSecondary, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = exceptionSearch,
                            onValueChange = { exceptionSearch = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Buscar", tint = TextSecondary) },
                            placeholder = { Text("Buscar por nombre o paquete", color = TextSecondary, fontSize = 12.sp) },
                            textStyle = androidx.compose.ui.text.TextStyle(color = TextPrimary, fontSize = 13.sp),
                            shape = RoundedCornerShape(12.dp)
                        )
                        val query = normalizeSearchText(exceptionSearch)
                        val filteredApps = apps.filterNot {
                            CloseAppsStore.isProtected(context, it.info) || it.packageName in notClosablePackages ||
                                CloseAppsStore.isHardExcluded(context, it.packageName, it.label)
                        }.filter {
                            query.isBlank() || normalizeSearchText(it.label).contains(query) || normalizeSearchText(it.packageName).contains(query)
                        }
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(Modifier.heightIn(max = 410.dp)) {
                            items(filteredApps, key = { it.packageName }) { app ->
                                ManagerAppRow(app, app.packageName in exceptionPackages) { checked ->
                                    exceptionPackages = if (checked) exceptionPackages + app.packageName else exceptionPackages - app.packageName
                                    CloseAppsStore.setException(context, app.packageName, checked)
                                    onSelectionChanged(selectedPackages - app.packageName)
                                }
                            }
                        }
                    }
                }
                ManagerPage.CUSTOM -> {
                    Column {
                        Text("Guarda la selección actual o toca una lista para cargar sus aplicaciones.", color = TextSecondary, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = listName,
                            onValueChange = { listName = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Nombre de la lista") }
                        )
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                CloseAppsStore.saveCustomList(context, listName, selectedPackages)
                                savedLists = CloseAppsStore.customLists(context)
                                listName = ""
                            },
                            enabled = listName.isNotBlank() && selectedPackages.isNotEmpty()
                        ) { Text("Guardar selección (${selectedPackages.size})") }
                        LazyColumn(Modifier.heightIn(max = 300.dp)) {
                            items(savedLists.toList(), key = { it.first }) { (name, packages) ->
                                Row(Modifier.fillMaxWidth().clickable { onSelectCustomList(packages); onDismiss() }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Checklist, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${packages.size} aplicaciones", color = TextSecondary, fontSize = 11.sp)
                                    }
                                    IconButton(onClick = { CloseAppsStore.deleteCustomList(context, name); savedLists = CloseAppsStore.customLists(context) }) {
                                        Icon(Icons.Default.Close, contentDescription = "Eliminar lista", tint = TextSecondary)
                                    }
                                }
                            }
                            if (savedLists.isEmpty()) item { Text("Todavía no hay listas guardadas.", color = TextSecondary, modifier = Modifier.padding(vertical = 12.dp)) }
                        }
                    }
                }
                ManagerPage.PROTECTED -> {
                    Column {
                        Text("Incluye componentes centrales protegidos y aplicaciones en las que Android presentó Forzar detención deshabilitado. No se pueden seleccionar.", color = TextSecondary, fontSize = 12.sp)
                        if (notClosablePackages.isNotEmpty()) {
                            TextButton(onClick = {
                                CloseAppsStore.clearNotClosable(context)
                                notClosablePackages = emptySet()
                            }) { Text("Restablecer detecciones") }
                        }
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(Modifier.heightIn(max = 410.dp)) {
                            items(protectedApps, key = { it.packageName }) { app -> ManagerAppRow(app, true, enabled = false) { } }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } }
    )
}

@Composable
private fun ManagerAppRow(app: CloseableApp, checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(app.label, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.packageName, color = TextSecondary, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

private fun openAppDetails(context: android.content.Context, packageName: String) {
    try {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        Toast.makeText(context, "No se pudo abrir la información de la aplicación.", Toast.LENGTH_SHORT).show()
    }
}

private fun formatGb(bytes: Long): String {
    val symbols = DecimalFormatSymbols(Locale("es", "ES"))
    return DecimalFormat("0.00", symbols).format(bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)) + " GB"
}

private fun normalizeSearchText(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace("\\p{Mn}+".toRegex(), "")
    .lowercase(Locale.ROOT)
    .trim()

private val DeepBackground = Color(0xFF171A1F)
private val CardBackground = Color(0xFF22272E)
private val TextPrimary = Color(0xFFF3F6FA)
private val TextSecondary = Color(0xFFA5AFBC)
private val CyanAccent = Color(0xFF53D6CE)
private val MintAccent = Color(0xFF4EE2C0)
