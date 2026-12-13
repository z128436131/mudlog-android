package com.mudlog.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mudlog.AppContainer
import com.mudlog.data.model.FieldDef
import com.mudlog.data.model.FieldType
import com.mudlog.ui.common.ShowToast

/**
 * 字段管理页：列出全部字段（内置 + 自定义），
 * 支持上/下移动、显隐开关、新增自定义字段、删除自定义字段。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<FieldDef?>(null) }

    ShowToast(message = message, onShown = viewModel::clearMessage)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("字段管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("新增字段")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "规范比对（合格 / 偏高 / 偏低）",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "关闭后只显示数值",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.specEnabled,
                        onCheckedChange = { viewModel.setSpecEnabled(it) }
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }

            item {
                Text(
                    text = "不需要记录的字段可以关闭「显示」或移到末尾；顺序即录入页与导出列的顺序。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                )
            }

            itemsIndexed(
                items = state.fields,
                key = { _, field -> field.key }
            ) { index, field ->
                FieldRow(
                    field = field,
                    canMoveUp = index > 0,
                    canMoveDown = index < state.fields.lastIndex,
                    onMoveUp = { viewModel.moveUp(field.key) },
                    onMoveDown = { viewModel.moveDown(field.key) },
                    onToggleVisible = { viewModel.toggleVisible(field.key) },
                    onDelete = { pendingDelete = field }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }

    if (showAddDialog) {
        AddFieldDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { label, type, unit ->
                viewModel.addField(label, type, unit)
                showAddDialog = false
            }
        )
    }

    val deleteTarget = pendingDelete
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除字段") },
            text = { Text("确定删除自定义字段「${deleteTarget.label}」吗？已录入的历史数据中该字段的值将不再显示。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteField(deleteTarget.key)
                    pendingDelete = null
                }) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            }
        )
    }
}

/** 字段行 */
@Composable
private fun FieldRow(
    field: FieldDef,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleVisible: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = field.label, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitleOf(field),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        IconButton(onClick = onMoveUp, enabled = canMoveUp) {
            Icon(
                Icons.Filled.KeyboardArrowUp,
                contentDescription = "上移",
                tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.surfaceVariant
            )
        }
        IconButton(onClick = onMoveDown, enabled = canMoveDown) {
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = "下移",
                tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.surfaceVariant
            )
        }
        Switch(checked = field.visible, onCheckedChange = { onToggleVisible() })
        if (field.isBuiltin) {
            Spacer(Modifier.width(48.dp))
        } else {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "删除字段",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun subtitleOf(field: FieldDef): String {
    val typeText = when (field.type) {
        FieldType.NUMBER -> "数字"
        FieldType.TEXT -> "文本"
        FieldType.CALC -> "自动计算"
    }
    val parts = ArrayList<String>()
    parts.add(typeText)
    if (field.unit.isNotBlank()) parts.add(field.unit)
    parts.add(if (field.isBuiltin) "内置" else "自定义")
    if (!field.visible) parts.add("已隐藏")
    return parts.joinToString(" · ")
}

/** 新增自定义字段弹窗 */
@Composable
private fun AddFieldDialog(
    onDismiss: () -> Unit,
    onConfirm: (label: String, type: FieldType, unit: String) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(FieldType.NUMBER) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增自定义字段") },
        text = {
            Column {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("字段名称") },
                    placeholder = { Text("例如：含砂量") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "字段类型",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TypeButton(
                        text = "数字",
                        selected = type == FieldType.NUMBER,
                        onClick = { type = FieldType.NUMBER }
                    )
                    TypeButton(
                        text = "文本",
                        selected = type == FieldType.TEXT,
                        onClick = { type = FieldType.TEXT }
                    )
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("单位（可选）") },
                    placeholder = { Text("例如：% 或 mL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(label.trim(), type, unit.trim()) },
                enabled = label.isNotBlank()
            ) {
                Text("添加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 类型选择按钮（选中态用主色容器） */
@Composable
private fun TypeButton(text: String, selected: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        colors = if (selected) {
            ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        } else {
            ButtonDefaults.outlinedButtonColors()
        }
    ) {
        Text(text)
    }
}