package com.example.smartedgesidebar

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class UninstallGridApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap,
    val totalTimeMs: Long,
    val lastUsedMs: Long,
    val firstInstallMs: Long,
    val isSystemApp: Boolean
)

class BatchUninstallActivity : ComponentActivity() {
    private var apps by mutableStateOf<List<UninstallGridApp>>(emptyList())
    private var selectedPackages by mutableStateOf<Set<String>>(emptySet())
    private var filterMode by mutableStateOf(2)
    private var columnCount by mutableStateOf(3)
    private var searchQuery by mutableStateOf("")
    private var loading by mutableStateOf(true)
    private var usageGranted by mutableStateOf(false)

    private val packageRemovedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pkg = intent?.data?.schemeSpecificPart ?: return
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            apps = apps.filterNot { it.packageName == pkg }
            selectedPackages = selectedPackages - pkg
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        columnCount = getSharedPreferences("smart_edge_preferences", Context.MODE_PRIVATE)
            .getInt("batch_uninstall_columns", 3).coerceIn(1, 4)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF4EE2C0), background = Color(0xFF0E1116), surface = Color(0xFF171C24))) {
                BatchUninstallScreen()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageRemovedReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(packageRemovedReceiver, filter)
        }
    }

    override fun onStop() {
        runCatching { unregisterReceiver(packageRemovedReceiver) }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        usageGranted = hasUsagePermission()
        reloadApps()
        window?.decorView?.postDelayed({ reloadApps() }, 1200L)
    }

    private fun hasUsagePermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun reloadApps() {
        loading = true
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { loadUserUninstallableApps() }
            apps = loaded
            selectedPackages = selectedPackages.intersect(loaded.map { it.packageName }.toSet())
            loading = false
        }
    }

    private fun loadUserUninstallableApps(): List<UninstallGridApp> {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val now = System.currentTimeMillis()
        val yearAgo = now - 365L * 24L * 60L * 60L * 1000L
        val statsMap = if (usageGranted && usm != null) {
            runCatching { usm.queryAndAggregateUsageStats(yearAgo, now) }.getOrDefault(emptyMap())
        } else emptyMap()
        val installed = runCatching { packageManager.getInstalledApplications(0) }.getOrDefault(emptyList())
        return installed.filter { info ->
            val pkg = info.packageName
            info.enabled && pkg != packageName && !CloseAppsStore.isHardExcluded(this, pkg) &&
                packageManager.getLaunchIntentForPackage(pkg) != null
        }.map { info ->
            val pkg = info.packageName
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val label = runCatching { packageManager.getApplicationLabel(info).toString() }.getOrDefault(pkg)
            val bmp = runCatching { info.loadIcon(packageManager).toBitmap(112, 112).asImageBitmap() }
                .getOrElse { ImageBitmap(1, 1) }
            val pkgInfo = runCatching { packageManager.getPackageInfo(pkg, 0) }.getOrNull()
            val installTime = pkgInfo?.firstInstallTime ?: 0L
            val st = statsMap[pkg]
            UninstallGridApp(pkg, label, bmp, st?.totalTimeInForeground ?: 0L, st?.lastTimeUsed ?: 0L, installTime, isSystem)
        }
    }

    private fun openTargetApp(pkg: String) {
        val launch = packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch != null) {
            runCatching { startActivity(launch) }.onFailure {
                Toast.makeText(this, "No se pudo abrir la aplicación.", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Esta aplicación no tiene pantalla de inicio.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppDetails(pkg: String) {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            Toast.makeText(this, "No se pudo abrir la información de la app.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatAppSubtitle(app: UninstallGridApp): String {
        return when (filterMode) {
            1 -> if (!usageGranted) "Sin permiso" else if (app.totalTimeMs <= 0L) "Sin uso" else {
                val mins = app.totalTimeMs / 60000L
                when {
                    mins < 1L -> "< 1 min"
                    mins < 60L -> "$mins min"
                    else -> "${mins / 60L} h ${mins % 60L} m"
                }
            }
            2 -> if (app.firstInstallMs <= 0L) "" else {
                val days = ((System.currentTimeMillis() - app.firstInstallMs) / 86400000L).coerceAtLeast(0L)
                when {
                    days == 0L -> "Hoy"
                    days == 1L -> "Ayer"
                    days < 30L -> "Hace $days d"
                    else -> java.text.SimpleDateFormat("dd/MM/yy", java.util.Locale.getDefault()).format(java.util.Date(app.firstInstallMs))
                }
            }
            3 -> "Sistema"
            else -> ""
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun BatchUninstallScreen() {
        var menuExpanded by remember { mutableStateOf(false) }
        val filterTitles = listOf("Instaladas (A → Z)", "Instaladas (Menor uso)", "Instaladas (Más recientes)", "Apps del sistema")
        val displayed = remember(apps, filterMode, searchQuery) {
            val q = searchQuery.trim().lowercase()
            val byGroup = if (filterMode == 3) apps.filter { it.isSystemApp } else apps.filter { !it.isSystemApp }
            val filtered = if (q.isEmpty()) byGroup else byGroup.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
            when (filterMode) {
                1 -> filtered.sortedWith(compareBy<UninstallGridApp> { it.totalTimeMs }.thenBy { it.lastUsedMs }.thenBy { it.label.lowercase() })
                2 -> filtered.sortedByDescending { it.firstInstallMs }
                else -> filtered.sortedBy { it.label.lowercase() }
            }
        }
        Scaffold(
            containerColor = Color(0xFF0E1116),
            topBar = {
                Column(Modifier.fillMaxWidth().background(Color(0xFF141820)).padding(top = 8.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { finish() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
                        }
                        Text(
                            text = if (selectedPackages.isEmpty()) "Desinstalar (${displayed.size})" else "${selectedPackages.size} seleccionada(s)",
                            color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                        )
                        if (selectedPackages.isNotEmpty()) {
                            TextButton(onClick = { selectedPackages = emptySet() }) {
                                Text("Limpiar", color = Color(0xFF4EE2C0), fontSize = 13.sp)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        placeholder = { Text("Buscar aplicación...", color = Color(0xFF8A94A6), fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF8A94A6)) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {{
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFF8A94A6))
                            }
                        }} else null,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { menuExpanded = true },
                                border = BorderStroke(1.dp, Color(0xFF2D3542)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(38.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Text(filterTitles[filterMode], color = Color(0xFF4EE2C0), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = Color(0xFF4EE2C0))
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = Color(0xFF1B212C)) {
                                filterTitles.forEachIndexed { idx, title ->
                                    DropdownMenuItem(
                                        text = { Text(title, color = if (idx == filterMode) Color(0xFF4EE2C0) else Color.White, fontSize = 13.sp) },
                                        onClick = { filterMode = idx; menuExpanded = false }
                                    )
                                }
                            }
                        }
                        Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF1B212C)).padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            listOf(1, 2, 3, 4).forEach { cols ->
                                val active = columnCount == cols
                                Box(
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (active) Color(0xFF4EE2C0) else Color.Transparent)
                                        .clickable {
                                            columnCount = cols
                                            getSharedPreferences("smart_edge_preferences", Context.MODE_PRIVATE).edit().putInt("batch_uninstall_columns", cols).apply()
                                        }.padding(horizontal = 8.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("${cols}c", color = if (active) Color(0xFF0E1116) else Color(0xFF9AA4B2), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    if (filterMode == 1 && !usageGranted) {
                        Row(
                            Modifier.fillMaxWidth().background(Color(0xFF262016)).padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Activa el acceso a datos de uso para ordenar por frecuencia real.", color = Color(0xFFFCD34D), fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                            }) { Text("Activar", color = Color(0xFF4EE2C0), fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            },
            bottomBar = {
                if (selectedPackages.isNotEmpty()) {
                    Surface(color = Color(0xFF141820), shadowElevation = 10.dp) {
                        Button(
                            onClick = {
                                val batch = selectedPackages.toList()
                                SmartEdgeAccessibilityService.startCleanUninstallBatch(this@BatchUninstallActivity, batch)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = Color.White),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().padding(14.dp).height(52.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Desinstalar (${selectedPackages.size})", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        ) { padding ->
            if (loading) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF4EE2C0))
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columnCount),
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(displayed, key = { it.packageName }) { app ->
                        val isSelected = app.packageName in selectedPackages
                        val subtitle = formatAppSubtitle(app)
                        var itemMenuExpanded by remember(app.packageName) { mutableStateOf(false) }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            val cardModifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) Color(0x2E4EE2C0) else Color(0xFF141820))
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) Color(0xFF4EE2C0) else Color(0xFF222834),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .combinedClickable(
                                    onClick = {
                                        selectedPackages = if (isSelected) selectedPackages - app.packageName else selectedPackages + app.packageName
                                    },
                                    onLongClick = { itemMenuExpanded = true }
                                )
                            if (columnCount == 1) {
                            Row(
                                modifier = cardModifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = if (subtitle.isNotEmpty()) "$subtitle · ${app.packageName}" else app.packageName,
                                        color = Color(0xFF8A94A6), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSelected) {
                                    Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF4EE2C0)), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF0E1116), modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = cardModifier.padding(vertical = 8.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box {
                                    Image(
                                        bitmap = app.icon,
                                        contentDescription = app.label,
                                        modifier = Modifier.size(if (columnCount == 2) 60.dp else 52.dp).clip(RoundedCornerShape(16.dp))
                                    )
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier.size(20.dp).align(Alignment.TopEnd).clip(CircleShape).background(Color(0xFF4EE2C0)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF0E1116), modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = app.label,
                                    color = Color.White,
                                    fontSize = if (columnCount == 2) 13.sp else 11.sp,
                                    lineHeight = if (columnCount == 2) 16.sp else 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (subtitle.isNotEmpty()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(text = subtitle, color = Color(0xFF4EE2C0), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                }
                            }
                        }
                            DropdownMenu(
                                expanded = itemMenuExpanded,
                                onDismissRequest = { itemMenuExpanded = false },
                                containerColor = Color(0xFF1B212C)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Abrir aplicación", color = Color.White, fontSize = 13.sp) },
                                    onClick = {
                                        itemMenuExpanded = false
                                        openTargetApp(app.packageName)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Información", color = Color(0xFF4EE2C0), fontSize = 13.sp) },
                                    onClick = {
                                        itemMenuExpanded = false
                                        openAppDetails(app.packageName)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
