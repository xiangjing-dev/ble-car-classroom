package com.example.drive

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ble.BleCharacteristicInfo
import com.example.ble.BleConnectionStatus
import com.example.ble.BleManagerState
import com.example.ble.ScannedBleDevice
import com.example.ble.VIRTUAL_CAR_MAC
import com.example.ble.VIRTUAL_CAR_NAME
import com.example.data.AppSettingsState
import com.example.protocol.SelectedProtocol
import com.example.ui.components.AppDivider
import com.example.ui.components.AppPrimaryButton
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppSectionHeader
import com.example.ui.components.AppSignalBars
import com.example.ui.components.AppSmallBadge
import com.example.ui.components.AppSwitch
import com.example.ui.components.AppTextActionButton
import com.example.ui.theme.Theme

/**
 * 3.1 蓝牙页（简化与亮色晨雾蓝主题重构）：
 * - 页面标题：「蓝牙」（24sp Bold）
 * - 状态卡片：1 张卡片，2 行，中间 1dp ln 分割线（第 1 行：连接状态 + 断开/扫描；第 2 行：协议 ›）
 * - 附近设备：标题「附近设备」+ 右侧「筛选」「扫描」文字按钮；筛选条件收进底部弹窗
 * - 设备列表：1 张卡片，行间 1dp ln 分割线；整行点击连接，长按弹出「设置昵称」「找车」菜单；已连接设备不重复显示
 * - 虚拟小车：放在设备列表最后一行（名称「虚拟小车」+ 小标签「模拟」+ 13sp sub「无需硬件，用来练习和自测」）
 * - 空状态：无真实设备时在虚拟小车上方居中一行 13sp sub 文字「没有发现真实设备，点右上角“扫描”」
 * - 底部主按钮：已连接显示「进入驾驶」，未连接显示「扫描设备」
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun BleTabScreen(
    bleState: BleManagerState,
    settings: AppSettingsState,
    activeProtocol: SelectedProtocol,
    isLowVoltageTriggered: Boolean = false,
    hasHornInProtocol: Boolean,
    hasHornForDevice: (String) -> Boolean,
    onRefreshPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (String) -> Unit,
    onFindCar: (String) -> Unit,
    onDisconnect: () -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onToggleHideUnnamed: (Boolean) -> Unit,
    onToggleOnlyStrongestFive: (Boolean) -> Unit,
    onSetNickname: (String, String) -> Unit,
    onSelectWriteCharacteristic: (BleCharacteristicInfo) -> Unit,
    onTestCharacteristicWithHorn: (BleCharacteristicInfo) -> Unit,
    onOpenProtocolManagement: () -> Unit,
    onOpenVirtualCarConsole: () -> Unit,
    onEnterDriving: () -> Unit = {},
    onBackToModeSelection: () -> Unit,
    onClearBleBanner: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var nameFilterQuery by remember { mutableStateOf("") }
    var showFilterSheet by remember { mutableStateOf(false) }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var editingNicknameDevice by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showCharacteristicDialog by remember { mutableStateOf(false) }

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        onRefreshPermissions()
        val allGranted = result.values.all { it }
        if (allGranted) {
            permissionDeniedOnce = false
            onStartScan()
        } else {
            permissionDeniedOnce = true
        }
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRefreshPermissions()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun triggerScanAction() {
        if (!bleState.hasPermissions) {
            permissionLauncher.launch(requiredPermissions)
        } else if (bleState.isScanning) {
            onStopScan()
        } else {
            onStartScan()
        }
    }

    val isConnected = bleState.connectionStatus == BleConnectionStatus.CONNECTED

    // 已连接的设备不再重复出现在列表中
    val filteredDevices = remember(
        bleState.scannedDevices,
        bleState.connectionStatus,
        bleState.connectedDeviceMac,
        settings.hideUnnamedDevices,
        settings.onlyStrongestFiveDevices,
        settings.macToNickname,
        nameFilterQuery
    ) {
        val connectedMac = if (bleState.connectionStatus == BleConnectionStatus.CONNECTED) {
            bleState.connectedDeviceMac
        } else null

        val base = bleState.scannedDevices.filter { dev ->
            if (connectedMac != null && dev.mac == connectedMac) {
                return@filter false
            }
            val nickname = settings.macToNickname[dev.mac]
            val effectiveName = nickname?.takeIf { it.isNotBlank() } ?: dev.name
            if (settings.hideUnnamedDevices && effectiveName.isNullOrBlank()) {
                return@filter false
            }
            if (nameFilterQuery.isNotBlank()) {
                val q = nameFilterQuery.trim()
                val matchName = effectiveName?.contains(q, ignoreCase = true) == true
                val matchMac = dev.mac.contains(q, ignoreCase = true)
                matchName || matchMac
            } else {
                true
            }
        }.sortedByDescending { it.rssi }

        if (settings.onlyStrongestFiveDevices) {
            base.take(5)
        } else {
            base
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .padding(horizontal = 16.dp)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("ble_tab_lazy_column"),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 96.dp)
        ) {
            // 页面标题：「蓝牙」（24sp Bold）
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "蓝牙",
                        color = Theme.tx,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    AppTextActionButton(
                        text = "切换模式",
                        onClick = onBackToModeSelection,
                        modifier = Modifier.testTag("ble_tab_switch_mode_btn")
                    )
                }
            }

            // 异常或断开提示条
            val bannerMsg = bleState.statusBannerMessage
            if (!bannerMsg.isNullOrBlank()) {
                item {
                    AppSectionCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = bannerMsg,
                                color = if (bleState.isBannerError) Theme.dg else Theme.tx,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            )
                            AppTextActionButton(
                                text = "知道了",
                                onClick = onClearBleBanner
                            )
                        }
                    }
                }
            }

            // 权限引导或蓝牙未开启提示
            if (!bleState.hasPermissions || permissionDeniedOnce) {
                item {
                    AppSectionCard(modifier = Modifier.testTag("ble_permission_card")) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "需要附近设备蓝牙权限",
                                color = Theme.tx,
                                fontSize = 15.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Row {
                                AppTextActionButton(
                                    text = "授权",
                                    onClick = { permissionLauncher.launch(requiredPermissions) },
                                    modifier = Modifier.testTag("btn_request_ble_permission")
                                )
                                AppTextActionButton(
                                    text = "去设置",
                                    onClick = {
                                        runCatching {
                                            val intent = Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.fromParts("package", context.packageName, null)
                                            )
                                            context.startActivity(intent)
                                        }
                                    },
                                    modifier = Modifier.testTag("btn_open_app_settings")
                                )
                            }
                        }
                    }
                }
            }

            if (!bleState.isBluetoothEnabled) {
                item {
                    AppSectionCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "手机蓝牙未开启",
                                color = Theme.dg,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            AppTextActionButton(
                                text = "打开蓝牙",
                                onClick = {
                                    runCatching {
                                        enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                    }.onFailure {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // 状态卡片（1 张卡片，2 行，中间 1dp ln 分割线）
            item {
                AppSectionCard(modifier = Modifier.testTag("current_protocol_card")) {
                    // 第 1 行：连接状态
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            com.example.ui.components.AppConnectionStatusDot(
                                status = bleState.connectionStatus,
                                coreSize = 8.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                val mac = bleState.connectedDeviceMac
                                val nick = if (!mac.isNullOrBlank()) settings.macToNickname[mac] else null
                                val displayName = nick?.takeIf { it.isNotBlank() }
                                    ?: bleState.connectedDeviceName
                                    ?: mac.orEmpty()
                                val statusTitle = when (bleState.connectionStatus) {
                                    BleConnectionStatus.CONNECTED -> "已连接 · $displayName"
                                    BleConnectionStatus.CONNECTING -> "连接中 · $displayName"
                                    BleConnectionStatus.DISCONNECTED -> "未连接"
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = statusTitle,
                                        color = Theme.tx,
                                        fontSize = 15.sp,
                                        fontWeight = if (isConnected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (isConnected && bleState.isVirtualDevice) {
                                        SimulatedBadge()
                                    }
                                    if (isConnected) {
                                        com.example.ui.components.AppCarBatteryVoltageIndicator(
                                            smoothedVolts = bleState.smoothedBatteryVolts,
                                            thresholdV = settings.lowVoltageThresholdV,
                                            forceDangerColor = isLowVoltageTriggered
                                        )
                                    }
                                }
                                if (isConnected && !mac.isNullOrBlank()) {
                                    Text(
                                        text = mac,
                                        color = Theme.sub,
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                if (isConnected && (bleState.isStandardCarV1Recognized || bleState.hasReceivedLineFollowCap)) {
                                    val recognizedText = if (bleState.hasReceivedLineFollowCap) {
                                        "已识别：标准小车（协议 v1，支持巡线）"
                                    } else {
                                        "已识别：标准小车（协议 v1）"
                                    }
                                    Text(
                                        text = recognizedText,
                                        color = Theme.ok,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.testTag("ble_standard_car_recognized_label")
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isConnected && bleState.isVirtualDevice) {
                                AppTextActionButton(
                                    text = "场地",
                                    onClick = onOpenVirtualCarConsole,
                                    modifier = Modifier.testTag("btn_open_virtual_car_console")
                                )
                            }
                            if (bleState.connectionStatus != BleConnectionStatus.DISCONNECTED) {
                                AppTextActionButton(
                                    text = "断开",
                                    isDanger = true,
                                    onClick = onDisconnect,
                                    modifier = Modifier.testTag("btn_disconnect_ble")
                                )
                            }
                        }
                    }

                    AppDivider()

                    // 第 2 行：左侧「协议」，右侧「协议名称 ›」，整行点击进入协议管理页
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .testTag("btn_manage_protocols")
                            .clickable { onOpenProtocolManagement() }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "协议",
                            color = Theme.tx,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "${activeProtocol.displayName} ›",
                            color = Theme.sub,
                            fontSize = 15.sp
                        )
                    }
                }
            }

            // 附近设备区域
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppSectionHeader(
                        title = "附近设备",
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppTextActionButton(
                                    text = "筛选",
                                    onClick = { showFilterSheet = true },
                                    modifier = Modifier.testTag("btn_open_ble_filter_sheet")
                                )
                                AppTextActionButton(
                                    text = if (bleState.isScanning) "停止" else "扫描",
                                    onClick = { triggerScanAction() },
                                    modifier = Modifier.testTag("btn_scan_toggle")
                                )
                            }
                        }
                    )

                    // 空状态：不用卡片，在虚拟小车上方居中一行 13sp sub 文字
                    if (filteredDevices.isEmpty()) {
                        Text(
                            text = "没有发现真实设备，点右上角“扫描”",
                            color = Theme.sub,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        )
                    }

                    // 设备列表：整组用 1 张卡片，行间 1dp ln 分割线，虚拟小车放在最后一行
                    val isVirtualConnected = isConnected && bleState.isVirtualDevice
                    val virtualNick = settings.macToNickname[VIRTUAL_CAR_MAC]?.takeIf { it.isNotBlank() }

                    AppSectionCard {
                        filteredDevices.forEachIndexed { index, device ->
                            if (index > 0) AppDivider()
                            val nickname = settings.macToNickname[device.mac]
                            val deviceHasHorn = hasHornForDevice(device.mac)
                            ScannedDeviceRowItem(
                                device = device,
                                nickname = nickname,
                                hasHornCommand = deviceHasHorn,
                                onConnect = { onConnectDevice(device.mac) },
                                onFindCar = { onFindCar(device.mac) },
                                onEditNickname = {
                                    editingNicknameDevice = device.mac to (nickname.orEmpty())
                                }
                            )
                        }

                        if (!isVirtualConnected) {
                            if (filteredDevices.isNotEmpty()) {
                                AppDivider()
                            }
                            VirtualCarRowItem(
                                nickname = virtualNick,
                                hasHornCommand = hasHornForDevice(VIRTUAL_CAR_MAC),
                                onConnect = { onConnectDevice(VIRTUAL_CAR_MAC) },
                                onFindCar = { onFindCar(VIRTUAL_CAR_MAC) },
                                onEditNickname = {
                                    editingNicknameDevice = VIRTUAL_CAR_MAC to (virtualNick.orEmpty())
                                }
                            )
                        }
                    }
                }
            }
        }

        // 底部主按钮：已连接时显示「进入驾驶」，未连接时不显示主按钮
        if (isConnected) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 12.dp)
            ) {
                AppPrimaryButton(
                    text = "进入驾驶",
                    onClick = onEnterDriving,
                    modifier = Modifier.testTag("btn_ble_primary_action")
                )
            }
        }
    }

    // 「筛选」底部弹窗（名称包含、隐藏无名设备、只看信号最强的 5 个）
    if (showFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            containerColor = Theme.card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "筛选设备",
                        color = Theme.tx,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    AppTextActionButton(
                        text = "完成",
                        onClick = { showFilterSheet = false }
                    )
                }

                OutlinedTextField(
                    value = nameFilterQuery,
                    onValueChange = { nameFilterQuery = it },
                    label = { Text("名称包含") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_ble_name_filter")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { onToggleHideUnnamed(!settings.hideUnnamedDevices) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "隐藏无名设备",
                        color = Theme.tx,
                        fontSize = 15.sp
                    )
                    AppSwitch(
                        checked = settings.hideUnnamedDevices,
                        onCheckedChange = onToggleHideUnnamed,
                        modifier = Modifier.testTag("switch_hide_unnamed")
                    )
                }

                AppDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { onToggleOnlyStrongestFive(!settings.onlyStrongestFiveDevices) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "只看信号最强的 5 个",
                        color = Theme.tx,
                        fontSize = 15.sp
                    )
                    AppSwitch(
                        checked = settings.onlyStrongestFiveDevices,
                        onCheckedChange = onToggleOnlyStrongestFive,
                        modifier = Modifier.testTag("switch_only_strongest_five")
                    )
                }
            }
        }
    }

    // 特征选择与测试弹窗（当需要确认特征或从设置点击“重新选择写入特征”时弹出）
    if (isConnected && (bleState.needsCharacteristicConfirmation || showCharacteristicDialog)) {
        AlertDialog(
            onDismissRequest = {
                if (!bleState.needsCharacteristicConfirmation) {
                    showCharacteristicDialog = false
                }
            },
            containerColor = Theme.card,
            titleContentColor = Theme.tx,
            textContentColor = Theme.sub,
            title = {
                Text(
                    text = "选择写入特征",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier.testTag("characteristic_selector_card"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "默认服务 FFF0 / 写入特征 FFF1（无响应写入 + 通知）",
                        color = Theme.sub,
                        fontSize = 13.sp
                    )
                    val chars = bleState.availableCharacteristics
                    if (chars.isEmpty()) {
                        Text("正在读取特征列表…", color = Theme.sub, fontSize = 13.sp)
                    } else {
                        chars.forEachIndexed { index, ch ->
                            if (index > 0) AppDivider()
                            val isCurrent = bleState.activeWriteCharacteristic?.serviceUuid == ch.serviceUuid &&
                                bleState.activeWriteCharacteristic.characteristicUuid == ch.characteristicUuid
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "${ch.shortServiceUuid} / ${ch.shortCharUuid}",
                                        color = if (isCurrent) Theme.ok else Theme.tx,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = ch.propertiesSummaryZh,
                                        color = Theme.sub,
                                        fontSize = 13.sp
                                    )
                                }
                                Row {
                                    AppTextActionButton(
                                        text = "测试",
                                        enabled = ch.isWritable && hasHornInProtocol,
                                        onClick = { onTestCharacteristicWithHorn(ch) }
                                    )
                                    AppTextActionButton(
                                        text = if (isCurrent) "已选" else "选定",
                                        enabled = ch.isWritable,
                                        onClick = {
                                            onSelectWriteCharacteristic(ch)
                                            showCharacteristicDialog = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (!bleState.needsCharacteristicConfirmation) {
                    AppTextActionButton(
                        text = "关闭",
                        onClick = { showCharacteristicDialog = false }
                    )
                }
            }
        )
    }

    // 修改设备昵称弹窗
    val nickTarget = editingNicknameDevice
    if (nickTarget != null) {
        var inputNick by remember(nickTarget) { mutableStateOf(nickTarget.second) }
        AlertDialog(
            onDismissRequest = { editingNicknameDevice = null },
            containerColor = Theme.card,
            titleContentColor = Theme.tx,
            textContentColor = Theme.sub,
            title = { Text("设置昵称", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(nickTarget.first, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                    OutlinedTextField(
                        value = inputNick,
                        onValueChange = { inputNick = it },
                        label = { Text("昵称（留空恢复默认名）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                AppTextActionButton(
                    text = "保存",
                    onClick = {
                        onSetNickname(nickTarget.first, inputNick)
                        editingNicknameDevice = null
                    }
                )
            },
            dismissButton = {
                AppTextActionButton(
                    text = "取消",
                    onClick = { editingNicknameDevice = null }
                )
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScannedDeviceRowItem(
    device: ScannedBleDevice,
    nickname: String?,
    hasHornCommand: Boolean,
    onConnect: () -> Unit,
    onFindCar: () -> Unit,
    onEditNickname: () -> Unit
) {
    var showLongPressMenu by remember { mutableStateOf(false) }
    val displayTitle = when {
        !nickname.isNullOrBlank() -> nickname
        !device.name.isNullOrBlank() -> device.name
        else -> "未命名设备"
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .testTag("ble_device_row_${device.mac}")
                .combinedClickable(
                    onClick = onConnect,
                    onLongClick = { showLongPressMenu = true }
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = displayTitle,
                    color = Theme.tx,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = device.mac,
                    color = Theme.sub,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            AppSignalBars(rssi = device.rssi)
        }

        DropdownMenu(
            expanded = showLongPressMenu,
            onDismissRequest = { showLongPressMenu = false },
            modifier = Modifier.background(Theme.card)
        ) {
            DropdownMenuItem(
                text = { Text("设置昵称", color = Theme.tx, fontSize = 15.sp) },
                onClick = {
                    showLongPressMenu = false
                    onEditNickname()
                },
                modifier = Modifier.testTag("btn_nickname_${device.mac}")
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (hasHornCommand) "找车" else "找车（无喇叭指令）",
                        color = if (hasHornCommand) Theme.tx else Theme.sub,
                        fontSize = 15.sp
                    )
                },
                onClick = {
                    showLongPressMenu = false
                    onFindCar()
                },
                modifier = Modifier.testTag("btn_find_car_${device.mac}")
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VirtualCarRowItem(
    nickname: String?,
    hasHornCommand: Boolean,
    onConnect: () -> Unit,
    onFindCar: () -> Unit,
    onEditNickname: () -> Unit
) {
    var showLongPressMenu by remember { mutableStateOf(false) }
    val displayTitle = nickname ?: VIRTUAL_CAR_NAME

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .testTag("ble_device_row_virtual_car")
                .combinedClickable(
                    onClick = onConnect,
                    onLongClick = { showLongPressMenu = true }
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayTitle,
                        color = Theme.tx,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    AppSmallBadge(text = "模拟")
                }
                Text(
                    text = "无需硬件，用来练习和自测",
                    color = Theme.sub,
                    fontSize = 13.sp
                )
            }
            AppSignalBars(rssi = -45)
        }

        DropdownMenu(
            expanded = showLongPressMenu,
            onDismissRequest = { showLongPressMenu = false },
            modifier = Modifier.background(Theme.card)
        ) {
            DropdownMenuItem(
                text = { Text("设置昵称", color = Theme.tx, fontSize = 15.sp) },
                onClick = {
                    showLongPressMenu = false
                    onEditNickname()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (hasHornCommand) "找车" else "找车（无喇叭指令）",
                        color = if (hasHornCommand) Theme.tx else Theme.sub,
                        fontSize = 15.sp
                    )
                },
                onClick = {
                    showLongPressMenu = false
                    onFindCar()
                }
            )
        }
    }
}
