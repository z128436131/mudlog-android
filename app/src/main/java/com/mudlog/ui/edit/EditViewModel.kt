package com.mudlog.ui.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mudlog.AppContainer
import com.mudlog.data.backup.BackupManager
import com.mudlog.data.model.FieldDef
import com.mudlog.data.model.FieldType
import com.mudlog.data.repo.FieldConfigRepository
import com.mudlog.data.repo.RecordRepository
import com.mudlog.ui.common.toDateText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class EditUiState(
    val loading: Boolean = true,
    /** null 表示新增 */
    val recordId: Long? = null,
    val name: String = "",
    val testDate: Long = System.currentTimeMillis(),
    val values: Map<String, String> = emptyMap(),
    /** 仅可见字段，已按 order 排序 */
    val fields: List<FieldDef> = emptyList(),
    /** 设置里的「规范比对」开关：关闭后录入页不显示合格/偏高/偏低提示 */
    val specEnabled: Boolean = true,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val message: String? = null
)

/** 编辑页 ViewModel：加载记录 / 现填 / 保存（CALC 字段不参与提交） */
class EditViewModel(
    private val recordRepo: RecordRepository,
    private val fieldRepo: FieldConfigRepository,
    private val backupManager: BackupManager,
    private val recordId: Long
) : ViewModel() {

    private val _state = MutableStateFlow(EditUiState())
    val state: StateFlow<EditUiState> = _state.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val fields = fieldRepo.config.first()
                .filter { it.visible }
                .sortedBy { it.order }
            val specOn = fieldRepo.specEnabled.first()

            if (recordId > 0L) {
                val entity = recordRepo.get(recordId)
                _state.value = if (entity == null) {
                    EditUiState(
                        loading = false,
                        fields = fields,
                        specEnabled = specOn,
                        message = "记录不存在或已被删除"
                    )
                } else {
                    EditUiState(
                        loading = false,
                        recordId = entity.id,
                        name = entity.name,
                        testDate = entity.testDate,
                        values = recordRepo.valuesOf(entity),
                        fields = fields,
                        specEnabled = specOn
                    )
                }
            } else {
                _state.value = EditUiState(loading = false, fields = fields, specEnabled = specOn)
            }
        }
    }

    fun onNameChange(value: String) {
        _state.value = _state.value.copy(name = value)
    }

    fun onDateChange(millis: Long) {
        _state.value = _state.value.copy(testDate = millis)
    }

    fun onValueChange(field: FieldDef, raw: String) {
        val value = if (field.type == FieldType.NUMBER) sanitizeNumber(raw) else raw
        _state.value = _state.value.copy(
            values = _state.value.values + (field.key to value)
        )
    }

    /** 数字字段只接受数字与一个小数点（允许开头负号，读数可能出现负值） */
    private fun sanitizeNumber(raw: String): String {
        val sb = StringBuilder()
        var dotUsed = false
        raw.forEach { c ->
            when {
                c.isDigit() -> sb.append(c)
                (c == '.' || c == ',') && !dotUsed -> {
                    dotUsed = true
                    sb.append('.')
                }

                c == '-' && sb.isEmpty() -> sb.append('-')
            }
        }
        return sb.toString()
    }

    fun save() {
        val snapshot = _state.value
        if (snapshot.saving) return

        viewModelScope.launch {
            _state.value = snapshot.copy(saving = true)
            try {
                val finalName = snapshot.name.trim().ifBlank { snapshot.testDate.toDateText() }
                val editableKeys = snapshot.fields
                    .filter { it.type != FieldType.CALC }
                    .map { it.key }
                    .toSet()
                val cleaned = snapshot.values
                    .filterKeys { editableKeys.contains(it) }
                    .mapValues { entry -> entry.value.trim() }
                    .filterValues { value -> value.isNotBlank() && value != "." && value != "-" && value != "-." }

                recordRepo.save(snapshot.recordId, finalName, snapshot.testDate, cleaned)
                _state.value = _state.value.copy(saving = false, saved = true)
                // 保存成功立即同步一份备份（华为等系统会杀后台，不能只依赖离开时备份）
                runCatching { backupManager.writeBackup() }
            } catch (e: Exception) {
                _state.value = _state.value.copy(saving = false, message = "保存失败：${e.message}")
            }
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    companion object {
        fun factory(container: AppContainer, recordId: Long): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    EditViewModel(
                        recordRepo = container.recordRepo,
                        fieldRepo = container.fieldRepo,
                        backupManager = container.backupManager,
                        recordId = recordId
                    )
                }
            }
    }
}