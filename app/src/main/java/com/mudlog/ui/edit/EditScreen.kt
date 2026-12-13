package com.mudlog.ui.edit

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mudlog.AppContainer
import com.mudlog.data.calc.Specs
import com.mudlog.data.calc.fieldDisplayValue
import com.mudlog.data.model.FieldDef
import com.mudlog.data.model.FieldType
import com.mudlog.ui.common.ShowToast
import com.mudlog.ui.common.localDayToUtcDay
import com.mudlog.ui.common.toDateText
import com.mudlog.ui.common.utcDayToLocalDay

/**
 * 新增 / 编辑页：
 * 名称 + 试验日期（DatePicker，默认当天）+ 按字段配置顺序渲染的录入项。
 * CALC 字段只读展示实时计算值。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(
    container: AppContainer,
    recordId: Long,
    onBack: () -> Unit
) {
    val viewModel: EditViewModel = viewModel(
        factory = EditViewModel.factory(container, recordId)
    )
    val state by viewModel.state.collectAsStateWithLifecycle()

    var showDatePicker by remember { mutableStateOf(false) }

    ShowToast(message = state.message, onShown = viewModel::clearMessage)

    // 保存成功后自动返回
    LaunchedEffect(state.saved) {
        if (state.saved) onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (recordId > 0L) "编辑记录" else "新增记录") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        if (state.loading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                OutlinedTextField(
                    value = state.name,
                    onValueChange = viewModel::onNameChange,
                    label = { Text("名称") },
                    placeholder = { Text("留空则使用试验日期") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))

                DateSelector(
                    dateText = state.testDate.toDateText(),
                    onClick = { showDatePicker = true }
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                if (state.fields.isEmpty()) {
                    Text(
                        text = "当前没有可填写的字段，请到「字段设置」中开启需要的字段。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.fields.forEach { field ->
                        FieldInput(
                            field = field,
                            values = state.values,
                            showSpec = state.specEnabled,
                            onValueChange = { newValue -> viewModel.onValueChange(field, newValue) }
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }

                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = viewModel::save,
                    enabled = !state.saving,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text(if (state.saving) "保存中…" else "保存")
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showDatePicker) {
        val initialUtc = localDayToUtcDay(state.testDate)
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialUtc
        )
        // 选中日期后自动应用并关闭对话框（无需再点“确定”）
        LaunchedEffect(pickerState.selectedDateMillis) {
            val selected = pickerState.selectedDateMillis
            if (selected != null && selected != initialUtc) {
                viewModel.onDateChange(utcDayToLocalDay(selected))
                showDatePicker = false
            }
        }
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selected = pickerState.selectedDateMillis
                    if (selected != null) {
                        viewModel.onDateChange(utcDayToLocalDay(selected))
                    }
                    showDatePicker = false
                }) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/** 试验日期选择行（点击弹日历） */
@Composable
private fun DateSelector(dateText: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = MaterialTheme.shapes.small
            )
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "试验日期",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        Text(text = dateText, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "选择日期")
    }
}

/** 单个录入项：CALC 只读展示（实时计算），其余按类型渲染输入框；数字类附规范比对提示 */
@Composable
private fun FieldInput(
    field: FieldDef,
    values: Map<String, String>,
    showSpec: Boolean,
    onValueChange: (String) -> Unit
) {
    Column {
        if (field.type == FieldType.CALC) {
            val calculated = fieldDisplayValue(field, values)
            OutlinedTextField(
                value = calculated.ifBlank { "—" },
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                label = { Text("${field.label}（自动计算）") },
                suffix = { UnitSuffix(field.unit) },
                modifier = Modifier.fillMaxWidth()
            )
            if (showSpec) SpecHint(field.key, calculated.toDoubleOrNull())
        } else {
            OutlinedTextField(
                value = values[field.key].orEmpty(),
                onValueChange = onValueChange,
                singleLine = true,
                label = { Text(field.label) },
                suffix = { UnitSuffix(field.unit) },
                keyboardOptions = if (field.type == FieldType.NUMBER) {
                    KeyboardOptions(keyboardType = KeyboardType.Decimal)
                } else {
                    KeyboardOptions.Default
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (showSpec && field.type == FieldType.NUMBER) {
                SpecHint(field.key, values[field.key]?.trim()?.toDoubleOrNull())
            }
        }
    }
}

/** 规范参考比对提示（仅对配置了参考范围的字段显示） */
@Composable
private fun SpecHint(key: String, value: Double?) {
    val result = Specs.evaluate(key, value) ?: return
    Text(
        text = result.first,
        style = MaterialTheme.typography.bodySmall,
        color = if (result.second) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
    )
}

/** 单位后缀（无单位时不渲染内容） */
@Composable
private fun UnitSuffix(unit: String) {
    if (unit.isNotBlank()) {
        Text(
            text = unit,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}