package com.example.smartedgesidebar

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.text.Normalizer
import java.util.Locale

/** Servicio unificado: atajos globales y automatizaciones iniciadas expresamente por el usuario. */
class SmartEdgeAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var targets: List<String> = emptyList()
    private var currentIndex = 0
    private var stage = 0
    private var scrollAttempts = 0
    private var running = false
    private var isForceStoppingApps = false
    private var runMode = RunMode.CACHE
    private var currentTarget = ""
    private var returnToCloseAppsAfterCache = false
    private var returnToAppToolsAfterCache = false
    private var returnToBackgroundAppsAfterForceStop = false
    private var lockScreenAfterForceStop = false
    private val stoppedPackages = mutableListOf<String>()
    private var windowManager: WindowManager? = null
    private var progressRoot: FrameLayout? = null
    private var progressText: TextView? = null
    private var overlayRoot: FrameLayout? = null
    private var overlayHeader: TextView? = null
    private var overlayCurrent: TextView? = null
    private var overlayRows: LinearLayout? = null
    private var overlayScroll: ScrollView? = null
    private var overlayBindings = mutableMapOf<String, ProgressRow>()
    private var overlayStatuses = mutableMapOf<String, ProgressStatus>()
    private var touchDotOverlay: TouchDotOverlayView? = null
    private val hideTouchDotRunnable = Runnable { touchDotOverlay?.hideDot() }

    private val appTimeout = Runnable {
        when (runMode) {
            RunMode.FORCE_STOP -> skipCurrentForceStop(alreadyStopped = false)
            RunMode.CLEAN_UNINSTALL -> handleCleanUninstallTimeout()
            else -> finishCurrentApp()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
        setEventReception(enabled = isTouchIndicatorEnabled(this))
        val request = synchronized(lock) {
            PendingRequest(pendingMode, pendingPackages, pendingReturnToCloseApps, pendingReturnToAppTools, pendingReturnToBackgroundApps, pendingLockScreenAfterClose)
        }
        if (request.packages.isNotEmpty()) {
            returnToCloseAppsAfterCache = request.returnToCloseApps
            returnToAppToolsAfterCache = request.returnToAppTools
            returnToBackgroundAppsAfterForceStop = request.returnToBackgroundApps
            lockScreenAfterForceStop = request.lockScreenAfterClose
            when (request.mode) {
                RunMode.CACHE -> startRun(request.packages)
                RunMode.FORCE_STOP -> startForceStopRun(request.packages)
                RunMode.CLEAN_UNINSTALL -> startCleanUninstallRun(request.packages)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (isTouchIndicatorEnabled(this)) {
            handleTouchIndicatorEvent(event)
        }
        if (!running && !isForceStoppingApps) return
        if (runMode == RunMode.CLEAN_UNINSTALL) {
            val root = rootInActiveWindow ?: return
            processCleanUninstallScreen(root)
            return
        }
        if (isForceStoppingApps && runMode == RunMode.FORCE_STOP) {
            val root = rootInActiveWindow ?: return
            processForceStopScreen(root)
            return
        }
        val eventPackage = event.packageName?.toString().orEmpty()
        if (!isSettingsUiPackage(eventPackage)) return
        val root = rootInActiveWindow ?: return
        val manufacturer = Build.MANUFACTURER.lowercase(Locale.ROOT)
        val xiaomiUi = manufacturer.contains("xiaomi") || manufacturer.contains("redmi") ||
            manufacturer.contains("poco") || eventPackage == MIUI_SECURITY_CENTER
        if (xiaomiUi) processXiaomiScreen(root) else processStandardScreen(root)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        removeProgress()
        removeFullScreenOverlay()
        removeTouchDotOverlay()
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    private fun setEventReception(enabled: Boolean) {
        val info = runCatching { serviceInfo }.getOrNull() ?: AccessibilityServiceInfo()
        val touchOn = isTouchIndicatorEnabled(this)
        val touchMask = AccessibilityEvent.TYPE_VIEW_CLICKED or
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or
            AccessibilityEvent.TYPE_VIEW_SELECTED or
            AccessibilityEvent.TYPE_VIEW_FOCUSED
        info.eventTypes = when {
            enabled && touchOn -> AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or touchMask
            enabled -> AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            touchOn -> touchMask
            else -> 0
        }
        info.packageNames = null
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.notificationTimeout = 0L
        val inspectionFlags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        info.flags = if (enabled || touchOn) {
            info.flags or inspectionFlags
        } else {
            info.flags and inspectionFlags.inv()
        }
        runCatching { setServiceInfo(info) }
    }

    private fun startRun(packages: List<String>) {
        mainHandler.post {
            runMode = RunMode.CACHE
            isForceStoppingApps = false
            targets = packages.distinct().filter {
                !CloseAppsStore.isHardExcluded(this, it) && !isSettingsPackage(it)
            }
            currentIndex = 0
            stage = 0
            stoppedPackages.clear()
            running = targets.isNotEmpty()
            if (!running) {
                clearPending()
                setEventReception(false)
                Toast.makeText(this, "No hay aplicaciones compatibles para procesar.", Toast.LENGTH_LONG).show()
                return@post
            }
            synchronized(lock) { pendingPackages = targets; pendingMode = RunMode.CACHE }
            setEventReception(enabled = true)
            showCacheProgress()
            launchCurrentApp()
        }
    }

    private fun startForceStopRun(packages: List<String>) {
        mainHandler.post {
            runMode = RunMode.FORCE_STOP
            isForceStoppingApps = false
            val excluded = CloseAppsStore.exceptions(this)
            val notClosable = CloseAppsStore.notClosable(this)
            targets = packages.distinct().filter { target ->
                if (CloseAppsStore.isHardExcluded(this, target) || isSettingsPackage(target) || target in excluded || target in notClosable) {
                    return@filter false
                }
                val appInfo = getApplicationInfoOrNull(target) ?: return@filter false
                if (returnToBackgroundAppsAfterForceStop && BackgroundAppsStore.isProtected(this, target)) return@filter false
                if (CloseAppsStore.isProtected(this, appInfo)) return@filter false
                val label = runCatching { packageManager.getApplicationLabel(appInfo).toString() }.getOrDefault(target)
                !CloseAppsStore.isHardExcluded(this, target, label)
            }
            currentIndex = 0
            stage = STAGE_FIND_FORCE_STOP
            stoppedPackages.clear()
            overlayStatuses.clear()
            running = targets.isNotEmpty()
            isForceStoppingApps = running
            if (!running) {
                clearPending()
                setEventReception(false)
                removeFullScreenOverlay()
                Toast.makeText(this, "No hay aplicaciones elegibles para cerrar.", Toast.LENGTH_SHORT).show()
                return@post
            }
            synchronized(lock) { pendingPackages = targets; pendingMode = RunMode.FORCE_STOP }
            setEventReception(enabled = true)
            showFullScreenProgress()
            launchCurrentApp()
        }
    }

    private fun launchCurrentApp() {
        if (!running || currentIndex >= targets.size) {
            finishRun()
            return
        }
        stage = if (runMode == RunMode.FORCE_STOP) STAGE_FIND_FORCE_STOP else 0
        scrollAttempts = 0
        currentTarget = targets[currentIndex]
        updateProgress()
        mainHandler.removeCallbacks(appTimeout)
            mainHandler.postDelayed(appTimeout, SAFETY_TIMEOUT_MS)
        val target = currentTarget
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$target"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(intent)
        } catch (_: Exception) {
            if (runMode == RunMode.FORCE_STOP) skipCurrentForceStop(alreadyStopped = false) else finishCurrentApp()
        }
    }

    private fun processForceStopScreen(root: AccessibilityNodeInfo) {
        val nodes = collectNodes(root)
        when (stage) {
            STAGE_FIND_FORCE_STOP -> {
                val forceNode = nodes.firstOrNull { node -> isForceStopLabel(nodeText(node)) }
                if (forceNode != null) {
                    if (!forceNode.isEnabled) {
                        skipCurrentForceStop(alreadyStopped = true)
                    } else if (clickNodeOrParent(forceNode)) {
                        stage = STAGE_CONFIRM_DIALOG
                        updateProgress()
                        resetForceStopTimeout()
                    }
                }
            }
            STAGE_CONFIRM_DIALOG -> {
                val texts = nodes.mapNotNull { node -> nodeText(node).takeIf { it.isNotBlank() } }
                val fullText = texts.joinToString(" ")
                val button1 = nodes.firstOrNull { node ->
                    val id = node.viewIdResourceName.orEmpty()
                    id.endsWith("/button1") || id.endsWith(":id/button1") || id == "android:id/button1"
                }
                val warningVisible = containsForceStopWarning(fullText)
                val confirmNode = when {
                    button1 != null && button1.isEnabled -> button1
                    warningVisible -> nodes.firstOrNull { node ->
                        val text = nodeText(node)
                        node.isEnabled && isConfirmLabel(text) && (node.isClickable || node.parent?.isClickable == true)
                    }
                    else -> null
                }
                if (confirmNode != null && clickNodeOrParent(confirmNode)) {
                    mainHandler.removeCallbacks(appTimeout)
                    overlayStatuses[currentTarget] = ProgressStatus.DONE
                    updateOverlayRow(currentTarget)
                    if (currentTarget !in stoppedPackages) stoppedPackages.add(currentTarget)
                    updateProgress()
                    stage = STAGE_WAIT_AFTER_CONFIRM
                    currentIndex += 1
                    launchCurrentApp()
                }
            }
        }
    }

    private fun resetForceStopTimeout() {
        mainHandler.removeCallbacks(appTimeout)
        mainHandler.postDelayed(appTimeout, SAFETY_TIMEOUT_MS)
    }

    private fun containsForceStopWarning(text: String): Boolean {
        val hasForceStop = text.contains("force stop") || text.contains("force close") ||
            text.contains("forzar detencion") || text.contains("forzar cierre") || text.contains("detener")
        val hasWarning = text.contains("if you force stop") || text.contains("do you want") ||
            text.contains("would you like") || text.contains("quieres") || text.contains("deseas") ||
            text.contains("si fuerzas") || text.contains("puede que") || text.contains("may misbehave") ||
            text.contains("detener esta aplicacion") || text.contains("forzar la detencion") || text.contains("?")
        return hasForceStop && hasWarning
    }

    private fun isForceStopLabel(value: String): Boolean {
        if (value.isBlank()) return false
        return value in FORCE_STOP_LABELS || value.startsWith("force stop ") || value.startsWith("forzar detencion ")
    }

    private fun isConfirmLabel(value: String): Boolean = value in FORCE_STOP_CONFIRM_LABELS

    private fun nodeText(node: AccessibilityNodeInfo): String =
        normalize(node.text?.toString().orEmpty().ifBlank { node.contentDescription?.toString().orEmpty() })

    private fun startCleanUninstallRun(packages: List<String>) {
        mainHandler.post {
            val valid = packages.distinct().filter {
                !CloseAppsStore.isHardExcluded(this, it) && !isSettingsPackage(it) && getApplicationInfoOrNull(it) != null
            }
            if (valid.isEmpty()) {
                clearPending()
                setEventReception(false)
                Toast.makeText(this, "No hay aplicaciones válidas para desinstalar.", Toast.LENGTH_SHORT).show()
                return@post
            }
            runMode = RunMode.CLEAN_UNINSTALL
            isForceStoppingApps = false
            targets = valid
            currentIndex = 0
            stoppedPackages.clear()
            overlayStatuses.clear()
            running = true
            synchronized(lock) { pendingPackages = targets; pendingMode = RunMode.CLEAN_UNINSTALL }
            setEventReception(enabled = true)
            if (returnToAppToolsAfterCache || targets.size > 1) {
                showFullScreenProgress()
                overlayHeader?.text = "Desinstalando aplicaciones"
            }
            launchNextCleanUninstall()
        }
    }

    private fun hasActiveDeviceAdmin(pkg: String): Boolean {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as? android.app.admin.DevicePolicyManager ?: return false
        return dpm.activeAdmins?.any { it.packageName == pkg } == true
    }

    private fun isSystemOrPreinstalled(pkg: String): Boolean {
        val info = getApplicationInfoOrNull(pkg) ?: return false
        return (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
    }

    private fun launchNextCleanUninstall() {
        if (!running || runMode != RunMode.CLEAN_UNINSTALL || currentIndex >= targets.size) {
            finishCleanUninstall(success = true)
            return
        }
        currentTarget = targets[currentIndex]
        scrollAttempts = 0
        if (overlayRoot != null) {
            val info = getApplicationInfoOrNull(currentTarget)
            val label = info?.let { runCatching { packageManager.getApplicationLabel(it).toString() }.getOrDefault(currentTarget) } ?: currentTarget
            overlayHeader?.text = "Desinstalando… ${currentIndex + 1} de ${targets.size}"
            overlayCurrent?.text = label
            overlayStatuses[currentTarget] = ProgressStatus.PROCESSING
            updateOverlayRow(currentTarget)
        }
        val pkgToRemove = currentTarget
        Thread {
            val shellRes = PrivilegedShellExecutor.execute("pm uninstall --user 0 $pkgToRemove", requestShizukuIfNeeded = false)
            mainHandler.post {
                if (!running || runMode != RunMode.CLEAN_UNINSTALL || currentTarget != pkgToRemove) return@post
                if (shellRes.success || isAppRemovedOrDisabled(pkgToRemove)) {
                    advanceCleanUninstall(uninstalled = true)
                } else {
                    launchCleanUninstallViaUi()
                }
            }
        }.start()
    }

    private fun launchCleanUninstallViaUi() {
        if (!running || runMode != RunMode.CLEAN_UNINSTALL) return
        if (hasActiveDeviceAdmin(currentTarget)) {
            stage = -1
            resetCleanUninstallTimeout(3200L)
            runCatching {
                startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            }.onFailure { stage = 0 }
            if (stage == -1) return
        }
        stage = 0
        resetCleanUninstallTimeout(3500L)
        val launched = runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$currentTarget"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) launchSystemUninstallFallback()
    }

    private fun resetCleanUninstallTimeout(ms: Long = 3200L) {
        mainHandler.removeCallbacks(appTimeout)
        mainHandler.postDelayed(appTimeout, ms)
    }

    private fun handleCleanUninstallTimeout() {
        if (!running || runMode != RunMode.CLEAN_UNINSTALL) return
        if (isAppRemovedOrDisabled(currentTarget)) {
            advanceCleanUninstall(uninstalled = true)
            return
        }
        when (stage) {
            -1 -> {
                stage = 0
                resetCleanUninstallTimeout(3500L)
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$currentTarget"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                }
            }
            0 -> { stage = 4; resetCleanUninstallTimeout(2800L) }
            1, 2, 3 -> {
                performGlobalAction(GLOBAL_ACTION_BACK)
                stage = 4
                resetCleanUninstallTimeout(2800L)
            }
            4 -> { launchSystemUninstallFallback() }
            else -> advanceCleanUninstall(uninstalled = isAppRemovedOrDisabled(currentTarget))
        }
    }

    private fun isAppRemovedOrDisabled(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        val info = getApplicationInfoOrNull(pkg) ?: return true
        return !info.enabled
    }

    private fun launchSystemUninstallFallback() {
        stage = 5
        resetCleanUninstallTimeout(4500L)
        val launched = runCatching {
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$currentTarget"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) advanceCleanUninstall(uninstalled = false)
    }

    private fun verifyAndAdvanceCleanUninstall(attempt: Int = 0) {
        if (!running || runMode != RunMode.CLEAN_UNINSTALL) return
        val pkg = currentTarget
        val gone = isAppRemovedOrDisabled(pkg)
        if (!gone && attempt < 14) {
            mainHandler.postDelayed({ verifyAndAdvanceCleanUninstall(attempt + 1) }, 350L)
            return
        }
        advanceCleanUninstall(uninstalled = gone)
    }

    private fun advanceCleanUninstall(uninstalled: Boolean) {
        mainHandler.removeCallbacks(appTimeout)
        val pkg = currentTarget
        val gone = uninstalled || isAppRemovedOrDisabled(pkg)
        if (gone && pkg.isNotBlank() && pkg !in stoppedPackages) stoppedPackages.add(pkg)
        overlayStatuses[pkg] = if (gone) ProgressStatus.DONE else ProgressStatus.SKIPPED
        updateOverlayRow(pkg)
        currentIndex += 1
        launchNextCleanUninstall()
    }

    private fun finishCleanUninstall(success: Boolean) {
        running = false
        isForceStoppingApps = false
        mainHandler.removeCallbacks(appTimeout)
        val returnToBatch = returnToAppToolsAfterCache
        returnToAppToolsAfterCache = false
        clearPending()
        setEventReception(enabled = false)
        removeFullScreenOverlay()
        if (stoppedPackages.isNotEmpty()) {
            LaunchableAppsRepository.refresh(this) {}
            Toast.makeText(this, "${stoppedPackages.size} aplicación(es) desinstalada(s) limpiamente.", Toast.LENGTH_SHORT).show()
        } else if (!success) {
            val reason = when {
                hasActiveDeviceAdmin(currentTarget) -> "Bloqueada: tiene Administrador de dispositivos activo."
                isSystemOrPreinstalled(currentTarget) -> "App protegida del sistema / Knox (no desinstalable sin ADB)."
                else -> "Android bloqueó la desinstalación de esta aplicación."
            }
            Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
        }
        if (returnToBatch) {
            runCatching {
                startActivity(Intent(this, BatchUninstallActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
        }
    }

    private fun processCleanUninstallScreen(root: AccessibilityNodeInfo) {
        if (!running || runMode != RunMode.CLEAN_UNINSTALL) return
        if (isAppRemovedOrDisabled(currentTarget)) {
            advanceCleanUninstall(uninstalled = true)
            return
        }
        val nodes = collectNodes(root)
        val button1 = nodes.firstOrNull { n ->
            val id = n.viewIdResourceName.orEmpty()
            n.isEnabled && (id.endsWith("/button1") || id.endsWith(":id/button1") || id == "android:id/button1")
        }
        when (stage) {
            -1 -> {
                if (!hasActiveDeviceAdmin(currentTarget)) {
                    stage = 0
                    resetCleanUninstallTimeout(3500L)
                    runCatching {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$currentTarget"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                    }
                    return
                }
                val appLabel = getApplicationInfoOrNull(currentTarget)
                    ?.let { runCatching { packageManager.getApplicationLabel(it).toString() }.getOrNull() }
                    ?.let { normalize(it) }.orEmpty()
                val adminMenu = nodes.firstOrNull { n ->
                    val t = nodeText(n)
                    t.contains("administracion de dispositivos") || t.contains("device admin") ||
                        (appLabel.isNotBlank() && t.contains(appLabel))
                }
                val deactBtn = findLabel(nodes, DEACTIVATE_ADMIN_LABELS) ?: button1
                if (deactBtn != null && deactBtn.isEnabled && clickNodeOrParent(deactBtn)) {
                    resetCleanUninstallTimeout(2000L)
                } else if (adminMenu != null && clickNodeOrParent(adminMenu)) {
                    resetCleanUninstallTimeout(2000L)
                }
            }
            0 -> {
                val storage = nodes.firstOrNull { n ->
                    val t = nodeText(n)
                    STORAGE_LABELS.any { lbl -> t == lbl || t.contains(lbl) }
                }
                if (storage != null && clickNodeOrParent(storage)) {
                    stage = 1
                    resetCleanUninstallTimeout(1500L)
                } else if (scrollAttempts < 3) {
                    nodes.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    scrollAttempts += 1
                }
            }
            1 -> {
                val cacheNode = findLabel(nodes, CACHE_LABELS)
                if (cacheNode != null && cacheNode.isEnabled) {
                    clickNodeOrParent(cacheNode)
                }
                val dataNode = findLabel(nodes, CLEAR_DATA_LABELS)
                if (dataNode != null) {
                    if (dataNode.isEnabled && clickNodeOrParent(dataNode)) {
                        stage = 2
                        resetCleanUninstallTimeout(1500L)
                    } else if (!dataNode.isEnabled) {
                        stage = 3
                        performGlobalAction(GLOBAL_ACTION_BACK)
                        resetCleanUninstallTimeout(1400L)
                    }
                }
            }
            2 -> {
                val confirm = button1 ?: nodes.firstOrNull { n ->
                    val t = nodeText(n)
                    n.isEnabled && (t in ACCEPT_LABELS || t == "eliminar" || t == "borrar" || t == "delete") &&
                        (n.isClickable || n.parent?.isClickable == true)
                }
                if (confirm != null && clickNodeOrParent(confirm)) {
                    stage = 3
                    mainHandler.postDelayed({
                        if (running && runMode == RunMode.CLEAN_UNINSTALL && stage == 3) {
                            performGlobalAction(GLOBAL_ACTION_BACK)
                        }
                    }, 350L)
                    resetCleanUninstallTimeout(1500L)
                }
            }
            3 -> {
                val onMainInfo = findLabel(nodes, FORCE_STOP_LABELS) != null ||
                    findLabel(nodes, UNINSTALL_LABELS) != null ||
                    findLabel(nodes, DISABLE_LABELS) != null
                if (onMainInfo) {
                    stage = 4
                    processCleanUninstallScreen(root)
                } else if (findLabel(nodes, CLEAR_DATA_LABELS) != null || findLabel(nodes, CACHE_LABELS) != null) {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
            }
            4 -> {
                val fullText = nodes.mapNotNull { nodeText(it).takeIf { s -> s.isNotBlank() } }.joinToString(" ")
                if (containsForceStopWarning(fullText) && button1 != null) {
                    clickNodeOrParent(button1)
                    resetCleanUninstallTimeout(2500L)
                    return
                }
                val forceNode = nodes.firstOrNull { isForceStopLabel(nodeText(it)) }
                if (forceNode != null && forceNode.isEnabled && clickNodeOrParent(forceNode)) {
                    resetCleanUninstallTimeout(2500L)
                    return
                }
                val uninstallNode = findLabel(nodes, UNINSTALL_LABELS)
                val disableNode = findLabel(nodes, DISABLE_LABELS)
                if (uninstallNode != null && uninstallNode.isEnabled && clickNodeOrParent(uninstallNode)) {
                    stage = 5
                    resetCleanUninstallTimeout(4500L)
                } else if (disableNode != null && disableNode.isEnabled && clickNodeOrParent(disableNode)) {
                    stage = 5
                    resetCleanUninstallTimeout(4500L)
                } else if (uninstallNode == null && forceNode != null && !forceNode.isEnabled) {
                    launchSystemUninstallFallback()
                }
            }
            5 -> {
                val confirmUninstall = button1 ?: nodes.firstOrNull { n ->
                    val t = nodeText(n)
                    n.isEnabled && (t in ACCEPT_LABELS || t == "desinstalar" || t == "uninstall" || t == "desactivar" || t == "disable") &&
                        (n.isClickable || n.parent?.isClickable == true)
                }
                if (confirmUninstall != null && clickNodeOrParent(confirmUninstall)) {
                    resetCleanUninstallTimeout(5000L)
                    mainHandler.postDelayed({ verifyAndAdvanceCleanUninstall(0) }, 500L)
                }
            }
        }
    }

    private fun skipCurrentForceStop(alreadyStopped: Boolean) {
        if (!running || runMode != RunMode.FORCE_STOP) return
        mainHandler.removeCallbacks(appTimeout)
        overlayStatuses[currentTarget] = if (alreadyStopped) ProgressStatus.ALREADY_STOPPED else ProgressStatus.SKIPPED
        updateOverlayRow(currentTarget)
        stage = STAGE_WAIT_AFTER_CONFIRM
        currentIndex += 1
        launchCurrentApp()
    }

    private fun processXiaomiScreen(root: AccessibilityNodeInfo) {
        val nodes = collectNodes(root)
        if (stage >= 2) {
            val pageText = nodes.mapNotNull { it.text?.toString() ?: it.contentDescription?.toString() }
            val mentionsCache = pageText.any { normalize(it).contains("cache") || normalize(it).contains("cach") }
            val accept = nodes.firstOrNull { node ->
                mentionsCache && node.isEnabled && normalize(node.text?.toString().orEmpty()) in ACCEPT_LABELS
            }
            if (accept != null && clickNodeOrParent(accept)) finishCurrentApp()
            return
        }
        val cacheNode = findLabel(nodes, CACHE_LABELS)
        if (cacheNode != null) {
            if (cacheNode.isEnabled) {
                if (clickNodeOrParent(cacheNode)) stage = 2
            } else {
                finishCurrentApp()
            }
            return
        }
        if (stage == 0) {
            val clearData = findLabel(nodes, CLEAR_DATA_LABELS)
            if (clearData != null && clickNodeOrParent(clearData)) stage = 1
        }
    }

    private fun processStandardScreen(root: AccessibilityNodeInfo) {
        val nodes = collectNodes(root)
        val pageText = nodes.mapNotNull { node -> node.text?.toString() ?: node.contentDescription?.toString() }
            .map { normalize(it) }
        val cacheContextVisible = pageText.any { it.contains("cache") || it.contains("cach") }
        val cacheNode = nodes.firstOrNull { node ->
            val text = normalize(node.text?.toString().orEmpty())
            val description = normalize(node.contentDescription?.toString().orEmpty())
            text in CACHE_LABELS || description in CACHE_LABELS ||
                (stage >= 1 && cacheContextVisible && node.viewIdResourceName?.endsWith("/button2") == true)
        }
        if (cacheNode != null) {
            if (!cacheNode.isEnabled) finishCurrentApp()
            else if (clickNodeOrParent(cacheNode)) finishCurrentApp()
            return
        }
        if (stage == 0) {
            val storage = nodes.firstOrNull { node ->
                val text = normalize(node.text?.toString().orEmpty())
                val description = normalize(node.contentDescription?.toString().orEmpty())
                STORAGE_LABELS.any { label -> text == label || description == label || text.contains(label) }
            }
            if (storage != null && clickNodeOrParent(storage)) stage = 1
            else if (scrollAttempts < 3) {
                val scrollable = nodes.firstOrNull { it.isScrollable }
                if (scrollable != null && scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) scrollAttempts += 1
            }
        }
    }

    private fun collectNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            result.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::addLast)
        }
        return result
    }

    private fun findLabel(nodes: List<AccessibilityNodeInfo>, labels: Set<String>): AccessibilityNodeInfo? =
        nodes.firstOrNull { node ->
            normalize(node.text?.toString().orEmpty()) in labels || normalize(node.contentDescription?.toString().orEmpty()) in labels
        }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(6) {
            val candidate = current ?: return false
            if (candidate.isEnabled && candidate.isClickable && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            current = candidate.parent
        }
        return false
    }

    private fun finishCurrentApp() {
        if (!running || runMode != RunMode.CACHE) return
        mainHandler.removeCallbacks(appTimeout)
        currentIndex += 1
        launchCurrentApp()
    }

    private fun finishRun(cancelled: Boolean = false) {
        val finishedMode = runMode
        running = false
        isForceStoppingApps = false
        mainHandler.removeCallbacks(appTimeout)
        clearPending()
        setEventReception(enabled = false)
        removeProgress()
        if (finishedMode == RunMode.FORCE_STOP || returnToCloseAppsAfterCache || returnToAppToolsAfterCache) {
            removeFullScreenOverlay()
            val destination = when {
                returnToBackgroundAppsAfterForceStop && finishedMode == RunMode.FORCE_STOP -> BackgroundAppsActivity::class.java
                returnToAppToolsAfterCache && finishedMode == RunMode.CACHE -> AppToolsActivity::class.java
                else -> CloseAppsActivity::class.java
            }
            val intent = Intent(this, destination).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (destination == CloseAppsActivity::class.java) {
                    putStringArrayListExtra(EXTRA_STOPPED_PACKAGES, ArrayList(stoppedPackages))
                    putExtra(EXTRA_CLOSE_CANCELLED, cancelled)
                } else if (destination == BackgroundAppsActivity::class.java) {
                    putStringArrayListExtra(EXTRA_BACKGROUND_CLOSED_PACKAGES, ArrayList(stoppedPackages))
                } else {
                    putExtra(APP_TOOLS_EXTRA_MODE, APP_TOOLS_MODE_UNINSTALL)
                }
            }
            runCatching { startActivity(intent) }
            if (finishedMode == RunMode.FORCE_STOP && !cancelled && lockScreenAfterForceStop) {
                mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }, 2_000L)
            }
            returnToCloseAppsAfterCache = false
            returnToAppToolsAfterCache = false
            returnToBackgroundAppsAfterForceStop = false
            lockScreenAfterForceStop = false
        } else {
            Toast.makeText(this, if (cancelled) "Limpieza cancelada." else "Modo Turbo finalizado.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cancelRun() {
        if (!running) return
        running = false
        isForceStoppingApps = false
        mainHandler.removeCallbacks(appTimeout)
        if (runMode == RunMode.FORCE_STOP || returnToCloseAppsAfterCache || returnToAppToolsAfterCache) performGlobalAction(GLOBAL_ACTION_BACK)
        clearPending()
        setEventReception(enabled = false)
        removeProgress()
        if (runMode == RunMode.FORCE_STOP || returnToCloseAppsAfterCache || returnToAppToolsAfterCache) {
            val destination = when {
                returnToBackgroundAppsAfterForceStop && runMode == RunMode.FORCE_STOP -> BackgroundAppsActivity::class.java
                returnToAppToolsAfterCache && runMode == RunMode.CACHE -> AppToolsActivity::class.java
                else -> CloseAppsActivity::class.java
            }
            val intent = Intent(this, destination).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (destination == CloseAppsActivity::class.java) {
                    putStringArrayListExtra(EXTRA_STOPPED_PACKAGES, ArrayList(stoppedPackages))
                    putExtra(EXTRA_CLOSE_CANCELLED, true)
                } else if (destination == BackgroundAppsActivity::class.java) {
                    putStringArrayListExtra(EXTRA_BACKGROUND_CLOSED_PACKAGES, ArrayList(stoppedPackages))
                } else {
                    putExtra(APP_TOOLS_EXTRA_MODE, APP_TOOLS_MODE_UNINSTALL)
                }
            }
            removeFullScreenOverlay()
            runCatching { startActivity(intent) }
            returnToCloseAppsAfterCache = false
            returnToAppToolsAfterCache = false
            returnToBackgroundAppsAfterForceStop = false
            lockScreenAfterForceStop = false
        } else {
            Toast.makeText(this, "Limpieza cancelada.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showFullScreenProgress() {
        removeFullScreenOverlay()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlayBindings.clear()
        overlayRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        overlayScroll = ScrollView(this).apply {
            isFillViewport = false
            addView(overlayRows, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        val header = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            text = "Cerrando aplicaciones"
        }
        overlayHeader = header
        val current = TextView(this).apply {
            setTextColor(MINT)
            textSize = 14f
            text = "Preparando la cola…"
            setPadding(0, dp(8), 0, dp(12))
        }
        overlayCurrent = current
        val cancel = Button(this).apply {
            text = "CANCELAR"
            textSize = 14f
            setTextColor(Color.rgb(10, 24, 24))
            background = roundedBackground(MINT, dp(16))
            setOnClickListener { cancelRun() }
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(32), dp(22), dp(8))
            addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(current, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(22))
            addView(cancel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)))
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF121518.toInt())
            addView(overlayScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                topMargin = dp(112)
                bottomMargin = dp(92)
                leftMargin = dp(18)
                rightMargin = dp(18)
            })
            addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))
            addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
            systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            title = "Smart Edge · Cerrar aplicaciones"
        }
        try {
            windowManager?.addView(root, params)
            overlayRoot = root
            targets.forEach { target ->
                overlayStatuses[target] = ProgressStatus.PENDING
                addProgressRow(target)
            }
            updateProgress()
        } catch (error: RuntimeException) {
            CrashDiagnostics.record(this, "Mostrar el progreso de cierre a pantalla completa", error)
            overlayRoot = null
            running = false
            isForceStoppingApps = false
            clearPending()
            setEventReception(false)
            Toast.makeText(this, "No se pudo mostrar la pantalla de progreso. No se inició el cierre.", Toast.LENGTH_LONG).show()
        }
    }

    private fun addProgressRow(packageName: String) {
        val info = getApplicationInfoOrNull(packageName) ?: return
        val label = runCatching { packageManager.getApplicationLabel(info).toString() }.getOrDefault(packageName)
        val icon = runCatching { info.loadIcon(packageManager) }.getOrNull()
        val statusHolder = FrameLayout(this)
        val image = ImageView(this).apply {
            setImageDrawable(icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val title = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val subtitle = TextView(this).apply {
            text = packageName
            setTextColor(0xFF929BA5.toInt())
            textSize = 10f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(subtitle, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = roundedBackground(0xFF20252B.toInt(), dp(13))
            addView(image, LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(textColumn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(12); rightMargin = dp(8)
            })
            addView(statusHolder, LinearLayout.LayoutParams(dp(30), dp(34)))
        }
        val outer = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(68)).apply {
            bottomMargin = dp(8)
        }
        overlayRows?.addView(row, outer)
        overlayBindings[packageName] = ProgressRow(statusHolder, row)
        updateOverlayRow(packageName)
    }

    private fun updateOverlayRow(packageName: String) {
        val binding = overlayBindings[packageName] ?: return
        val status = overlayStatuses[packageName] ?: ProgressStatus.PENDING
        binding.indicator.removeAllViews()
        when (status) {
            ProgressStatus.PENDING -> binding.indicator.addView(statusText("●", 0xFF65707B.toInt()))
            ProgressStatus.PROCESSING -> {
                val spinner = ProgressBar(this).apply {
                    isIndeterminate = true
                    indeterminateTintList = android.content.res.ColorStateList.valueOf(MINT)
                }
                binding.indicator.addView(spinner, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
                binding.row.background = roundedBackground(0xFF273332.toInt(), dp(13))
            }
            ProgressStatus.DONE -> binding.indicator.addView(statusText("✓", MINT))
            ProgressStatus.ALREADY_STOPPED -> binding.indicator.addView(statusText("—", 0xFF89939E.toInt()))
            ProgressStatus.SKIPPED -> binding.indicator.addView(statusText("–", 0xFF89939E.toInt()))
        }
        if (status != ProgressStatus.PROCESSING) binding.row.background = roundedBackground(0xFF20252B.toInt(), dp(13))
    }

    private fun statusText(value: String, tint: Int): TextView = TextView(this).apply {
        text = value
        textSize = 19f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(tint)
        gravity = Gravity.CENTER
        layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
    }

    private fun updateProgress() {
        val info = getApplicationInfoOrNull(currentTarget)
        val label = info?.let { runCatching { packageManager.getApplicationLabel(it).toString() }.getOrDefault(currentTarget) } ?: currentTarget
        if (runMode == RunMode.FORCE_STOP) {
            val displayedIndex = (currentIndex + 1).coerceAtMost(targets.size)
            overlayHeader?.text = "Cerrando aplicaciones… $displayedIndex de ${targets.size}"
            overlayCurrent?.text = label
            overlayStatuses[currentTarget] = ProgressStatus.PROCESSING
            updateOverlayRow(currentTarget)
            val row = overlayBindings[currentTarget]?.row
            if (row != null) overlayScroll?.post { overlayScroll?.smoothScrollTo(0, row.top) }
        } else {
            progressText?.text = "Modo Turbo  ${minOf(currentIndex + 1, targets.size)}/${targets.size}"
        }
    }

    private fun showCacheProgress() {
        if (progressRoot != null) return
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val text = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            this.text = "Modo Turbo"
            setPadding(dp(12), 0, dp(8), 0)
        }
        progressText = text
        val cancel = Button(this).apply {
            this.text = "Cancelar"
            textSize = 12f
            setTextColor(Color.WHITE)
            setOnClickListener { cancelRun() }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBackground(0xF21E2228.toInt(), dp(14), 0xFF333A45.toInt())
            addView(text, LinearLayout.LayoutParams(0, dp(48), 1f))
            addView(cancel, LinearLayout.LayoutParams(dp(96), dp(48)))
            elevation = dp(8).toFloat()
        }
        val root = FrameLayout(this).apply {
            setPadding(dp(8), dp(4), dp(8), dp(4))
            addView(content, FrameLayout.LayoutParams(dp(260), dp(56), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }
        val params = WindowManager.LayoutParams(
            dp(276), dp(64), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(20) }
        try {
            windowManager?.addView(root, params)
            progressRoot = root
            updateProgress()
        } catch (_: RuntimeException) {
            progressRoot = null
        }
    }

    private fun removeProgress() {
        progressRoot?.let { view -> runCatching { windowManager?.removeView(view) } }
        progressRoot = null
        progressText = null
    }

    private fun handleTouchIndicatorEvent(event: AccessibilityEvent) {
        val type = event.eventType
        val isTouchEvent = type == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            type == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED ||
            type == AccessibilityEvent.TYPE_VIEW_SELECTED ||
            type == AccessibilityEvent.TYPE_VIEW_FOCUSED
        if (!isTouchEvent) return
        val source = event.source ?: return
        val bounds = Rect()
        source.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        mainHandler.post {
            ensureTouchDotOverlay()?.showDot(cx, cy)
            mainHandler.removeCallbacks(hideTouchDotRunnable)
            mainHandler.postDelayed(hideTouchDotRunnable, 380L)
        }
    }

    private fun ensureTouchDotOverlay(): TouchDotOverlayView? {
        touchDotOverlay?.let { return it }
        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as WindowManager).also { windowManager = it }
        val view = TouchDotOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.LEFT }
        return try {
            wm.addView(view, params)
            touchDotOverlay = view
            view
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun removeTouchDotOverlay() {
        mainHandler.removeCallbacks(hideTouchDotRunnable)
        touchDotOverlay?.let { view -> runCatching { windowManager?.removeView(view) } }
        touchDotOverlay = null
    }

    private fun removeFullScreenOverlay() {
        overlayRoot?.let { view -> runCatching { windowManager?.removeView(view) } }
        overlayRoot = null
        overlayHeader = null
        overlayCurrent = null
        overlayRows = null
        overlayScroll = null
        overlayBindings.clear()
    }

    private fun roundedBackground(color: Int, radius: Int, stroke: Int? = null): GradientDrawable = GradientDrawable().apply {
        cornerRadius = radius.toFloat()
        setColor(color)
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun clearPending() {
        synchronized(lock) { pendingPackages = emptyList() }
    }

    private fun getApplicationInfoOrNull(target: String): ApplicationInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getApplicationInfo(target, android.content.pm.PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getApplicationInfo(target, 0)
        }
    }.getOrNull()

    companion object {
        private const val ANDROID_SETTINGS = "com.android.settings"
        private const val MIUI_SECURITY_CENTER = "com.miui.securitycenter"
        private const val SAFETY_TIMEOUT_MS = 550L
        private const val STAGE_FIND_FORCE_STOP = 0
        private const val STAGE_CONFIRM_DIALOG = 1
        private const val STAGE_WAIT_AFTER_CONFIRM = 2
        private val lock = Any()
        @Volatile private var activeService: SmartEdgeAccessibilityService? = null
        @Volatile private var pendingPackages: List<String> = emptyList()
        @Volatile private var pendingMode: RunMode = RunMode.CACHE
        @Volatile private var pendingReturnToCloseApps = false
        @Volatile private var pendingReturnToAppTools = false
        @Volatile private var pendingReturnToBackgroundApps = false
        @Volatile private var pendingLockScreenAfterClose = false

        private val CACHE_LABELS = setOf("clear cache", "limpiar cache", "eliminar cache", "borrar cache")
        private val CLEAR_DATA_LABELS = setOf("clear data", "limpiar datos", "eliminar datos", "borrar datos", "borrar almacenamiento", "clear storage")
        private val UNINSTALL_LABELS = setOf("uninstall", "desinstalar", "desinstalar actualizaciones")
        private val DISABLE_LABELS = setOf("disable", "desactivar", "inhabilitar", "desactivar aplicación", "inhabilitar aplicación")
        private val DEACTIVATE_ADMIN_LABELS = setOf("deactivate", "desactivar", "eliminar administrador activo", "deactivate this device admin app", "desactivar esta aplicación de administración")
        private val STORAGE_LABELS = setOf("storage", "almacenamiento", "storage & cache", "almacenamiento y cache")
        private val ACCEPT_LABELS = setOf("ok", "aceptar", "accept")
        private val FORCE_STOP_LABELS = setOf(
            "force stop", "force stop app", "force close", "forzar detencion", "forzar la detencion",
            "forzar cierre", "forzar el cierre", "detener", "detener aplicacion", "detener app"
        )
        private val FORCE_STOP_CONFIRM_LABELS = setOf("ok", "aceptar", "sí", "si", "yes", "force stop", "forzar detencion", "detener", "forzar cierre")

        private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace("\\p{Mn}+".toRegex(), "")
            .lowercase(Locale.ROOT)
            .trim()
            .replace(Regex("\\s+"), " ")

        private fun getApplicationInfoForContext(context: Context, target: String): ApplicationInfo? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(target, android.content.pm.PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(target, 0)
            }
        }.getOrNull()

        private fun isSettingsPackage(packageName: String): Boolean {
            val name = packageName.lowercase(Locale.ROOT)
            return name == "com.android.settings" || name.startsWith("com.android.settings.") ||
                name.contains(".settings") || name.endsWith("settings") || name.contains("securitycenter")
        }

        private fun isSettingsUiPackage(packageName: String): Boolean {
            val name = packageName.lowercase(Locale.ROOT)
            return name == ANDROID_SETTINGS || name == MIUI_SECURITY_CENTER || name.contains("settings") || name.contains("securitycenter")
        }

        /** Captura puntual disponible desde Android 11 si el usuario activó el servicio de accesibilidad. */
        fun captureScreenshot(onCaptured: (Bitmap?) -> Unit): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
            val service = activeService ?: return false
            val canTakeScreenshot = runCatching {
                service.serviceInfo.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT != 0
            }.getOrDefault(false)
            if (!canTakeScreenshot) {
                Toast.makeText(
                    service,
                    "Smart Edge necesita reactivar su permiso de Accesibilidad para capturar. Se abrirá la alternativa de captura del sistema.",
                    Toast.LENGTH_LONG
                ).show()
                return false
            }
            return try {
                service.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, service.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            val buffer = screenshot.hardwareBuffer
                            var hardwareBitmap: Bitmap? = null
                            val softwareBitmap = try {
                                hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                hardwareBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            } catch (_: Exception) {
                                null
                            } finally {
                                buffer.close()
                                runCatching { hardwareBitmap?.recycle() }
                            }
                            onCaptured(softwareBitmap)
                        }

                        override fun onFailure(errorCode: Int) {
                            onCaptured(null)
                        }
                    })
                true
            } catch (error: SecurityException) {
                CrashDiagnostics.record(service, "Captura de pantalla mediante Accesibilidad: permiso no activo", error)
                Toast.makeText(
                    service,
                    "Android todavía no habilitó la captura de Smart Edge. Si actualizaste la app, desactiva y vuelve a activar su servicio de Accesibilidad; se usará la alternativa del sistema.",
                    Toast.LENGTH_LONG
                ).show()
                onCaptured(null)
                true
            } catch (error: Exception) {
                CrashDiagnostics.record(service, "Captura de pantalla mediante Accesibilidad", error)
                onCaptured(null)
                true
            }
        }

        fun perform(context: Context, action: String): Boolean {
            val globalAction = when (action) {
                SidebarPreferences.ACTION_SCREENSHOT -> {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                        Toast.makeText(context, "La captura por accesibilidad requiere Android 9 o posterior.", Toast.LENGTH_LONG).show()
                        return false
                    }
                    AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
                }
                SidebarPreferences.ACTION_NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                SidebarPreferences.ACTION_QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                SidebarPreferences.ACTION_HOME -> AccessibilityService.GLOBAL_ACTION_HOME
                SidebarPreferences.ACTION_RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
                SidebarPreferences.ACTION_LOCK_SCREEN -> {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                        Toast.makeText(context, "Apagar pantalla mediante Accesibilidad requiere Android 9 o posterior.", Toast.LENGTH_LONG).show()
                        return false
                    }
                    AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
                }
                else -> return false
            }
            val service = activeService
            if (service == null) {
                openAccessibilitySettings(context)
                return false
            }
            val completed = try {
                service.performGlobalAction(globalAction)
            } catch (error: RuntimeException) {
                CrashDiagnostics.record(context, "Acción global $action", error)
                false
            }
            if (!completed) Toast.makeText(context, "Android no pudo ejecutar esta acción del sistema.", Toast.LENGTH_SHORT).show()
            return completed
        }

        private const val PREF_TOUCH_INDICATOR = "touch_indicator_overlay_enabled"

        fun isTouchIndicatorEnabled(context: Context): Boolean =
            context.getSharedPreferences("smart_edge_preferences", Context.MODE_PRIVATE)
                .getBoolean(PREF_TOUCH_INDICATOR, false)

        fun setTouchIndicatorEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences("smart_edge_preferences", Context.MODE_PRIVATE)
                .edit().putBoolean(PREF_TOUCH_INDICATOR, enabled).apply()
            activeService?.let { service ->
                service.mainHandler.post {
                    service.setEventReception(service.running)
                    if (!enabled) service.removeTouchDotOverlay()
                }
            }
        }

        fun isEnabled(context: Context): Boolean {
            val accessibilityEnabled = runCatching {
                Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
            }.getOrDefault(false)
            if (!accessibilityEnabled) return false
            val enabledServices = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val expected = ComponentName(context, SmartEdgeAccessibilityService::class.java)
            return enabledServices.split(':').any { flattened ->
                ComponentName.unflattenFromString(flattened)?.let { it == expected } == true
            }
        }

        fun openAccessibilitySettings(context: Context) {
            Toast.makeText(context, "Activa Smart Edge en los ajustes de Accesibilidad para usar sus atajos y automatizaciones.", Toast.LENGTH_LONG).show()
            try {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (error: Exception) {
                CrashDiagnostics.record(context, "Abrir ajustes de Accesibilidad", error)
            }
        }

        fun startCleanUninstallBatch(context: Context, targetPackages: List<String>) {
            val valid = targetPackages.distinct().filter {
                it.isNotBlank() && !CloseAppsStore.isHardExcluded(context, it) && !isSettingsPackage(it)
            }
            if (valid.isEmpty()) {
                Toast.makeText(context, "No hay aplicaciones válidas seleccionadas.", Toast.LENGTH_SHORT).show()
                return
            }
            synchronized(lock) {
                pendingPackages = valid
                pendingMode = RunMode.CLEAN_UNINSTALL
                pendingReturnToCloseApps = false
                pendingReturnToAppTools = true
                pendingReturnToBackgroundApps = false
                pendingLockScreenAfterClose = false
            }
            val service = activeService
            if (service != null) {
                service.returnToAppToolsAfterCache = true
                service.startCleanUninstallRun(valid)
            } else {
                Toast.makeText(context, "Activa Smart Edge en Accesibilidad para iniciar la desinstalación automática.", Toast.LENGTH_LONG).show()
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                    synchronized(lock) { pendingPackages = emptyList() }
                }
            }
        }

        fun startCleanUninstall(context: Context, targetPackage: String) {
            if (targetPackage.isBlank() || CloseAppsStore.isHardExcluded(context, targetPackage) || isSettingsPackage(targetPackage)) {
                Toast.makeText(context, "Esta aplicación no se puede desinstalar.", Toast.LENGTH_SHORT).show()
                return
            }
            synchronized(lock) {
                pendingPackages = listOf(targetPackage)
                pendingMode = RunMode.CLEAN_UNINSTALL
                pendingReturnToCloseApps = false
                pendingReturnToAppTools = false
                pendingReturnToBackgroundApps = false
                pendingLockScreenAfterClose = false
            }
            val service = activeService
            if (service != null) {
                service.startCleanUninstallRun(listOf(targetPackage))
            } else {
                Toast.makeText(context, "Activa Smart Edge en Accesibilidad para iniciar la desinstalación limpia automática.", Toast.LENGTH_LONG).show()
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                    synchronized(lock) { pendingPackages = emptyList() }
                }
            }
        }

        fun start(context: Context, group: CacheCleanerGroup) {
            val installed = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getInstalledApplications(android.content.pm.PackageManager.ApplicationInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getInstalledApplications(0)
                }
            } catch (error: RuntimeException) {
                Toast.makeText(context, "No se pudo consultar el catálogo de aplicaciones.", Toast.LENGTH_LONG).show()
                return
            }
            val selected = installed.filter { info ->
                val label = runCatching { context.packageManager.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                !CloseAppsStore.isHardExcluded(context, info.packageName, label) && !isSettingsPackage(info.packageName) && when (group) {
                    CacheCleanerGroup.USER -> info.flags and ApplicationInfo.FLAG_SYSTEM == 0
                    CacheCleanerGroup.SYSTEM -> info.flags and ApplicationInfo.FLAG_SYSTEM != 0
                    CacheCleanerGroup.ALL -> true
                }
            }.map { it.packageName }.distinct()
            if (selected.isEmpty()) {
                Toast.makeText(context, "No se encontraron aplicaciones para limpiar.", Toast.LENGTH_SHORT).show()
                return
            }
            startCacheForPackages(context, selected, returnToCloseApps = false)
        }

        fun startCacheForPackages(context: Context, packages: List<String>, returnToCloseApps: Boolean = true, returnToAppTools: Boolean = false) {
            val selected = packages.distinct().filter { target ->
                !CloseAppsStore.isHardExcluded(context, target) && !isSettingsPackage(target) && target !in CloseAppsStore.exceptions(context)
            }
            if (selected.isEmpty()) {
                Toast.makeText(context, "No hay aplicaciones elegibles para limpiar.", Toast.LENGTH_SHORT).show()
                return
            }
            synchronized(lock) {
                pendingPackages = selected
                pendingMode = RunMode.CACHE
                pendingReturnToBackgroundApps = false
                pendingLockScreenAfterClose = false
            }
            synchronized(lock) { pendingReturnToCloseApps = returnToCloseApps }
            synchronized(lock) { pendingReturnToAppTools = returnToAppTools }
            val service = activeService
            if (service != null) {
                service.returnToCloseAppsAfterCache = returnToCloseApps
                service.returnToAppToolsAfterCache = returnToAppTools
                service.startRun(selected)
            } else {
                Toast.makeText(context, "Activa Smart Edge en Ajustes > Accesibilidad; la limpieza iniciada comenzará al activarlo.", Toast.LENGTH_LONG).show()
                try {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    synchronized(lock) { pendingPackages = emptyList() }
                }
            }
        }

        fun startForceStop(
            context: Context,
            packages: List<String>,
            returnToBackgroundApps: Boolean = false,
            lockAfterCompletion: Boolean = false
        ) {
            val excluded = CloseAppsStore.exceptions(context)
            val notClosable = CloseAppsStore.notClosable(context)
            val selected = packages.distinct().filter { target ->
                !CloseAppsStore.isHardExcluded(context, target) && !BackgroundAppsStore.isNeverClose(context, target) &&
                    (!returnToBackgroundApps || !BackgroundAppsStore.isProtected(context, target)) &&
                    target !in excluded && target !in notClosable && !isSettingsPackage(target) &&
                    getApplicationInfoForContext(context, target)?.let { !CloseAppsStore.isProtected(context, it) } == true
            }
            if (selected.isEmpty()) {
                Toast.makeText(context, "No hay aplicaciones elegibles para cerrar.", Toast.LENGTH_SHORT).show()
                return
            }
            synchronized(lock) {
                pendingPackages = selected
                pendingMode = RunMode.FORCE_STOP
                pendingReturnToCloseApps = false
                pendingReturnToAppTools = false
                pendingReturnToBackgroundApps = returnToBackgroundApps
                pendingLockScreenAfterClose = lockAfterCompletion
            }
            val service = activeService
            if (service != null) {
                service.returnToBackgroundAppsAfterForceStop = returnToBackgroundApps
                service.lockScreenAfterForceStop = lockAfterCompletion
                service.startForceStopRun(selected)
            } else {
                Toast.makeText(context, "Activa Smart Edge en Ajustes > Accesibilidad; al volver, se iniciará el cierre automático solicitado.", Toast.LENGTH_LONG).show()
                try {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    synchronized(lock) { pendingPackages = emptyList() }
                }
            }
        }
    }
}

private data class ProgressRow(val indicator: FrameLayout, val row: View)
private data class PendingRequest(
    val mode: RunMode,
    val packages: List<String>,
    val returnToCloseApps: Boolean,
    val returnToAppTools: Boolean,
    val returnToBackgroundApps: Boolean,
    val lockScreenAfterClose: Boolean
)
private enum class RunMode { CACHE, FORCE_STOP, CLEAN_UNINSTALL }
private class TouchDotOverlayView(context: Context) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xCCFFFFFF.toInt()
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = 0x88222222.toInt()
    }
    private var dotX = -1f
    private var dotY = -1f
    private var visibleDot = false

    fun showDot(x: Float, y: Float) {
        dotX = x
        dotY = y
        visibleDot = true
        invalidate()
    }

    fun hideDot() {
        visibleDot = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!visibleDot || dotX < 0f || dotY < 0f) return
        val radius = 14f * density
        canvas.drawCircle(dotX, dotY, radius, fillPaint)
        canvas.drawCircle(dotX, dotY, radius, strokePaint)
    }
}

private enum class ProgressStatus { PENDING, PROCESSING, DONE, ALREADY_STOPPED, SKIPPED }
enum class CacheCleanerGroup { USER, SYSTEM, ALL }
private const val EXTRA_CLOSE_CANCELLED = "extra_close_cancelled"
private const val MINT = 0xFF4EE2C0.toInt()
