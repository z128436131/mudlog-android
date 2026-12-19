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

data class BackupRec(val name: String?, val testDate: Long?, val values: Map<String, String>?)
data class BackupData(
    val version: Int = 1,
    val records: List<BackupRec>? = null,
    val fields: List<FieldDef>? = null,
    val spec: Boolean = true
)

/**
 * 纯手机备份：
 * - 每次离开 App 自动把（记录 + 字段配置 + 规范开关）写一份到「下载/试验记录本备份.json」
 * - 一台设备只保留这一份，每次覆盖为最新；没有记录时不写（不冲掉好备份）
 * - 卸载 App 不会删除该下载文件；重装后用文件选择器选它即可恢复
 */
class BackupManager(
    context: Context,
    private val recordRepo: RecordRepository,
    private val fieldRepo: FieldConfigRepository
) {
    private val appContext = context.applicationContext
    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val backupName = "试验记录本备份.json"
    // 上一版（多份带日期）用过的文件名前缀，用于升级后清理垃圾文件
    private val legacyPrefix = "试验记录本备份_"

    fun backupAsync() {
        scope.launch { runCatching { writeBackup() } }
    }

    /**
     * 写备份。
     * - force=false（自动备份/离开 App）：当前没有记录时不写，避免重装后的空库冲掉好备份
     * - force=true（用户主动删除记录后）：即使删到 0 条也照写，尊重用户的删除
     */
    suspend fun writeBackup(force: Boolean = false): Boolean {
        return try {
            val entities = recordRepo.all()
            if (entities.isEmpty() && !force) return false
            val records = entities.map { e -> BackupRec(e.name, e.testDate, recordRepo.valuesOf(e)) }
            val fields = fieldRepo.config.first()
            val spec = try { fieldRepo.specEnabled.first() } catch (e: Exception) { true }
            val json = gson.toJson(BackupData(1, records, fields, spec))
            writeToDownloads(backupName, json)
            purgeLegacy()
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
            // 先删同名文件再写，保证「下载」里只有一份最新备份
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

    // 清理上一版（带日期多份）留下的文件，避免「下载」里堆积
    private fun purgeLegacy() {
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = appContext.contentResolver
            runCatching {
                val cursor = resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.MediaColumns._ID),
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?",
                    arrayOf(legacyPrefix + "%"),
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
        } else {
            runCatching {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.listFiles()?.forEach { f ->
                    if (f.name.startsWith(legacyPrefix)) runCatching { f.delete() }
                }
            }
        }
    }
}
