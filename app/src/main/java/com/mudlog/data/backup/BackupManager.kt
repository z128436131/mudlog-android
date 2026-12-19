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
import java.io.File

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
    // 备份落在「下载」下的子文件夹，文件管理器里一眼能找到
    private val subDir = "Download/MudLog"
    // 上一次写入失败的原因（用于给用户提示）
    private var lastError: String? = null
    // 上一版（多份带日期）用过的文件名前缀，用于升级后清理垃圾文件
    private val legacyPrefix = "试验记录本备份_"

    fun backupAsync() {
        scope.launch { runCatching { writeBackup() } }
    }

    /**
     * 写备份，返回给用户看的文案（成功=实际路径，失败=原因）。
     * - force=false（自动备份/离开 App/保存记录）：当前没有记录时不写，避免重装后的空库冲掉好备份
     * - force=true（用户主动删除记录后）：即使删到 0 条也照写，尊重用户的删除
     */
    suspend fun writeBackup(force: Boolean = false): String {
        return try {
            val entities = recordRepo.all()
            if (entities.isEmpty() && !force) return "没有记录可备份（未覆盖旧备份）"
            val records = entities.map { e -> BackupRec(e.name, e.testDate, recordRepo.valuesOf(e)) }
            val fields = fieldRepo.config.first()
            val spec = try { fieldRepo.specEnabled.first() } catch (e: Exception) { true }
            val json = gson.toJson(BackupData(1, records, fields, spec))
            val where = writeToDownloads(backupName, json)
            purgeLegacy()
            if (where != null) "已备份到 $where（${records.size} 条）" else "备份失败：$lastError"
        } catch (e: Exception) {
            "备份失败：${e.message ?: e.toString()}"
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

    /**
     * 写「下载」公共目录；成功返回路径描述，失败返回 null 并以 lastError 记录原因。
     * 公共目录写不进去时（部分华为/鸿蒙 ROM），回退写到 Android/data/com.mudlog/files/Download。
     */
    private fun writeToDownloads(fileName: String, json: String): String? {
        lastError = null
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = appContext.contentResolver
            try {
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
                            val u = MediaStore.Downloads.EXTERNAL_CONTENT_URI.buildUpon().appendPath(id.toString()).build()
                            runCatching { resolver.delete(u, null, null) }
                        }
                        cursor.close()
                    }
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, subDir)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    // 回读大小校验，确认真的写进去了
                    val size = runCatching {
                        resolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getLong(0) else 0L
                        } ?: 0L
                    }.getOrDefault(0L)
                    if (size > 0L) return "/storage/emulated/0/$subDir/$fileName"
                    lastError = "写入后校验大小失败"
                } else {
                    lastError = "系统拒绝在「下载」创建文件"
                }
            } catch (e: Exception) {
                lastError = e.message ?: e.toString()
            }
        } else {
            @Suppress("DEPRECATION")
            val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dir = java.io.File(publicDir, "MudLog")
            if (runCatching {
                    if (!dir.exists()) dir.mkdirs()
                    java.io.File(dir, fileName).writeBytes(bytes)
                    true
                }.getOrDefault(false)
            ) return "/storage/emulated/0/$subDir/$fileName"
            lastError = "无外部存储写权限"
        }

        // 回退：App 专属外部目录（文件管理里同样能看到：Android/data/com.mudlog/files/Download）
        val fallback = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (fallback != null && runCatching {
                if (!fallback.exists()) fallback.mkdirs()
                java.io.File(fallback, fileName).writeBytes(bytes)
                true
            }.getOrDefault(false)
        ) return "/storage/emulated/0/Android/data/com.mudlog/files/Download/$fileName"
        if (lastError == null) lastError = "无法写入任何目录"
        return null
    }

    /**
     * 生成一份备份文件到缓存并返回，供系统「分享」用（微信/文件/邮件），
     * 不依赖文件管理器能不能找到目录。
     */
    suspend fun prepareShareFile(): File? {
        return try {
            val entities = recordRepo.all()
            if (entities.isEmpty()) return null
            val records = entities.map { e -> BackupRec(e.name, e.testDate, recordRepo.valuesOf(e)) }
            val fields = fieldRepo.config.first()
            val spec = try { fieldRepo.specEnabled.first() } catch (e: Exception) { true }
            val json = gson.toJson(BackupData(1, records, fields, spec))
            val dir = File(appContext.cacheDir, "backup")
            if (!dir.exists()) dir.mkdirs()
            val f = File(dir, backupName)
            f.writeText(json, Charsets.UTF_8)
            f
        } catch (e: Exception) {
            null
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
