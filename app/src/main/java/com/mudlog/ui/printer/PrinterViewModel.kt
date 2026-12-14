package com.mudlog.ui.printer

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mudlog.AppContainer
import com.mudlog.data.calc.fieldDisplayValue
import com.mudlog.data.print.BlePermissions
import com.mudlog.data.print.EscPos
import com.mudlog.data.print.PrinterDevice
import com.mudlog.data.print.ThermalPrinter
import com.mudlog.data.repo.FieldConfigRepository
import com.mudlog.data.repo.RecordRepository
import com.mudlog.ui.common.toDateText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 蓝牙打印页状态 */
data class PrinterUiState(
    val scanning: Boolean = false,
    val devices: List<PrinterDevice> = emptyList(),
    val statusText: String = "未连接",
    val connected: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null
)

/**
 * 蓝牙小票打印 ViewModel：
 * - 扫描 / 连接 / 断开的设备管理
 * - 组装小票数据（单条或全部记录，按可见字段顺序，CALC 值实时计算）
 * - 发送到 BLE 打印机
 *
 * @param singleRecordId 大于 0 时只打印该条记录，-1 表示打印全部
 */
class PrinterViewModel(
    private val recordRepo: RecordRepository,
    private val fieldRepo: FieldConfigRepository,
    private val appContext: Context,
    private val singleRecordId: Long
) : ViewModel() {

    private val _state = MutableStateFlow(PrinterUiState())
    val state: StateFlow<PrinterUiState> = _state.asStateFlow()

    private val printer = ThermalPrinter(appContext)

    /** 当前扫描的停止句柄（null 表示没在扫描） */
    private var stopScanHandle: (() -> Unit)? = null

    init {
        // 权限已授予就自动开始扫描，少点一次按钮
        if (BlePermissions.granted(appContext)) {
            startScan()
        }
    }

    // ---------------- 扫描 ----------------

    fun startScan() {
        stopScanInternal()
        _state.value = _state.value.copy(scanning = true, devices = emptyList(), message = null)

        stopScanHandle = printer.scan(
            context = appContext,
            onResult = { device ->
                val current = _state.value
                if (current.devices.none { it.address == device.address }) {
                    _state.value = current.copy(devices = current.devices + device)
                }
            },
            onError = { reason ->
                stopScanInternal()
                _state.value = _state.value.copy(scanning = false, message = reason)
            }
        )
    }

    fun stopScan() {
        stopScanInternal()
        if (_state.value.scanning) {
            _state.value = _state.value.copy(scanning = false)
        }
    }

    private fun stopScanInternal() {
        stopScanHandle?.invoke()
        stopScanHandle = null
    }

    // ---------------- 连接 ----------------

    fun connect(address: String) {
        stopScanInternal()
        _state.value = _state.value.copy(
            scanning = false,
            connected = false,
            statusText = "正在连接…",
            message = null
        )

        printer.connect(
            context = appContext,
            address = address,
            onStatus = { text ->
                // 打印机的连接回调只有文本，这里按文案同步"已连接"标记：
                // "已断开"/"连接失败" 都属于链路中断，按钮需要变灰。
                val broken = text == "已断开" || text.startsWith("连接失败")
                val current = _state.value
                _state.value = current.copy(
                    statusText = text,
                    connected = if (broken) false else current.connected
                )
            },
            onReady = {
                _state.value = _state.value.copy(connected = true, statusText = "已就绪，可以打印")
            },
            onError = { reason ->
                _state.value = _state.value.copy(connected = false, message = reason)
            }
        )
    }

    fun disconnect() {
        printer.disconnect()
        _state.value = _state.value.copy(connected = false, statusText = "未连接")
    }

    // ---------------- 打印 ----------------

    /** 测试小票：验证链路与中文编码 */
    fun testPrint() {
        if (!printer.isReady()) {
            _state.value = _state.value.copy(message = "请先连接打印机")
            return
        }
        printer.write(EscPos.buildTestPage("钻井液试验记录"))
        _state.value = _state.value.copy(message = "测试小票已发送")
    }

    /** 打印小票：单条记录或全部记录 */
    fun printRecords() {
        if (!printer.isReady()) {
            _state.value = _state.value.copy(message = "请先连接打印机")
            return
        }
        if (_state.value.busy) return

        _state.value = _state.value.copy(busy = true, message = null)
        viewModelScope.launch {
            try {
                val visibleFields = fieldRepo.config.first()
                    .filter { it.visible }
                    .sortedBy { it.order }

                val entities = if (singleRecordId > 0L) {
                    listOfNotNull(recordRepo.get(singleRecordId))
                } else {
                    recordRepo.all()
                }

                if (entities.isEmpty()) {
                    _state.value = _state.value.copy(busy = false, message = "没有可打印的记录")
                    return@launch
                }

                val names = entities.map { it.name.ifBlank { "未命名记录" } }
                val dates = entities.map { it.testDate.toDateText() }
                val lines = entities.map { entity ->
                    val values = recordRepo.valuesOf(entity)
                    visibleFields.map { field ->
                        val raw = fieldDisplayValue(field, values)
                        val shown = when {
                            raw.isBlank() -> "-"
                            field.unit.isBlank() -> raw
                            else -> "$raw ${field.unit}"
                        }
                        field.label to shown
                    }
                }

                printer.write(EscPos.buildReceipts(names, dates, lines, "试验记录本"))
                _state.value = _state.value.copy(
                    busy = false,
                    message = "已发送 ${entities.size} 条记录到打印机"
                )
            } catch (e: Exception) {
                Log.e("PrinterViewModel", "组装/发送小票失败", e)
                _state.value = _state.value.copy(busy = false, message = "打印失败：${e.message}")
            }
        }
    }

    // ---------------- 提示 ----------------

    fun showMessage(text: String) {
        _state.value = _state.value.copy(message = text)
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    override fun onCleared() {
        stopScanInternal()
        printer.disconnect()
        super.onCleared()
    }

    companion object {
        fun factory(container: AppContainer, singleRecordId: Long): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    PrinterViewModel(
                        recordRepo = container.recordRepo,
                        fieldRepo = container.fieldRepo,
                        appContext = container.appContext,
                        singleRecordId = singleRecordId
                    )
                }
            }
    }
}
