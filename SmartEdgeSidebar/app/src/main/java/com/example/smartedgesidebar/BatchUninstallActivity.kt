package com.example.smartedgesidebar

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
    val lastUsedMs: Long
)

class BatchUninstallActivity : ComponentActivity() {
    private var apps by mutableStateOf<List<UninstallGridApp>>(emptyList())
    private var selectedPackages by mutableStateOf<Set<String>>(emptySet())
    private var activeTab by mutableStateOf(0)
    private var searchQuery by mutableStateOf("")
    private var loading by mutableStateOf(true)
    private var usageGranted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF4EE2C0), background = Color(0xFF0E1116), surface = Color(0xFF171C24))) {
                BatchUninstallScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        usageGranted = hasUsagePermission()
        reloadApps()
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
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            !isSystem && pkg != packageName && !CloseAppsStore.isHardExcluded(this, pkg)
        }.map { info ->
            val pkg = info.packageName
            val label = runCatching { packageManager.getApplicationLabel(info).toString() }.getOrDefault(pkg)
            val bmp = runCatching { info.loadIcon(packageManager).toBitmap(112, 112).asImageBitmap() }
                .getOrElse { ImageBitmap(1, 1) }
            val st = statsMap[pkg]
            UninstallGridApp(pkg, label, bmp, st?.totalTimeInForeground ?: 0L, st?.lastTimeUsed ?: 0L)
        }
    }

    private fun formatUsageSubtitle(app: UninstallGridApp): String {
        if (!usageGranted) return "Sin permiso uso"
        if (app.totalTimeMs <= 0L) return "Sin uso"
        val mins = app.totalTimeMs / 60000L
        return when {
            mins < 1L -> "< 1 min"
            mins < 60L -> "$mins min"
            else -> "${mins / 60L} h ${mins % 60L} m"
        }
    }

    @Composable
    private fun BatchUninstallScreen() {
        val displayed = remember(apps, activeTab, searchQuery) {
            val q = searchQuery.trim().lowercase()
            val filtered = if (q.isEmpty()) apps else apps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
            if (activeTab == 0) {
                filtered.sortedBy { it.label.lowercase() }
            } else {
                filtered.sortedWith(compareBy<UninstallGridApp> { it.totalTimeMs }.thenBy { it.lastUsedMs }.thenBy { it.label.lowercase() })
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
                    TabRow(selectedTabIndex = activeTab, containerColor = Color(0xFF141820), contentColor = Color(0xFF4EE2C0)) {
                        Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Orden alfabético", fontSize = 13.sp) })
                        Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Menor uso", fontSize = 13.sp) })
                    }
                    if (activeTab == 1 && !usageGranted) {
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
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(displayed, key = { it.packageName }) { app ->
                        val isSelected = app.packageName in selectedPackages
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) Color(0x2E4EE2C0) else Color.Transparent)
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.dp,
                                    color = if (isSelected) Color(0xFF4EE2C0) else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    selectedPackages = if (isSelected) {
                                        selectedPackages - app.packageName
                                    } else {
                                        selectedPackages + app.packageName
                                    }
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box {
                                Image(
                                    bitmap = app.icon,
                                    contentDescription = app.label,
                                    modifier = Modifier.size(54.dp).clip(RoundedCornerShape(16.dp))
                                )
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(Color(0xFF4EE2C0)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF0E1116), modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = app.label,
                                color = Color.White,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (activeTab == 1) {
                                Text(
                                    text = formatUsageSubtitle(app),
                                    color = Color(0xFF8A94A6),
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
