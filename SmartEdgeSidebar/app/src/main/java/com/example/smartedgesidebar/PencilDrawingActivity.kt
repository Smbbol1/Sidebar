package com.example.smartedgesidebar

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import kotlin.math.roundToInt

class PencilDrawingActivity : ComponentActivity() {
    private var askDiscard by mutableStateOf(false)
    private var pendingSave by mutableStateOf(false)
    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (pendingSave) {
            pendingSave = false
            if (granted) saveDrawing() else android.widget.Toast.makeText(this, "Se requiere permiso para guardar imágenes en esta versión de Android.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private lateinit var baseImage: Bitmap
    private val completedStrokes = mutableStateListOf<PencilStroke>()
    private var currentStroke by mutableStateOf<PencilStroke?>(null)
    private var drawTrigger by mutableIntStateOf(0)
    private var currentColor by mutableStateOf(0xFFFF3B30)
    private var lineWidth by mutableStateOf(5f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        currentColor = PencilPreferences.color(this)
        lineWidth = PencilPreferences.width(this)
        val filePath = intent.getStringExtra(EXTRA_IMAGE_PATH)
        baseImage = filePath?.let(BitmapFactory::decodeFile) ?: run {
            PencilPreferences.setEnabled(this, false)
            finish()
            return
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
            or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        setContent {
            PencilEditor(
                baseImage = baseImage,
                completedStrokes = completedStrokes,
                currentStroke = currentStroke,
                drawTrigger = drawTrigger,
                color = currentColor,
                lineWidth = lineWidth,
                onStrokeStarted = { point ->
                    currentStroke = PencilStroke(currentColor, lineWidth, mutableListOf(point))
                    drawTrigger++
                },
                onStrokeMoved = { point ->
                    currentStroke?.points?.add(point)
                    drawTrigger++
                },
                onStrokeEnded = {
                    currentStroke?.let(completedStrokes::add)
                    currentStroke = null
                    drawTrigger++
                },
                onUndo = {
                    if (currentStroke != null) currentStroke = null
                    else if (completedStrokes.isNotEmpty()) completedStrokes.removeAt(completedStrokes.lastIndex)
                    drawTrigger++
                },
                onSave = ::requestSave,
                onDiscard = { askDiscard = true },
                askDiscard = askDiscard,
                onConfirmDiscard = { closeEditor() },
                onDismissDiscard = { askDiscard = false },
                onColorChanged = { currentColor = it; PencilPreferences.setColor(this, it) },
                onWidthChanged = { lineWidth = it; PencilPreferences.setWidth(this, it) },
                onFolderPicked = { uri ->
                    if (uri != null) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                            PencilPreferences.setFolder(this, uri)
                            android.widget.Toast.makeText(this, "Carpeta de guardado actualizada.", android.widget.Toast.LENGTH_SHORT).show()
                        }.onFailure { android.widget.Toast.makeText(this, "No se pudo guardar el acceso a esa carpeta.", android.widget.Toast.LENGTH_LONG).show() }
                    }
                }
            )
        }
    }

    private fun requestSave() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingSave = true
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else saveDrawing()
    }

    private fun saveDrawing() {
        try {
            val result = Bitmap.createBitmap(baseImage.width, baseImage.height, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(result)
            canvas.drawBitmap(baseImage, null, Rect(0, 0, result.width, result.height), AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG))
            val density = resources.displayMetrics.density
            (completedStrokes.toList() + listOfNotNull(currentStroke)).forEach { stroke ->
                if (stroke.points.isEmpty()) return@forEach
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = stroke.color.toInt()
                    style = AndroidPaint.Style.STROKE
                    strokeCap = AndroidPaint.Cap.ROUND
                    strokeJoin = AndroidPaint.Join.ROUND
                    strokeWidth = stroke.widthDp * density * (baseImage.width.toFloat() / window.decorView.width.coerceAtLeast(1))
                }
                if (stroke.points.size == 1) {
                    paint.style = AndroidPaint.Style.FILL
                    val point = stroke.points.first()
                    canvas.drawCircle(point.x * result.width, point.y * result.height, paint.strokeWidth / 2f, paint)
                } else {
                    val path = AndroidPath()
                    stroke.points.forEachIndexed { index, point ->
                        val x = point.x * result.width
                        val y = point.y * result.height
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    canvas.drawPath(path, paint)
                }
            }
            val name = "CapturaLapiz_${System.currentTimeMillis()}.png"
            val chosenFolder = PencilPreferences.folder(this)
            if (chosenFolder != null) {
                val tree = DocumentFile.fromTreeUri(this, chosenFolder)
                    ?: throw IllegalStateException("La carpeta elegida ya no está disponible")
                val target = tree.createFile("image/png", name) ?: throw IllegalStateException("No se pudo crear el archivo en la carpeta elegida")
                contentResolver.openOutputStream(target.uri)?.use { result.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    ?: throw IllegalStateException("No se pudo escribir el archivo")
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CapturasLapiz")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("No se pudo crear la imagen en Fotos")
                contentResolver.openOutputStream(uri)?.use { result.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    ?: throw IllegalStateException("No se pudo escribir la imagen")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            } else {
                val folder = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "CapturasLapiz")
                if (!folder.exists() && !folder.mkdirs()) throw IllegalStateException("No se pudo crear Pictures/CapturasLapiz")
                val output = java.io.File(folder, name)
                output.outputStream().use { result.compress(Bitmap.CompressFormat.PNG, 100, it) }
                android.media.MediaScannerConnection.scanFile(this, arrayOf(output.absolutePath), arrayOf("image/png"), null)
            }
            result.recycle()
            android.widget.Toast.makeText(this, "Captura guardada: $name", android.widget.Toast.LENGTH_LONG).show()
            closeEditor()
        } catch (error: Exception) {
            android.widget.Toast.makeText(this, "No se pudo guardar: ${error.message ?: "error de almacenamiento"}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun closeEditor() {
        PencilPreferences.setEnabled(this, false)
        runCatching { if (::baseImage.isInitialized && !baseImage.isRecycled) baseImage.recycle() }
        intent.getStringExtra(EXTRA_IMAGE_PATH)?.let { runCatching { java.io.File(it).delete() } }
        finish()
    }

    override fun onDestroy() {
        PencilPreferences.setEnabled(this, false)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_IMAGE_PATH = "pencil_screenshot_path"
    }
}

private data class PencilStroke(val color: Long, val widthDp: Float, val points: MutableList<Offset>)

@Composable
private fun PencilEditor(
    baseImage: Bitmap,
    completedStrokes: List<PencilStroke>,
    currentStroke: PencilStroke?,
    drawTrigger: Int,
    color: Long,
    lineWidth: Float,
    onStrokeStarted: (Offset) -> Unit,
    onStrokeMoved: (Offset) -> Unit,
    onStrokeEnded: () -> Unit,
    onUndo: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    askDiscard: Boolean,
    onConfirmDiscard: () -> Unit,
    onDismissDiscard: () -> Unit,
    onColorChanged: (Long) -> Unit,
    onWidthChanged: (Float) -> Unit,
    onFolderPicked: (Uri?) -> Unit
) {
    val context = LocalContext.current
    var showSettings by remember { mutableStateOf(false) }
    var toolbarOffset by remember { mutableStateOf(IntOffset.Zero) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree(), onFolderPicked)
    BackHandler { onDiscard() }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Image(baseImage.asImageBitmap(), contentDescription = "Captura de pantalla", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun normalized(point: Offset) = Offset(
                        (point.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                        (point.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    )
                    onStrokeStarted(normalized(down.position))
                    down.consume()
                    var previousPosition = down.position
                    var isPressed = true
                    while (isPressed) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.position != previousPosition) {
                            onStrokeMoved(normalized(change.position))
                            previousPosition = change.position
                        }
                        change.consume()
                        isPressed = change.pressed
                    }
                    onStrokeEnded()
                }
            }
        ) {
            // drawTrigger se lee aquí y cambia en cada movimiento para invalidar el lienzo inmediatamente.
            if (drawTrigger < 0) return@Canvas
            (completedStrokes + listOfNotNull(currentStroke)).forEach { stroke ->
                val points = stroke.points
                val strokeColor = Color(stroke.color)
                val widthPx = stroke.widthDp.dp.toPx()
                if (points.size == 1) {
                    drawCircle(strokeColor, radius = widthPx / 2f, center = Offset(points[0].x * size.width, points[0].y * size.height))
                } else {
                    points.zipWithNext().forEach { (a, b) ->
                        drawLine(strokeColor, Offset(a.x * size.width, a.y * size.height), Offset(b.x * size.width, b.y * size.height), widthPx, cap = StrokeCap.Round)
                    }
                }
            }
        }
        Column(
            Modifier.align(Alignment.TopEnd).padding(14.dp).offset { toolbarOffset }
                .clip(RoundedCornerShape(24.dp)).background(Color(0xCC171719)).border(1.dp, Color(0x554FFFFFF), RoundedCornerShape(24.dp)).padding(vertical = 5.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(42.dp).pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    toolbarOffset = IntOffset(toolbarOffset.x + amount.x.roundToInt(), toolbarOffset.y + amount.y.roundToInt())
                }
            }, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MoreHoriz, contentDescription = "Mover herramientas", tint = Color.White)
            }
            ToolIcon(Icons.Default.Check, "Guardar", onSave)
            ToolIcon(Icons.Default.Undo, "Deshacer", onUndo)
            ToolIcon(Icons.Default.Settings, "Ajustes", { showSettings = true })
            ToolIcon(Icons.Default.Close, "Salir sin guardar", onConfirmDiscard)
        }
    }
    if (askDiscard) {
        AlertDialog(
            onDismissRequest = onDismissDiscard,
            title = { Text("¿Salir sin guardar?") },
            text = { Text("Se descartará la captura y los trazos realizados.") },
            confirmButton = { TextButton(onClick = onConfirmDiscard) { Text("Descartar") } },
            dismissButton = { TextButton(onClick = onDismissDiscard) { Text("Seguir dibujando") } },
            containerColor = Color(0xFF222225),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD5D5D8)
        )
    }
    if (showSettings) {
        val palette = listOf(0xFFFF3B30, 0xFFFFCC00, 0xFF34C759, 0xFF00C7BE, 0xFF0A84FF, 0xFFBF5AF2, 0xFFFFFFFF, 0xFF000000)
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Ajustes del Lápiz") },
            text = {
                Column {
                    Text("Color del lápiz", color = Color.White, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        palette.chunked(4).forEach { colorRow ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                colorRow.forEach { item ->
                                    val selected = item == color
                                    Box(
                                        Modifier.size(30.dp).clip(CircleShape).background(Color(item))
                                            .then(if (selected) Modifier.border(2.dp, Color.White, CircleShape) else Modifier)
                                            .clickable { onColorChanged(item) }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Grosor: ${lineWidth.roundToInt()} dp", color = Color.White, fontSize = 14.sp)
                    Slider(value = lineWidth, onValueChange = onWidthChanged, valueRange = 1f..24f)
                    Text("Vista previa", color = Color(0xFFB9B9BE), fontSize = 12.sp)
                    Box(Modifier.width(160.dp).height(28.dp), contentAlignment = Alignment.CenterStart) {
                        androidx.compose.foundation.Canvas(Modifier.width(150.dp).height(28.dp)) {
                            drawLine(Color(color), Offset(4.dp.toPx(), size.height / 2), Offset(size.width - 4.dp.toPx(), size.height / 2), lineWidth.dp.toPx(), cap = StrokeCap.Round)
                        }
                    }
                    Text("Carpeta: ${PencilPreferences.folder(context)?.lastPathSegment ?: "Pictures/CapturasLapiz"}", color = Color(0xFFB9B9BE), fontSize = 12.sp)
                    TextButton(onClick = { folderPicker.launch(PencilPreferences.folder(context)) }) { Text("Elegir carpeta") }
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Listo") } },
            containerColor = Color(0xFF222225),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }
}

@Composable
private fun ToolIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(42.dp)) {
        Icon(icon, contentDescription = description, tint = Color.White)
    }
}
