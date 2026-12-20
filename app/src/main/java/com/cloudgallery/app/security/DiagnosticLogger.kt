package com.cloudgallery.app.security

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DiagnosticLogger(context: Context) {
    private val logDir = File(context.cacheDir, "diagnostics").apply { mkdirs() }
    private val logFile = File(logDir, "cloud_gallery_diagnostics.log")
    private val lock = Any()
    private val maxBytes = 256 * 1024L

    fun i(tag: String, message: String) = append("INFO", tag, message, null)
    fun w(tag: String, message: String, throwable: Throwable? = null) = append("WARN", tag, message, throwable)
    fun e(tag: String, message: String, throwable: Throwable? = null) = append("ERROR", tag, message, throwable)

    private fun append(level: String, tag: String, message: String, throwable: Throwable?) {
        val safeMsg = LogSanitizer.sanitize(message)
        val safeStack = throwable?.let { LogSanitizer.sanitize(Log.getStackTraceString(it)) }
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val line = buildString {
            append(ts).append(" [").append(level).append("] ").append(tag).append(": ").append(safeMsg).append('\n')
            if (!safeStack.isNullOrBlank()) {
                append(safeStack.take(1200)).append('\n')
            }
        }
        when (level) {
            "ERROR" -> Log.e(tag, safeMsg)
            "WARN" -> Log.w(tag, safeMsg)
            else -> Log.i(tag, safeMsg)
        }
        synchronized(lock) {
            if (logFile.exists() && logFile.length() > maxBytes) {
                val tail = logFile.readText().takeLast((maxBytes / 2).toInt())
                logFile.writeText(tail)
            }
            logFile.appendText(line)
        }
    }

    fun readSanitizedLogs(): String = synchronized(lock) {
        if (!logFile.exists()) return@synchronized "No diagnostic events recorded yet."
        LogSanitizer.sanitize(logFile.readText())
    }

    fun exportLogFile(): File = synchronized(lock) {
        if (!logFile.exists()) {
            logFile.writeText("Cloud Gallery Diagnostics Export\nNo events recorded.\n")
        }
        logFile
    }

    fun clearLogs() = synchronized(lock) {
        if (logFile.exists()) logFile.delete()
    }
}
