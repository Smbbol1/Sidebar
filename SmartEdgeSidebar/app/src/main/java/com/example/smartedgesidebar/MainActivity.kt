package com.example.smartedgesidebar

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private var overlayGranted by mutableStateOf(false)
    private var permissionMessage by mutableStateOf<String?>(null)
    private var startAfterSettings by mutableStateOf(false)
    private var actionAfterNotificationPermission: (() -> Unit)? = null
    private var crashReport by mutableStateOf<String?>(null)
    private var crashReportChunkIndex by mutableStateOf(0)
    private var accessibilityPromptVisible by mutableStateOf(false)
    private var accessibilityPromptDismissed = false

    private val notificationPermissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val action = actionAfterNotificationPermission
            actionAfterNotificationPermission = null
            if (granted) {
                permissionMessage = null
                action?.invoke()
            } else {
                permissionMessage = "Sin este permiso, Smart Edge no iniciará el botón para mantener visible su notificación persistente. Android puede ejecutar otros foreground services sin POST_NOTIFICATIONS, pero no mostrar su aviso en el panel normal."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashDiagnostics.install(applicationContext)
        crashReport = CrashDiagnostics.read(applicationContext)
        overlayGranted = Settings.canDrawOverlays(this)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF176B5B),
                background = Color(0xFF171719),
                surface = Color(0xFF222225),
                onPrimary = Color.White,
                onBackground = Color(0xFFF4F4F5),
                onSurface = Color(0xFFF4F4F5)
            )) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF171719)) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp, vertical = 36.dp),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (accessibilityPromptVisible) {
                            AlertDialog(
                                onDismissRequest = {
                                    accessibilityPromptVisible = false
                                    accessibilityPromptDismissed = true
                                },
                                title = { Text("Activa Smart Edge en Accesibilidad") },
                                text = {
                                    Text("Algunos gestos, como «Apagar pantalla», requieren que el servicio de Accesibilidad de Smart Edge esté activo.")
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        accessibilityPromptVisible = false
                                        accessibilityPromptDismissed = true
                                        SmartEdgeAccessibilityService.openAccessibilitySettings(this@MainActivity)
                                    }) { Text("Abrir Accesibilidad") }
                                },
                                dismissButton = {
                                    TextButton(onClick = {
                                        accessibilityPromptVisible = false
                                        accessibilityPromptDismissed = true
                                    }) { Text("Ahora no") }
                                }
                            )
                        }
                        Text(
                            text = "Smart Edge",
                            color = Color.White,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Acceso rápido a tus aplicaciones desde cualquier pantalla.",
                            color = Color(0xFFB9B9BE),
                            fontSize = 16.sp,
                            lineHeight = 24.sp
                        )
                        Spacer(Modifier.height(28.dp))
                        Text(
                            text = if (overlayGranted) "Permiso de superposición concedido" else "Para mostrar el botón lateral, permite que la app aparezca sobre otras aplicaciones.",
                            color = if (overlayGranted) Color(0xFF9AD6C8) else Color(0xFFD1D1D5),
                            fontSize = 14.sp,
                            lineHeight = 21.sp
                        )
                        permissionMessage?.let { message ->
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = message,
                                color = Color(0xFFFFB4AB),
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        }
                        crashReport?.let { report ->
                            val chunks = CrashDiagnostics.chunks(report)
                            val chunkIndex = crashReportChunkIndex.coerceIn(0, chunks.lastIndex)
                            val currentChunk = chunks[chunkIndex]
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Informe guardado en ${chunks.size} fragmentos pequeños. Copia uno, pégalo directamente en el chat y luego avanza al siguiente.",
                                color = Color(0xFFFFB4AB),
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                            Text(
                                text = "Fragmento ${chunkIndex + 1} de ${chunks.size}",
                                color = Color(0xFFD1D1D5),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = currentChunk,
                                color = Color(0xFFD1D1D5),
                                fontSize = 9.sp,
                                lineHeight = 12.sp,
                                maxLines = 5
                            )
                            Button(
                                onClick = {
                                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Smart Edge crash fragment ${chunkIndex + 1}", currentChunk))
                                    Toast.makeText(this@MainActivity, "Fragmento ${chunkIndex + 1} copiado. Pégalo como mensaje de texto.", Toast.LENGTH_LONG).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Copiar fragmento ${chunkIndex + 1}") }
                            androidx.compose.foundation.layout.Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(
                                    enabled = chunkIndex > 0,
                                    onClick = { crashReportChunkIndex = (chunkIndex - 1).coerceAtLeast(0) }
                                ) { Text("Anterior") }
                                TextButton(
                                    enabled = chunkIndex < chunks.lastIndex,
                                    onClick = { crashReportChunkIndex = (chunkIndex + 1).coerceAtMost(chunks.lastIndex) }
                                ) { Text("Siguiente") }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Button(
                            onClick = ::requestRequiredPermissions,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF176B5B))
                        ) {
                            Text(
                                text = if (overlayGranted) "Activar botón flotante" else "Conceder permiso y activar",
                                modifier = Modifier.padding(vertical = 8.dp),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "El servicio se puede detener desde la notificación de Smart Edge o desde Ajustes del sistema.",
                            color = Color(0xFF89898F),
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Start
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        overlayGranted = Settings.canDrawOverlays(this)
        crashReport = CrashDiagnostics.read(applicationContext)
        val config = SidebarPreferences.load(this)
        if (config.autoStartOnBoot) {
            if (overlayGranted) {
                val hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                if (hasNotificationPermission && !SidebarService.isServiceActive() && !startAfterSettings) {
                    startSidebarServiceIfReady()
                } else if (!hasNotificationPermission) {
                    permissionMessage = "El inicio automático está habilitado, pero falta POST_NOTIFICATIONS. Toca «Activar botón flotante» para concederlo."
                }
            }
            if (SmartEdgeAccessibilityService.isEnabled(this)) {
                accessibilityPromptVisible = false
                accessibilityPromptDismissed = false
            } else if (!accessibilityPromptDismissed) {
                accessibilityPromptVisible = true
            }
        } else {
            accessibilityPromptVisible = false
        }
        if (startAfterSettings) {
            startAfterSettings = false
            if (overlayGranted) {
                requestNotificationPermissionThen {
                    startSidebarServiceIfReady()
                }
            }
        }
    }

    private fun requestRequiredPermissions() {
        permissionMessage = null
        // En Android 13+ se solicita POST_NOTIFICATIONS antes de abrir los ajustes
        // de superposición o intentar iniciar el servicio foreground.
        requestNotificationPermissionThen {
            continueAfterNotificationPermission()
        }
    }

    private fun requestNotificationPermissionThen(onGranted: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            actionAfterNotificationPermission = onGranted
            notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onGranted()
        }
    }

    private fun continueAfterNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            startAfterSettings = true
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } else {
            overlayGranted = true
            startSidebarServiceIfReady()
        }
    }

    private fun startSidebarServiceIfReady() {
        val hasOverlayPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            Settings.canDrawOverlays(this)
        val hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

        // Guardia adicional: nunca iniciar el servicio si falta cualquiera de los
        // permisos requeridos, incluso si se invoca este método desde otro flujo.
        if (!hasOverlayPermission || !hasNotificationPermission) return

        CrashDiagnostics.clear(applicationContext)
        crashReport = null
        crashReportChunkIndex = 0
        val intent = Intent(this, SidebarService::class.java)
            .setAction(SidebarService.ACTION_START)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
