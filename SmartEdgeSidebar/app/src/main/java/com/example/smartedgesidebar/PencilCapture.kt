package com.example.smartedgesidebar

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

class PencilCaptureActivity : ComponentActivity() {
    private val projectionRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            PencilPreferences.setEnabled(this, false)
            finish()
            return@registerForActivityResult
        }
        captureCallback = { filePath ->
            runOnUiThread {
                if (filePath == null) {
                    PencilPreferences.setEnabled(this, false)
                    android.widget.Toast.makeText(this, "No se pudo capturar la pantalla.", android.widget.Toast.LENGTH_LONG).show()
                    finish()
                } else {
                    startActivity(Intent(this, PencilDrawingActivity::class.java)
                        .putExtra(PencilDrawingActivity.EXTRA_IMAGE_PATH, filePath))
                    finish()
                }
            }
        }
        val serviceIntent = Intent(this, PencilCaptureService::class.java)
            .putExtra(PencilCaptureService.EXTRA_RESULT_CODE, result.resultCode)
            .putExtra(PencilCaptureService.EXTRA_RESULT_DATA, result.data)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent) else startService(serviceIntent)
        } catch (_: Exception) {
            captureCallback?.invoke(null)
            captureCallback = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                PencilPreferences.setEnabled(this@PencilCaptureActivity, false)
                finish()
            }
        })
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.setDimAmount(0f)
        if (savedInstanceState == null) {
            val accessibilityCaptureStarted = SmartEdgeAccessibilityService.captureScreenshot { bitmap ->
                runOnUiThread {
                    if (bitmap == null) {
                        launchProjectionConsent()
                    } else {
                        showEditorFor(bitmap)
                    }
                }
            }
            if (!accessibilityCaptureStarted) launchProjectionConsent()
        }
    }

    private fun launchProjectionConsent() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionRequest.launch(manager.createScreenCaptureIntent())
    }

    private fun showEditorFor(bitmap: Bitmap) {
        try {
            val file = File(cacheDir, "pencil_capture_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            startActivity(Intent(this, PencilDrawingActivity::class.java)
                .putExtra(PencilDrawingActivity.EXTRA_IMAGE_PATH, file.absolutePath))
            finish()
        } catch (_: Exception) {
            runCatching { bitmap.recycle() }
            PencilPreferences.setEnabled(this, false)
            android.widget.Toast.makeText(this, "No se pudo preparar la captura para dibujar.", android.widget.Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onDestroy() {
        if (isFinishing) captureCallback = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var captureCallback: ((String?) -> Unit)? = null
        internal fun deliver(path: String?) {
            Handler(Looper.getMainLooper()).post {
                captureCallback?.invoke(path)
                captureCallback = null
            }
        }
    }
}

class PencilCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val handler = Handler(Looper.getMainLooper())
    private val delivered = AtomicBoolean(false)

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopCapture(null)
            return START_NOT_STICKY
        }
        createNotificationChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_launcher)
            .setContentTitle("Smart Edge · Lápiz")
            .setContentText("Capturando la pantalla…")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else startForeground(NOTIFICATION_ID, notification)
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopCapture(null) }
            }, handler)
            // Dar tiempo a que se cierre el diálogo de consentimiento y quede visible la app subyacente.
            handler.postDelayed({ beginCapture() }, 350L)
        } catch (_: Exception) {
            stopCapture(null)
        }
        return START_NOT_STICKY
    }

    private fun beginCapture() {
        try {
            val display = (getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
                ?: throw IllegalStateException("No hay pantalla disponible")
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
            val width = metrics.widthPixels.coerceAtLeast(1)
            val height = metrics.heightPixels.coerceAtLeast(1)
            val density = metrics.densityDpi.coerceAtLeast(1)
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            reader.setOnImageAvailableListener({ source ->
                if (delivered.get()) return@setOnImageAvailableListener
                val image = try { source.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
                try {
                    val plane = image.planes[0]
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val paddedWidth = rowStride / pixelStride
                    val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
                    padded.copyPixelsFromBuffer(plane.buffer)
                    val clean = Bitmap.createBitmap(padded, 0, 0, image.width.coerceAtMost(padded.width), image.height)
                    padded.recycle()
                    val output = File(cacheDir, "pencil_capture_${System.currentTimeMillis()}.png")
                    FileOutputStream(output).use { clean.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    clean.recycle()
                    stopCapture(output.absolutePath)
                } catch (_: Exception) {
                    stopCapture(null)
                } finally {
                    image.close()
                }
            }, handler)
            virtualDisplay = projection?.createVirtualDisplay(
                "SmartEdgePencilCapture", width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface, null, handler
            ) ?: throw IllegalStateException("No se pudo iniciar la captura")
        } catch (_: Exception) {
            stopCapture(null)
        }
    }

    private fun stopCapture(path: String?) {
        if (!delivered.compareAndSet(false, true)) return
        handler.removeCallbacksAndMessages(null)
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.stop() }
        projection = null
        PencilCaptureActivity.deliver(path)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Captura Lápiz", NotificationManager.IMPORTANCE_LOW))
        }
    }

    override fun onDestroy() {
        if (!delivered.get()) stopCapture(null)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        private const val CHANNEL_ID = "smart_edge_pencil_capture"
        private const val NOTIFICATION_ID = 7301
    }
}
