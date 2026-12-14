package com.mudlog.ui.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mudlog.AppContainer
import com.mudlog.data.io.PrintHelper
import com.mudlog.ui.common.ShowToast
import com.mudlog.data.calc.Specs
import com.mudlog.ui.common.joinWithUnit

/**
 * 详情页：只读展示日期、名称、各可见字段（含 CALC 计算值），
 * 底部提供 编辑 / 打印 / 分享 PDF / 删除。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    container: AppContainer,
    recordId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onPrintThermal: () -> Unit
) {
    val viewModel: DetailViewModel = viewModel(
        factory = DetailViewModel.factory(container, recordId)
    )
    val state by viewModel.state.collectAsState()
    val printFile by viewModel.printFile.collectAsState()
    val shareFile by viewModel.shareFile.collectAsState()

    val context = LocalContext.current
    val printHelper = remember { PrintHelper(context) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    ShowToast(message = state.message, onShown = viewModel::clearMessage)

    // 从编辑页返回时刷新
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.reload()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    LaunchedEffect(printFile) {
        val file = printFile
        if (file != null) {
            printHelper.printPdf(file, state.name.ifBlank { "钻井液试验记录" })
            viewModel.consumePrintFile()
        }
    }

    LaunchedEffect(shareFile) {
        val file = shareFile
        if (file != null) {
            printHelper.sharePdf(file, state.name.ifBlank { "钻井液试验记录" })
            viewModel.consumeShareFile()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.name.ifBlank { "记录详情" },
                        maxLines = 1
                    )
                },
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
        } else if (!state.found) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("记录不存在或已被删除")
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        InfoRow(label = "试验日期", value = state.dateText)
                        InfoRow(label = "名称", value = state.name, emphasize = true)
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        state.items.forEach { item ->
                            InfoRow(
                                label = if (item.isCalc) "${item.label}（自动计算）" else item.label,
                                value = joinWithUnit(item.value, item.unit),
                                emphasize = item.isCalc
                            )
                            if (state.specEnabled) {
                                val spec = Specs.evaluate(item.key, item.value.toDoubleOrNull())
                                if (spec != null) {
                                    Text(
                                        text = spec.first,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (spec.second) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.error,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(end = 4.dp, top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onEdit,
                        modifier = Modifier.weight(1f)
                    ) { Text("编辑") }
                    OutlinedButton(
                        onClick = viewModel::printRecord,
                        modifier = Modifier.weight(1f)
                    ) { Text("打印") }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = viewModel::shareRecord,
                        modifier = Modifier.weight(1f)
                    ) { Text("分享 PDF") }
                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.weight(1f)
                    ) { Text("删除") }
                }

                Spacer(Modifier.height(8.dp))

                OutlinedButton(
                    onClick = onPrintThermal,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("小票打印（蓝牙热敏机）") }

                Spacer(Modifier.height(8.dp))

                OutlinedButton(
                    onClick = {
                        val text = buildString {
                            appendLine("试验记录本")
                            appendLine("记录：${state.name}")
                            appendLine("日期：${state.dateText}")
                            state.items.forEach { item ->
                                appendLine("${item.label}：${joinWithUnit(item.value, item.unit)}")
                            }
                        }
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText("试验记录", text))
                        Toast.makeText(context, "已复制，可直接粘贴发送", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("一键复制") }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除记录") },
            text = { Text("确定删除「${state.name}」吗？删除后不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    viewModel.delete()
                }) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("取消") }
            }
        )
    }
}

/** 详情页一行：左标签 右值 */
@Composable
private fun InfoRow(
    label: String,
    value: String,
    emphasize: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value.ifBlank { "-" },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.2f)
        )
    }
}