package com.mudlog.data.print

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.min

/** 扫描到的蓝牙打印机 */
data class PrinterDevice(
    val name: String,
    val address: String
)

/** 蓝牙运行时权限：Android 12+ 用 SCAN/CONNECT，以下用定位权限 */
object BlePermissions {

    fun required(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun granted(context: Context): Boolean = required().all { permission ->
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}

/**
 * BLE 热敏打印机通道（MPT-II 类，ESC/POS + GBK）。
 *
 * 不知道具体 service/characteristic UUID，所以连接后遍历服务，
 * 取第一个可写特征（WRITE 或 WRITE_NO_RESPONSE）作为发送通道。
 *
 * 写入按 MTU 分块（每块最多 180 字节）串行排队发送：
 * - WRITE_NO_RESPONSE 不会回调，用固定节流（每块 30ms）推进，避免打印机缓冲区溢出；
 * - WRITE（有响应）等 onCharacteristicWrite 回调，另加超时兜底防止卡死。
 *
 * 所有需要蓝牙权限的方法都标了 @SuppressLint("MissingPermission")，
 * 调用方必须先通过 [BlePermissions.granted] 检查权限。
 */
class ThermalPrinter(context: Context) {

    /** 系统服务一律用 Application Context，避免持有 Activity */
    private val appContext: Context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var writeType: Int = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

    private val queue = ConcurrentLinkedQueue<ByteArray>()

    /** 写入被拒时需要重发的那一块（ConcurrentLinkedQueue 没有 addFirst） */
    private var retryChunk: ByteArray? = null

    private var sending = false

    /** 单块写入被拒的重试次数（防止 GATT 一直忙时死循环刷日志） */
    private var retryCount = 0

    /** 单包可写字节数（MTU - 3），默认 20；协商 MTU 后最多 180（MTU 回调在 Binder 线程，故加 @Volatile） */
    @Volatile
    private var payloadSize: Int = DEFAULT_PAYLOAD

    /** 每次真正发起 write 时分配的令牌，防止超时回调把下一块的发送状态误清 */
    private var tokenSeq = 0
    private var pendingToken = 0

    /** disconnect 后置真，阻止残留的排空循环继续写 */
    private var stopped = false

    fun isReady(): Boolean = writeChar != null && gatt != null

    // ---------------- 扫描 ----------------

    /**
     * 开始 BLE 扫描（无过滤，扫到的都回调；结果由调用方按 address 去重）。
     * @return 停止扫描的 lambda
     */
    @SuppressLint("MissingPermission")
    fun scan(
        context: Context,
        onResult: (PrinterDevice) -> Unit,
        onError: (String) -> Unit
    ): () -> Unit {
        if (!BlePermissions.granted(context)) {
            onError("缺少蓝牙权限，无法扫描")
            return {}
        }

        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null) {
            onError("本机不支持蓝牙")
            return {}
        }
        if (!adapter.isEnabled) {
            onError("蓝牙未开启，请先打开蓝牙")
            return {}
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            onError("无法获取 BLE 扫描器")
            return {}
        }

        val seen = HashSet<String>()
        val callback = object : ScanCallback() {
            @SuppressLint("MissingPermission")
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val device = result?.device ?: return
                val address = device.address ?: return
                if (!seen.add(address)) return

                val name = runCatching { device.name }.getOrNull()
                    ?: result.scanRecord?.deviceName
                    ?: "未知设备"
                onResult(PrinterDevice(name = name, address = address))
            }

            override fun onScanFailed(errorCode: Int) {
                onError("扫描失败（错误码 $errorCode）")
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner.startScan(null, settings, callback)
        } catch (e: SecurityException) {
            Log.w(TAG, "启动扫描缺少权限", e)
            onError("缺少蓝牙扫描权限")
            return {}
        } catch (e: Exception) {
            Log.w(TAG, "启动扫描失败", e)
            onError("启动扫描失败：${e.message}")
            return {}
        }

        return {
            runCatching { scanner.stopScan(callback) }
                .onFailure { Log.w(TAG, "停止扫描失败", it) }
            Unit
        }
    }

    // ---------------- 连接 ----------------

    /**
     * 连接指定地址的打印机：
     * connectGatt → 连接成功 → discoverServices → 取第一个可写特征 → onReady。
     */
    @SuppressLint("MissingPermission")
    fun connect(
        context: Context,
        address: String,
        onStatus: (String) -> Unit,
        onReady: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (!BlePermissions.granted(context)) {
            onError("缺少蓝牙权限，无法连接")
            return
        }

        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null) {
            onError("本机不支持蓝牙")
            return
        }
        if (!adapter.isEnabled) {
            onError("蓝牙未开启，请先打开蓝牙")
            return
        }

        // 先清掉旧连接，避免同时存在两个 GATT 通道
        disconnect()
        stopped = false
        payloadSize = DEFAULT_PAYLOAD

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "蓝牙地址无效：$address", e)
            onError("蓝牙地址无效：$address")
            return
        }

        onStatus("正在连接…")

        val callback = object : BluetoothGattCallback() {

            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    onStatus("已连接，正在发现服务…")
                    // 发现服务偶发返回 false（GATT 忙），补一次重试
                    main.post {
                        val started = runCatching { g.discoverServices() }.getOrDefault(false)
                        if (!started) {
                            main.postDelayed({
                                runCatching { g.discoverServices() }
                                    .onFailure { Log.w(TAG, "discoverServices 重试失败", it) }
                            }, DISCOVER_RETRY_MS)
                        }
                    }
                    return
                }

                if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    // 只有仍是当前活跃 GATT 才对外报状态，避免旧连接的回调覆盖新连接提示
                    val active = gatt === g
                    runCatching { g.close() }
                        .onFailure { Log.w(TAG, "关闭 GATT 失败", it) }
                    if (!active) return

                    gatt = null
                    writeChar = null
                    queue.clear()
                    retryChunk = null
                    sending = false
                    pendingToken = 0
                    onStatus("已断开")
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        onError("连接已断开（错误码 $status）")
                    }
                    return
                }

                if (status != BluetoothGatt.GATT_SUCCESS) {
                    onStatus("连接失败")
                    onError("连接失败（错误码 $status）")
                    runCatching { g.close() }
                        .onFailure { Log.w(TAG, "关闭 GATT 失败", it) }
                    if (gatt === g) gatt = null
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                // 旧连接（已被新连接替换）的回调直接忽略
                if (gatt !== g) return

                if (status != BluetoothGatt.GATT_SUCCESS) {
                    Log.w(TAG, "发现服务失败，status=$status")
                    onError("发现服务失败（错误码 $status）")
                    return
                }

                val target = findWritable(g)
                if (target == null) {
                    onError("该设备没有可写特征，无法打印")
                    return
                }

                writeChar = target
                writeType = if (hasProperty(target, BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) {
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                } else {
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                }
                Log.i(TAG, "可写特征：${target.uuid} 写类型=$writeType")

                onStatus("已就绪，可以打印")
                // 尝试把 MTU 抬到 512（不支持时保持默认 23，分块自动降到 20 字节）
                runCatching { g.requestMtu(REQUEST_MTU) }
                    .onFailure { Log.w(TAG, "requestMtu 失败", it) }
                onReady()
            }

            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS && mtu > 23) {
                    // 实际可写载荷 = MTU - 3；压在 180 以内，给打印机固件留足缓冲时间
                    payloadSize = (mtu - 3).coerceIn(MIN_PAYLOAD, MAX_PAYLOAD)
                }
            }

            override fun onCharacteristicWrite(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                // WRITE_NO_RESPONSE 由节流定时器推进，这里不处理
                if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) return
                if (gatt !== g) return

                if (status != BluetoothGatt.GATT_SUCCESS) {
                    Log.w(TAG, "写入特征失败，status=$status")
                }
                main.post {
                    pendingToken = 0
                    sending = false
                    drain()
                }
            }
        }

        gatt = try {
            device.connectGatt(appContext, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            Log.w(TAG, "connectGatt 缺少权限", e)
            onError("缺少蓝牙权限，无法连接")
            null
        } catch (e: Exception) {
            Log.w(TAG, "connectGatt 失败", e)
            onError("连接失败：${e.message}")
            null
        }
    }

    // ---------------- 写入 ----------------

    /** 发送一整段 ESC/POS 数据（内部自动分块、串行排队） */
    fun write(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        if (gatt == null || writeChar == null) {
            Log.w(TAG, "尚未连接打印机，丢弃 ${bytes.size} 字节")
            return
        }

        stopped = false
        val chunkSize = payloadSize.coerceIn(MIN_PAYLOAD, MAX_PAYLOAD)
        var offset = 0
        while (offset < bytes.size) {
            val end = min(offset + chunkSize, bytes.size)
            queue.add(bytes.copyOfRange(offset, end))
            offset = end
        }
        main.post { drain() }
    }

    /** 断开并释放 GATT */
    @SuppressLint("MissingPermission")
    fun disconnect() {
        stopped = true
        queue.clear()
        retryChunk = null
        sending = false
        pendingToken = 0
        writeChar = null

        val g = gatt ?: return
        gatt = null
        runCatching { g.disconnect() }
            .onFailure { Log.w(TAG, "断开连接失败", it) }
        runCatching { g.close() }
            .onFailure { Log.w(TAG, "关闭 GATT 失败", it) }
    }

    // ---------------- 内部实现 ----------------

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun drain() {
        if (sending || stopped) return

        val chunk = retryChunk ?: queue.poll()
        retryChunk = null
        if (chunk == null) return

        val g = gatt
        val c = writeChar
        if (g == null || c == null) {
            queue.clear()
            return
        }

        sending = true
        // API 33 起推荐 writeCharacteristic(char, value, writeType)，
        // 这里用旧写法以同时兼容 minSdk 24 ~ 34（底层行为一致）。
        c.writeType = writeType
        c.value = chunk

        val ok = try {
            g.writeCharacteristic(c)
        } catch (e: SecurityException) {
            Log.w(TAG, "写入被拒绝：缺少蓝牙权限", e)
            false
        } catch (e: Exception) {
            Log.w(TAG, "写入异常", e)
            false
        }

        if (!ok) {
            // GATT 忙 / 操作被拒：把这一块放回队首，短暂等待后重发（最多 5 次）
            sending = false
            if (retryCount >= MAX_RETRY) {
                Log.w(TAG, "写入连续失败 ${MAX_RETRY} 次，跳过本块")
                retryChunk = null
                retryCount = 0
            } else {
                retryCount++
                retryChunk = chunk
            }
            main.postDelayed({ drain() }, RETRY_DELAY_MS)
            return
        }
        retryCount = 0

        val token = ++tokenSeq
        pendingToken = token
        val delay = if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) {
            CHUNK_DELAY_MS
        } else {
            WRITE_TIMEOUT_MS
        }
        main.postDelayed({
            if (pendingToken == token) {
                pendingToken = 0
                sending = false
                drain()
            }
        }, delay)
    }

    @SuppressLint("MissingPermission")
    private fun findWritable(g: BluetoothGatt): BluetoothGattCharacteristic? {
        for (service in g.services.orEmpty()) {
            for (characteristic in service.characteristics.orEmpty()) {
                val props = characteristic.properties
                val writable = (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                    (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                if (writable) return characteristic
            }
        }
        return null
    }

    private fun hasProperty(characteristic: BluetoothGattCharacteristic, property: Int): Boolean =
        (characteristic.properties and property) != 0

    private companion object {
        const val TAG = "ThermalPrinter"

        const val MIN_PAYLOAD = 20
        const val MAX_PAYLOAD = 180
        const val DEFAULT_PAYLOAD = MIN_PAYLOAD
        const val REQUEST_MTU = 512

        /** WRITE_NO_RESPONSE 每块之间的节流间隔 */
        const val CHUNK_DELAY_MS = 30L
        /** WRITE（有响应）等不到回调时的兜底超时 */
        const val WRITE_TIMEOUT_MS = 800L
        /** write 被拒后的重试间隔 */
        const val RETRY_DELAY_MS = 60L

        /** discoverServices 返回 false 时的重试延迟 */
        const val DISCOVER_RETRY_MS = 400L

        /** 单块写入的最大重试次数 */
        const val MAX_RETRY = 5
    }
}
