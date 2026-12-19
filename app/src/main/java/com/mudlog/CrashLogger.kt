package com.mudlog

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全局崩溃日志（强化版）：
 * - 每次崩溃写三个地方，任意一个成功就能拿到：
 *   1) Android/data/com.mudlog/files/mudlog_crash_时间戳.txt（文件管理里可见，无需权限）
 *   2) 应用私有目录 files/mudlog_crash_时间戳.txt（adb run-as 可取）
 *   3) 公共「下载」/mudlog_crash_时间戳.txt（API29+ 走 MediaStore，个别 ROM 会拦）
 * - 文件名带时间戳，避免"旧文件还在、以为没写新的"
 * - 每次启动追加一条心跳到 mudlog_boot.txt：如果某次没崩溃日志但 App 死了，
 *   看心跳时间就能判断是"被系统杀/原生崩溃"而不是 Java 异常
 */
object CrashLogger {

    private const val CRASH_PREFIX = "mudlog_crash_"
    private const val BOOT_FILE = "mudlog_boot.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        runCatching { writeBoot(app) }
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { save(app, throwable) }
            prev?.uncaughtException(thread, throwable)
        }
    }

    private fun stamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun buildText(t: Throwable): String =
        "时间: " + Date() + "\n" +
            "设备: " + Build.MANUFACTURER + " " + Build.MODEL +
            " / Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n" +
            "线程: " + Thread.currentThread().name + "\n\n" +
            t.stackTraceToString()

    /** 崩溃日志：三处都尝试写，互不影响 */
    private fun save(context: Context, t: Throwable) {
        val bytes = buildText(t).toByteArray(Charsets.UTF_8)
        val name = CRASH_PREFIX + stamp() + ".txt"

        // 1) 外部 App 目录：文件管理可见（Android/data/com.mudlog/files）
        runCatching {
            val dir = context.getExternalFilesDir(null)
            if (dir != null) {
                dir.mkdirs()
                File(dir, name).writeBytes(bytes)
            }
        }
        // 2) 应用私有目录：一定写成功，adb run-as 可取
        runCatching { File(context.filesDir, name).writeBytes(bytes) }
        // 3) 公共「下载」：API29+ MediaStore（个别 ROM 可能拦）
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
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
                File(dir, name).writeBytes(bytes)
            }
        }
    }

    /** 启动心跳：记录每次启动时间、版本名，保留最近 30 条 */
    private fun writeBoot(context: Context) {
        val dir = context.getExternalFilesDir(null) ?: return
        dir.mkdirs()
        val f = File(dir, BOOT_FILE)
        val line = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()) + "  启动\n"
        val old = runCatching { if (f.exists()) f.readText(Charsets.UTF_8) else "" }.getOrDefault("")
        val lines = (old + line).lines().filter { it.isNotBlank() }
        val keep = if (lines.size > 30) lines.subList(lines.size - 30, lines.size) else lines
        runCatching { f.writeText(keep.joinToString("\n") + "\n", Charsets.UTF_8) }
    }
}
