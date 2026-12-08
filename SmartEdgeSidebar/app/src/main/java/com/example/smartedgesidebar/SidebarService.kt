package com.example.smartedgesidebar

import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.res.ColorStateList
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.provider.Settings
import android.graphics.drawable.Drawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

private data class SidebarMenuEntry(val id: String, val label: String, val icon: ImageVector)

class SidebarService : LifecycleService(), SavedStateRegistryOwner {
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private lateinit var windowManager: WindowManager
    private lateinit var preferences: SharedPreferences
    private lateinit var audioManager: AudioManager
    private var cameraManager: CameraManager? = null
    private var torchCallbackRegistered = false
    private var config by mutableStateOf(SidebarPreferences.Config())
    private var handleView: FrameLayout? = null
    private var screenOnReceiver: ScreenOnReceiver? = null
    private var panelView: FrameLayout? = null
    private var isPanelVisible by mutableStateOf(false)
    private var touchLockView: FrameLayout? = null
    private var handleLayoutParams: WindowManager.LayoutParams? = null
    private var lastUnlockTapAt = 0L
    private var launchableApps by mutableStateOf<List<LaunchableApp>>(emptyList())
    private var refreshingLaunchableApps by mutableStateOf(false)
    private val tapHandler = Handler(Looper.getMainLooper())
    private val gestureActionHandler = Handler(Looper.getMainLooper())
    private val unlockTapReset = Runnable { lastUnlockTapAt = 0L }
    private var pendingTapCount = 0
    private var pendingTapYTotal = 0
    private var lastTapAt = 0L
    private var mediaMuted = false
    private var torchEnabled = false
    private var torchCameraId: String? = null
    private var showFullList by mutableStateOf(false)

    private val tapTimeout = Runnable {
        val count = pendingTapCount
        val yPercent = if (count > 0) (pendingTapYTotal / count).coerceIn(0, 100) else 50
        pendingTapCount = 0
        pendingTapYTotal = 0
        SidebarPreferences.tapGestureForCount(count)?.let { gesture ->
            performTapGesture(gesture, yPercent)
        }
    }

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        config = SidebarPreferences.load(this)
        if (key?.startsWith("handle_") == true || key?.startsWith("touch_zone_") == true) updateHandleLayout()
        if (key != null && key in setOf("grid_columns", "icon_size_dp", "compact_grid", "grid_spacing_dp", "panel_width_dp")) {
            updatePanelLayout()
        }
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) torchEnabled = enabled
        }
    }

    override fun onCreate() {
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        super.onCreate()
        serviceActive = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        preferences = getSharedPreferences("smart_edge_preferences", Context.MODE_PRIVATE)
        config = SidebarPreferences.load(this)
        launchableApps = LaunchableAppsRepository.get(this)
        preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        createNotificationChannel()
        registerScreenOnReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            startAsForegroundService()
            if (handleView == null) addFloatingHandle()
        } catch (error: RuntimeException) {
            Toast.makeText(
                this,
                "No se pudo iniciar el panel flotante: ${error.localizedMessage ?: "error del sistema"}",
                Toast.LENGTH_LONG
            ).show()
            CrashDiagnostics.record(this, "Inicio del servicio flotante", error)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        tapHandler.removeCallbacksAndMessages(null)
        gestureActionHandler.removeCallbacksAndMessages(null)
        tapHandler.removeCallbacks(unlockTapReset)
        removeTouchLock()
        preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        if (torchCallbackRegistered) {
            try {
                cameraManager?.unregisterTorchCallback(torchCallback)
            } catch (_: RuntimeException) {
            }
            torchCallbackRegistered = false
        }
        screenOnReceiver?.let { receiver ->
            try {
                unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
            }
        }
        screenOnReceiver = null
        destroyPanelView()
        removeHandle()
        serviceActive = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? = super.onBind(intent)

    private fun registerScreenOnReceiver() {
        if (screenOnReceiver != null) return
        val receiver = ScreenOnReceiver(::ensureFloatingHandle)
        try {
            ContextCompat.registerReceiver(
                this,
                receiver,
                IntentFilter(Intent.ACTION_SCREEN_ON),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenOnReceiver = receiver
        } catch (error: RuntimeException) {
            CrashDiagnostics.record(this, "Registrar receptor de pantalla encendida", error)
        }
    }

    private fun ensureFloatingHandle() {
        if (!android.provider.Settings.canDrawOverlays(this)) return
        if (handleView == null) {
            addFloatingHandle()
        } else {
            updateHandleLayout()
        }
    }

    private fun startAsForegroundService() {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopService = PendingIntent.getService(
            this,
            1,
            Intent(this, SidebarService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Smart Edge está activo")
            .setContentText("Toca o desliza en el botón lateral para usar tus accesos")
            .setContentIntent(openApp)
            .addAction(R.drawable.ic_notification, "Detener", stopService)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        val foregroundServiceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundServiceType)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Servicio de panel lateral",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene visible el acceso flotante a las aplicaciones"
            }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun makeComposeView(content: @Composable () -> Unit): ComposeView {
        return ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@SidebarService)
            setViewTreeSavedStateRegistryOwner(this@SidebarService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                MaterialTheme {
                    content()
                }
            }
        }
    }

    private fun makePanelView(content: @Composable () -> Unit, onOutsideTouch: () -> Unit): FrameLayout {
        val composeView = makeComposeView(content)
        return OutsideAwareFrameLayout(this, onOutsideTouch).apply {
            setViewTreeLifecycleOwner(this@SidebarService)
            setViewTreeSavedStateRegistryOwner(this@SidebarService)
            addView(
                composeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
    }

    private fun addFloatingHandle() {
        if (!android.provider.Settings.canDrawOverlays(this)) return
        val view = GestureAwareFrameLayout(
            context = this,
            currentConfig = { config },
            onGesture = ::performGesture,
            onTap = ::registerTap,
            onLongPress = { yPercent ->
                tapHandler.removeCallbacks(tapTimeout)
                pendingTapCount = 0
                pendingTapYTotal = 0
                performTapGesture(SidebarPreferences.GESTURE_LONG_PRESS, yPercent)
            },
            onMoveVertically = ::moveHandleVertically,
            onMoveFinished = ::persistHandlePosition
        )
        val hitHeight = dp(config.handleHeightDp.coerceIn(1, 300))
        val maxY = (resources.displayMetrics.heightPixels - hitHeight).coerceAtLeast(0)
        val initialY = if (config.handlePositionY >= 0) config.handlePositionY.coerceIn(0, maxY) else maxY / 2
        val params = WindowManager.LayoutParams(
            dp(config.handleHitWidthDp),
            hitHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.TOP
            x = 0
            y = initialY
        }
        try {
            windowManager.addView(view, params)
            handleView = view
            handleLayoutParams = params
        } catch (error: RuntimeException) {
            CrashDiagnostics.record(this, "Crear el botón flotante", error)
            Toast.makeText(this, "Android no permitió mostrar el botón: ${error.localizedMessage ?: "error del sistema"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateHandleLayout() {
        val view = handleView ?: return
        val params = handleLayoutParams ?: return
        params.width = dp(config.handleHitWidthDp)
        params.height = dp(config.handleHeightDp.coerceIn(1, 300))
        val maxY = (resources.displayMetrics.heightPixels - params.height).coerceAtLeast(0)
        params.y = if (config.handlePositionY >= 0) {
            config.handlePositionY.coerceIn(0, maxY)
        } else {
            params.y.coerceIn(0, maxY)
        }
        view.invalidate()
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: RuntimeException) {
            removeHandle()
        }
    }

    private fun calculatePanelWidth(): Int {
        return minOf(dp(config.panelWidthDp.coerceIn(160, 360)), resources.displayMetrics.widthPixels)
    }

    private fun updatePanelLayout() {
        val view = panelView ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        params.width = calculatePanelWidth()
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: RuntimeException) {
            removePanel()
        }
    }

    private fun moveHandleVertically(deltaY: Int) {
        val view = handleView ?: return
        val params = handleLayoutParams ?: return
        val maxY = (resources.displayMetrics.heightPixels - params.height).coerceAtLeast(0)
        params.y = (params.y + deltaY).coerceIn(0, maxY)
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: RuntimeException) {
            removeHandle()
        }
    }

    private fun persistHandlePosition() {
        handleLayoutParams?.let { params ->
            SidebarPreferences.setHandlePositionY(this, params.y)
        }
    }

    private fun registerTap(yPercent: Int) {
        tapHandler.removeCallbacks(tapTimeout)
        val hasMultiTapAction = hasTapAction(SidebarPreferences.GESTURE_DOUBLE_TAP) ||
            hasTapAction(SidebarPreferences.GESTURE_TRIPLE_TAP)
        if (!hasMultiTapAction) {
            pendingTapCount = 0
            pendingTapYTotal = 0
            performTapGesture(
                SidebarPreferences.GESTURE_TAP,
                yPercent,
                executePanelActionImmediately = true
            )
            return
        }

        val now = SystemClock.uptimeMillis()
        val delay = config.multiTapDelayMs.toLong()
        if (now - lastTapAt > delay) {
            pendingTapCount = 0
            pendingTapYTotal = 0
        }
        lastTapAt = now
        pendingTapCount = (pendingTapCount + 1).coerceAtMost(3)
        pendingTapYTotal += yPercent.coerceIn(0, 100)
        if (pendingTapCount == 3) {
            val averageY = (pendingTapYTotal / pendingTapCount).coerceIn(0, 100)
            pendingTapCount = 0
            pendingTapYTotal = 0
            SidebarPreferences.tapGestureForCount(3)?.let { gesture ->
                performTapGesture(gesture, averageY)
            }
        } else {
            tapHandler.postDelayed(tapTimeout, delay)
        }
    }

    private fun hasTapAction(gesture: String): Boolean {
        val general = config.gestures[gesture] ?: SidebarPreferences.ACTION_NONE
        val zones = config.touchZoneActions[gesture].orEmpty()
        return general != SidebarPreferences.ACTION_NONE ||
            zones[SidebarPreferences.TOUCH_ZONE_TOP] != SidebarPreferences.ACTION_NONE ||
            zones[SidebarPreferences.TOUCH_ZONE_BOTTOM] != SidebarPreferences.ACTION_NONE
    }

    private fun performTapGesture(
        gesture: String,
        yPercent: Int,
        executePanelActionImmediately: Boolean = false
    ) {
        val zoneActions = config.touchZoneActions[gesture].orEmpty()
        val action = SidebarPreferences.selectTouchZoneAction(
            yPercent = yPercent,
            topPercent = config.touchZoneTopPercent[gesture] ?: 0,
            bottomPercent = config.touchZoneBottomPercent[gesture] ?: 0,
            topAction = zoneActions[SidebarPreferences.TOUCH_ZONE_TOP] ?: SidebarPreferences.ACTION_NONE,
            bottomAction = zoneActions[SidebarPreferences.TOUCH_ZONE_BOTTOM] ?: SidebarPreferences.ACTION_NONE,
            generalAction = config.gestures[gesture] ?: SidebarPreferences.ACTION_NONE
        )
        if (action == SidebarPreferences.ACTION_NONE) return
        if (executePanelActionImmediately || action in setOf(
                SidebarPreferences.ACTION_TOGGLE_PANEL,
                SidebarPreferences.ACTION_OPEN_PANEL,
                SidebarPreferences.ACTION_CLOSE_PANEL
            )) {
            performAction(action)
            return
        }
        val delayMs = (config.gestureActionDelaysMs[gesture]
            ?: SidebarPreferences.DEFAULT_GESTURE_ACTION_DELAY_MS).coerceAtLeast(0)
        if (delayMs == 0) {
            performAction(action)
        } else {
            gestureActionHandler.postDelayed({ performAction(action) }, delayMs.toLong())
        }
    }

    private fun performGesture(gesture: String) {
        val action = config.gestures[gesture] ?: SidebarPreferences.ACTION_NONE
        if (action == SidebarPreferences.ACTION_NONE) return
        if (action in setOf(
                SidebarPreferences.ACTION_TOGGLE_PANEL,
                SidebarPreferences.ACTION_OPEN_PANEL,
                SidebarPreferences.ACTION_CLOSE_PANEL
            )) {
            performAction(action)
            return
        }
        val delayMs = (config.gestureActionDelaysMs[gesture]
            ?: SidebarPreferences.DEFAULT_GESTURE_ACTION_DELAY_MS).coerceAtLeast(0)
        if (delayMs == 0) {
            performAction(action)
        } else {
            gestureActionHandler.postDelayed({ performAction(action) }, delayMs.toLong())
        }
    }

    private fun performAction(action: String) {
        try {
            when (action) {
                SidebarPreferences.ACTION_TOGGLE_PANEL -> togglePanel()
                SidebarPreferences.ACTION_OPEN_PANEL -> showPanel()
                SidebarPreferences.ACTION_CLOSE_PANEL -> removePanel()
                SidebarPreferences.ACTION_OPEN_SETTINGS -> {
                    removePanel()
                    startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                SidebarPreferences.ACTION_LAUNCH_APP -> launchSelectedApp()
                SidebarPreferences.ACTION_VOLUME_UP -> audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                SidebarPreferences.ACTION_VOLUME_DOWN -> audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                SidebarPreferences.ACTION_VOLUME_MAX -> audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                    AudioManager.FLAG_SHOW_UI
                )
                SidebarPreferences.ACTION_VOLUME_MUTE -> {
                    mediaMuted = !mediaMuted
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        if (mediaMuted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                }
                SidebarPreferences.ACTION_TORCH -> toggleTorch()
                SidebarPreferences.ACTION_CALCULATOR -> openCalculator()
                SidebarPreferences.ACTION_MEDIA_PLAY_PAUSE -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                SidebarPreferences.ACTION_MEDIA_NEXT -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                SidebarPreferences.ACTION_MEDIA_PREVIOUS -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                SidebarPreferences.ACTION_SCREENSHOT,
                SidebarPreferences.ACTION_NOTIFICATIONS,
                SidebarPreferences.ACTION_QUICK_SETTINGS,
                SidebarPreferences.ACTION_HOME,
                SidebarPreferences.ACTION_RECENTS,
                SidebarPreferences.ACTION_LOCK_SCREEN -> performSystemGlobalAction(action)
            }
        } catch (error: RuntimeException) {
            CrashDiagnostics.record(this, "Ejecutar acción $action", error)
            Toast.makeText(this, "No se pudo ejecutar la acción: ${error.localizedMessage ?: "error del sistema"}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun performSystemGlobalAction(action: String) {
        removePanel()
        SmartEdgeAccessibilityService.perform(this, action)
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val downTime = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(downTime, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun toggleTorch() {
        try {
            val manager = cameraManager ?: (getSystemService(Context.CAMERA_SERVICE) as CameraManager)
                .also { cameraManager = it }
            val id = torchCameraId ?: manager.cameraIdList.firstOrNull { cameraId ->
                manager.getCameraCharacteristics(cameraId)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }?.also { torchCameraId = it }
            if (id == null) {
                Toast.makeText(this, "Este teléfono no informa una linterna disponible.", Toast.LENGTH_SHORT).show()
                return
            }
            if (!torchCallbackRegistered) {
                manager.registerTorchCallback(torchCallback, tapHandler)
                torchCallbackRegistered = true
            }
            manager.setTorchMode(id, !torchEnabled)
            torchEnabled = !torchEnabled
        } catch (error: Exception) {
            Toast.makeText(
                this,
                "No se pudo usar la linterna: ${error.localizedMessage ?: "servicio de cámara no disponible"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openCalculator() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)
        if (intent.resolveActivity(packageManager) == null) {
            Toast.makeText(this, "No se encontró una calculadora instalada.", Toast.LENGTH_SHORT).show()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        removePanel()
        startActivity(intent)
    }

    private fun launchSelectedApp() {
        val packageName = config.selectedAppPackage
        if (packageName.isNullOrBlank()) {
            Toast.makeText(this, "Primero elige una aplicación en Ajustes.", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            Toast.makeText(this, "La aplicación seleccionada ya no está disponible.", Toast.LENGTH_SHORT).show()
            return
        }
        removePanel()
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun togglePanel() {
        if (!isPanelVisible) {
            try {
                showPanel()
            } catch (error: RuntimeException) {
                CrashDiagnostics.record(this, "Abrir panel flotante", error)
                Toast.makeText(this, "No se pudo abrir el panel: ${error.localizedMessage ?: "error del sistema"}", Toast.LENGTH_LONG).show()
            }
        } else {
            removePanel()
        }
    }

    private fun showPanel() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            tapHandler.post { showPanel() }
            return
        }
        if (isPanelVisible || !android.provider.Settings.canDrawOverlays(this)) return
        showFullList = false
        val panelWidth = calculatePanelWidth()
        panelView?.let { existing ->
            val lp = existing.layoutParams as? WindowManager.LayoutParams
            if (lp != null) {
                lp.width = panelWidth
                lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                isPanelVisible = true
                runCatching {
                    windowManager.updateViewLayout(existing, lp)
                    existing.visibility = View.VISIBLE
                }.onSuccess { return }
            }
            destroyPanelView()
        }
        val view = makePanelView(content = {
            AppSidebar(
                apps = launchableApps,
                config = config,
                showFullList = showFullList,
                onToggleFullList = { showFullList = !showFullList },
                onSettings = {
                    removePanel()
                    startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                onTouchLock = ::activateTouchLock,
                onClose = ::removePanel,
                onAppClick = ::launchApp,
                onRefreshApps = ::refreshAppsFromPanel,
                refreshingApps = refreshingLaunchableApps,
                onAddToFavorites = { packages -> SidebarPreferences.addPackagesToFavorites(this, packages) },
                onReorderFavorites = { packages -> SidebarPreferences.setFavoriteOrder(this, packages) },
                onReorderAll = { packages -> SidebarPreferences.setAllOrder(this, packages) },
                onAppInfo = ::openAppInfo,
                onRenameApp = { packageName, label -> SidebarPreferences.setCustomLabel(this, packageName, label) },
                onRequestRename = ::showRenameDialog,
                onHideApp = { packageName -> SidebarPreferences.hidePackage(this, packageName) },
                onHideApps = { packages -> SidebarPreferences.hidePackages(this, packages) },
                onRemoveFavorite = { packageName -> SidebarPreferences.removeFavorites(this, setOf(packageName)) },
                onRemoveFavorites = { packages -> SidebarPreferences.removeFavorites(this, packages) },
                onLaunchWindowed = ::launchWindowedApp
            )
        }, onOutsideTouch = ::removePanel)
        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.RIGHT or Gravity.TOP
            x = 0
            y = 0
        }
        try {
            windowManager.addView(view, params)
            panelView = view
            isPanelVisible = true
        } catch (error: RuntimeException) {
            CrashDiagnostics.record(this, "Añadir vista del panel", error)
            panelView = null
            try {
                view.removeAllViews()
            } catch (_: RuntimeException) {
            }
            Toast.makeText(this, "No se pudo abrir el panel: ${error.localizedMessage ?: "error del sistema"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshAppsFromPanel() {
        if (refreshingLaunchableApps) return
        refreshingLaunchableApps = true
        LaunchableAppsRepository.refresh(this) { refreshedApps ->
            SidebarPreferences.rememberInstalledApps(this, refreshedApps.map { it.packageName })
            launchableApps = refreshedApps
            config = SidebarPreferences.load(this)
            refreshingLaunchableApps = false
        }
    }

    private val idlePanelCleanup = Runnable {
        if (!isPanelVisible) destroyPanelView()
    }

    private fun removePanel() {
        val view = panelView ?: return
        if (!isPanelVisible) return
        isPanelVisible = false
        view.visibility = View.GONE
        tapHandler.removeCallbacks(idlePanelCleanup)
        tapHandler.postDelayed(idlePanelCleanup, 90_000L)
        val lp = view.layoutParams as? WindowManager.LayoutParams ?: return
        lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        try { windowManager.updateViewLayout(view, lp) } catch (_: RuntimeException) { destroyPanelView() }
    }

    private fun destroyPanelView() {
        isPanelVisible = false
        val view = panelView ?: return
        (view.getChildAt(0) as? ComposeView)?.disposeComposition()
        try { windowManager.removeView(view) } catch (_: IllegalArgumentException) {
        } catch (error: RuntimeException) { CrashDiagnostics.record(this, "Cerrar panel flotante", error) } finally { panelView = null }
    }

    /**
     * Shows a temporary full-screen touch shield above app windows. Android still owns
     * system navigation and protected system UI, so those controls cannot be guaranteed
     * to be blocked by an ordinary application overlay.
     */
    private fun activateTouchLock() {
        if (touchLockView != null) return
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Activa el permiso «Mostrar sobre otras aplicaciones» para bloquear los toques.", Toast.LENGTH_LONG).show()
            return
        }

        removePanel()
        val root = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isClickable = true
            isFocusable = false
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    lastUnlockTapAt = 0L
                    tapHandler.removeCallbacks(unlockTapReset)
                }
                true
            }
        }
        val unlockButton = ImageButton(this).apply {
            setImageResource(R.drawable.ic_touch_lock)
            imageTintList = ColorStateList.valueOf(android.graphics.Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0x99000000.toInt())
                setStroke(dp(1), 0x66FFFFFF)
            }
            alpha = 0.58f
            contentDescription = "Doble toque para desbloquear la pantalla táctil"
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setOnTouchListener { v, event ->
                val layoutParams = v.layoutParams as FrameLayout.LayoutParams
                val state = v.tag as? FloatArray ?: FloatArray(4).also { v.tag = it }
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        layoutParams.gravity = Gravity.RIGHT or Gravity.TOP
                        state[0] = event.rawX
                        state[1] = event.rawY
                        state[2] = layoutParams.rightMargin.toFloat()
                        state[3] = layoutParams.topMargin.toFloat()
                        v.layoutParams = layoutParams
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val deltaX = event.rawX - state[0]
                        val deltaY = event.rawY - state[1]
                        val metrics = resources.displayMetrics
                        val maxMarginRight = (metrics.widthPixels - v.width).coerceAtLeast(0)
                        val maxMarginTop = (metrics.heightPixels - v.height).coerceAtLeast(0)
                        layoutParams.rightMargin = (state[2] - deltaX).toInt().coerceIn(0, maxMarginRight)
                        layoutParams.topMargin = (state[3] + deltaY).toInt().coerceIn(0, maxMarginTop)
                        v.layoutParams = layoutParams
                    }
                    MotionEvent.ACTION_UP -> {
                        val totalMove = kotlin.math.abs(event.rawX - state[0]) + kotlin.math.abs(event.rawY - state[1])
                        if (totalMove < 15) {
                            val now = SystemClock.uptimeMillis()
                            if (lastUnlockTapAt > 0L && now - lastUnlockTapAt <= TOUCH_LOCK_DOUBLE_TAP_TIMEOUT_MS) {
                                tapHandler.removeCallbacks(unlockTapReset)
                                lastUnlockTapAt = 0L
                                removeTouchLock()
                                Toast.makeText(this@SidebarService, "Bloqueo táctil desactivado.", Toast.LENGTH_SHORT).show()
                            } else {
                                lastUnlockTapAt = now
                                tapHandler.removeCallbacks(unlockTapReset)
                                tapHandler.postDelayed(unlockTapReset, TOUCH_LOCK_DOUBLE_TAP_TIMEOUT_MS)
                            }
                        } else {
                            lastUnlockTapAt = 0L
                            tapHandler.removeCallbacks(unlockTapReset)
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        lastUnlockTapAt = 0L
                        tapHandler.removeCallbacks(unlockTapReset)
                    }
                }
                true
            }
        }
        val unlockSize = dp(56)
        val unlockParams = FrameLayout.LayoutParams(unlockSize, unlockSize, Gravity.RIGHT or Gravity.TOP).apply {
            rightMargin = dp(16)
            topMargin = ((resources.displayMetrics.heightPixels - unlockSize) / 2).coerceAtLeast(0)
        }
        root.addView(unlockButton, unlockParams)

        val overlayParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
        }
        try {
            windowManager.addView(root, overlayParams)
            touchLockView = root
            Toast.makeText(this, "Bloqueo táctil activo. Toca dos veces el candado flotante para desbloquear.", Toast.LENGTH_LONG).show()
        } catch (error: RuntimeException) {
            CrashDiagnostics.record(this, "Activar bloqueo táctil", error)
            touchLockView = null
            Toast.makeText(this, "No se pudo activar el bloqueo táctil.", Toast.LENGTH_LONG).show()
        }
    }

    private fun removeTouchLock() {
        tapHandler.removeCallbacks(unlockTapReset)
        lastUnlockTapAt = 0L
        touchLockView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: IllegalArgumentException) {
            } catch (error: RuntimeException) {
                CrashDiagnostics.record(this, "Desactivar bloqueo táctil", error)
            }
        }
        touchLockView = null
    }

    private fun removeHandle() {
        handleView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: IllegalArgumentException) {
            }
        }
        handleView = null
        handleLayoutParams = null
    }

    private fun launchApp(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            removePanel()
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
        }
    }

    private fun openBoltMenuAction(actionId: String) {
        if (actionId == "background_apps" || actionId == "bank_mode") {
            removePanel()
            runCatching {
                startActivity(Intent(this, BackgroundAppsActivity::class.java)
                    .putExtra(EXTRA_OPEN_BANK_MODE, actionId == "bank_mode")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { error ->
                CrashDiagnostics.record(this, "Abrir acceso rápido $actionId", error)
                Toast.makeText(this, "No se pudo abrir la herramienta solicitada.", Toast.LENGTH_LONG).show()
            }
            return
        }
        if (actionId == "optimize") {
            openSamsungOptimizationScreen()
            return
        }
        if (actionId == "wifi") {
            openWifiSettings()
            return
        }
        val className = when (actionId) {
            "applications" -> "com.android.settings.Settings\$ManageApplicationsActivity"
            "notifications" -> "com.android.settings.Settings\$NotificationAssistantSettingsActivity"
            "information" -> "com.android.settings.applications.StorageUse"
            "all_files" -> "com.android.settings.Settings\$StorageDashboardActivity"
            "overlay" -> "com.android.settings.Settings\$OverlaySettingsActivity"
            "usage_access" -> "com.android.settings.Settings\$UsageAccessSettingsActivity"
            "write_settings" -> "com.android.settings.Settings\$WriteSettingsActivity"
            "accessibility" -> "com.android.settings.Settings\$AccessibilitySettingsActivity"
            "security" -> "com.android.settings.Settings\$SecurityAdvancedSettings"
            "vpn" -> "com.android.settings.Settings\$VpnSettingsActivity"
            else -> return
        }
        try {
            val intent = Intent().setClassName("com.android.settings", className)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            removePanel()
            startActivity(intent)
        } catch (error: Exception) {
            CrashDiagnostics.record(this, "Abrir acceso rápido de Ajustes: $actionId", error)
            Toast.makeText(
                this,
                "No se pudo abrir este acceso en el dispositivo.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openWifiSettings() {
        removePanel()
        val explicit = Intent().setClassName(
            "com.android.settings",
            "com.android.settings.Settings\$WifiSettings2Activity"
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(explicit)
        } catch (error: Exception) {
            CrashDiagnostics.record(this, "Abrir Wi-Fi explícito", error)
            try {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (fallbackError: Exception) {
                CrashDiagnostics.record(this, "Abrir ajustes Wi-Fi", fallbackError)
                Toast.makeText(this, "No se pudieron abrir los ajustes de Wi-Fi.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openSamsungOptimizationScreen() {
        val candidates = listOfNotNull(
            Intent("com.samsung.android.sm.ACTION_DASHBOARD")
                .setPackage("com.samsung.android.lool")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            Intent().setClassName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.score.ui.ScoreBoardActivity"
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            packageManager.getLaunchIntentForPackage("com.samsung.android.lool")
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            Intent(android.provider.Settings.ACTION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        removePanel()
        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                startActivity(candidate)
                return
            } catch (error: Exception) {
                lastError = error
            }
        }
        lastError?.let { CrashDiagnostics.record(this, "Abrir mantenimiento de Samsung", it) }
        Toast.makeText(
            this,
            "No se pudo abrir la pantalla de optimización de Samsung.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun showRenameDialog(packageName: String, currentLabel: String) {
        val editor = EditText(this).apply {
            setText(currentLabel)
            setSelection(text.length)
            setSingleLine(true)
            hint = "Nombre de la aplicación"
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Editar nombre")
            .setView(editor)
            .setPositiveButton("Guardar") { _, _ ->
                SidebarPreferences.setCustomLabel(this, packageName, editor.text?.toString().orEmpty())
            }
            .setNegativeButton("Cancelar", null)
            .create()
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.setOnShowListener {
            editor.requestFocus()
            editor.post {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                    .showSoftInput(editor, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            }
        }
        try {
            dialog.show()
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        } catch (error: RuntimeException) {
            CrashDiagnostics.record(this, "Abrir edición del nombre de una app", error)
            Toast.makeText(this, "No se pudo abrir la edición del nombre.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openAppInfo(packageName: String) {
        removePanel()
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun uninstallAppCleanly(packageName: String) {
        val info = runCatching { packageManager.getApplicationInfo(packageName, 0) }.getOrNull()
        val isSystem = info != null &&
            (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (info.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
        if (isSystem || packageName == this.packageName) {
            Toast.makeText(this, "Esta aplicación del sistema no se puede desinstalar.", Toast.LENGTH_SHORT).show()
            return
        }
        removePanel()
        SmartEdgeAccessibilityService.startCleanUninstall(this, packageName)
    }

    /** Requests split/freeform using the hidden windowing-mode hook when exposed by the ROM.
     * Split-screen also uses Android's public adjacent-task flag as a supported fallback.
     */
    private fun launchWindowedApp(packageName: String, freeform: Boolean) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        removePanel()
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val options = ActivityOptions.makeBasic()
        if (!freeform && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // Public Android API: best-effort launch in an adjacent split-screen pane.
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        } else if (freeform && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // Public API request for a smaller freeform/desktop window. The OS or OEM may ignore it.
            val screenWidth = resources.displayMetrics.widthPixels
            val screenHeight = resources.displayMetrics.heightPixels
            val boundsWidth = (screenWidth * 0.78f).toInt().coerceAtLeast(dp(240))
            val boundsHeight = (screenHeight * 0.68f).toInt().coerceAtLeast(dp(320))
            val left = ((screenWidth - boundsWidth) / 2).coerceAtLeast(0)
            val top = ((screenHeight - boundsHeight) / 2).coerceAtLeast(0)
            options.setLaunchBounds(Rect(left, top, left + boundsWidth, top + boundsHeight))
        }
        try {
            startActivity(launchIntent, options.toBundle())
        } catch (error: RuntimeException) {
            CrashDiagnostics.record(this, if (freeform) "Abrir vista emergente" else "Abrir pantalla dividida", error)
            Toast.makeText(this, "No se pudo abrir la ventana solicitada.", Toast.LENGTH_LONG).show()
            try { startActivity(launchIntent) } catch (_: RuntimeException) { }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class FreezableAppEntry(
        val label: String,
        val packageName: String,
        val icon: androidx.compose.ui.graphics.ImageBitmap?,
        val isFrozen: Boolean,
        val isSystemApp: Boolean,
        val isSafeSystemApp: Boolean,
        val firstInstallTime: Long,
        val lastTimeUsed: Long
    )

    private fun queryUsageMap(): Map<String, Long> {
        return runCatching {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? android.app.usage.UsageStatsManager
                ?: return emptyMap()
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(
                android.app.usage.UsageStatsManager.INTERVAL_YEARLY,
                now - 365L * 24L * 60L * 60L * 1000L,
                now
            ).orEmpty()
            val map = HashMap<String, Long>(stats.size)
            for (s in stats) {
                val prev = map[s.packageName] ?: 0L
                if (s.lastTimeUsed > prev) map[s.packageName] = s.lastTimeUsed
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun scanAllFreezableApps(): List<FreezableAppEntry> {
        val criticalExact = setOf(
            packageName, "android", "com.android.systemui", "com.android.settings",
            "com.android.phone", "com.android.bluetooth", "com.android.nfc", "com.android.shell",
            "com.android.vending", "com.google.android.gms", "com.google.android.gsf",
            "com.google.android.permissioncontroller", "com.android.permissioncontroller",
            "com.android.providers.media", "com.android.providers.media.module",
            "com.samsung.android.providers.media", "com.android.providers.contacts",
            "com.samsung.android.providers.contacts", "com.android.providers.downloads",
            "com.android.providers.settings", "com.android.providers.telephony",
            "com.sec.android.emergencylauncher", "com.samsung.android.scs",
            "com.samsung.android.lool", "com.sec.android.app.launcher",
            "com.miui.home", "com.samsung.android.honeyboard"
        )
        val criticalPrefixes = listOf(
            "com.android.internal.", "com.android.server.", "com.android.wifi",
            "com.android.networkstack", "com.qualcomm.", "com.mediatek.",
            "com.sec.android.Ril", "com.samsung.android.biometrics", "com.samsung.android.knox.containercore"
        )
        val safeKeywords = listOf(
            "youtube", "googlequicksearchbox", "chrome", "maps", "docs", "drive",
            "photos", "videos", "music", "podcasts", "tachyon", "duo", "meet",
            "spage", "apphub", "facebook", "bixby", "visionintelligence", "kids",
            "ardrawing", "aremoji", "avatarstickers", "samsungpass", "spay", "spp.push",
            "partnersetup", "sharelive", "diagmonagent", "samsungapps", "themestore",
            "voc", "notes", "game.gos", "game.gametools", "game.gamehome", "routines",
            "mobileservice", "turbo", "wellbeing", "feedback", "talkback", "gmail",
            "calendar", "miui.analytics", "msa.global", "mipicks", "miui.daemon",
            "joyose", "yellowpage", "netflix", "spotify", "linkedin", "aura",
            "ironsource", "applovin", "flipboard", "microsoft", "oneconnect",
            "smartswitch", "scloud", "mygalaxy", "galaxyshop", "samsungtv", "browser"
        )
        val flags = android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS or
            android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES
        val apps = runCatching { packageManager.getInstalledApplications(flags) }.getOrDefault(emptyList())
        val usageMap = queryUsageMap()
        return apps.mapNotNull { info ->
            val pkg = info.packageName ?: return@mapNotNull null
            if (pkg == packageName) return@mapNotNull null
            val isSystem = (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (info.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val lowerPkg = pkg.lowercase()
            val isCritical = pkg in criticalExact || criticalPrefixes.any { pkg.startsWith(it) }
            val isSafeSystem = isSystem && !isCritical &&
                (safeKeywords.any { lowerPkg.contains(it) } || packageManager.getLaunchIntentForPackage(pkg) != null)
            val st = runCatching { packageManager.getApplicationEnabledSetting(pkg) }.getOrDefault(
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            )
            val frozen = st == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                st == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER || !info.enabled
            val label = runCatching { packageManager.getApplicationLabel(info).toString() }.getOrDefault(pkg).ifBlank { pkg }
            @Suppress("DEPRECATION")
            val installTime = runCatching { packageManager.getPackageInfo(pkg, flags).firstInstallTime }.getOrDefault(0L)
            FreezableAppEntry(label, pkg, null, frozen, isSystem, isSafeSystem, installTime, usageMap[pkg] ?: 0L)
        }
    }

    private fun applyBatchPackageActionRoot(packages: List<String>, mode: String, onDone: () -> Unit) {
        if (packages.isEmpty()) return
        Thread {
            var okCount = 0
            var requestedShizuku = false
            var usedBackend = PrivilegedShellExecutor.Backend.NONE
            for ((idx, pkg) in packages.withIndex()) {
                val cmd = when (mode) {
                    "freeze" -> "pm disable-user $pkg"
                    "enable" -> "pm enable $pkg"
                    "suspend" -> "pm suspend $pkg"
                    else -> "pm disable-user $pkg"
                }
                val res = PrivilegedShellExecutor.execute(cmd, requestShizukuIfNeeded = (idx == 0))
                if (res.permissionRequested) requestedShizuku = true
                if (res.success) {
                    okCount++
                    usedBackend = res.backend
                }
            }
            val verb = when (mode) {
                "freeze" -> "congelada(s)"
                "enable" -> "activada(s)"
                "suspend" -> "suspendida(s)"
                else -> "actualizada(s)"
            }
            tapHandler.post {
                onDone()
                refreshAppsFromPanel()
                val via = if (usedBackend == PrivilegedShellExecutor.Backend.SHIZUKU) " vía Shizuku" else ""
                val msg = when {
                    okCount > 0 -> "$okCount app(s) $verb$via."
                    requestedShizuku -> "Concede permiso en Shizuku y vuelve a intentarlo."
                    else -> "No se pudo aplicar (requiere Root o Shizuku activo)."
                }
                Toast.makeText(this@SidebarService, msg, Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun isPackagesFrozen(packages: List<String>): Boolean {
        val flags = android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS or
            android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES
        val installed = packages.filter { pkg ->
            runCatching { packageManager.getApplicationInfo(pkg, flags); true }.getOrDefault(false)
        }
        if (installed.isEmpty()) return false
        return installed.all { pkg ->
            runCatching {
                val st = packageManager.getApplicationEnabledSetting(pkg)
                st == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    st == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
            }.getOrDefault(false)
        }
    }

    private fun togglePackagesFrozenRoot(label: String, packages: List<String>, freeze: Boolean, onDone: (Boolean) -> Unit) {
        val action = if (freeze) "disable-user" else "enable"
        val flags = android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS or
            android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES
        Thread {
            var anyOk = false
            var requestedShizuku = false
            var usedBackend = PrivilegedShellExecutor.Backend.NONE
            for ((idx, pkg) in packages.withIndex()) {
                val exists = runCatching { packageManager.getApplicationInfo(pkg, flags); true }.getOrDefault(false)
                if (exists) {
                    val res = PrivilegedShellExecutor.execute("pm $action $pkg", requestShizukuIfNeeded = (idx == 0))
                    if (res.permissionRequested) requestedShizuku = true
                    if (res.success) {
                        anyOk = true
                        usedBackend = res.backend
                    }
                }
            }
            val nowFrozen = isPackagesFrozen(packages)
            tapHandler.post {
                onDone(nowFrozen)
                refreshAppsFromPanel()
                val via = if (usedBackend == PrivilegedShellExecutor.Backend.SHIZUKU) " vía Shizuku" else ""
                val msg = when {
                    anyOk && nowFrozen -> "$label: congelado (0 RAM)$via"
                    anyOk && !nowFrozen -> "$label: activado$via"
                    requestedShizuku -> "Concede permiso en Shizuku y vuelve a intentarlo"
                    else -> "No se pudo cambiar $label (requiere Root o Shizuku activo)"
                }
                Toast.makeText(this@SidebarService, msg, Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    @Composable
    private fun AppSidebar(
        apps: List<LaunchableApp>,
        config: SidebarPreferences.Config,
        showFullList: Boolean,
        onToggleFullList: () -> Unit,
        onSettings: () -> Unit,
        onTouchLock: () -> Unit,
        onClose: () -> Unit,
        onAppClick: (String) -> Unit,
        onRefreshApps: () -> Unit,
        refreshingApps: Boolean,
        onAddToFavorites: (Set<String>) -> Unit,
        onReorderFavorites: (List<String>) -> Unit,
        onReorderAll: (List<String>) -> Unit,
        onAppInfo: (String) -> Unit,
        onRenameApp: (String, String) -> Unit,
        onRequestRename: (String, String) -> Unit,
        onHideApp: (String) -> Unit,
        onHideApps: (Set<String>) -> Unit,
        onRemoveFavorite: (String) -> Unit,
        onRemoveFavorites: (Set<String>) -> Unit,
        onLaunchWindowed: (String, Boolean) -> Unit
    ) {
        var showFavorites by remember { mutableStateOf(config.favoritesOnly) }
        var contextMenuApp by remember { mutableStateOf<LaunchableApp?>(null) }
        var boltMenuExpanded by remember { mutableStateOf(false) }
        var toolsMenuExpanded by remember { mutableStateOf(false) }
        var cacheSubmenuExpanded by remember { mutableStateOf(false) }
        var quickMenuExpanded by remember { mutableStateOf(false) }
        var quickMenuLevel by remember { mutableStateOf(0) }
        var refreshTrigger by remember { mutableStateOf(0) }
        var showPressesEnabled by remember {
            mutableStateOf(SmartEdgeAccessibilityService.isTouchIndicatorEnabled(this@SidebarService))
        }
        var pencilEnabled by remember { mutableStateOf(PencilPreferences.enabled(this@SidebarService)) }
        val headerButtonSize = ((config.panelWidthDp - 20f) / 5f).coerceIn(24f, 48f).dp
        val headerIconSize = (headerButtonSize.value * 0.54f).coerceIn(16f, 26f).dp
        var selectionMode by remember { mutableStateOf(false) }
        val selectedPackages = remember { mutableStateListOf<String>() }
        var draggingPackage by remember { mutableStateOf<String?>(null) }
        var dragStartPosition by remember { mutableStateOf(Offset.Zero) }
        val dragOffsetState = remember { mutableStateOf(Offset.Zero) }
        var dropTargetPackage by remember { mutableStateOf<String?>(null) }
        var pendingSwapPackage by remember { mutableStateOf<String?>(null) }
        val gridState = rememberLazyGridState()
        val visibleApps = remember(apps, config.hiddenPackages, config.customLabels, config.allOrder) {
            val appOrder = config.allOrder.withIndex().associate { it.value to it.index }
            apps.filterNot { it.packageName in config.hiddenPackages }
                .map { app -> app.copy(label = config.customLabels[app.packageName] ?: app.label) }
                .sortedBy { appOrder[it.packageName] ?: Int.MAX_VALUE }
        }
        val favoriteApps = remember(visibleApps, config.favoritePackages, config.favoriteOrder) {
            visibleApps.filter { it.packageName in config.favoritePackages }
                .sortedBy { app ->
                    val order = config.favoriteOrder.indexOf(app.packageName)
                    if (order >= 0) order else Int.MAX_VALUE
                }
        }
        val favoriteMode = showFavorites && !showFullList
        val displayedApps = remember(favoriteMode, favoriteApps, visibleApps) {
            if (favoriteMode) favoriteApps else visibleApps
        }

        val activateGridItem: (LaunchableApp) -> Unit = { app ->
            val selectedPackage = pendingSwapPackage
            if (selectionMode) {
                if (app.packageName in selectedPackages) selectedPackages.remove(app.packageName)
                else selectedPackages.add(app.packageName)
                if (selectedPackages.isEmpty()) selectionMode = false
            } else if (!showFullList && selectedPackage != null) {
                if (selectedPackage != app.packageName) {
                    val order = SidebarPreferences.swapFavoritePositions(
                        displayedApps.map { it.packageName },
                        selectedPackage,
                        app.packageName
                    )
                    if (favoriteMode) onReorderFavorites(order) else onReorderAll(order)
                }
                pendingSwapPackage = null
            } else {
                onAppClick(app.packageName)
            }
        }

        val finishDrag: () -> Unit = {
            val fromPackage = draggingPackage
            val toPackage = dropTargetPackage
            if (!showFullList && fromPackage != null) {
                if (toPackage != null && fromPackage != toPackage) {
                    val currentOrder = displayedApps.map { it.packageName }.toMutableList()
                    val indexFrom = currentOrder.indexOf(fromPackage)
                    val indexTo = currentOrder.indexOf(toPackage)
                    if (indexFrom >= 0 && indexTo >= 0) {
                        currentOrder[indexFrom] = toPackage
                        currentOrder[indexTo] = fromPackage
                        if (favoriteMode) onReorderFavorites(currentOrder) else onReorderAll(currentOrder)
                        pendingSwapPackage = null
                    }
                } else {
                    // If the target is off-screen, keep the source selected so
                    // the user can scroll to any row and tap the destination.
                    pendingSwapPackage = fromPackage
                }
            }
            draggingPackage = null
            dragOffsetState.value = Offset.Zero
            dropTargetPackage = null
        }

        val panelBackground = Color(config.panelBackgroundColor.toInt())
            .copy(alpha = config.panelBackgroundAlpha / 255f)
        Surface(
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)),
            color = panelBackground
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectionMode) {
                        Text("${selectedPackages.size} selected", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, style = PANEL_FOREGROUND_TEXT_STYLE, modifier = Modifier.weight(1f))
                        Text(
                            "Delete",
                            modifier = Modifier.clickable(indication = null, interactionSource = null) {
                                if (favoriteMode) onRemoveFavorites(selectedPackages.toSet())
                                else onHideApps(selectedPackages.toSet())
                                selectedPackages.clear()
                                selectionMode = false
                            }.padding(horizontal = 10.dp, vertical = 12.dp),
                            color = Color(0xFFFFB4AB),
                            fontSize = 13.sp,
                            style = PANEL_FOREGROUND_TEXT_STYLE
                        )
                        Box(
                            modifier = Modifier.size(40.dp).clickable(
                                enabled = selectedPackages.isNotEmpty(),
                                indication = null,
                                interactionSource = null
                            ) {
                                onAddToFavorites(selectedPackages.toSet())
                                selectedPackages.clear()
                                selectionMode = false
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Favorite,
                                contentDescription = "Añadir seleccionadas a Favoritos",
                                tint = if (selectedPackages.isNotEmpty()) Color(0xFFFF8A9A) else Color(0xFF77777C)
                            )
                        }
                        Text(
                            "Cancel",
                            modifier = Modifier.clickable(indication = null, interactionSource = null) {
                                selectedPackages.clear()
                                selectionMode = false
                            }.padding(horizontal = 8.dp, vertical = 12.dp),
                            color = Color.White,
                            fontSize = 12.sp,
                            style = PANEL_FOREGROUND_TEXT_STYLE
                        )
                    }
                    Box(
                        modifier = Modifier.size(headerButtonSize).clickable(
                            indication = null,
                            interactionSource = null,
                            onClick = onTouchLock
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_touch_lock),
                            contentDescription = "Bloquear toques; doble toque en el candado para desbloquear",
                            tint = Color.White,
                            modifier = Modifier.size(headerIconSize)
                        )
                    }
                    Box(
                        modifier = Modifier.size(headerButtonSize).clickable(
                            indication = null,
                            interactionSource = null,
                            onClick = onSettings
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Ajustes",
                            tint = Color.White,
                            modifier = Modifier.size(headerIconSize)
                        )
                    }
                    Box(modifier = Modifier.size(headerButtonSize)) {
                        Box(
                            modifier = Modifier.fillMaxSize().clickable(
                                indication = null,
                                interactionSource = null
                            ) { boltMenuExpanded = false; quickMenuExpanded = false; toolsMenuExpanded = !toolsMenuExpanded && !cacheSubmenuExpanded; cacheSubmenuExpanded = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Build,
                                contentDescription = "Herramientas de caché",
                                tint = Color.White,
                                modifier = Modifier.size(headerIconSize)
                            )
                        }
                        ToolsActionsPopup(
                            expanded = toolsMenuExpanded || cacheSubmenuExpanded,
                            showCacheOptions = cacheSubmenuExpanded,
                            onDismiss = {
                                if (cacheSubmenuExpanded) {
                                    cacheSubmenuExpanded = false
                                    toolsMenuExpanded = true
                                } else {
                                    toolsMenuExpanded = false
                                }
                            },
                            onSelect = { actionId ->
                                when (actionId) {
                                    "cache_tools" -> {
                                        toolsMenuExpanded = false
                                        cacheSubmenuExpanded = true
                                    }
                                    "background_apps" -> {
                                        toolsMenuExpanded = false
                                        cacheSubmenuExpanded = false
                                        removePanel()
                                        runCatching {
                                            startActivity(Intent(this@SidebarService, BackgroundAppsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }.onFailure { error ->
                                            CrashDiagnostics.record(this@SidebarService, "Abrir Aplicaciones en segundo plano", error)
                                            Toast.makeText(this@SidebarService, "No se pudo abrir la lista de aplicaciones recientes.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                    "close_apps" -> {
                                        toolsMenuExpanded = false
                                        cacheSubmenuExpanded = false
                                        removePanel()
                                        try {
                                            startActivity(Intent(this@SidebarService, CloseAppsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        } catch (error: Exception) {
                                            CrashDiagnostics.record(this@SidebarService, "Abrir Cerrar aplicaciones", error)
                                            Toast.makeText(this@SidebarService, "No se pudo abrir el administrador de aplicaciones.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                    "uninstall_apps", "hidden_apps", "suspicious_apps" -> {
                                        toolsMenuExpanded = false
                                        cacheSubmenuExpanded = false
                                        val toolMode = when (actionId) {
                                            "uninstall_apps" -> APP_TOOLS_MODE_UNINSTALL
                                            "hidden_apps" -> APP_TOOLS_MODE_HIDDEN
                                            else -> APP_TOOLS_MODE_SUSPICIOUS
                                        }
                                        removePanel()
                                        runCatching {
                                            startActivity(Intent(this@SidebarService, AppToolsActivity::class.java)
                                                .putExtra(APP_TOOLS_EXTRA_MODE, toolMode)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }.onFailure { error ->
                                            CrashDiagnostics.record(this@SidebarService, "Abrir herramienta $actionId", error)
                                            Toast.makeText(this@SidebarService, "No se pudo abrir esta herramienta.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                    "audit_apps" -> {
                                        toolsMenuExpanded = false
                                        cacheSubmenuExpanded = false
                                        removePanel()
                                        runCatching {
                                            startActivity(Intent(this@SidebarService, AuditAppsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }.onFailure { error ->
                                            CrashDiagnostics.record(this@SidebarService, "Abrir Auditoría de Apps", error)
                                            Toast.makeText(this@SidebarService, "No se pudo abrir la auditoría.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                    else -> {
                                        toolsMenuExpanded = false
                                        cacheSubmenuExpanded = false
                                        val group = when (actionId) {
                                            "clean_user_cache" -> CacheCleanerGroup.USER
                                            "clean_system_cache" -> CacheCleanerGroup.SYSTEM
                                            "clean_all_cache" -> CacheCleanerGroup.ALL
                                            else -> null
                                        }
                                        if (group != null) {
                                            removePanel()
                                            SmartEdgeAccessibilityService.start(this@SidebarService, group)
                                        }
                                    }
                                }
                            }
                        )
                    }
                    Box(modifier = Modifier.size(headerButtonSize)) {
                        Box(
                            modifier = Modifier.fillMaxSize().clickable(
                                indication = null,
                                interactionSource = null
                            ) { toolsMenuExpanded = false; cacheSubmenuExpanded = false; quickMenuExpanded = false; boltMenuExpanded = !boltMenuExpanded },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_bolt),
                                contentDescription = "Opciones rápidas",
                                tint = Color.White,
                                modifier = Modifier.size(headerIconSize)
                            )
                        }
                        BoltActionsPopup(
                            expanded = boltMenuExpanded,
                            onDismiss = { boltMenuExpanded = false },
                            onSelect = { actionId ->
                                boltMenuExpanded = false
                                openBoltMenuAction(actionId)
                            }
                        )
                    }

                    Box(
                        modifier = Modifier.size(headerButtonSize).clickable(
                            indication = null,
                            interactionSource = null,
                            onClick = { toolsMenuExpanded = false; cacheSubmenuExpanded = false; boltMenuExpanded = false; quickMenuExpanded = !quickMenuExpanded }
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = "Accesos y Mostrar presiones",
                            tint = Color.White,
                            modifier = Modifier.size(headerIconSize)
                        )
                    }
                    TouchOptionsPopup(
                        expanded = quickMenuExpanded,
                        menuLevel = quickMenuLevel,
                        refreshTrigger = refreshTrigger,
                        enabled = showPressesEnabled,
                        pencilEnabled = pencilEnabled,
                        onChangeLevel = { quickMenuLevel = it },
                        onDismiss = { quickMenuExpanded = false; quickMenuLevel = 0 },
                        isFrozenCheck = { pkgs -> isPackagesFrozen(pkgs) },
                        onToggleFreeze = { label, pkgs, freeze ->
                            togglePackagesFrozenRoot(label, pkgs, freeze) { refreshTrigger++ }
                        },
                        onTogglePencil = { enabled ->
                            pencilEnabled = enabled
                            quickMenuExpanded = false
                            PencilPreferences.setEnabled(this@SidebarService, enabled)
                            if (enabled) {
                                removePanel()
                                runCatching {
                                    startActivity(Intent(this@SidebarService, PencilCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure { error ->
                                    PencilPreferences.setEnabled(this@SidebarService, false)
                                    CrashDiagnostics.record(this@SidebarService, "Iniciar Lápiz", error)
                                    Toast.makeText(this@SidebarService, "No se pudo iniciar el modo Lápiz.", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onTogglePresses = { enabled ->
                            if (enabled && !SmartEdgeAccessibilityService.isEnabled(this@SidebarService)) {
                                quickMenuExpanded = false
                                onClose()
                                SmartEdgeAccessibilityService.setTouchIndicatorEnabled(this@SidebarService, true)
                                SmartEdgeAccessibilityService.openAccessibilitySettings(this@SidebarService)
                            } else {
                                SmartEdgeAccessibilityService.setTouchIndicatorEnabled(this@SidebarService, enabled)
                                showPressesEnabled = enabled
                                Toast.makeText(
                                    this@SidebarService,
                                    if (enabled) "Mostrar presiones activado en toda la pantalla." else "Mostrar presiones desactivado.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onClosePanel = onClose
                    )
                }
                if (!showFullList || config.fullView) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!showFullList && config.favoritePackages.isNotEmpty()) {
                            Text(
                                "Todas",
                                modifier = Modifier.clickable(
                                    indication = null,
                                    interactionSource = null,
                                    onClick = {
                                        showFavorites = false
                                        pendingSwapPackage = null
                                        selectedPackages.clear()
                                        selectionMode = false
                                    }
                                ).padding(horizontal = 12.dp, vertical = 8.dp),
                                color = Color.White,
                                fontSize = 12.sp,
                                style = PANEL_FOREGROUND_TEXT_STYLE
                            )
                            Text(
                                "Favoritos",
                                modifier = Modifier.clickable(
                                    indication = null,
                                    interactionSource = null,
                                    onClick = {
                                        showFavorites = true
                                        pendingSwapPackage = null
                                        selectedPackages.clear()
                                        selectionMode = false
                                    }
                                ).padding(horizontal = 12.dp, vertical = 8.dp),
                                color = Color.White,
                                fontSize = 12.sp,
                                style = PANEL_FOREGROUND_TEXT_STYLE
                            )
                        }
                        if (!showFullList) {
                            val canRefreshAll = !showFavorites && !selectionMode && !refreshingApps
                            Box(
                                modifier = Modifier.size(40.dp).then(
                                    if (canRefreshAll) Modifier.clickable(
                                        indication = null,
                                        interactionSource = null,
                                        onClick = onRefreshApps
                                    ) else Modifier
                                ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (refreshingApps) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = "Actualizar aplicaciones de Todas",
                                        tint = if (canRefreshAll) Color.White else Color(0xFF77777C)
                                    )
                                }
                            }
                        }
                        if (config.fullView) {
                            Text(
                                if (showFullList) "Cuadrícula" else "Lista",
                                modifier = Modifier.clickable(
                                    indication = null,
                                    interactionSource = null,
                                    onClick = {
                                    pendingSwapPackage = null
                                    onToggleFullList()
                                }
                                ).padding(horizontal = 12.dp, vertical = 8.dp),
                                color = Color.White,
                                fontSize = 12.sp,
                                style = PANEL_FOREGROUND_TEXT_STYLE
                            )
                        }
                    }
                }
                if (!showFullList && pendingSwapPackage != null) {
                    val selectedLabel = favoriteApps.firstOrNull { it.packageName == pendingSwapPackage }?.label ?: "icono"
                    Text(
                        "Intercambiar $selectedLabel: toca el icono de destino.",
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                        color = Color(0xFF9AD6C8),
                        fontSize = 12.sp,
                        style = PANEL_FOREGROUND_TEXT_STYLE
                    )
                }
                if (showFullList) {
                    if (displayedApps.isEmpty()) {
                        EmptyAppsMessage()
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(displayedApps, key = { it.packageName }) { app ->
                                FullListAppItem(
                                    app = app,
                                    onClick = { activateGridItem(app) },
                                    onLongPress = { contextMenuApp = app },
                                    longPressTimeoutMs = config.appMenuLongPressAllMs,
                                    menuExpanded = contextMenuApp?.packageName == app.packageName,
                                    onMenuDismiss = { contextMenuApp = null },
                                    selectionMode = selectionMode,
                                    selected = app.packageName in selectedPackages,
                                    isFavorite = app.packageName in config.favoritePackages,
                                    showAddToFavorites = true,
                                    onAddToFavorites = { onAddToFavorites(setOf(app.packageName)) },
                                    onAppInfo = { onAppInfo(app.packageName) },
                                    onRename = { onRequestRename(app.packageName, app.label) },
                                    onHide = { onHideApp(app.packageName) },
                                    onUninstall = { uninstallAppCleanly(app.packageName) },
                                    onSplit = { onLaunchWindowed(app.packageName, false) },
                                    onFreeform = { onLaunchWindowed(app.packageName, true) },
                                    onSelectMode = {
                                        contextMenuApp = null
                                        selectedPackages.clear()
                                        selectionMode = true
                                    }
                                )
                            }
                        }
                    }
                } else if (displayedApps.isEmpty()) {
                    EmptyAppsMessage(
                        message = if (favoriteMode) "Marca aplicaciones como favoritas en Ajustes." else "No hay aplicaciones disponibles."
                    )
                } else {
                    val columns = config.gridColumns.coerceIn(1, 5)
                    val preferredIconSize = if (config.compactGrid) minOf(config.iconSizeDp, 44) else config.iconSizeDp
                    val showLabels = if (favoriteMode) !config.hideFavoriteLabels else !config.hideAllLabels
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val gridPadding = if (config.compactGrid) 4.dp else 8.dp
                        val cellWidthDp = (
                            maxWidth - gridPadding * 2 - config.gridSpacingDp.dp * (columns - 1)
                        ) / columns
                        val renderedIconSize = minOf(
                            preferredIconSize,
                            cellWidthDp.value.toInt().coerceAtLeast(1)
                        )
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = if (config.compactGrid) {
                                PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 12.dp)
                            } else {
                                PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 24.dp)
                            },
                            horizontalArrangement = Arrangement.spacedBy(config.gridSpacingDp.dp),
                            verticalArrangement = Arrangement.spacedBy(config.gridSpacingDp.dp)
                        ) {
                            items(displayedApps, key = { it.packageName }) { app ->
                                val isDragging = draggingPackage == app.packageName
                                AppGridItem(
                                    app = app,
                                    iconSize = renderedIconSize,
                                    compact = config.compactGrid,
                                    showLabel = showLabels,
                                    onClick = { activateGridItem(app) },
                                    reorderEnabled = true,
                                    longPressTimeoutMs = if (favoriteMode) config.appMenuLongPressFavoritesMs else config.appMenuLongPressAllMs,
                                    isDragging = isDragging,
                                    dragOffset = dragOffsetState,
                                    onDragStart = { packageName, start ->
                                        pendingSwapPackage = null
                                        draggingPackage = packageName
                                        dropTargetPackage = packageName
                                        val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == packageName }
                                        dragStartPosition = if (item != null) {
                                            Offset(item.offset.x + start.x, item.offset.y + start.y)
                                        } else start
                                        dragOffsetState.value = Offset.Zero
                                    },
                                    onDrag = { _, delta ->
                                        dragOffsetState.value += delta
                                        val fingerX = dragStartPosition.x + dragOffsetState.value.x
                                        val fingerY = dragStartPosition.y + dragOffsetState.value.y
                                        val target = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                            fingerX >= item.offset.x && fingerX < item.offset.x + item.size.width &&
                                                fingerY >= item.offset.y && fingerY < item.offset.y + item.size.height
                                        }
                                        (target?.key as? String)?.let { dropTargetPackage = it }
                                    },
                                    onDragEnd = finishDrag,
                                    onLongPress = { contextMenuApp = app },
                                    menuExpanded = contextMenuApp?.packageName == app.packageName,
                                    onMenuDismiss = { contextMenuApp = null },
                                    selectionMode = selectionMode,
                                    selected = app.packageName in selectedPackages,
                                    isFavorite = app.packageName in config.favoritePackages,
                                    showAddToFavorites = !favoriteMode,
                                    onAddToFavorites = { onAddToFavorites(setOf(app.packageName)) },
                                    onAppInfo = { onAppInfo(app.packageName) },
                                    onRename = { onRequestRename(app.packageName, app.label) },
                                    onHide = {
                                        if (favoriteMode) onRemoveFavorite(app.packageName)
                                        else onHideApp(app.packageName)
                                    },
                                    onUninstall = { uninstallAppCleanly(app.packageName) },
                                    onSplit = { onLaunchWindowed(app.packageName, false) },
                                    onFreeform = { onLaunchWindowed(app.packageName, true) },
                                    onSelectMode = {
                                        contextMenuApp = null
                                        selectedPackages.clear()
                                        selectionMode = true
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun EmptyAppsMessage(message: String = "No hay aplicaciones disponibles") {
        Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) {
            Text(message, color = Color.LightGray, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }

    @Composable
    private fun FullListAppItem(
        app: LaunchableApp,
        onClick: () -> Unit,
        onLongPress: () -> Unit,
        longPressTimeoutMs: Int,
        menuExpanded: Boolean,
        onMenuDismiss: () -> Unit,
        selectionMode: Boolean,
        selected: Boolean,
        isFavorite: Boolean,
        showAddToFavorites: Boolean,
        onAddToFavorites: () -> Unit,
        onAppInfo: () -> Unit,
        onRename: () -> Unit,
        onHide: () -> Unit,
        onUninstall: () -> Unit,
        onSplit: () -> Unit,
        onFreeform: () -> Unit,
        onSelectMode: () -> Unit
    ) {
        val bitmap = app.imageBitmap
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .appHoldAndDrag(
                    packageName = app.packageName,
                    dragEnabled = false,
                    longPressTimeoutMs = longPressTimeoutMs,
                    onClick = onClick,
                    onLongPress = onLongPress,
                    onDragStart = { _, _ -> },
                    onDrag = { _, _ -> },
                    onDragEnd = {}
                )
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Image(bitmap = bitmap, contentDescription = app.label, modifier = Modifier.size(38.dp))
                if (selectionMode) SelectionBadge(selected, Modifier.align(Alignment.TopStart))
            }
            Text(app.label, color = Color.White, style = PANEL_FOREGROUND_TEXT_STYLE, modifier = Modifier.weight(1f).padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            AppActionsPopup(
                expanded = menuExpanded,
                onDismiss = onMenuDismiss,
                isFavorite = isFavorite,
                showAddToFavorites = showAddToFavorites,
                onAddToFavorites = onAddToFavorites,
                onAppInfo = onAppInfo,
                onRename = onRename,
                onHide = onHide,
                onUninstall = onUninstall,
                onSplit = onSplit,
                onFreeform = onFreeform,
                onSelectMode = onSelectMode
            )
        }
    }

    @Composable
    private fun AppGridItem(
        app: LaunchableApp,
        iconSize: Int,
        compact: Boolean,
        onClick: () -> Unit,
        reorderEnabled: Boolean,
        longPressTimeoutMs: Int,
        showLabel: Boolean,
        isDragging: Boolean,
        dragOffset: State<Offset>,
        onDragStart: (String, Offset) -> Unit,
        onDrag: (String, Offset) -> Unit,
        onDragEnd: () -> Unit,
        onLongPress: () -> Unit,
        menuExpanded: Boolean,
        onMenuDismiss: () -> Unit,
        selectionMode: Boolean,
        selected: Boolean,
        isFavorite: Boolean,
        showAddToFavorites: Boolean,
        onAddToFavorites: () -> Unit,
        onAppInfo: () -> Unit,
        onRename: () -> Unit,
        onHide: () -> Unit,
        onUninstall: () -> Unit,
        onSplit: () -> Unit,
        onFreeform: () -> Unit,
        onSelectMode: () -> Unit
    ) {
        val latestOnDragStart by rememberUpdatedState(onDragStart)
        val latestOnDrag by rememberUpdatedState(onDrag)
        val latestOnDragEnd by rememberUpdatedState(onDragEnd)
        val bitmap = app.imageBitmap
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(if (isDragging) 1f else 0f)
                .appHoldAndDrag(
                    packageName = app.packageName,
                    dragEnabled = reorderEnabled && !selectionMode,
                    longPressTimeoutMs = longPressTimeoutMs,
                    onClick = onClick,
                    onLongPress = onLongPress,
                    onDragStart = latestOnDragStart,
                    onDrag = latestOnDrag,
                    onDragEnd = latestOnDragEnd
                )
                .then(
                    if (isDragging) {
                        Modifier.graphicsLayer {
                            val offset = dragOffset.value
                            translationX = offset.x
                            translationY = offset.y
                            scaleX = 1.06f
                            scaleY = 1.06f
                            shadowElevation = 10.dp.toPx()
                        }
                    } else {
                        Modifier
                    }
                )
                .padding(vertical = if (compact) 0.dp else 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box {
                Image(
                    bitmap = bitmap,
                    contentDescription = app.label,
                    modifier = Modifier.size(iconSize.dp).clip(RoundedCornerShape(if (compact) 12.dp else 18.dp))
                )
                if (selectionMode) SelectionBadge(selected, Modifier.align(Alignment.TopStart))
            }
            if (showLabel) {
                Spacer(Modifier.height(if (compact) 2.dp else 5.dp))
                Text(
                    text = app.label,
                    color = Color(0xFFF3F3F5),
                    fontSize = (iconSize * 0.2f).coerceIn(7f, if (compact) 9f else 11f).sp,
                    lineHeight = (iconSize * 0.24f).coerceIn(9f, if (compact) 11f else 14f).sp,
                    textAlign = TextAlign.Center,
                    style = PANEL_FOREGROUND_TEXT_STYLE,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            AppActionsPopup(
                expanded = menuExpanded,
                onDismiss = onMenuDismiss,
                isFavorite = isFavorite,
                showAddToFavorites = showAddToFavorites,
                onAddToFavorites = onAddToFavorites,
                onAppInfo = onAppInfo,
                onRename = onRename,
                onHide = onHide,
                onUninstall = onUninstall,
                onSplit = onSplit,
                onFreeform = onFreeform,
                onSelectMode = onSelectMode
            )
        }
    }

    @Composable
    private fun SelectionBadge(selected: Boolean, modifier: Modifier = Modifier) {
        Box(
            modifier = modifier
                .size(20.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (selected) Color(0xFF2BB99A) else Color(0xAA121214))
                .border(1.dp, Color.White, androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }

    @Composable
    private fun BoltActionsPopup(
        expanded: Boolean,
        onDismiss: () -> Unit,
        onSelect: (String) -> Unit
    ) {
        val entries = listOf(
            SidebarMenuEntry("optimize", "Optimizar", Icons.Default.Bolt),
            SidebarMenuEntry("background_apps", "Aplicaciones en segundo plano", Icons.Default.Apps),
            SidebarMenuEntry("bank_mode", "Modo Banco", Icons.Default.Security),
            SidebarMenuEntry("applications", "Aplicaciones", Icons.Default.Apps),
            SidebarMenuEntry("notifications", "Notificaciones", Icons.Default.Notifications),
            SidebarMenuEntry("information", "Información", Icons.Default.Info),
            SidebarMenuEntry("all_files", "Acceso a todos los archivos", Icons.Default.Folder),
            SidebarMenuEntry("overlay", "Aparecer encima", Icons.Default.Layers),
            SidebarMenuEntry("usage_access", "Acceso a datos", Icons.Default.BarChart),
            SidebarMenuEntry("write_settings", "Modificar ajustes de sistema", Icons.Default.Tune),
            SidebarMenuEntry("accessibility", "Accesibilidad", Icons.Default.Accessibility),
            SidebarMenuEntry("security", "Otros ajustes de seguridad", Icons.Default.Security),
            SidebarMenuEntry("wifi", "Wi-Fi", Icons.Default.Wifi),
            SidebarMenuEntry("vpn", "VPN", Icons.Default.VpnKey)
        )
        ShortcutActionsPopup(expanded, onDismiss, onSelect, entries)
    }

    @Composable
    private fun ToolsActionsPopup(
        expanded: Boolean,
        showCacheOptions: Boolean,
        onDismiss: () -> Unit,
        onSelect: (String) -> Unit
    ) {
        val entries = if (showCacheOptions) {
            listOf(
                SidebarMenuEntry("clean_user_cache", "Apps de usuario", Icons.Default.CleaningServices),
                SidebarMenuEntry("clean_system_cache", "Apps del sistema", Icons.Default.Settings),
                SidebarMenuEntry("clean_all_cache", "Todas las apps", Icons.Default.CleaningServices)
            )
        } else {
            listOf(
                SidebarMenuEntry("cache_tools", "Limpiar caché", Icons.Default.CleaningServices),
                SidebarMenuEntry("background_apps", "Aplicaciones en segundo plano", Icons.Default.Apps),
                SidebarMenuEntry("close_apps", "Cerrar aplicaciones", Icons.Default.Apps),
                SidebarMenuEntry("uninstall_apps", "Desinstalar", Icons.Default.Delete),
                SidebarMenuEntry("hidden_apps", "Aplicaciones ocultas", Icons.Default.VisibilityOff),
                SidebarMenuEntry("suspicious_apps", "Apps sospechosas", Icons.Default.Security),
                SidebarMenuEntry("audit_apps", "Auditoría de Apps", Icons.Default.Security)
            )
        }
        ShortcutActionsPopup(expanded, onDismiss, onSelect, entries)
    }

    @Composable
    private fun TouchOptionsPopup(
        expanded: Boolean, menuLevel: Int, refreshTrigger: Int, enabled: Boolean, pencilEnabled: Boolean,
        onChangeLevel: (Int) -> Unit, onDismiss: () -> Unit, isFrozenCheck: (List<String>) -> Boolean,
        onToggleFreeze: (String, List<String>, Boolean) -> Unit, onTogglePencil: (Boolean) -> Unit,
        onTogglePresses: (Boolean) -> Unit, onClosePanel: () -> Unit
    ) {
        if (!expanded) return
        val positionProvider = remember { object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                val y = if (anchorBounds.bottom + popupContentSize.height <= windowSize.height) anchorBounds.bottom else (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
                return IntOffset(x, y)
            }
        }}
        val playStorePkgs = listOf("com.android.vending")
        val systemBloatPkgs = listOf("com.applovin.array.apphub.samsung", "com.samsung.android.app.sharelive", "com.sec.android.diagmonagent", "com.miui.analytics", "com.miui.msa.global", "com.xiaomi.mipicks", "com.miui.daemon", "com.xiaomi.joyose", "com.miui.yellowpage", "com.google.android.feedback", "com.google.android.apps.wellbeing", "com.google.android.marvin.talkback")
        val bravePkgs = listOf("com.brave.browser")
        val variosItems = listOf(
            Triple("Modos y rutinas", listOf("com.samsung.android.app.routines"), Icons.Default.Refresh),
            Triple("Game Optimizing (GOS)", listOf("com.samsung.android.game.gos"), Icons.Default.Bolt),
            Triple("Compartir en grupos", listOf("com.samsung.android.mobileservice"), Icons.Default.Apps),
            Triple("Cámara (Samsung)", listOf("com.sec.android.app.camera"), Icons.Default.VisibilityOff),
            Triple("Device Health Services", listOf("com.google.android.apps.turbo"), Icons.Default.Favorite),
            Triple("Mensajes (SMS)", listOf("com.google.android.apps.messaging", "com.android.mms"), Icons.Default.Notifications),
            Triple("Teclado Sistema", listOf("com.samsung.android.honeyboard", "com.google.android.inputmethod.latin", "com.android.inputmethod.latin"), Icons.Default.Edit),
            Triple("Diccionario del usuario", listOf("com.android.providers.userdictionary"), Icons.Default.Info),
            Triple("Captura de pantalla", listOf("com.samsung.android.app.smartcapture", "com.miui.screenshot"), Icons.Default.Layers),
            Triple("Transferencia USB (MTP)", listOf("com.samsung.android.MtpApplication", "com.android.mtp"), Icons.Default.Folder),
            Triple("Contactos (Sistema)", listOf("com.android.providers.contacts", "com.samsung.android.providers.contacts"), Icons.Default.Security),
            Triple("Números bloqueados (Sistema)", listOf("com.android.providers.blockednumber"), Icons.Default.Security)
        )
        Popup(popupPositionProvider = positionProvider, onDismissRequest = onDismiss, properties = PopupProperties(focusable = (menuLevel == 3), dismissOnBackPress = (menuLevel == 3), dismissOnClickOutside = true)) {
            Surface(modifier = Modifier.width(280.dp).heightIn(max = 380.dp), shape = RoundedCornerShape(14.dp), color = Color(0xF21E2228), border = BorderStroke(1.dp, Color(0xFF333A45))) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                    if (menuLevel == 0) {
                        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (enabled) Color(0x332BB99A) else Color.Transparent).clickable { onTogglePresses(!enabled) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Accessibility, contentDescription = null, tint = if (enabled) Color(0xFF4EE2C0) else Color(0xFFD7DEE7), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Mostrar presiones", color = if (enabled) Color(0xFF4EE2C0) else Color(0xFFF1F5F9), fontSize = 13.sp, modifier = Modifier.weight(1f)); Switch(checked = enabled, onCheckedChange = null)
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (pencilEnabled) Color(0x332BB99A) else Color.Transparent).clickable { onTogglePencil(!pencilEnabled) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Edit, contentDescription = null, tint = if (pencilEnabled) Color(0xFF4EE2C0) else Color(0xFFD7DEE7), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Lápiz", color = if (pencilEnabled) Color(0xFF4EE2C0) else Color(0xFFF1F5F9), fontSize = 13.sp, modifier = Modifier.weight(1f)); Switch(checked = pencilEnabled, onCheckedChange = null)
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                        val playFrozen = remember(refreshTrigger) { isFrozenCheck(playStorePkgs) }
                        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (playFrozen) Color(0x332BB99A) else Color.Transparent).clickable { onToggleFreeze("Play Store", playStorePkgs, !playFrozen) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Apps, contentDescription = null, tint = if (playFrozen) Color(0xFF4EE2C0) else Color(0xFFD7DEE7), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Congelar Play Store", color = if (playFrozen) Color(0xFF4EE2C0) else Color(0xFFF1F5F9), fontSize = 13.sp, modifier = Modifier.weight(1f)); Switch(checked = playFrozen, onCheckedChange = null)
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                        Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { onChangeLevel(1) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = Color(0xFF4EE2C0), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Liberar RAM", color = Color(0xFFF1F5F9), fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(">", color = Color(0xFFD7DEE7), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                        Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { onChangeLevel(3) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = Color(0xFF4EE2C0), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Apps congeladas", color = Color(0xFFF1F5F9), fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(">", color = Color(0xFFD7DEE7), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                        Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).clickable {
                            onDismiss()
                            onClosePanel()
                            runCatching {
                                startActivity(Intent(this@SidebarService, BatchUninstallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFF4EE2C0), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Desinstalar", color = Color(0xFFF1F5F9), fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(">", color = Color(0xFFD7DEE7), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                        Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { onDismiss(); onClosePanel() }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFD7DEE7), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Cerrar panel", color = Color(0xFFF1F5F9), fontSize = 13.sp)
                        }
                    } else if (menuLevel == 1) {
                        Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { onChangeLevel(0) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("<", color = Color(0xFF4EE2C0), fontSize = 15.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.width(12.dp)); Text("Volver · Liberar RAM", color = Color(0xFF4EE2C0), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                        val bloatFrozen = remember(refreshTrigger) { isFrozenCheck(systemBloatPkgs) }
                        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (bloatFrozen) Color(0x332BB99A) else Color.Transparent).clickable { onToggleFreeze("Bloatware Sistema", systemBloatPkgs, !bloatFrozen) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CleaningServices, contentDescription = null, tint = if (bloatFrozen) Color(0xFF4EE2C0) else Color(0xFFD7DEE7), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Bloatware Sistema", color = if (bloatFrozen) Color(0xFF4EE2C0) else Color(0xFFF1F5F9), fontSize = 13.sp, modifier = Modifier.weight(1f)); Switch(checked = bloatFrozen, onCheckedChange = null)
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                        val braveFrozen = remember(refreshTrigger) { isFrozenCheck(bravePkgs) }
                        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (braveFrozen) Color(0x332BB99A) else Color.Transparent).clickable { onToggleFreeze("Brave", bravePkgs, !braveFrozen) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Apps, contentDescription = null, tint = if (braveFrozen) Color(0xFF4EE2C0) else Color(0xFFD7DEE7), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Brave Browser", color = if (braveFrozen) Color(0xFF4EE2C0) else Color(0xFFF1F5F9), fontSize = 13.sp, modifier = Modifier.weight(1f)); Switch(checked = braveFrozen, onCheckedChange = null)
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                        Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { onChangeLevel(2) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = Color(0xFF4EE2C0), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp)); Text("Varios", color = Color(0xFFF1F5F9), fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(">", color = Color(0xFFD7DEE7), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    } else if (menuLevel == 3) {
                        var searchQuery by remember { mutableStateOf("") }
                        var localScanTick by remember { mutableStateOf(0) }
                        var selectedPkgs by remember { mutableStateOf(setOf<String>()) }
                        var mainTab by remember { mutableStateOf(0) }
                        var systemSubTab by remember { mutableStateOf(0) }
                        var sortMode by remember { mutableStateOf(0) }
                        var confirmUnsafeAction by remember { mutableStateOf<String?>(null) }
                        var scannedApps by remember { mutableStateOf<List<FreezableAppEntry>>(emptyList()) }
                        androidx.compose.runtime.LaunchedEffect(refreshTrigger, localScanTick) {
                            scannedApps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                scanAllFreezableApps()
                            }
                        }
                        val personalCount = remember(scannedApps) { scannedApps.count { !it.isSystemApp } }
                        val safeSysCount = remember(scannedApps) { scannedApps.count { it.isSystemApp && it.isSafeSystemApp } }
                        val unsafeSysCount = remember(scannedApps) { scannedApps.count { it.isSystemApp && !it.isSafeSystemApp } }
                        val filteredApps = remember(scannedApps, mainTab, systemSubTab, sortMode, searchQuery) {
                            val q = searchQuery.trim().lowercase()
                            val cat = scannedApps.filter { app ->
                                when (mainTab) {
                                    0 -> !app.isSystemApp
                                    else -> app.isSystemApp && (if (systemSubTab == 0) app.isSafeSystemApp else !app.isSafeSystemApp)
                                }
                            }.filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
                            when (sortMode) {
                                1 -> cat.sortedWith(compareBy<FreezableAppEntry> { it.lastTimeUsed }.thenBy { it.label.lowercase() })
                                2 -> cat.sortedWith(compareByDescending<FreezableAppEntry> { it.firstInstallTime }.thenBy { it.label.lowercase() })
                                else -> cat.sortedBy { it.label.lowercase() }
                            }
                        }
                        Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { onChangeLevel(0) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("<", color = Color(0xFF4EE2C0), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            Text("Volver · Apps (${filteredApps.size})", color = Color(0xFF4EE2C0), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            if (selectedPkgs.isNotEmpty()) {
                                Text("Limpiar", color = Color(0xFFD7DEE7), fontSize = 11.sp, modifier = Modifier.clickable { selectedPkgs = emptySet(); confirmUnsafeAction = null })
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Personales ($personalCount)" to 0, "Sistema (${safeSysCount + unsafeSysCount})" to 1).forEach { (title, idx) ->
                                val active = mainTab == idx
                                Box(Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(8.dp)).background(if (active) Color(0xFF2BB99A) else Color(0xFF282E38)).clickable { mainTab = idx; selectedPkgs = emptySet(); confirmUnsafeAction = null }, contentAlignment = Alignment.Center) {
                                    Text(title, color = if (active) Color(0xFF0E1418) else Color(0xFFD7DEE7), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                        if (mainTab == 1) {
                            Text("Aviso: Congelar apps de sistema puede causar fallos o daños en el equipo.", color = Color(0xFFFFB74D), fontSize = 10.sp, lineHeight = 13.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x26FF9800)).padding(6.dp))
                            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Seguras ($safeSysCount)" to 0, "No seguras ($unsafeSysCount)" to 1).forEach { (title, idx) ->
                                    val active = systemSubTab == idx
                                    val bg = if (!active) Color(0xFF282E38) else if (idx == 0) Color(0xFF2BB99A) else Color(0xFFE57373)
                                    Box(Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(7.dp)).background(bg).clickable { systemSubTab = idx; selectedPkgs = emptySet(); confirmUnsafeAction = null }, contentAlignment = Alignment.Center) {
                                        Text(title, color = if (active) Color(0xFF0E1418) else Color(0xFFD7DEE7), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    }
                                }
                            }
                        }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).height(36.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF282E38)).border(1.dp, Color(0xFF3B4452), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) Text("Buscar app o paquete...", color = Color(0xFF8E99A8), fontSize = 12.sp)
                            BasicTextField(value = searchQuery, onValueChange = { searchQuery = it }, singleLine = true, textStyle = TextStyle(color = Color(0xFFF1F5F9), fontSize = 12.sp), cursorBrush = SolidColor(Color(0xFF4EE2C0)), modifier = Modifier.fillMaxWidth())
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("A-Z" to 0, "Menos usadas" to 1, "Recientes" to 2).forEach { (label, idx) ->
                                val active = sortMode == idx
                                Box(Modifier.weight(1f).height(25.dp).clip(RoundedCornerShape(6.dp)).background(if (active) Color(0xFF334155) else Color(0xFF232830)).clickable { sortMode = idx }, contentAlignment = Alignment.Center) {
                                    Text(label, color = if (active) Color(0xFF4EE2C0) else Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                                }
                            }
                        }
                        if (selectedPkgs.isNotEmpty()) {
                            val needsConfirm = mainTab == 1 && systemSubTab == 1
                            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF2BB99A)).clickable { if (needsConfirm) confirmUnsafeAction = "freeze" else applyBatchPackageActionRoot(selectedPkgs.toList(), "freeze") { selectedPkgs = emptySet(); localScanTick++ } }, contentAlignment = Alignment.Center) { Text("Congelar (${selectedPkgs.size})", color = Color(0xFF0E1418), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF334155)).clickable { confirmUnsafeAction = null; applyBatchPackageActionRoot(selectedPkgs.toList(), "enable") { selectedPkgs = emptySet(); localScanTick++ } }, contentAlignment = Alignment.Center) { Text("Activar", color = Color(0xFFF1F5F9), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF475569)).clickable { if (needsConfirm) confirmUnsafeAction = "suspend" else applyBatchPackageActionRoot(selectedPkgs.toList(), "suspend") { selectedPkgs = emptySet(); localScanTick++ } }, contentAlignment = Alignment.Center) { Text("Suspender", color = Color(0xFFF1F5F9), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                            }
                            if (confirmUnsafeAction != null) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp).clip(RoundedCornerShape(7.dp)).background(Color(0x33E57373)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("¿Confirmas esta acción en app no segura?", color = Color(0xFFFFCDD2), fontSize = 10.sp, modifier = Modifier.weight(1f))
                                    Text("Sí", color = Color(0xFFFF8A80), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { val act = confirmUnsafeAction ?: "freeze"; confirmUnsafeAction = null; applyBatchPackageActionRoot(selectedPkgs.toList(), act) { selectedPkgs = emptySet(); localScanTick++ } }.padding(horizontal = 8.dp, vertical = 2.dp))
                                    Text("No", color = Color(0xFFD7DEE7), fontSize = 11.sp, modifier = Modifier.clickable { confirmUnsafeAction = null }.padding(horizontal = 6.dp, vertical = 2.dp))
                                }
                            }
                        }
                        filteredApps.forEach { app ->
                            val isChecked = app.packageName in selectedPkgs
                            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).height(1.dp).background(Color(0xFF2D3440)))
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (isChecked) Color(0x262BB99A) else Color.Transparent).clickable { selectedPkgs = if (isChecked) selectedPkgs - app.packageName else selectedPkgs + app.packageName }.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = isChecked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = Color(0xFF4EE2C0), uncheckedColor = Color(0xFF8E99A8)))
                                val rowIcon = remember(app.packageName) {
                                    app.icon ?: runCatching {
                                        packageManager.getApplicationIcon(app.packageName).toBitmap(56, 56).asImageBitmap()
                                    }.getOrNull()
                                }
                                if (rowIcon != null) {
                                    Image(bitmap = rowIcon, contentDescription = app.label, modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)))
                                    Spacer(Modifier.width(8.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, color = Color(0xFFF1F5F9), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (app.isFrozen) "Congelada · ${app.packageName}" else app.packageName, color = if (app.isFrozen) Color(0xFF4EE2C0) else Color(0xFF8E99A8), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { onChangeLevel(1) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("<", color = Color(0xFF4EE2C0), fontSize = 15.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.width(12.dp)); Text("Volver · Varios", color = Color(0xFF4EE2C0), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        variosItems.forEach { (itemLabel, itemPkgs, itemIcon) ->
                            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0xFF333A45)))
                            val itemFrozen = remember(refreshTrigger) { isFrozenCheck(itemPkgs) }
                            Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (itemFrozen) Color(0x332BB99A) else Color.Transparent).clickable { onToggleFreeze(itemLabel, itemPkgs, !itemFrozen) }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(itemIcon, contentDescription = null, tint = if (itemFrozen) Color(0xFF4EE2C0) else Color(0xFFD7DEE7), modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp)); Text(itemLabel, color = if (itemFrozen) Color(0xFF4EE2C0) else Color(0xFFF1F5F9), fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1); Switch(checked = itemFrozen, onCheckedChange = null)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ShortcutActionsPopup(
        expanded: Boolean,
        onDismiss: () -> Unit,
        onSelect: (String) -> Unit,
        entries: List<SidebarMenuEntry>
    ) {
        val positionProvider = remember {
            object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect,
                    windowSize: IntSize,
                    layoutDirection: LayoutDirection,
                    popupContentSize: IntSize
                ): IntOffset {
                    val maxLeft = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                    val left = (anchorBounds.right - popupContentSize.width).coerceIn(0, maxLeft)
                    val below = anchorBounds.bottom
                    val top = if (below + popupContentSize.height <= windowSize.height) {
                        below
                    } else {
                        (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
                    }
                    return IntOffset(left, top)
                }
            }
        }
        if (expanded) {
            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = onDismiss,
                properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = true)
            ) {
                Surface(
                    modifier = Modifier.width(280.dp).heightIn(max = 320.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xF21E2228),
                    shadowElevation = 14.dp,
                    border = BorderStroke(1.dp, Color(0xFF333A45))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp)
                    ) {
                        entries.forEachIndexed { index, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .padding(horizontal = 6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (index == 0) Color(0x332BB99A) else Color.Transparent)
                                    .clickable { onDismiss(); onSelect(entry.id) }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = entry.icon,
                                    contentDescription = null,
                                    tint = when {
                                        index == 0 -> Color(0xFF62D7B5)
                                        entry.id == "wifi" -> Color.White
                                        else -> Color(0xFFD7DEE7)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = entry.label,
                                    color = if (index == 0) Color(0xFF62D7B5) else Color(0xFFF1F5F9),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (index == 0) {
                                Box(
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                                        .height(1.dp).background(Color(0xFF333A45))
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun AppActionsPopup(
        expanded: Boolean,
        onDismiss: () -> Unit,
        isFavorite: Boolean,
        showAddToFavorites: Boolean,
        onAddToFavorites: () -> Unit,
        onAppInfo: () -> Unit,
        onRename: () -> Unit,
        onHide: () -> Unit,
        onUninstall: () -> Unit,
        onSplit: () -> Unit,
        onFreeform: () -> Unit,
        onSelectMode: () -> Unit
    ) {
        val positionProvider = remember {
            object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect,
                    windowSize: IntSize,
                    layoutDirection: LayoutDirection,
                    popupContentSize: IntSize
                ): IntOffset {
                    val left = ((anchorBounds.left + anchorBounds.right - popupContentSize.width) / 2)
                        .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                    val top = (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
                    return IntOffset(left, top)
                }
            }
        }
        if (expanded) {
            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = onDismiss,
                properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = true)
            ) {
                Column(
                    modifier = Modifier
                        .width(224.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF242427))
                        .padding(vertical = 4.dp)
                ) {
                    AppActionRow("Información de la app", onDismiss, onAppInfo)
                    AppActionRow("Editar nombre", onDismiss, onRename)
                    if (showAddToFavorites && !isFavorite) {
                        AppActionRow("Añadir a Favoritos", onDismiss, onAddToFavorites)
                    }
                    AppActionRow("Eliminar", onDismiss, onHide)
                    AppActionRow("Desinstalar", onDismiss, onUninstall)
                    AppActionRow("Pantalla dividida", onDismiss, onSplit)
                    AppActionRow("Vista emergente", onDismiss, onFreeform)
                    AppActionRow("Modo Selección (Select)", onDismiss, onSelectMode)
                }
            }
        }
    }

    @Composable
    private fun AppActionRow(label: String, dismiss: () -> Unit, action: () -> Unit) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 14.sp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(indication = null, interactionSource = null) {
                    dismiss()
                    action()
                }
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }

    companion object {
        const val ACTION_START = "com.example.smartedgesidebar.action.START"
        const val ACTION_STOP = "com.example.smartedgesidebar.action.STOP"
        private const val TOUCH_LOCK_DOUBLE_TAP_TIMEOUT_MS = 450L
        private const val CHANNEL_ID = "smart_edge_sidebar_service"
        private const val NOTIFICATION_ID = 7101

        @Volatile
        private var serviceActive = false

        fun isServiceActive(): Boolean = serviceActive
    }
}

private const val HANDLE_LONG_PRESS_TIMEOUT_MS = 700L

private val PANEL_FOREGROUND_TEXT_STYLE = TextStyle()

private fun Modifier.appHoldAndDrag(
    packageName: String,
    dragEnabled: Boolean,
    longPressTimeoutMs: Int,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: (String, Offset) -> Unit,
    onDrag: (String, Offset) -> Unit,
    onDragEnd: () -> Unit
): Modifier = pointerInput(packageName, dragEnabled, longPressTimeoutMs) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val pointerId = down.id
        var lastPosition = down.position
        var dragging = false
        var longPressed = false
        var finished = false
        val startedAt = SystemClock.uptimeMillis()
        val slop = viewConfiguration.touchSlop

        while (!finished) {
            val remaining = (longPressTimeoutMs.toLong() - (SystemClock.uptimeMillis() - startedAt)).coerceAtLeast(0L)
            val event = when {
                dragging -> awaitPointerEvent()
                remaining == 0L -> null
                else -> withTimeoutOrNull(remaining) { awaitPointerEvent() }
            }
            if (event == null) {
                if (!dragging && !longPressed) {
                    longPressed = true
                    down.consume()
                    // Open the contextual menu as soon as the selected tab threshold expires.
                    onLongPress()
                    while (true) {
                        val releaseEvent = awaitPointerEvent()
                        val release = releaseEvent.changes.firstOrNull { it.id == pointerId } ?: break
                        release.consume()
                        if (!release.pressed) break
                    }
                }
                finished = true
                continue
            }

            val change = event.changes.firstOrNull { it.id == pointerId }
            if (change == null) {
                finished = true
                continue
            }
            if (!change.pressed) {
                if (!dragging && !longPressed && change.previousPressed) onClick()
                finished = true
                continue
            }

            val delta = change.position - lastPosition
            lastPosition = change.position
            if (!dragging && !longPressed && (change.position - down.position).getDistance() > slop) {
                val heldLongEnoughToReorder = SystemClock.uptimeMillis() - startedAt >= viewConfiguration.longPressTimeoutMillis
                if (dragEnabled && heldLongEnoughToReorder) {
                    dragging = true
                    down.consume()
                    onDragStart(packageName, down.position)
                    change.consume()
                    // Include the full travel since ACTION_DOWN; using only the latest
                    // frame delta makes the dragged icon lag behind by the touch slop.
                    val initialDelta = change.position - down.position
                    if (initialDelta != Offset.Zero) onDrag(packageName, initialDelta)
                } else {
                    // A normal scroll before the reorder hold threshold stays with the scroll container.
                    finished = true
                }
            } else if (dragging) {
                change.consume()
                if (delta != Offset.Zero) onDrag(packageName, delta)
            } else if (longPressed) {
                change.consume()
            }
        }
        if (dragging) onDragEnd()
    }
}

private class OutsideAwareFrameLayout(
    context: Context,
    private val onOutsideTouch: () -> Unit
) : FrameLayout(context) {
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            onOutsideTouch()
            return true
        }
        return super.dispatchTouchEvent(event)
    }
}

private class GestureAwareFrameLayout(
    context: Context,
    private val currentConfig: () -> SidebarPreferences.Config,
    private val onGesture: (String) -> Unit,
    private val onTap: (Int) -> Unit,
    private val onLongPress: (Int) -> Unit,
    private val onMoveVertically: (Int) -> Unit,
    private val onMoveFinished: () -> Unit
) : FrameLayout(context) {
    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val directionThreshold = 32f * density
    private val longPressHandler = Handler(Looper.getMainLooper())
    private var touchActive = false
    private var longPressCanceled = false
    private var longPressTriggered = false
    private var downAt = 0L
    private val longPressRunnable = Runnable {
        if (touchActive && !longPressCanceled && !multiplePointers && !draggingHandle) {
            performLongClick()
        }
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val handleRect = RectF()
    private val handleClipPath = android.graphics.Path()
    private var downX = 0f
    private var downY = 0f
    private var downYPercent = 50
    private var downRawY = 0f
    private var lastRawY = 0f
    private var draggingHandle = false
    private var multiplePointers = false

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Botón flotante Smart Edge"
        setWillNotDraw(false)
        setOnLongClickListener {
            longPressTriggered = true
            onLongPress(downYPercent)
            true
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val settings = currentConfig()
        val visibleWidth = (settings.handleVisibleWidthDp * density).coerceAtMost(width.toFloat())
        val visibleHeight = minOf(settings.handleHeightDp * density, height.toFloat())
        val left = width - visibleWidth
        val top = (height - visibleHeight) / 2f
        handleRect.set(left, top, width.toFloat(), top + visibleHeight)
        val generalColor = if (settings.touchZoneGeneralColor == 0L) settings.handleColor else settings.touchZoneGeneralColor
        handlePaint.color = generalColor.toInt()
        val radius = 18f * density
        canvas.drawRoundRect(handleRect, radius, radius, handlePaint)
        val previewGesture = settings.touchZonePreviewGesture
        val topPercent = settings.touchZoneTopPercent[previewGesture]?.coerceIn(0, 100) ?: 20
        val bottomPercent = settings.touchZoneBottomPercent[previewGesture]?.coerceIn(0, 100) ?: 20
        handleClipPath.reset()
        handleClipPath.addRoundRect(handleRect, radius, radius, android.graphics.Path.Direction.CW)
        canvas.save()
        canvas.clipPath(handleClipPath)
        if (bottomPercent > 0) {
            handlePaint.color = settings.touchZoneBottomColor.toInt()
            canvas.drawRect(left, top + visibleHeight * (100 - bottomPercent) / 100f, width.toFloat(), top + visibleHeight, handlePaint)
        }
        if (topPercent > 0) {
            handlePaint.color = settings.touchZoneTopColor.toInt()
            canvas.drawRect(left, top, width.toFloat(), top + visibleHeight * topPercent / 100f, handlePaint)
        }
        canvas.restore()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downYPercent = if (height > 0) ((event.y / height.toFloat()) * 100f).roundToInt().coerceIn(0, 100) else 50
                downRawY = event.rawY
                lastRawY = event.rawY
                draggingHandle = false
                multiplePointers = false
                touchActive = true
                longPressCanceled = false
                longPressTriggered = false
                downAt = SystemClock.uptimeMillis()
                longPressHandler.removeCallbacks(longPressRunnable)
                longPressHandler.postDelayed(longPressRunnable, HANDLE_LONG_PRESS_TIMEOUT_MS)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiplePointers = true
                cancelPendingLongPress()
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                    cancelPendingLongPress()
                }
                if (!longPressTriggered && !multiplePointers && currentConfig().handleMovable) {
                    if (abs(event.rawY - downRawY) > touchSlop) draggingHandle = true
                    if (draggingHandle) {
                        val delta = (event.rawY - lastRawY).roundToInt()
                        if (delta != 0) onMoveVertically(delta)
                    }
                }
                lastRawY = event.rawY
            }
            MotionEvent.ACTION_UP -> {
                if (!longPressTriggered && !longPressCanceled && !multiplePointers && !draggingHandle &&
                    SystemClock.uptimeMillis() - downAt >= HANDLE_LONG_PRESS_TIMEOUT_MS
                ) {
                    performLongClick()
                }
                longPressHandler.removeCallbacks(longPressRunnable)
                touchActive = false
                if (longPressTriggered) {
                    // The long-press action already ran; suppress tap/swipe dispatch.
                } else if (draggingHandle) {
                    onMoveFinished()
                } else if (!multiplePointers) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val threshold = maxOf(directionThreshold, touchSlop * 1.5f)
                    if (abs(dx) < threshold && abs(dy) < threshold) {
                        performClick()
                    } else if (abs(dx) > abs(dy) * 1.3f && dx < -threshold) {
                        onGesture(SidebarPreferences.GESTURE_SWIPE_LEFT)
                    } else if (abs(dx) > abs(dy) * 1.3f && dx > threshold) {
                        onGesture(SidebarPreferences.GESTURE_SWIPE_RIGHT)
                    } else if (abs(dy) > abs(dx) * 1.3f && dy < -threshold) {
                        onGesture(SidebarPreferences.GESTURE_SWIPE_UP)
                    } else if (abs(dy) > abs(dx) * 1.3f && dy > threshold) {
                        onGesture(SidebarPreferences.GESTURE_SWIPE_DOWN)
                    }
                }
                draggingHandle = false
                multiplePointers = false
                longPressCanceled = false
                longPressTriggered = false
            }
            MotionEvent.ACTION_CANCEL -> {
                longPressHandler.removeCallbacks(longPressRunnable)
                touchActive = false
                if (draggingHandle) onMoveFinished()
                draggingHandle = false
                multiplePointers = false
                longPressCanceled = false
                longPressTriggered = false
            }
        }
        return true
    }

    private fun cancelPendingLongPress() {
        if (!longPressTriggered) longPressCanceled = true
        longPressHandler.removeCallbacks(longPressRunnable)
    }

    override fun onDetachedFromWindow() {
        longPressHandler.removeCallbacks(longPressRunnable)
        touchActive = false
        super.onDetachedFromWindow()
    }

    override fun performClick(): Boolean {
        super.performClick()
        onTap(downYPercent)
        return true
    }
}
