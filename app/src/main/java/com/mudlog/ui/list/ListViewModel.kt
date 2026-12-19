package com.mudlog.ui.list

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mudlog.AppContainer
import com.mudlog.data.backup.BackupManager
import com.mudlog.data.calc.CalcEngine
import com.mudlog.data.calc.fieldDisplayValue
import com.mudlog.data.db.RecordEntity
import com.mudlog.data.io.CsvUtil
import com.mudlog.data.io.PdfBuilder
import com.mudlog.data.model.FieldDef
import com.mudlog.data.model.FieldType
import com.mudlog.data.repo.FieldConfigRepository
import com.mudlog.data.repo.ImportRow
import com.mudlog.data.repo.RecordRepository
import com.mudlog.ui.common.parseDateText
import com.mudlog.ui.common.toDateText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 列表项展示模型 */
data class RecordRow(
    val id: Long,
    val name: String,
    val dateText: String,
    val ratioText: String
)

data class ListUiState(
    val loading: Boolean = true,
    val rows: List<RecordRow> = emptyList()
)

/** 列表页 ViewModel：观察记录、导入导出 CSV、生成打印用 PDF */
class ListViewModel(
    private val recordRepo: RecordRepository,
    private val fieldRepo: FieldConfigRepository,
    private val appContext: Context,
    private val backupManager: BackupManager
) : ViewModel() {

    val uiState: StateFlow<ListUiState> = recordRepo.records
        .map { entities ->
            ListUiState(loading = false, rows = entities.map { toRow(it) })
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ListUiState()
        )

    /** 一次性提示文案 */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** 待打印的 PDF（UI 层拿到后调系统打印，再清空） */
    private val _printFile = MutableStateFlow<File?>(null)
    val printFile: StateFlow<File?> = _printFile.asStateFlow()

    /** 待分享的备份文件（UI 层调起系统分享，再清空） */
    private val _shareFile = MutableStateFlow<File?>(null)
    val shareFile: StateFlow<File?> = _shareFile.asStateFlow()

    private fun toRow(entity: RecordEntity): RecordRow {
        val values = recordRepo.valuesOf(entity)
        val derived = CalcEngine.derivedOf(values)
        return RecordRow(
            id = entity.id,
            name = entity.name,
            dateText = entity.testDate.toDateText(),
            ratioText = CalcEngine.fmt(derived.ratio)
        )
    }

    fun clearMessage() {
        _message.value = null
    }

    fun consumePrintFile() {
        _printFile.value = null
    }

    fun backupNow() {
        viewModelScope.launch {
            // writeBackup 直接返回给用户看的文案（成功=实际路径，失败=原因）
            _message.value = backupManager.writeBackup()
        }
    }

    fun consumeShareFile() {
        _shareFile.value = null
    }

    /** 生成备份文件并交给系统分享（微信/文件/邮件），不用去文件管理器里找 */
    fun shareBackup() {
        viewModelScope.launch {
            val f = backupManager.prepareShareFile()
            if (f == null) {
                _message.value = "没有记录可分享"
            } else {
                _shareFile.value = f
            }
        }
    }

    fun restoreFromUri(uri: Uri) {
        viewModelScope.launch {
            val text = try {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { s -> s.readBytes().toString(Charsets.UTF_8) }
                }
            } catch (e: Exception) { null }
            val ok = backupManager.restoreFromText(text)
            _message.value = if (ok) "已从备份恢复" else "恢复失败：文件无效"
        }
    }

    // ---------------- 删除 ----------------

    fun delete(id: Long) {
        viewModelScope.launch {
            try {
                recordRepo.delete(id)
                // 用户主动删除：即使删到 0 条也要同步备份，避免恢复时"复活"已删记录
                backupManager.writeBackup(force = true)
                _message.value = "已删除"
            } catch (e: Exception) {
                _message.value = "删除失败：${e.message}"
            }
        }
    }

    // ---------------- 导出 CSV ----------------

    fun exportTo(uri: Uri) {
        viewModelScope.launch {
            try {
                val visible = fieldRepo.config.first()
                    .filter { it.visible }
                    .sortedBy { it.order }
                val entities = recordRepo.all()

                val header = ArrayList<String>()
                header.add("名称")
                header.add("试验日期")
                visible.forEach { header.add(it.label) }

                val rows = entities.map { entity ->
                    val values = recordRepo.valuesOf(entity)
                    val row = ArrayList<String>(header.size)
                    row.add(entity.name)
                    row.add(entity.testDate.toDateText())
                    visible.forEach { field -> row.add(fieldDisplayValue(field, values)) }
                    row
                }

                val csv = CsvUtil.build(header, rows)
                withContext(Dispatchers.IO) {
                    CsvUtil.writeTo(appContext, uri, csv)
                }
                _message.value = "已导出 ${entities.size} 条记录"
            } catch (e: Exception) {
                _message.value = "导出失败：${e.message}"
            }
        }
    }

    // ---------------- 导入 CSV ----------------

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) { CsvUtil.readFrom(appContext, uri) }
                val table = CsvUtil.parse(text)
                if (table.isEmpty()) {
                    _message.value = "文件为空或格式不正确"
                    return@launch
                }

                val config = fieldRepo.config.first()
                val header = table.first().map { it.trim() }
                val body = table.drop(1).filter { row -> row.any { it.isNotBlank() } }
                if (body.isEmpty()) {
                    _message.value = "没有可导入的数据行"
                    return@launch
                }

                val byLabel = HashMap<String, FieldDef>()
                config.forEach { byLabel[it.label.trim()] = it }

                val nameIndex = header.indexOf("名称")
                val dateIndex = header.indexOf("试验日期")

                val imported = ArrayList<ImportRow>()
                for (row in body) {
                    val name = if (nameIndex >= 0) row.getOrElse(nameIndex) { "" }.trim() else ""
                    val dateText = if (dateIndex >= 0) row.getOrElse(dateIndex) { "" }.trim() else ""
                    val testDate = parseDateText(dateText) ?: System.currentTimeMillis()

                    val values = LinkedHashMap<String, String>()
                    for (column in header.indices) {
                        val columnName = header[column]
                        if (columnName.isBlank()) continue
                        if (columnName == "名称" || columnName == "试验日期") continue
                        val field = byLabel[columnName] ?: continue
                        if (field.type == FieldType.CALC) continue
                        val cell = row.getOrElse(column) { "" }.trim()
                        if (cell.isNotEmpty()) values[field.key] = cell
                    }

                    if (values.isEmpty() && name.isEmpty() && dateText.isEmpty()) continue
                    val finalName = name.ifBlank { dateText.ifBlank { "导入记录" } }
                    imported.add(ImportRow(finalName, testDate, values))
                }

                if (imported.isEmpty()) {
                    _message.value = "未识别到可导入的记录（请检查表头是否为字段名）"
                } else {
                    recordRepo.importRecords(imported)
                    _message.value = "导入 ${imported.size} 条记录"
                }
            } catch (e: Exception) {
                _message.value = "导入失败：${e.message}"
            }
        }
    }

    // ---------------- 打印全部 ----------------

    fun printAll() {
        viewModelScope.launch {
            val entities = recordRepo.all()
            if (entities.isEmpty()) {
                _message.value = "暂无记录可打印"
                return@launch
            }
            val file = buildPdf(entities)
            if (file == null) {
                _message.value = "生成 PDF 失败"
            } else {
                _printFile.value = file
            }
        }
    }

    private suspend fun buildPdf(entities: List<RecordEntity>): File? = withContext(Dispatchers.IO) {
        try {
            val visible = fieldRepo.config.first()
                .filter { it.visible }
                .sortedBy { it.order }

            val blocks = entities.map { entity ->
                val values = recordRepo.valuesOf(entity)
                PdfBuilder.RecordBlock(
                    dateText = entity.testDate.toDateText(),
                    nameText = entity.name,
                    fields = visible.map { field ->
                        PdfBuilder.FieldLine(
                            label = field.label,
                            value = fieldDisplayValue(field, values),
                            unit = field.unit
                        )
                    }
                )
            }
            PdfBuilder(appContext).build(blocks, "钻井液试验记录")
        } catch (e: Exception) {
            Log.e("ListViewModel", "生成 PDF 失败", e)
            null
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ListViewModel(
                    recordRepo = container.recordRepo,
                    fieldRepo = container.fieldRepo,
                    appContext = container.appContext,
                    backupManager = container.backupManager
                )
            }
        }
    }
}