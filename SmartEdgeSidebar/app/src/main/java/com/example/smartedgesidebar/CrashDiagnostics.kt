package com.example.smartedgesidebar

import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

object CrashDiagnostics {
    private const val REPORT_NAME = "smart-edge-last-crash.txt"
    @Volatile private var installed = false

    @Synchronized
    fun install(context: Context) {
        if (installed) return
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                record(appContext, "Hilo ${thread.name}", error)
                Log.e("SmartEdgeCrash", "App crash report saved internally", error)
            } catch (writeError: Throwable) {
                Log.e("SmartEdgeCrash", "Could not save crash report", writeError)
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
        installed = true
    }

    fun record(context: Context, source: String, error: Throwable) {
        try {
            val stack = StringWriter().also { writer ->
                PrintWriter(writer).use { error.printStackTrace(it) }
            }.toString()
            val report = buildString {
                appendLine("Smart Edge Sidebar diagnostic")
                appendLine("Origen: $source")
                appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("Exception: ${error.javaClass.name}: ${error.message}")
                appendLine()
                append(stack)
            }
            val appContext = context.applicationContext
            val destination = File(appContext.filesDir, REPORT_NAME)
            val temporary = File(appContext.filesDir, "$REPORT_NAME.tmp")
            FileOutputStream(temporary).use { stream ->
                stream.write(report.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            if (destination.exists()) destination.delete()
            temporary.renameTo(destination)
        } catch (writeError: Throwable) {
            Log.e("SmartEdgeCrash", "Could not save diagnostic report", writeError)
        }
    }


    fun chunks(report: String, maxChars: Int = 600): List<String> =
        if (report.isEmpty()) listOf("") else report.chunked(maxChars.coerceAtLeast(1))

    fun read(context: Context): String? = try {
        File(context.applicationContext.filesDir, REPORT_NAME)
            .takeIf { it.isFile }
            ?.readText(Charsets.UTF_8)
    } catch (_: Exception) {
        null
    }

    fun clear(context: Context) {
        try {
            File(context.applicationContext.filesDir, REPORT_NAME).delete()
        } catch (_: Exception) {
        }
    }
}
