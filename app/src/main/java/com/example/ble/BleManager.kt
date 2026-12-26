package com.example.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.SavedCharacteristicSelection
import com.example.protocol.ProtocolPayloadEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

data class BleManagerState(
    val isBluetoothEnabled: Boolean = true,
    val hasPermissions: Boolean = false,
    val isScanning: Boolean = false,
    val scannedDevices: List<ScannedBleDevice> = emptyList(),
    val connectionStatus: BleConnectionStatus = BleConnectionStatus.DISCONNECTED,
    val connectedDeviceName: String? = null,
    val connectedDeviceMac: String? = null,
    val isVirtualDevice: Boolean = false,
    val isStandardCarV1Recognized: Boolean = false,
    val hasReceivedLineFollowCap: Boolean = false,
    val lastLineFollowCapReceivedAtMs: Long = 0L,
    val availableCharacteristics: List<BleCharacteristicInfo> = emptyList(),
    val activeWriteCharacteristic: BleCharacteristicInfo? = null,
    val needsCharacteristicConfirmation: Boolean = false,
    val statusBannerMessage: String? = null,
    val isBannerError: Boolean = false,
    val latestTelemetry: CarTelemetry? = null,
    val latestLineFollowTelemetry: LineFollowTelemetry? = null,
    val smoothedBatteryVolts: Float? = null,
    val latestRawTelemetryLine: String? = null,
    val latestAckLine: String? = null,
    val latestAckReceivedAtMs: Long = 0L,
    val packetLogs: List<BlePacketLog> = emptyList(),
    val isRecordLoggingPaused: Boolean = false
)

private data class WriteRequest(
    val serviceUuid: UUID,
    val charUuid: UUID,
    val payload: ByteArray,
    val retryCount: Int = 0
)

@SuppressLint("MissingPermission")
class BleManager(
    private val context: Context,
    private val onStandardCarRecognized: (mac: String) -> Unit,
    private val onRawRxChunk: (bytes: ByteArray, isSimulated: Boolean) -> Unit = { _, _ -> }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val bluetoothManager: BluetoothManager? =
        runCatching { context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager }.getOrNull()
    private val bluetoothAdapter: BluetoothAdapter?
        get() = runCatching { bluetoothManager?.adapter }.getOrNull()

    private val _state = MutableStateFlow(BleManagerState())
    val state: StateFlow<BleManagerState> = _state.asStateFlow()

    private val _ackFlow = MutableSharedFlow<ManagementAck>(extraBufferCapacity = 32)
    val ackFlow: SharedFlow<ManagementAck> = _ackFlow.asSharedFlow()

    val virtualCarSimulator = VirtualCarSimulator(
        onEmitBytesToApp = { simBytes ->
            receiveSimulatedBytesFromVirtualCar(simBytes)
        }
    )

    private var bluetoothGatt: BluetoothGatt? = null
    private var scanJob: Job? = null
    private var isScannerActive = false

    private val lineAccumulator = BleLineAccumulator()
    private val packetIdGenerator = AtomicLong(1L)
    private val recentBatteryMvSamples = ArrayDeque<Int>(5)

    // GATT 通知订阅队列（连接后对所有支持通知的特征依次写 CCCD）
    private val cccdSubscribeQueue = ArrayDeque<BluetoothGattCharacteristic>()
    private var isSubscribingCccd = false

    // BLE 写入发送队列（独立高优先级队列用于巡线续期/控制帧，普通队列用于一般数据；串行处理并支持 GATT 133 自动重试一次）
    private val highPriorityWriteChannel = Channel<WriteRequest>(capacity = 32)
    private val writeChannel = Channel<WriteRequest>(capacity = 64)
    private var writeCompletionSignal = Channel<Int>(capacity = 1)
    private var connectRetryCount = 0
    private var pendingSavedCharForConnect: SavedCharacteristicSelection? = null

    init {
        refreshPermissionAndAdapterState()
        startWriteQueueProcessor()
    }

    fun hasRequiredBlePermissions(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                    PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            }
        } catch (_: Exception) {
            false
        }
    }

    fun refreshPermissionAndAdapterState() {
        val hasPerm = hasRequiredBlePermissions()
        val btEnabled = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)
        _state.update {
            it.copy(
                hasPermissions = hasPerm,
                isBluetoothEnabled = btEnabled
            )
        }
    }

    fun clearBannerMessage() {
        _state.update { it.copy(statusBannerMessage = null, isBannerError = false) }
    }

    fun postBannerMessage(msg: String, isError: Boolean = false) {
        _state.update { it.copy(statusBannerMessage = msg, isBannerError = isError) }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            val r = result ?: return
            val device = r.device ?: return
            val mac = runCatching { device.address }.getOrNull() ?: return
            val name = runCatching {
                device.name?.takeIf { it.isNotBlank() }
                    ?: r.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
            }.getOrNull()
            val rssi = r.rssi

            _state.update { current ->
                val map = current.scannedDevices.associateBy { it.mac }.toMutableMap()
                val existing = map[mac]
                map[mac] = ScannedBleDevice(
                    name = name ?: existing?.name,
                    mac = mac,
                    rssi = rssi,
                    lastSeenMs = System.currentTimeMillis()
                )
                // 按信号强度从强到弱排序
                val sorted = map.values.sortedByDescending { it.rssi }
                current.copy(scannedDevices = sorted)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            isScannerActive = false
            _state.update {
                it.copy(
                    isScanning = false,
                    statusBannerMessage = "蓝牙扫描失败（错误码：$errorCode），请检查蓝牙开关或稍后重试",
                    isBannerError = true
                )
            }
        }
    }

    fun startScan() {
        refreshPermissionAndAdapterState()
        if (!hasRequiredBlePermissions()) {
            _state.update {
                it.copy(
                    statusBannerMessage = "缺少蓝牙扫描权限，请先授权后再扫描小车",
                    isBannerError = true
                )
            }
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _state.update {
                it.copy(
                    isBluetoothEnabled = false,
                    statusBannerMessage = "蓝牙当前处于关闭状态，请先开启手机蓝牙",
                    isBannerError = true
                )
            }
            return
        }

        stopScan()
        try {
            val scanner = adapter.bluetoothLeScanner ?: return
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, scanCallback)
            isScannerActive = true
            _state.update { it.copy(isScanning = true, statusBannerMessage = null) }

            scanJob = scope.launch {
                delay(12_000L)
                stopScan()
            }
        } catch (e: Exception) {
            isScannerActive = false
            _state.update {
                it.copy(
                    isScanning = false,
                    statusBannerMessage = "启动扫描失败：${e.message ?: "未知异常"}",
                    isBannerError = true
                )
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        if (isScannerActive) {
            runCatching {
                if (hasRequiredBlePermissions()) {
                    bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
                }
            }
            isScannerActive = false
        }
        _state.update { it.copy(isScanning = false) }
    }

    fun connect(mac: String, savedChar: SavedCharacteristicSelection?, isRetry: Boolean = false) {
        // 如果连接的是“虚拟小车（模拟，无需硬件）”，不需要蓝牙权限或真实蓝牙硬件
        if (mac == VIRTUAL_CAR_MAC) {
            stopScan()
            connectRetryCount = 0
            closeCurrentGatt()
            lineAccumulator.reset()

            val virtualChar = BleCharacteristicInfo(
                serviceUuid = UUID_DEFAULT_SERVICE.toString(),
                characteristicUuid = UUID_DEFAULT_WRITE_CHAR.toString(),
                supportsWriteNoResponse = true,
                supportsWrite = true,
                supportsNotify = true,
                supportsIndicate = false
            )

            val initialSimState = virtualCarSimulator.state.value
            recentBatteryMvSamples.clear()
            if (initialSimState.batteryMv > 0) {
                recentBatteryMvSamples.addLast(initialSimState.batteryMv)
            }
            val initialVirtualTelemetry = CarTelemetry(
                sequence = 0,
                modeCode = 6,
                motionCode = initialSimState.motionCode,
                dutyCyclePercent = initialSimState.dutyCyclePercent,
                distanceMm = initialSimState.obstacleDistanceMm,
                distanceStatus = 1,
                stopReasonCode = initialSimState.stopReasonCode,
                batteryMv = initialSimState.batteryMv,
                autoStateCode = 0
            )

            _state.update {
                it.copy(
                    connectionStatus = BleConnectionStatus.CONNECTED,
                    connectedDeviceName = VIRTUAL_CAR_NAME,
                    connectedDeviceMac = VIRTUAL_CAR_MAC,
                    isVirtualDevice = true,
                    isStandardCarV1Recognized = false,
                    hasReceivedLineFollowCap = false,
                    lastLineFollowCapReceivedAtMs = 0L,
                    availableCharacteristics = listOf(virtualChar),
                    activeWriteCharacteristic = virtualChar,
                    needsCharacteristicConfirmation = false,
                    latestTelemetry = initialVirtualTelemetry,
                    latestLineFollowTelemetry = null,
                    smoothedBatteryVolts = if (initialSimState.batteryMv > 0) initialSimState.batteryMv / 1000.0f else null,
                    statusBannerMessage = null,
                    isBannerError = false
                )
            }
            virtualCarSimulator.start()
            return
        }

        // 连接真实设备时：立即停止虚拟小车模拟器，确保绝不产生任何模拟数据
        virtualCarSimulator.stop()
        recentBatteryMvSamples.clear()

        refreshPermissionAndAdapterState()
        if (!hasRequiredBlePermissions()) {
            postBannerMessage("缺少蓝牙连接权限，请授权后重试", isError = true)
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            postBannerMessage("手机蓝牙未开启，请先打开蓝牙", isError = true)
            return
        }

        stopScan()
        if (!isRetry) {
            connectRetryCount = 0
            pendingSavedCharForConnect = savedChar
        }

        closeCurrentGatt()
        lineAccumulator.reset()

        try {
            val device: BluetoothDevice = adapter.getRemoteDevice(mac)
            val devName = runCatching { device.name }.getOrNull()
                ?: _state.value.scannedDevices.find { it.mac == mac }?.name
                ?: mac

            _state.update {
                it.copy(
                    connectionStatus = BleConnectionStatus.CONNECTING,
                    connectedDeviceName = devName,
                    connectedDeviceMac = mac,
                    isVirtualDevice = false,
                    isStandardCarV1Recognized = false,
                    hasReceivedLineFollowCap = false,
                    lastLineFollowCapReceivedAtMs = 0L,
                    availableCharacteristics = emptyList(),
                    activeWriteCharacteristic = null,
                    needsCharacteristicConfirmation = false,
                    latestTelemetry = null,
                    latestLineFollowTelemetry = null,
                    smoothedBatteryVolts = null,
                    statusBannerMessage = if (isRetry) "正在重试连接 ($mac)…" else null,
                    isBannerError = false
                )
            }

            bluetoothGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(context, false, gattCallback)
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    connectionStatus = BleConnectionStatus.DISCONNECTED,
                    isVirtualDevice = false,
                    smoothedBatteryVolts = null,
                    statusBannerMessage = "发起蓝牙连接失败：${e.message ?: "未知错误"}",
                    isBannerError = true
                )
            }
        }
    }

    fun onVirtualCarBatteryMvChanged(mv: Int) {
        virtualCarSimulator.setBatteryMv(mv)
        if (_state.value.isVirtualDevice && _state.value.connectionStatus == BleConnectionStatus.CONNECTED) {
            val clampedMv = mv.coerceIn(6000, 8400)
            recentBatteryMvSamples.clear()
            recentBatteryMvSamples.addLast(clampedMv)
            val smoothed = clampedMv / 1000.0f
            _state.update { cur ->
                val updatedTelemetry = (cur.latestTelemetry ?: CarTelemetry(
                    sequence = 0,
                    modeCode = 6,
                    motionCode = 0,
                    dutyCyclePercent = 0,
                    distanceMm = 800,
                    distanceStatus = 1,
                    stopReasonCode = 0,
                    batteryMv = clampedMv,
                    autoStateCode = 0
                )).copy(batteryMv = clampedMv, receivedAtMs = System.currentTimeMillis())
                cur.copy(
                    latestTelemetry = updatedTelemetry,
                    smoothedBatteryVolts = smoothed
                )
            }
        }
    }

    fun disconnect() {
        connectRetryCount = 0
        virtualCarSimulator.stop()
        closeCurrentGatt()
        lineAccumulator.reset()
        recentBatteryMvSamples.clear()
        _state.update {
            it.copy(
                connectionStatus = BleConnectionStatus.DISCONNECTED,
                isVirtualDevice = false,
                isStandardCarV1Recognized = false,
                hasReceivedLineFollowCap = false,
                lastLineFollowCapReceivedAtMs = 0L,
                availableCharacteristics = emptyList(),
                activeWriteCharacteristic = null,
                needsCharacteristicConfirmation = false,
                latestTelemetry = null,
                latestLineFollowTelemetry = null,
                smoothedBatteryVolts = null,
                statusBannerMessage = "已断开蓝牙连接",
                isBannerError = false
            )
        }
    }

    private fun closeCurrentGatt() {
        cccdSubscribeQueue.clear()
        isSubscribingCccd = false
        while (highPriorityWriteChannel.tryReceive().isSuccess) { /* drain */ }
        while (writeChannel.tryReceive().isSuccess) { /* drain */ }
        val gatt = bluetoothGatt
        bluetoothGatt = null
        if (gatt != null) {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }

    fun selectWriteCharacteristic(info: BleCharacteristicInfo) {
        _state.update {
            it.copy(
                activeWriteCharacteristic = info,
                needsCharacteristicConfirmation = false,
                statusBannerMessage = "已选定写入特征：${info.shortServiceUuid} / ${info.shortCharUuid}",
                isBannerError = false
            )
        }
    }

    fun requestReselectCharacteristic() {
        if (_state.value.connectionStatus == BleConnectionStatus.CONNECTED) {
            _state.update { it.copy(needsCharacteristicConfirmation = true) }
        } else {
            postBannerMessage("请先连接蓝牙设备后再选择写入特征", isError = true)
        }
    }

    /**
     * 将数据加入高优先级 BLE 发送队列（用于巡线续期帧及关键控制管理帧，绝不被普通队列数据拖延）。
     */
    fun enqueueHighPriorityWrite(
        payload: ByteArray,
        targetChar: BleCharacteristicInfo? = _state.value.activeWriteCharacteristic
    ): Boolean {
        return enqueueWriteInternal(payload, targetChar, highPriority = true)
    }

    /**
     * 将数据加入 BLE 发送队列（默认对当前选定的写入特征发送，也可在特征测试时指定任意特征）。
     * 若当前连接的是虚拟小车，则直接送给模拟器并记录 `[模拟]`。
     */
    fun enqueueWrite(
        payload: ByteArray,
        targetChar: BleCharacteristicInfo? = _state.value.activeWriteCharacteristic
    ): Boolean {
        return enqueueWriteInternal(payload, targetChar, highPriority = false)
    }

    private fun enqueueWriteInternal(
        payload: ByteArray,
        targetChar: BleCharacteristicInfo?,
        highPriority: Boolean
    ): Boolean {
        if (payload.isEmpty()) return false
        val currentState = _state.value
        if (currentState.connectionStatus != BleConnectionStatus.CONNECTED) return false

        val copyBytes = payload.copyOf()
        if (currentState.isVirtualDevice) {
            appendPacketLog(isTx = true, bytes = copyBytes, isSimulated = true)
            virtualCarSimulator.onReceiveBytesFromApp(copyBytes)
            return true
        }

        val charInfo = targetChar ?: return false
        val sUuid = runCatching { UUID.fromString(charInfo.serviceUuid) }.getOrNull() ?: return false
        val cUuid = runCatching { UUID.fromString(charInfo.characteristicUuid) }.getOrNull() ?: return false

        val req = WriteRequest(sUuid, cUuid, copyBytes, retryCount = 0)
        val sent = if (highPriority) {
            highPriorityWriteChannel.trySend(req).isSuccess
        } else {
            writeChannel.trySend(req).isSuccess
        }
        if (sent) {
            appendPacketLog(isTx = true, bytes = copyBytes, isSimulated = false)
        }
        return sent
    }

    private fun startWriteQueueProcessor() {
        scope.launch {
            while (true) {
                val req = highPriorityWriteChannel.tryReceive().getOrNull() ?: select {
                    highPriorityWriteChannel.onReceive { it }
                    writeChannel.onReceive { it }
                }
                // 如果正在订阅 CCCD，稍等完成以避免 GATT 并发冲突
                var waitGuard = 0
                while (isSubscribingCccd && waitGuard < 20) {
                    delay(15L)
                    waitGuard++
                }
                val success = performSingleWrite(req)
                if (!success && req.retryCount < 1) {
                    // GATT 133 或写入失败时自动重试一次
                    delay(25L)
                    performSingleWrite(req.copy(retryCount = 1))
                }
            }
        }
    }

    private suspend fun performSingleWrite(req: WriteRequest): Boolean {
        val gatt = bluetoothGatt ?: return false
        if (!hasRequiredBlePermissions()) return false

        return try {
            val service = gatt.getService(req.serviceUuid) ?: return false
            val characteristic = service.getCharacteristic(req.charUuid) ?: return false

            val props = characteristic.properties
            val useNoResponse = (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            val writeType = if (useNoResponse) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }

            // 清空上次残留的完成信号
            while (writeCompletionSignal.tryReceive().isSuccess) { /* drain */ }

            val initiated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val code = gatt.writeCharacteristic(characteristic, req.payload, writeType)
                code == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.writeType = writeType
                @Suppress("DEPRECATION")
                characteristic.value = req.payload
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }

            if (!initiated) return false

            // 等待 onCharacteristicWrite 回调（最长 180ms，防止阻塞摇杆实时性）
            val status = withTimeoutOrNull(180L) {
                writeCompletionSignal.receive()
            } ?: BluetoothGatt.GATT_SUCCESS

            status == BluetoothGatt.GATT_SUCCESS
        } catch (_: Exception) {
            false
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(gatt: BluetoothGatt?, status: Int, newState: Int) {
            val mac = runCatching { gatt?.device?.address }.getOrNull() ?: _state.value.connectedDeviceMac

            // 处理 GATT 133 错误并自动重试一次
            if (status == 133 && newState == BluetoothProfile.STATE_DISCONNECTED && connectRetryCount < 1 && mac != null) {
                connectRetryCount++
                scope.launch {
                    closeCurrentGatt()
                    delay(250L)
                    connect(mac, pendingSavedCharForConnect, isRetry = true)
                }
                return
            }

            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectRetryCount = 0
                    val devName = runCatching { gatt?.device?.name }.getOrNull()
                        ?: _state.value.connectedDeviceName
                        ?: mac
                    _state.update {
                        it.copy(
                            connectionStatus = BleConnectionStatus.CONNECTED,
                            connectedDeviceName = devName,
                            connectedDeviceMac = mac,
                            statusBannerMessage = null,
                            isBannerError = false
                        )
                    }
                    scope.launch {
                        delay(100L)
                        runCatching { gatt?.discoverServices() }
                    }
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    scope.launch {
                        closeCurrentGatt()
                        lineAccumulator.reset()
                        recentBatteryMvSamples.clear()
                        _state.update {
                            it.copy(
                                connectionStatus = BleConnectionStatus.DISCONNECTED,
                                isStandardCarV1Recognized = false,
                                hasReceivedLineFollowCap = false,
                                lastLineFollowCapReceivedAtMs = 0L,
                                availableCharacteristics = emptyList(),
                                activeWriteCharacteristic = null,
                                needsCharacteristicConfirmation = false,
                                latestTelemetry = null,
                                latestLineFollowTelemetry = null,
                                smoothedBatteryVolts = null,
                                statusBannerMessage = "蓝牙连接已断开",
                                isBannerError = true
                            )
                        }
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt?, status: Int) {
            val activeGatt = gatt ?: return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                scope.launch {
                    postBannerMessage("服务发现失败（状态码：$status）", isError = true)
                }
                return
            }

            scope.launch {
                val allChars = mutableListOf<BleCharacteristicInfo>()
                val notifyGattChars = mutableListOf<BluetoothGattCharacteristic>()

                val services = runCatching { activeGatt.services }.getOrNull().orEmpty()
                for (service in services) {
                    val sUuid = service.uuid.toString()
                    for (ch in service.characteristics) {
                        val props = ch.properties
                        val info = BleCharacteristicInfo(
                            serviceUuid = sUuid,
                            characteristicUuid = ch.uuid.toString(),
                            supportsWriteNoResponse = (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0,
                            supportsWrite = (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0,
                            supportsNotify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0,
                            supportsIndicate = (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                        )
                        allChars.add(info)
                        if (info.supportsNotify || info.supportsIndicate) {
                            notifyGattChars.add(ch)
                        }
                    }
                }

                // 1. 按规则匹配写入特征：
                // (a) 用户曾为该 MAC 保存过的特征
                val saved = pendingSavedCharForConnect
                val matchedSaved = if (saved != null) {
                    allChars.find {
                        it.serviceUuid.equals(saved.serviceUuid, ignoreCase = true) &&
                            it.characteristicUuid.equals(saved.characteristicUuid, ignoreCase = true) &&
                            it.isWritable
                    }
                } else null

                // (b) 默认 FFF0 / FFF1
                val matchedDefaultFff1 = allChars.find {
                    it.serviceUuid.equals(UUID_DEFAULT_SERVICE.toString(), ignoreCase = true) &&
                        it.characteristicUuid.equals(UUID_DEFAULT_WRITE_CHAR.toString(), ignoreCase = true) &&
                        it.isWritable
                }

                // (c) 备选 FFE0 / FFE1
                val matchedFallbackFfe1 = allChars.find {
                    it.serviceUuid.equals(UUID_FALLBACK_SERVICE.toString(), ignoreCase = true) &&
                        it.characteristicUuid.equals(UUID_FALLBACK_WRITE_CHAR.toString(), ignoreCase = true) &&
                        it.isWritable
                }

                // (d) 仍找不到时：在所有支持写或无响应写的特征里自动选一个候选（优先“同时支持写和通知”，其次“只能写”）
                val writableCandidates = allChars.filter { it.isWritable }
                val autoCandidate = writableCandidates.firstOrNull { it.supportsNotify || it.supportsIndicate }
                    ?: writableCandidates.firstOrNull()

                val chosenChar = matchedSaved ?: matchedDefaultFff1 ?: matchedFallbackFfe1 ?: autoCandidate
                val needsConfirm = matchedSaved == null && matchedDefaultFff1 == null && matchedFallbackFfe1 == null

                _state.update {
                    it.copy(
                        availableCharacteristics = allChars,
                        activeWriteCharacteristic = chosenChar,
                        needsCharacteristicConfirmation = needsConfirm,
                        statusBannerMessage = when {
                            chosenChar == null -> "未在该设备上找到可写入的蓝牙特征"
                            needsConfirm -> "未找到默认 FFF1/FFE1，已自动选中候选特征 ${chosenChar.shortCharUuid}，请确认或测试"
                            else -> null
                        },
                        isBannerError = chosenChar == null
                    )
                }

                // 2. 连接后必须对所有支持通知的特征开启通知（写 CCCD），用来接收小车回传的文本
                cccdSubscribeQueue.clear()
                cccdSubscribeQueue.addAll(notifyGattChars)
                subscribeNextCccd(activeGatt)
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt?,
            descriptor: BluetoothGattDescriptor?,
            status: Int
        ) {
            val activeGatt = gatt ?: return
            scope.launch {
                subscribeNextCccd(activeGatt)
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt?,
            characteristic: BluetoothGattCharacteristic?,
            status: Int
        ) {
            writeCompletionSignal.trySend(status)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingBytes(value, isSimulated = false)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt?,
            characteristic: BluetoothGattCharacteristic?
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                val bytes = characteristic?.value ?: return
                handleIncomingBytes(bytes, isSimulated = false)
            }
        }
    }

    private fun subscribeNextCccd(gatt: BluetoothGatt) {
        val nextChar = cccdSubscribeQueue.removeFirstOrNull()
        if (nextChar == null) {
            isSubscribingCccd = false
            return
        }
        isSubscribingCccd = true
        try {
            gatt.setCharacteristicNotification(nextChar, true)
            val descriptor = nextChar.getDescriptor(UUID_CCCD)
            if (descriptor != null) {
                val enableValue = if ((nextChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                }
                val wrote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(descriptor, enableValue) == android.bluetooth.BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = enableValue
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(descriptor)
                }
                if (!wrote) {
                    subscribeNextCccd(gatt)
                }
            } else {
                subscribeNextCccd(gatt)
            }
        } catch (_: Exception) {
            subscribeNextCccd(gatt)
        }
    }

    private fun receiveSimulatedBytesFromVirtualCar(bytes: ByteArray) {
        // 严格隔离：只有当前选中了虚拟小车时才允许接收模拟数据；连接真实设备时绝不接收任何模拟数据
        if (!_state.value.isVirtualDevice || _state.value.connectionStatus != BleConnectionStatus.CONNECTED) {
            return
        }
        handleIncomingBytes(bytes, isSimulated = true)
    }

    private fun handleIncomingBytes(bytes: ByteArray, isSimulated: Boolean) {
        if (bytes.isEmpty()) return
        // 如果连接真实设备，绝不处理任何模拟数据
        if (isSimulated && !_state.value.isVirtualDevice) return
        if (!isSimulated && _state.value.isVirtualDevice) return

        val copyBytes = bytes.copyOf()
        scope.launch {
            appendPacketLog(isTx = false, bytes = copyBytes, isSimulated = isSimulated)
            onRawRxChunk(copyBytes, isSimulated)

            val lines = lineAccumulator.appendBytes(copyBytes)
            for (line in lines) {
                when (val parsed = TelemetryParser.parseLine(line)) {
                    is ParsedCarLine.StandardCarCapabilityV1 -> {
                        val mac = _state.value.connectedDeviceMac
                        val wasRecognized = _state.value.isStandardCarV1Recognized
                        _state.update { it.copy(isStandardCarV1Recognized = true) }
                        if (!wasRecognized && !mac.isNullOrBlank()) {
                            onStandardCarRecognized(mac)
                        }
                    }
                    is ParsedCarLine.LineFollowCapabilityV1 -> {
                        val now = System.currentTimeMillis()
                        _state.update {
                            it.copy(
                                hasReceivedLineFollowCap = true,
                                lastLineFollowCapReceivedAtMs = now
                            )
                        }
                    }
                    is ParsedCarLine.Telemetry -> {
                        val battMv = parsed.data.batteryMv
                        val smoothedVolts: Float? = if (battMv > 0) {
                            if (recentBatteryMvSamples.size >= 5) {
                                recentBatteryMvSamples.removeFirst()
                            }
                            recentBatteryMvSamples.addLast(battMv)
                            (recentBatteryMvSamples.average() / 1000.0).toFloat()
                        } else {
                            recentBatteryMvSamples.clear()
                            null
                        }
                        _state.update {
                            it.copy(
                                latestTelemetry = parsed.data,
                                smoothedBatteryVolts = smoothedVolts,
                                latestRawTelemetryLine = line.trim()
                            )
                        }
                    }
                    is ParsedCarLine.LineFollowState -> {
                        _state.update {
                            it.copy(
                                latestLineFollowTelemetry = parsed.data
                            )
                        }
                    }
                    is ParsedCarLine.Ack -> {
                        _state.update {
                            it.copy(
                                latestAckLine = parsed.data.rawLine,
                                latestAckReceivedAtMs = parsed.data.receivedAtMs
                            )
                        }
                        _ackFlow.tryEmit(parsed.data)
                    }
                    is ParsedCarLine.RawOther -> {
                        val trimmed = line.trim()
                        if (trimmed.startsWith("A,")) {
                            _state.update {
                                it.copy(
                                    latestAckLine = trimmed,
                                    latestAckReceivedAtMs = System.currentTimeMillis()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun clearLatestAckLine() {
        _state.update { it.copy(latestAckLine = null, latestAckReceivedAtMs = 0L) }
    }

    fun setRecordLoggingPaused(paused: Boolean) {
        _state.update { it.copy(isRecordLoggingPaused = paused) }
    }

    fun clearPacketLogs() {
        _state.update { it.copy(packetLogs = emptyList()) }
    }

    private fun appendPacketLog(isTx: Boolean, bytes: ByteArray, isSimulated: Boolean) {
        if (_state.value.isRecordLoggingPaused) return
        val cur = _state.value
        val entry = BlePacketLog(
            id = packetIdGenerator.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            isTx = isTx,
            hex = ProtocolPayloadEncoder.toHexString(bytes),
            text = ProtocolPayloadEncoder.toPrintableAscii(bytes),
            bytes = bytes,
            isSimulated = isSimulated,
            deviceMac = cur.connectedDeviceMac,
            deviceName = cur.connectedDeviceName
        )
        _state.update { current ->
            // 第 2.3 节：最多保留 5000 条，超出丢弃最早的
            val prev = current.packetLogs
            val updated = if (prev.size >= 5000) {
                val list = ArrayList<BlePacketLog>(5000)
                list.add(entry)
                list.addAll(prev.subList(0, 4999))
                list
            } else {
                val list = ArrayList<BlePacketLog>(prev.size + 1)
                list.add(entry)
                list.addAll(prev)
                list
            }
            current.copy(packetLogs = updated)
        }
    }

    fun close() {
        stopScan()
        virtualCarSimulator.stop()
        closeCurrentGatt()
    }
}
