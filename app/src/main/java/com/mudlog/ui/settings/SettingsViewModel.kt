package com.mudlog.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mudlog.AppContainer
import com.mudlog.data.model.FieldDef
import com.mudlog.data.model.FieldType
import com.mudlog.data.repo.FieldConfigRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val loading: Boolean = true,
    val fields: List<FieldDef> = emptyList(),
    /** 规范比对开关：关闭后录入页/详情页只显示数值 */
    val specEnabled: Boolean = true
)

/** 字段管理 ViewModel：所有修改立即写回 DataStore */
class SettingsViewModel(
    private val fieldRepo: FieldConfigRepository
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        fieldRepo.config,
        fieldRepo.specEnabled
    ) { list, specOn ->
        SettingsUiState(
            loading = false,
            fields = list.sortedBy { it.order },
            specEnabled = specOn
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun clearMessage() {
        _message.value = null
    }

    /** 切换「规范比对」开关（立即持久化） */
    fun setSpecEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                fieldRepo.setSpecEnabled(enabled)
            } catch (e: Exception) {
                _message.value = "保存失败：${e.message}"
            }
        }
    }

    fun moveUp(key: String) = mutate { fieldRepo.move(it, key, -1) }

    fun moveDown(key: String) = mutate { fieldRepo.move(it, key, 1) }

    fun toggleVisible(key: String) = mutate { fieldRepo.toggleVisible(it, key) }

    fun addField(label: String, type: FieldType, unit: String) =
        mutate { fieldRepo.addCustom(it, label, type, unit) }

    fun deleteField(key: String) = mutate { fieldRepo.deleteCustom(it, key) }

    /** 读当前配置 -> 变换 -> 保存（保证基于最新数据） */
    private fun mutate(transform: (List<FieldDef>) -> List<FieldDef>) {
        viewModelScope.launch {
            try {
                val current = fieldRepo.config.first()
                fieldRepo.save(transform(current))
            } catch (e: Exception) {
                _message.value = "保存失败：${e.message}"
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container.fieldRepo) }
        }
    }
}