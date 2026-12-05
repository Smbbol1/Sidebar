package com.example.smartedgesidebar

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

object PrivilegedShellExecutor {

    private const val SHIZUKU_REQ_CODE = 9042

    enum class Backend {
        ROOT,
        SHIZUKU,
        NONE
    }

    data class ExecResult(
        val success: Boolean,
        val backend: Backend,
        val permissionRequested: Boolean = false
    )

    fun isShizukuReady(requestIfNeeded: Boolean = false): Pair<Boolean, Boolean> {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) return false to false
        if (Shizuku.isPreV11()) return false to false
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (granted) return true to false
        if (requestIfNeeded && !Shizuku.shouldShowRequestPermissionRationale()) {
            runCatching { Shizuku.requestPermission(SHIZUKU_REQ_CODE) }
            return false to true
        }
        return false to false
    }

    fun execute(command: String, requestShizukuIfNeeded: Boolean = true): ExecResult {
        val rootOk = runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
            proc.waitFor() == 0
        }.getOrDefault(false)
        if (rootOk) {
            return ExecResult(success = true, backend = Backend.ROOT)
        }

        val (shizukuOk, requested) = isShizukuReady(requestIfNeeded = requestShizukuIfNeeded)
        if (!shizukuOk) {
            return ExecResult(
                success = false,
                backend = if (requested) Backend.SHIZUKU else Backend.NONE,
                permissionRequested = requested
            )
        }

        val shizukuCmdOk = runCatching {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val proc = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            proc.waitFor() == 0
        }.getOrDefault(false)

        return ExecResult(
            success = shizukuCmdOk,
            backend = Backend.SHIZUKU
        )
    }
}
