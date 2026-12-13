package com.mudlog

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.Date

/**
 * 全局崩溃日志：把未捕获异常写到「下载/mudlog_crash.txt」，方便真机排查。
 * API 29+ 走 MediaStore.Downloads（无需权限）；更低版本兜底写到应用私有目录。
 */
object CrashLogger {

    fun install(context: Context) {
        val app = context.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { save(app, throwable) }
            prev?.uncaughtException(thread, throwable)
        }
    }

    private fun save(context: Context, t: Throwable) {
        val text = "时间: " + Date() + "\n" +
            "设备: " + Build.MANUFACTURER + " " + Build.MODEL +
            " / Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n\n" +
            t.stackTraceToString()
        val bytes = text.toByteArray(Charsets.UTF_8)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "mudlog_crash.txt")
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                File(dir, "mudlog_crash.txt").writeBytes(bytes)
            }
        } catch (e: Throwable) {
            runCatching { File(context.filesDir, "mudlog_crash.txt").writeBytes(bytes) }
        }
    }
}
