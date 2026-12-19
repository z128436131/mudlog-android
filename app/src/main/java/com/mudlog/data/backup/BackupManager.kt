package com.mudlog.data.backup

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.gson.Gson
import com.mudlog.data.model.FieldDef
import com.mudlog.data.repo.FieldConfigRepository
import com.mudlog.data.repo.ImportRow
import com.mudlog.data.repo.RecordRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class BackupRec(val name: String?, val testDate: Long?, val values: Map<String, String>?)
data class BackupData(
    val version: Int = 1,
    val records: List<BackupRec>? = null,
    val fields: List<FieldDef>? = null,
    val spec: Boolean = true
)

/**
 * 纯手机备份：
 * - 每次离开 App 自动把（记录 + 字段配置 + 规范开关）写一份到「下载/试验记录本备份_yyyy-MM-dd.json」
 * - 一天一份，保留最近 30 天，更早的自动删除
 * - 卸载 App 不会删除这些下载文件；重装后用文件选择器选其中一个即可恢复
 */
class BackupManager(
    context: Context,
    private val recordRepo: RecordRepository,
    private val fieldRepo: FieldConfigRepository
) {
    private val appContext = context.applicationContext
    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefix = "试验记录本备份_"

    fun backupAsync() {
        scope.launch { runCatching { writeBackup() } }
    }

    suspend fun writeBackup(): Boolean {
        return try {
            val entities = recordRepo.all()
            if (entities.isEmpty()) return false // 没有记录时不覆盖旧备份（防止空数据冲掉好备份）
            val records = entities.map { e -> BackupRec(e.name, e.testDate, recordRepo.valuesOf(e)) }
            val fields = fieldRepo.config.first()
            val spec = try { fieldRepo.specEnabled.first() } catch (e: Exception) { true }
            val json = gson.toJson(BackupData(1, records, fields, spec))
            val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val today = df.format(Date())
            val fileName = prefix + today + ".json"
            writeToDownloads(fileName, json)
            purgeOld(df)
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun restoreFromText(json: String?): Boolean {
        if (json.isNullOrBlank()) return false
        return try {
            val data = gson.fromJson(json, BackupData::class.java) ?: return false
            val recs = data.records
            if (recs != null && recs.isNotEmpty()) {
                val rows = recs.map { ImportRow(it.name ?: "", it.testDate ?: 0L, it.values ?: emptyMap()) }
                recordRepo.importRecords(rows)
            }
            val flds = data.fields
            if (flds != null && flds.isNotEmpty()) fieldRepo.save(flds)
            fieldRepo.setSpecEnabled(data.spec)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun writeToDownloads(fileName: String, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = appContext.contentResolver
            // 删除同一份文件（同一天）后再写，保证一天一份
            runCatching {
                val cursor = resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.MediaColumns._ID),
                    MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                    arrayOf(fileName),
                    null
                )
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        val uri = MediaStore.Downloads.EXTERNAL_CONTENT_URI.buildUpon().appendPath(id.toString()).build()
                        runCatching { resolver.delete(uri, null, null) }
                    }
                    cursor.close()
                }
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = runCatching { resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) }.getOrNull()
            if (uri != null) {
                runCatching { resolver.openOutputStream(uri)?.use { it.write(bytes) } }
            }
        } else {
            runCatching {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                java.io.File(dir, fileName).writeBytes(bytes)
            }
        }
    }

    // 删除 30 天以前的备份（文件名格式：前缀 + yyyy-MM-dd + .json，字符串可直接比较大小）
    private fun purgeOld(df: SimpleDateFormat) {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_MONTH, -30)
        val cutoff = df.format(cal.time)
        val suffixLen = ".json".length
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = appContext.contentResolver
            runCatching {
                val cursor = resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?",
                    arrayOf(prefix + "%"),
                    null
                )
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        val name = cursor.getString(1)
                        if (name != null && name.length > prefix.length + suffixLen) {
                            val dateStr = name.substring(prefix.length, name.length - suffixLen)
                            if (dateStr < cutoff) {
                                val uri = MediaStore.Downloads.EXTERNAL_CONTENT_URI.buildUpon().appendPath(id.toString()).build()
                                runCatching { resolver.delete(uri, null, null) }
                            }
                        }
                    }
                    cursor.close()
                }
            }
        } else {
            runCatching {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val files = dir.listFiles() ?: return@runCatching
                for (f in files) {
                    val name = f.name
                    if (name.startsWith(prefix) && name.length > prefix.length + suffixLen) {
                        val dateStr = name.substring(prefix.length, name.length - suffixLen)
                        if (dateStr < cutoff) runCatching { f.delete() }
                    }
                }
            }
        }
    }
}
