package com.mudlog.ui.list

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mudlog.AppContainer
import com.mudlog.data.io.PrintHelper
import com.mudlog.ui.common.ShowToast
import com.mudlog.ui.common.toDateText

/**
 * 列表页：TopAppBar（设置 / 更多菜单：导入、导出、打印全部）+ 记录卡片列表 + 新增 FAB。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    container: AppContainer,
    onOpenDetail: (Long) -> Unit,
    onAdd: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPrinter: () -> Unit
) {
    val viewModel: ListViewModel = viewModel(factory = ListViewModel.factory(container))
    val state by viewModel.uiState.collectAsState()
    val message by viewModel.message.collectAsState()
    val printFile by viewModel.printFile.collectAsState()
    val shareFile by viewModel.shareFile.collectAsState()

    val context = LocalContext.current
    val printHelper = remember { PrintHelper(context) }

    ShowToast(message = message, onShown = viewModel::clearMessage)

    // 拿到 PDF 后调起系统打印
    LaunchedEffect(printFile) {
        val file = printFile
        if (file != null) {
            printHelper.printPdf(file, "钻井液试验记录")
            viewModel.consumePrintFile()
        }
    }

    // 拿到备份文件后调起系统分享（微信/文件/邮件）
    LaunchedEffect(shareFile) {
        val file = shareFile
        if (file != null) {
            try {
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context,
                    context.packageName + ".fileprovider",
                    file
                )
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    putExtra(android.content.Intent.EXTRA_SUBJECT, "试验记录本备份")
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = android.content.Intent.createChooser(send, "分享备份文件")
                chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
            } catch (e: Exception) {
                // 分享失败时退回普通提示
            }
            viewModel.consumeShareFile()
        }
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<RecordRow?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) viewModel.exportTo(uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importFrom(uri)
    }

    val restoreJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.restoreFromUri(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("试验记录本") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "字段设置")
                    }
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("导入 CSV") },
                            onClick = {
                                menuExpanded = false
                                importLauncher.launch(
                                    arrayOf(
                                        "text/csv",
                                        "text/comma-separated-values",
                                        "text/plain",
                                        "application/vnd.ms-excel",
                                        "*/*"
                                    )
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("导出 CSV") },
                            onClick = {
                                menuExpanded = false
                                exportLauncher.launch(
                                    "钻井液试验记录_${System.currentTimeMillis().toDateText()}.csv"
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("打印全部记录") },
                            onClick = {
                                menuExpanded = false
                                viewModel.printAll()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("蓝牙小票打印") },
                            onClick = {
                                menuExpanded = false
                                onOpenPrinter()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("立即备份到手机") },
                            onClick = {
                                menuExpanded = false
                                viewModel.backupNow()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("从备份恢复") },
                            onClick = {
                                menuExpanded = false
                                restoreJsonLauncher.launch(arrayOf("application/json", "*/*"))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("分享备份文件（微信/文件）") },
                            onClick = {
                                menuExpanded = false
                                viewModel.shareBackup()
                            }
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "新增记录")
            }
        }
    ) { padding ->
        if (!state.loading && state.rows.isEmpty()) {
            EmptyHint(modifier = Modifier.fillMaxSize().padding(padding))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items = state.rows, key = { it.id }) { row ->
                    RecordCard(
                        row = row,
                        onClick = { onOpenDetail(row.id) },
                        onDelete = { pendingDelete = row }
                    )
                }
            }
        }
    }

    val deleteTarget = pendingDelete
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除记录") },
            text = { Text("确定删除「${deleteTarget.name}」吗？删除后不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(deleteTarget.id)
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

/** 单条记录卡片：日期 + 名称 + 动塑比 */
@Composable
private fun RecordCard(
    row: RecordRow,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = row.dateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (row.ratioText.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "动塑比 = ${row.ratioText}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "删除",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/** 空态提示 */
@Composable
private fun EmptyHint(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("暂无记录", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "点右下角 + 新增第一条试验记录",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}