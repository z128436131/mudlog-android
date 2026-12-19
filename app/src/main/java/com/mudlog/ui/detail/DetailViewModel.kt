package com.mudlog.ui.detail

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mudlog.AppContainer
import com.mudlog.data.backup.BackupManager
import com.mudlog.data.calc.fieldDisplayValue
import com.mudlog.data.io.PdfBuilder
import com.mudlog.data.model.FieldType
import com.mudlog.data.repo.FieldConfigRepository
import com.mudlog.data.repo.RecordRepository
import com.mudlog.ui.common.toDateText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 详情页字段行 */
data class DetailItem(
    val key: String,
    val label: String,
    val value: String,
    val unit: String,
    val isCalc: Boolean
)

data class DetailUiState(
    val loading: Boolean = true,
    val found: Boolean = true,
    val recordId: Long = 0L,
    val name: String = "",
    val dateText: String = "",
    val items: List<DetailItem> = emptyList(),
    /** 设置里的「规范比对」开关：关闭后详情页不显示合格/偏高/偏低 */
    val specEnabled: Boolean = true,
    val deleted: Boolean = false,
    val message: String? = null
)

/** 详情页 ViewModel：只读展示 + 打印 / 分享 / 删除 */
class DetailViewModel(
    private val recordRepo: RecordRepository,
    private val fieldRepo: FieldConfigRepository,
    private val appContext: Context,
    private val backupManager: BackupManager,
    private val recordId: Long
) : ViewModel() {

    private val _state = MutableStateFlow(DetailUiState(recordId = recordId))
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    private val _printFile = MutableStateFlow<File?>(null)
    val printFile: StateFlow<File?> = _printFile.asStateFlow()

    private val _shareFile = MutableStateFlow<File?>(null)
    val shareFile: StateFlow<File?> = _shareFile.asStateFlow()

    init {
        reload()
    }

    /** 供页面 ON_RESUME 调用：从编辑页返回后能拿到最新数据 */
    fun reload() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val visible = fieldRepo.config.first()
            .filter { it.visible }
            .sortedBy { it.order }
        val specOn = fieldRepo.specEnabled.first()

        val entity = recordRepo.get(recordId)
        if (entity == null) {
            _state.value = _state.value.copy(loading = false, found = false)
            return
        }

        val values = recordRepo.valuesOf(entity)
        val items = visible.map { field ->
            DetailItem(
                key = field.key,
                label = field.label,
                value = fieldDisplayValue(field, values),
                unit = field.unit,
                isCalc = field.type == FieldType.CALC
            )
        }

        _state.value = DetailUiState(
            loading = false,
            found = true,
            recordId = entity.id,
            name = entity.name,
            dateText = entity.testDate.toDateText(),
            items = items,
            specEnabled = specOn
        )
    }

    fun printRecord() {
        viewModelScope.launch {
            val file = buildPdf()
            if (file == null) {
                _state.value = _state.value.copy(message = "生成 PDF 失败")
            } else {
                _printFile.value = file
            }
        }
    }

    fun shareRecord() {
        viewModelScope.launch {
            val file = buildPdf()
            if (file == null) {
                _state.value = _state.value.copy(message = "生成 PDF 失败")
            } else {
                _shareFile.value = file
            }
        }
    }

    private suspend fun buildPdf(): File? = withContext(Dispatchers.IO) {
        try {
            val entity = recordRepo.get(recordId) ?: return@withContext null
            val visible = fieldRepo.config.first()
                .filter { it.visible }
                .sortedBy { it.order }
            val values = recordRepo.valuesOf(entity)

            val block = PdfBuilder.RecordBlock(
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
            PdfBuilder(appContext).build(listOf(block), "钻井液试验记录")
        } catch (e: Exception) {
            Log.e("DetailViewModel", "生成 PDF 失败", e)
            null
        }
    }

    fun delete() {
        viewModelScope.launch {
            try {
                recordRepo.delete(recordId)
                // 用户主动删除：即使删到 0 条也要同步备份
                backupManager.writeBackup(force = true)
                _state.value = _state.value.copy(deleted = true)
            } catch (e: Exception) {
                _state.value = _state.value.copy(message = "删除失败：${e.message}")
            }
        }
    }

    fun consumePrintFile() {
        _printFile.value = null
    }

    fun consumeShareFile() {
        _shareFile.value = null
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    companion object {
        fun factory(container: AppContainer, recordId: Long): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    DetailViewModel(
                        recordRepo = container.recordRepo,
                        fieldRepo = container.fieldRepo,
                        appContext = container.appContext,
                        backupManager = container.backupManager,
                        recordId = recordId
                    )
                }
            }
    }
}