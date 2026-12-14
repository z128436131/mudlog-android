package com.mudlog.ui.printer

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mudlog.AppContainer
import com.mudlog.data.print.BlePermissions
import com.mudlog.data.print.PrinterDevice
import com.mudlog.ui.common.ShowToast

/**
 * 蓝牙小票打印页：扫描 BLE 打印机 → 连接 → 测试打印 / 打印小票。
 *
 * 权限模型：
 * - Android 12+（SDK 31）：BLUETOOTH_SCAN + BLUETOOTH_CONNECT
 * - Android 11 及以下：ACCESS_FINE_LOCATION（BLE 扫描系统要求）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrinterScreen(
    container: AppContainer,
    singleRecordId: Long = -1L,
    onBack: () -> Unit
) {
    val viewModel: PrinterViewModel = viewModel(
        factory = PrinterViewModel.factory(container, singleRecordId)
    )
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    ShowToast(message = state.message, onShown = viewModel::clearMessage)

    // 权限申请结果：全部授予后继续扫描
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val allGranted = BlePermissions.granted(context) ||
            (grants.isNotEmpty() && grants.values.all { it })
        if (allGranted) {
            viewModel.startScan()
        } else {
            viewModel.showMessage("未授予蓝牙权限，无法扫描打印机")
        }
    }

    // 系统弹窗请求打开蓝牙，回到前台后直接开始扫描
    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.startScan()
    }

    val onScanClick: () -> Unit = {
        when {
            !BlePermissions.granted(context) ->
                permissionLauncher.launch(BlePermissions.required())

            !isBluetoothEnabled(context) ->
                enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))

            else -> viewModel.startScan()
        }
    }

    // 离开页面时停掉扫描（保持连接，便于返回后继续打印）
    DisposableEffect(Unit) {
        onDispose { viewModel.stopScan() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("蓝牙小票打印") },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.stopScan()
                        onBack()
                    }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            StatusCard(
                statusText = state.statusText,
                connected = state.connected,
                singleRecord = singleRecordId > 0L
            )

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { if (state.scanning) viewModel.stopScan() else onScanClick() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (state.scanning) "停止扫描" else "扫描打印机")
                }
                OutlinedButton(
                    onClick = viewModel::disconnect,
                    enabled = state.connected,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("断开")
                }
            }

            if (state.scanning) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = if (state.devices.isEmpty()) "附近设备" else "附近设备（${state.devices.size}）",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(6.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (state.devices.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (state.scanning) "正在搜索附近蓝牙打印机…" else "未发现设备，点上方按钮开始扫描",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(items = state.devices, key = { it.address }) { device ->
                            DeviceCard(
                                device = device,
                                onClick = { viewModel.connect(device.address) }
                            )
                        }
                    }
                }
            }

            Text(
                text = "提示：连接成功后点「打印小票」。58mm 热敏纸、ESC/POS 指令、GBK 中文编码。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = viewModel::testPrint,
                    enabled = state.connected && !state.busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("测试打印")
                }
                Button(
                    onClick = viewModel::printRecords,
                    enabled = state.connected && !state.busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (state.busy) "打印中…" else "打印小票")
                }
            }
        }
    }
}

/** 顶部连接状态卡 */
@Composable
private fun StatusCard(
    statusText: String,
    connected: Boolean,
    singleRecord: Boolean
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(
                        color = if (connected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    )
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = statusText, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = if (singleRecord) "打印范围：当前记录" else "打印范围：全部记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** 扫描结果条目：名称 + 地址，点击连接 */
@Composable
private fun DeviceCard(
    device: PrinterDevice,
    onClick: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = device.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = device.address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 只读检查：蓝牙是否已打开（调用前已确认权限，忽略静态检查告警） */
@SuppressLint("MissingPermission")
private fun isBluetoothEnabled(context: Context): Boolean {
    val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    return manager?.adapter?.isEnabled == true
}
