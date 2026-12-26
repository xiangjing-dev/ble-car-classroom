package com.example.lab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.AppMode
import com.example.DriveTab
import com.example.MainViewModel
import com.example.ble.BleConnectionStatus
import com.example.ble.BleManagerState
import com.example.ble.VIRTUAL_CAR_MAC
import com.example.ble.VirtualCarState
import com.example.data.AppSettingsState
import com.example.drive.GamepadFrameEngine
import com.example.drive.SimulatedBadge
import com.example.drive.VirtualCarArenaCanvas
import com.example.protocol.ActionKey
import com.example.protocol.ActionProtocolProfile
import com.example.protocol.BUILTIN_GAMEPAD_PROTOCOL_ID
import com.example.protocol.FrameDissector
import com.example.protocol.ProtocolPayloadEncoder
import com.example.protocol.SelectedProtocol
import com.example.ui.FrameDissectorTableCard
import com.example.ui.theme.AccentSilver
import com.example.ui.theme.AppBackground
import com.example.ui.theme.CardBackground
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardElevated
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarnAmber
import com.example.ui.theme.WarnRed
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 第 1 节：课堂实验主容器（实验列表页 + 7 个分步互动实验详情页）
 */
@Composable
fun LabScreen(
    viewModel: MainViewModel
) {
    val bleState by viewModel.bleState.collectAsStateWithLifecycle()
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val activeProtocol by viewModel.activeProtocol.collectAsStateWithLifecycle()
    val virtualCarState by viewModel.virtualCarState.collectAsStateWithLifecycle()
    val toastBanner by viewModel.uiToastBanner.collectAsStateWithLifecycle()

    var selectedExperimentId by remember { mutableStateOf<Int?>(null) }

    val selectedSpec = remember(selectedExperimentId) {
        LabExperimentSpec.ALL.find { it.id == selectedExperimentId }
    }

    if (selectedSpec == null) {
        BackHandler {
            viewModel.returnToModeSelection()
        }
        LabExperimentListView(
            bleState = bleState,
            settings = settings,
            toastBanner = toastBanner,
            onDismissToast = { viewModel.clearToastBanner() },
            onBackToModeSelection = { viewModel.returnToModeSelection() },
            onConnectVirtualCar = { viewModel.connectToVirtualCar() },
            onJumpToBleTab = {
                viewModel.selectMode(AppMode.DRIVE)
                viewModel.selectDriveTab(DriveTab.BLE)
            },
            onSelectExperiment = { id -> selectedExperimentId = id }
        )
    } else {
        LabExperimentDetailView(
            spec = selectedSpec,
            bleState = bleState,
            settings = settings,
            activeProtocol = activeProtocol,
            virtualCarState = virtualCarState,
            toastBanner = toastBanner,
            onDismissToast = { viewModel.clearToastBanner() },
            onBackToList = {
                viewModel.stopDrivingAndSendSafetyStop()
                viewModel.sendLabSafetyNeutralBurst()
                selectedExperimentId = null
            },
            onConnectVirtualCar = { viewModel.connectToVirtualCar() },
            onSwitchToBuiltinProtocol = {
                viewModel.useProtocolProfile(BUILTIN_GAMEPAD_PROTOCOL_ID)
            },
            onSelectCustomProtocol = { id ->
                viewModel.useProtocolProfile(id)
            },
            onSendRawFrame = { bytes ->
                viewModel.bleManager.enqueueWrite(bytes)
            },
            onEmergencyStopAndNeutral = {
                viewModel.sendLabSafetyNeutralBurst()
            },
            onSetVirtualObstacleDistanceMm = { mm ->
                viewModel.bleManager.virtualCarSimulator.setObstacleDistanceMm(mm)
            },
            onClearAckLine = {
                viewModel.bleManager.clearLatestAckLine()
            },
            onClearActionSelfTest = {
                viewModel.bleManager.virtualCarSimulator.clearActionSelfTestStats()
            },
            onJumpToProtocolWizard = { profile ->
                viewModel.selectMode(AppMode.DRIVE)
                viewModel.selectDriveTab(DriveTab.BLE)
                viewModel.openProtocolWizard(profile, isNew = false)
            },
            onMarkCompleted = { expId ->
                viewModel.completeLabExperiment(expId)
                selectedExperimentId = null
            }
        )
    }
}

@Composable
private fun LabExperimentListView(
    bleState: BleManagerState,
    settings: AppSettingsState,
    toastBanner: String?,
    onDismissToast: () -> Unit,
    onBackToModeSelection: () -> Unit,
    onConnectVirtualCar: () -> Unit,
    onJumpToBleTab: () -> Unit,
    onSelectExperiment: (Int) -> Unit
) {
    val connectedMac = bleState.connectedDeviceMac
    val displayDeviceName = if (!connectedMac.isNullOrBlank()) {
        settings.macToNickname[connectedMac]?.takeIf { it.isNotBlank() }
            ?: bleState.connectedDeviceName
            ?: connectedMac
    } else null

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("lab_list_screen"),
        color = AppBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // 顶部导航与连接状态栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBackToModeSelection,
                    modifier = Modifier.testTag("lab_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回模式选择",
                        tint = TextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "课堂实验",
                        fontSize = 24.sp,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "已完成 ${settings.completedLabIds.size} / 7",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
                if (bleState.connectionStatus != BleConnectionStatus.CONNECTED) {
                    TextButton(
                        onClick = onConnectVirtualCar,
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("btn_lab_connect_virtual_car")
                    ) {
                        Text("连虚拟小车", color = AccentSilver, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }

            if (!toastBanner.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = CardBackground
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = toastBanner,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissToast) {
                            Text("知道了", color = AccentSilver)
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp)
            ) {
                // 当前连接状态卡片（无边框 16dp 圆角）
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = CardBackground
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    modifier = Modifier.size(10.dp),
                                    shape = CircleShape,
                                    color = if (bleState.connectionStatus == BleConnectionStatus.CONNECTED) SuccessGreen else TextMuted
                                ) {}
                                Text(
                                    text = if (bleState.connectionStatus == BleConnectionStatus.CONNECTED) {
                                        "已连接 · ${displayDeviceName ?: "未知设备"}"
                                    } else {
                                        "未连接"
                                    },
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (bleState.connectionStatus == BleConnectionStatus.CONNECTED && bleState.isVirtualDevice) {
                                    SimulatedBadge()
                                }
                            }
                            TextButton(
                                onClick = onJumpToBleTab,
                                modifier = Modifier.height(44.dp)
                            ) {
                                Text("蓝牙设置", color = AccentSilver, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // 7 课实验列表（一张无边框 16dp 卡片，条目之间用 1dp ln 分隔线）
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = CardBackground
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            LabExperimentSpec.ALL.forEachIndexed { index, exp ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = 1.dp,
                                        color = CardBorder
                                    )
                                }
                                val isDone = settings.completedLabIds.contains(exp.id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("lab_card_${exp.id}")
                                        .clickable { onSelectExperiment(exp.id) }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = exp.title,
                                                color = TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = AppBackground
                                            ) {
                                                Text(
                                                    text = if (isDone) "已完成" else "未完成",
                                                    color = if (isDone) SuccessGreen else TextMuted,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = exp.oneSentenceGoal,
                                            color = TextSecondary,
                                            fontSize = 13.sp
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "进入${exp.title}",
                                        tint = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 单个实验详情页：
 * 结构：顶部栏（含红色固定“急停”按钮）→ 协议检查条 → 目标 → 准备（含“请先把小车架空，轮子离地”+“我已架空”勾选门禁）→ 步骤 → 预期现象 → 原理说明 → “我完成了”按钮
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabExperimentDetailView(
    spec: LabExperimentSpec,
    bleState: BleManagerState,
    settings: AppSettingsState,
    activeProtocol: SelectedProtocol,
    virtualCarState: VirtualCarState,
    toastBanner: String?,
    onDismissToast: () -> Unit,
    onBackToList: () -> Unit,
    onConnectVirtualCar: () -> Unit,
    onSwitchToBuiltinProtocol: () -> Unit,
    onSelectCustomProtocol: (String) -> Unit,
    onSendRawFrame: (ByteArray) -> Boolean,
    onEmergencyStopAndNeutral: () -> Unit,
    onSetVirtualObstacleDistanceMm: (Int) -> Unit,
    onClearAckLine: () -> Unit,
    onClearActionSelfTest: () -> Unit,
    onJumpToProtocolWizard: (ActionProtocolProfile) -> Unit,
    onMarkCompleted: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()

    // 凡是会让车运动的实验，必须勾选“我已架空”才能进入操作
    var isWheelLiftedChecked by remember(spec.id) { mutableStateOf(!spec.involvesMotion) }
    var continuousSendJob by remember { mutableStateOf<Job?>(null) }
    var isContinuousSending by remember { mutableStateOf(false) }

    fun stopAllPageSendingAndSendSafetyNeutral() {
        continuousSendJob?.cancel()
        continuousSendJob = null
        isContinuousSending = false
        onEmergencyStopAndNeutral()
    }

    // 离开实验页时自动停止持续发送并发 3 帧空档帧
    BackHandler {
        stopAllPageSendingAndSendSafetyNeutral()
        onBackToList()
    }

    DisposableEffect(spec.id) {
        onDispose {
            continuousSendJob?.cancel()
            continuousSendJob = null
            isContinuousSending = false
            onEmergencyStopAndNeutral()
        }
    }

    val isConnected = bleState.connectionStatus == BleConnectionStatus.CONNECTED
    val isBuiltinActive = activeProtocol is SelectedProtocol.BuiltinGamepad

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("lab_detail_screen_${spec.id}"),
        color = AppBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // 顶部固定栏（凡是会发送运动帧的实验页，页面顶部固定一个红色“急停”按钮）
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = CardBackground,
                border = BorderStroke(1.dp, CardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = {
                                stopAllPageSendingAndSendSafetyNeutral()
                                onBackToList()
                            },
                            modifier = Modifier.testTag("lab_detail_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回实验列表",
                                tint = TextPrimary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = spec.title,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val devName = bleState.connectedDeviceMac?.let { mac ->
                                    settings.macToNickname[mac]?.takeIf { it.isNotBlank() }
                                } ?: bleState.connectedDeviceName ?: "未连接"
                                Text(
                                    text = if (isConnected) "已连接：$devName" else "未连接小车",
                                    color = if (isConnected) SuccessGreen else WarnAmber,
                                    fontSize = 11.sp
                                )
                                if (isConnected && bleState.isVirtualDevice) {
                                    SimulatedBadge()
                                }
                            }
                        }
                    }

                    // 凡是会发送运动帧的实验页，页面顶部固定一个红色“急停”按钮
                    if (spec.involvesMotion) {
                        Button(
                            onClick = {
                                stopAllPageSendingAndSendSafetyNeutral()
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("lab_top_emergency_stop_btn"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = com.example.ui.theme.Theme.dg,
                                contentColor = com.example.ui.theme.EmergencyStopWhite
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp)
                        ) {
                            Text(
                                text = "急停",
                                color = com.example.ui.theme.EmergencyStopWhite,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp)
            ) {
                // 未连接或协议不匹配时的醒目引导条
                if (!isConnected || (spec.requiresBuiltinProtocol && !isBuiltinActive)) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lab_protocol_or_conn_banner"),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = WarnAmber.copy(alpha = 0.14f)),
                            border = BorderStroke(1.dp, WarnAmber)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (spec.requiresBuiltinProtocol && !isBuiltinActive) {
                                        "本实验使用标准协议，请先选择内置档案，或连接虚拟小车"
                                    } else {
                                        "当前尚未连接小车，可直接一键连接「虚拟小车」完成全部实验"
                                    },
                                    color = WarnAmber,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (spec.requiresBuiltinProtocol && !isBuiltinActive) {
                                        Button(
                                            onClick = onSwitchToBuiltinProtocol,
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("btn_lab_switch_builtin_protocol"),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = AccentSilver,
                                                contentColor = AppBackground
                                            )
                                        ) {
                                            Text("切换为内置档案", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        }
                                    }
                                    if (!isConnected) {
                                        Button(
                                            onClick = onConnectVirtualCar,
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("btn_lab_detail_connect_virtual"),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = WarnAmber,
                                                contentColor = AppBackground
                                            )
                                        ) {
                                            Text("连接虚拟小车", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 如果已连接虚拟小车且是运动类或声光实验，展示紧凑虚拟小车俯视图方便直观看到实验现象
                if (isConnected && bleState.isVirtualDevice) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = CardBackground),
                            border = BorderStroke(1.dp, CardBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                VirtualCarArenaCanvas(
                                    carState = virtualCarState,
                                    isCompactMiniView = true,
                                    modifier = Modifier.size(92.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "虚拟小车实时状态",
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        SimulatedBadge()
                                    }
                                    Text(
                                        text = "动作：${virtualCarState.motionNameZh} · 占空比：${virtualCarState.dutyCyclePercent}% · 喇叭：${if (virtualCarState.hornOn) "响" else "静"}",
                                        color = AccentSilver,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = "状态：${if (virtualCarState.isLocked) "已上锁（需空档帧解锁）" else "正常未锁"} · 停车原因：${virtualCarState.stopReasonZh}",
                                        color = if (virtualCarState.isLocked) WarnRed else TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // 1. 【目标】
                item {
                    SectionCard(
                        badge = "目标",
                        title = "实验目标",
                        content = spec.oneSentenceGoal
                    )
                }

                // 2. 【准备】（凡是会让车运动的实验，开头必须有醒目的提示“请先把小车架空，轮子离地”，并要求用户勾选“我已架空”才能进入操作）
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = CardBackground),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (spec.involvesMotion && !isWheelLiftedChecked) WarnRed else CardBorder
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (spec.involvesMotion) WarnRed.copy(alpha = 0.2f) else CardElevated
                                ) {
                                    Text(
                                        text = "准备",
                                        color = if (spec.involvesMotion) WarnRed else AccentSilver,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = "实验准备与安全检查",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }

                            if (spec.involvesMotion) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = WarnRed.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, WarnRed.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = "⚠ 请先把小车架空，轮子离地",
                                            color = WarnRed,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "本实验会向小车发送运动控制指令。为防止小车冲出桌面跌落，请先将小车底盘垫高架空，勾选下方确认框后方可操作步骤按钮。",
                                            color = TextPrimary,
                                            fontSize = 12.sp
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("lab_checkbox_wheel_lifted")
                                                .clickable { isWheelLiftedChecked = !isWheelLiftedChecked },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isWheelLiftedChecked,
                                                onCheckedChange = { isWheelLiftedChecked = it },
                                                colors = CheckboxDefaults.colors(
                                                    checkedColor = SuccessGreen,
                                                    checkmarkColor = AppBackground
                                                )
                                            )
                                            Text(
                                                text = "我已架空（轮子已离地，可以安全发送运动指令）",
                                                color = if (isWheelLiftedChecked) SuccessGreen else TextPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = spec.preparationText,
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }

                // 3. 【步骤】（根据实验 ID 渲染对应的互动实验台）
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = CardBackground),
                        border = BorderStroke(1.dp, AccentSilver.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = AccentSilver.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = "步骤",
                                        color = AccentSilver,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = "动手操作",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }

                            when (spec.id) {
                                1 -> Lab1HornExperimentContent(
                                    isConnected = isConnected,
                                    onConnectVirtualCar = onConnectVirtualCar,
                                    onSendRawFrame = onSendRawFrame
                                )
                                2 -> Lab2TelemetryExperimentContent(
                                    bleState = bleState,
                                    virtualCarState = virtualCarState,
                                    onConnectVirtualCar = onConnectVirtualCar,
                                    onSetVirtualObstacleDistanceMm = onSetVirtualObstacleDistanceMm
                                )
                                3 -> Lab3ManualFrameBuilderContent(
                                    enabledByWheelLift = isWheelLiftedChecked,
                                    bleState = bleState,
                                    settings = settings,
                                    virtualCarState = virtualCarState,
                                    onSendRawFrame = onSendRawFrame
                                )
                                4 -> Lab4SignalLossExperimentContent(
                                    enabledByWheelLift = isWheelLiftedChecked,
                                    bleState = bleState,
                                    virtualCarState = virtualCarState,
                                    isContinuousSending = isContinuousSending,
                                    onStartContinuousForward = { onTickSent ->
                                        continuousSendJob?.cancel()
                                        isContinuousSending = true
                                        val forward60 = byteArrayOf(
                                            0xDD.toByte(), 0x77.toByte(), 0x00, 60.toByte(), 0x00, 0x00, 0x00, 0x00
                                        )
                                        continuousSendJob = scope.launch {
                                            // 先发一帧空档帧确保未处于上锁状态
                                            onSendRawFrame(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                                            onTickSent()
                                            delay(50L)
                                            while (isActive) {
                                                onSendRawFrame(forward60)
                                                onTickSent()
                                                delay(50L)
                                            }
                                        }
                                    },
                                    onStopContinuousForward = {
                                        continuousSendJob?.cancel()
                                        continuousSendJob = null
                                        isContinuousSending = false
                                    },
                                    onSendSingleFrame = { frame ->
                                        onSendRawFrame(frame)
                                    }
                                )
                                5 -> Lab5IllegalFrameExperimentContent(
                                    enabledByWheelLift = isWheelLiftedChecked,
                                    bleState = bleState,
                                    virtualCarState = virtualCarState,
                                    onSendRawFrame = onSendRawFrame
                                )
                                6 -> Lab6ManagementCrcExperimentContent(
                                    bleState = bleState,
                                    onClearAckLine = onClearAckLine,
                                    onSendRawFrame = onSendRawFrame
                                )
                                7 -> Lab7ProtocolSelfCheckContent(
                                    enabledByWheelLift = isWheelLiftedChecked,
                                    bleState = bleState,
                                    settings = settings,
                                    activeProtocol = activeProtocol,
                                    virtualCarState = virtualCarState,
                                    onConnectVirtualCar = onConnectVirtualCar,
                                    onSelectCustomProtocol = onSelectCustomProtocol,
                                    onClearActionSelfTest = onClearActionSelfTest,
                                    onSendRawFrame = onSendRawFrame,
                                    onJumpToProtocolWizard = onJumpToProtocolWizard
                                )
                            }
                        }
                    }
                }

                // 4. 【预期现象】
                item {
                    SectionCard(
                        badge = "预期现象",
                        title = "应该看到的现象",
                        content = spec.expectedPhenomenon
                    )
                }

                // 5. 【原理说明】
                item {
                    SectionCard(
                        badge = "原理说明",
                        title = "背后的通信与控制原理",
                        content = spec.principleExplanation
                    )
                }

                // 6. 底部“我完成了”按钮
                item {
                    val alreadyDone = settings.completedLabIds.contains(spec.id)
                    Button(
                        onClick = {
                            stopAllPageSendingAndSendSafetyNeutral()
                            onMarkCompleted(spec.id)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("btn_lab_mark_completed"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SuccessGreen,
                            contentColor = AppBackground
                        )
                    ) {
                        Text(
                            text = if (alreadyDone) "我完成了（已记录完成 ✓）" else "我完成了",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    badge: String,
    title: String,
    content: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        border = BorderStroke(1.dp, CardBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = CardElevated
                ) {
                    Text(
                        text = badge,
                        color = AccentSilver,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = title,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Text(
                text = content,
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }
    }
}

/**
 * 实验 1：连接，让喇叭响一声
 * 先发 3 帧空档帧，再以 50ms 一帧连发约 300ms 的喇叭帧 DD 77 00 00 00 00 01 00，最后发空档帧。附数据分解表。
 */
@Composable
private fun Lab1HornExperimentContent(
    isConnected: Boolean,
    onConnectVirtualCar: () -> Unit,
    onSendRawFrame: (ByteArray) -> Boolean
) {
    val scope = rememberCoroutineScope()
    var isSendingHorn by remember { mutableStateOf(false) }
    var sendResultNote by remember { mutableStateOf<String?>(null) }

    val hornFrame = remember { GamepadFrameEngine.HORN_FRAME_BYTES }
    val dissection = remember {
        FrameDissector.dissect(
            bytes = hornFrame,
            activeProtocol = SelectedProtocol.BuiltinGamepad,
            carSpeedLimitL = 40
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "步骤 1：确保已连接小车（如未连真车，可点上方「连接虚拟小车」）。\n步骤 2：点击下方按钮发送 300ms 喇叭测试序列。",
            color = TextSecondary,
            fontSize = 13.sp
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    if (!isConnected) {
                        onConnectVirtualCar()
                    }
                    if (!isSendingHorn) {
                        isSendingHorn = true
                        sendResultNote = "正在发送：3 帧空档帧 → 6 帧喇叭帧(300ms) → 1 帧空档帧…"
                        scope.launch {
                            repeat(3) {
                                onSendRawFrame(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                                delay(50L)
                            }
                            repeat(6) {
                                onSendRawFrame(GamepadFrameEngine.HORN_FRAME_BYTES)
                                delay(50L)
                            }
                            onSendRawFrame(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                            isSendingHorn = false
                            sendResultNote = "✓ 已完成发送：DD 77 00 00 00 00 01 00（响 300ms 后自动恢复静音）"
                        }
                    }
                },
                enabled = !isSendingHorn,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_lab1_send_horn"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentSilver,
                    contentColor = AppBackground
                )
            ) {
                Text(
                    text = if (isSendingHorn) "正在鸣笛 (300ms)…" else "发送喇叭帧（响 300ms）",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (sendResultNote != null) {
            Text(
                text = sendResultNote!!,
                color = SuccessGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        FrameDissectorTableCard(
            result = dissection,
            directionLabel = "实验 1 喇叭控制帧"
        )
    }
}

/**
 * 实验 2：读懂小车的回传
 * 实时显示最近一行回传 T,1,...，以及被解析成中文的字段表（序号、模式、运动、占空比、距离、测距状态、停车原因、电池电压）
 */
@Composable
private fun Lab2TelemetryExperimentContent(
    bleState: BleManagerState,
    virtualCarState: VirtualCarState,
    onConnectVirtualCar: () -> Unit,
    onSetVirtualObstacleDistanceMm: (Int) -> Unit
) {
    val tel = bleState.latestTelemetry
    val rawLine = bleState.latestRawTelemetryLine ?: "等待小车上传 T,1,... 遥测行（每 200ms 一行）"

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (bleState.connectionStatus != BleConnectionStatus.CONNECTED) {
            Button(
                onClick = onConnectVirtualCar,
                modifier = Modifier.height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = WarnAmber,
                    contentColor = AppBackground
                )
            ) {
                Text("一键连接虚拟小车观察实时回传", fontWeight = FontWeight.Bold)
            }
        }

        // 最近一行原始回传文本
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = AppBackground,
            border = BorderStroke(1.dp, CardBorder)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("最近一行原始回传文本：", color = TextSecondary, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = rawLine,
                    color = AccentSilver,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("lab2_raw_telemetry_text")
                )
            }
        }

        // 如果连的是虚拟小车，提供超声波距离滑杆模拟“把手挡在超声波模块前面”
        if (bleState.isVirtualDevice && bleState.connectionStatus == BleConnectionStatus.CONNECTED) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = CardElevated
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "模拟手挡在超声波传感器前（虚拟距离）",
                            color = WarnAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${virtualCarState.obstacleDistanceMm} mm (${String.format("%.1f", virtualCarState.obstacleDistanceMm / 10f)} cm)",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Slider(
                        value = virtualCarState.obstacleDistanceMm.toFloat(),
                        onValueChange = { onSetVirtualObstacleDistanceMm(it.roundToInt()) },
                        valueRange = 20f..2000f,
                        colors = SliderDefaults.colors(
                            thumbColor = WarnAmber,
                            activeTrackColor = WarnAmber
                        )
                    )
                }
            }
        }

        // 解析成中文的 8 个字段表
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = AppBackground,
            border = BorderStroke(1.dp, CardBorder)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "遥测字段中文解析表",
                    color = AccentSilver,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
                val rows = listOf(
                    "1. 序号 (seq)" to (tel?.sequence?.toString() ?: "—"),
                    "2. 模式 (mode)" to (tel?.let { "${it.modeCode}（${it.modeNameZh}）" } ?: "—"),
                    "3. 运动 (motion)" to (tel?.let { "${it.motionCode}（${it.motionArrowAndNameZh.first} ${it.motionArrowAndNameZh.second}）" } ?: "—"),
                    "4. 占空比 (duty)" to (tel?.let { "${it.dutyCyclePercent}%" } ?: "—"),
                    "5. 距离 (dist)" to (tel?.let {
                        if (it.distanceMm == -1) "-1（无数据）"
                        else "${it.distanceMm} mm（约 ${String.format("%.1f", it.distanceMm / 10f)} cm）"
                    } ?: "—"),
                    "6. 测距状态" to (tel?.let { "${it.distanceStatus}（${it.distanceStatusZh}）" } ?: "—"),
                    "7. 停车原因" to (tel?.let { "${it.stopReasonCode}（${it.stopReasonZh}）" } ?: "—"),
                    "8. 电池电压" to (tel?.let {
                        if (it.batteryMv == -1) "-1（无数据）"
                        else "${it.batteryMv} mV（${String.format("%.2f", it.batteryMv / 1000f)} V）"
                    } ?: "—")
                )
                rows.forEach { (k, v) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = k, color = TextSecondary, fontSize = 12.sp)
                        Text(
                            text = v,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    HorizontalDivider(color = CardBorder.copy(alpha = 0.4f))
                }
            }
        }
    }
}

/**
 * 实验 3：一个控制帧是怎么拼出来的
 * X、Y 滑杆（-100..100）、A/B/C/D 四个开关，实时显示 8 个字节（X=-100 显示 9C）与数据分解、理论预期 vs 实际遥测、“按住发送”
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Lab3ManualFrameBuilderContent(
    enabledByWheelLift: Boolean,
    bleState: BleManagerState,
    settings: AppSettingsState,
    virtualCarState: VirtualCarState,
    onSendRawFrame: (ByteArray) -> Boolean
) {
    val scope = rememberCoroutineScope()
    var xVal by remember { mutableIntStateOf(0) }
    var yVal by remember { mutableIntStateOf(60) }
    var aOn by remember { mutableStateOf(false) }
    var bOn by remember { mutableStateOf(false) }
    var cOn by remember { mutableStateOf(false) }
    var dOn by remember { mutableStateOf(false) }
    var isHoldingSend by remember { mutableStateOf(false) }

    val effectiveL = if (bleState.isVirtualDevice) {
        virtualCarState.carSpeedLimitL.takeIf { it > 0 } ?: 40
    } else {
        settings.carSpeedLimitL.takeIf { it > 0 } ?: 40
    }

    val assembledBytes = remember(xVal, yVal, aOn, bOn, cOn, dOn) {
        byteArrayOf(
            0xDD.toByte(),
            0x77.toByte(),
            xVal.toByte(),
            yVal.toByte(),
            (if (aOn) 1 else 0).toByte(),
            (if (bOn) 1 else 0).toByte(),
            (if (cOn) 1 else 0).toByte(),
            (if (dOn) 1 else 0).toByte()
        )
    }

    val assembledHex = remember(assembledBytes) {
        ProtocolPayloadEncoder.toHexString(assembledBytes)
    }

    val dissection = remember(assembledBytes, effectiveL) {
        FrameDissector.dissect(
            bytes = assembledBytes,
            activeProtocol = SelectedProtocol.BuiltinGamepad,
            carSpeedLimitL = effectiveL
        )
    }

    // 计算理论预期方向与占空比：L × (max(|X|,|Y|) - 20) ÷ 80
    val (expectedDirZh, expectedDuty) = remember(xVal, yVal, aOn, bOn, effectiveL) {
        when {
            aOn && bOn -> "停止（A与B同为1）" to 0
            aOn -> "逆时针旋转" to effectiveL
            bOn -> "顺时针旋转" to effectiveL
            abs(xVal) <= 20 && abs(yVal) <= 20 -> "停止（死区内 ≤20）" to 0
            else -> {
                val dir = FrameDissector.sectorMotionName(xVal, yVal)
                val maxNorm = max(abs(xVal), abs(yVal))
                val duty = floor(effectiveL * (maxNorm - 20) / 80.0).toInt().coerceIn(0, 100)
                dir to duty
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 快捷预设按钮（方便一键验证 X=-100 显示 9C 等典型值）
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = { xVal = -100; yVal = 0; aOn = false; bOn = false },
                modifier = Modifier
                    .height(40.dp)
                    .testTag("btn_lab3_preset_x_minus_100"),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Text("设 X=−100 (9C)", color = AccentSilver, fontSize = 11.sp)
            }
            OutlinedButton(
                onClick = { xVal = 0; yVal = 60; aOn = false; bOn = false },
                modifier = Modifier.height(40.dp),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Text("设 Y=+60 (3C)", color = AccentSilver, fontSize = 11.sp)
            }
            OutlinedButton(
                onClick = { xVal = 0; yVal = 100; aOn = false; bOn = false },
                modifier = Modifier.height(40.dp),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Text("设 Y=+100 (64)", color = AccentSilver, fontSize = 11.sp)
            }
            OutlinedButton(
                onClick = { xVal = 0; yVal = 0; aOn = false; bOn = false; cOn = false; dOn = false },
                modifier = Modifier.height(40.dp),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Text("全部归零", color = TextSecondary, fontSize = 11.sp)
            }
        }

        // X 与 Y 滑杆
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("X（左右，右为正）：$xVal", color = TextPrimary, fontSize = 13.sp)
                Text(
                    text = String.format("补码字节：0x%02X", xVal.toByte().toInt() and 0xFF),
                    color = AccentSilver,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = xVal.toFloat(),
                onValueChange = { xVal = it.roundToInt().coerceIn(-100, 100) },
                valueRange = -100f..100f
            )
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Y（前后，前为正）：$yVal", color = TextPrimary, fontSize = 13.sp)
                Text(
                    text = String.format("补码字节：0x%02X", yVal.toByte().toInt() and 0xFF),
                    color = AccentSilver,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = yVal.toFloat(),
                onValueChange = { yVal = it.roundToInt().coerceIn(-100, 100) },
                valueRange = -100f..100f
            )
        }

        // A / B / C / D 四个开关
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            CompactBitSwitch("A 逆时针", aOn) { aOn = it }
            CompactBitSwitch("B 顺时针", bOn) { bOn = it }
            CompactBitSwitch("C 喇叭", cOn) { cOn = it }
            CompactBitSwitch("D 车灯", dOn) { dOn = it }
        }

        // 实时拼出的 8 字节高亮条
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = AppBackground,
            border = BorderStroke(1.dp, AccentSilver.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("当前拼出的 8 字节控制帧：", color = TextSecondary, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = assembledHex,
                    color = AccentSilver,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("lab3_assembled_hex_text")
                )
            }
        }

        // 理论预期 vs 实际遥测对比卡片
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = CardElevated
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("理论预期 (L=$effectiveL)", color = AccentSilver, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("方向：$expectedDirZh", color = TextPrimary, fontSize = 12.sp)
                    Text("占空比：$expectedDuty%", color = SuccessGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            val tel = bleState.latestTelemetry
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = CardElevated
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("实际遥测回传", color = AccentSilver, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "方向：${tel?.motionArrowAndNameZh?.second ?: "—"}",
                        color = TextPrimary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "占空比：${tel?.let { "${it.dutyCyclePercent}%" } ?: "—"}",
                        color = SuccessGreen,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 按住发送按钮（按住期间每 50ms 发一帧，松手发空档帧）
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("btn_lab3_hold_send")
                .pointerInput(enabledByWheelLift, assembledBytes) {
                    if (!enabledByWheelLift) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId = down.id
                        isHoldingSend = true
                        val job = scope.launch {
                            // 先发一帧空档帧确保解锁
                            onSendRawFrame(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                            delay(50L)
                            while (isActive) {
                                onSendRawFrame(assembledBytes)
                                delay(50L)
                            }
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.find { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                        }
                        job.cancel()
                        isHoldingSend = false
                        // 松手立刻发空档帧
                        onSendRawFrame(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                    }
                },
            shape = RoundedCornerShape(12.dp),
            color = when {
                !enabledByWheelLift -> CardElevated
                isHoldingSend -> SuccessGreen
                else -> AccentSilver
            }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = when {
                        !enabledByWheelLift -> "请先在上方勾选「我已架空」"
                        isHoldingSend -> "正在每 50ms 发送控制帧…（松手即发空档帧停止）"
                        else -> "按住发送（每 50ms 一帧，松手发空档帧）"
                    },
                    color = if (enabledByWheelLift) AppBackground else TextMuted,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }

        FrameDissectorTableCard(
            result = dissection,
            directionLabel = "实时拼装帧解剖"
        )
    }
}

@Composable
private fun CompactBitSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onCheckedChange(!checked) }
    ) {
        Text(
            text = "$label=${if (checked) "01" else "00"}",
            color = if (checked) AccentSilver else TextSecondary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

/**
 * 实验 4：丢信号保护
 * ① 开始持续发送前进帧(Y=60) → ② 停止发送 → ③ 观察距离上一帧时间进度条(500ms标红)和停车原因(3) → ④ 发一帧前进帧(不动) → ⑤ 发一帧空档帧再发前进帧(才动)
 */
@Composable
private fun Lab4SignalLossExperimentContent(
    enabledByWheelLift: Boolean,
    bleState: BleManagerState,
    virtualCarState: VirtualCarState,
    isContinuousSending: Boolean,
    onStartContinuousForward: (onTickSent: () -> Unit) -> Unit,
    onStopContinuousForward: () -> Unit,
    onSendSingleFrame: (ByteArray) -> Unit
) {
    var lastSentTimestampMs by remember { mutableLongStateOf(0L) }
    var elapsedSinceLastFrameMs by remember { mutableLongStateOf(0L) }
    var stepFeedbackText by remember { mutableStateOf("请按顺序点击步骤 ① → ② → ③ → ④ → ⑤ 观察丢信号保护与解锁。") }

    val forwardFrame60 = remember {
        byteArrayOf(0xDD.toByte(), 0x77.toByte(), 0x00, 60.toByte(), 0x00, 0x00, 0x00, 0x00)
    }
    val neutralFrame = remember { GamepadFrameEngine.NEUTRAL_FRAME_BYTES }

    LaunchedEffect(lastSentTimestampMs, isContinuousSending) {
        if (lastSentTimestampMs <= 0L) return@LaunchedEffect
        while (isActive) {
            val now = System.currentTimeMillis()
            elapsedSinceLastFrameMs = (now - lastSentTimestampMs).coerceAtLeast(0L)
            delay(30L)
        }
    }

    val isOver500ms = lastSentTimestampMs > 0L && elapsedSinceLastFrameMs >= 500L
    val progressFraction = (elapsedSinceLastFrameMs / 600f).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 距离上一帧时间进度条（走到 500ms 标红）
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = AppBackground,
            border = BorderStroke(1.dp, if (isOver500ms) WarnRed else CardBorder)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "距离上一帧的时间（阈值 500ms）：",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = if (lastSentTimestampMs == 0L) "尚未发送" else "${elapsedSinceLastFrameMs} ms",
                        color = if (isOver500ms) WarnRed else AccentSilver,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    color = if (isOver500ms) WarnRed else SuccessGreen,
                    trackColor = CardElevated
                )
                val stopReasonText = bleState.latestTelemetry?.let {
                    "${it.stopReasonCode}（${it.stopReasonZh}）"
                } ?: if (bleState.isVirtualDevice) {
                    "${virtualCarState.stopReasonCode}（${virtualCarState.stopReasonZh}）"
                } else "—"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "当前停车原因：$stopReasonText",
                        color = if (stopReasonText.startsWith("3")) WarnRed else TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                    if (isOver500ms) {
                        Text(
                            text = "≥ 500ms 本地计时到达，实际状态待核实",
                            color = WarnRed,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // 步骤 ① 与 ②
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    stepFeedbackText = "步骤 ①：正在每 50ms 持续发送前进帧 (Y=60)，小车正常前进。"
                    onStartContinuousForward {
                        lastSentTimestampMs = System.currentTimeMillis()
                    }
                },
                enabled = enabledByWheelLift && !isContinuousSending,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_lab4_start_continuous"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentSilver,
                    contentColor = AppBackground
                )
            ) {
                Text("① 持续发前进帧", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            Button(
                onClick = {
                    onStopContinuousForward()
                    lastSentTimestampMs = System.currentTimeMillis()
                    stepFeedbackText = "步骤 ②：已停止持续发送。请观察本地计时及车端回报；对应手动模式预期原因 3 并上锁，但需确认车轮实际已停。"
                },
                enabled = enabledByWheelLift && isContinuousSending,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_lab4_stop_sending"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = WarnAmber,
                    contentColor = AppBackground
                )
            ) {
                Text("② 停止发送", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        // 步骤 ④：发一帧前进帧（观察车不动）
        OutlinedButton(
            onClick = {
                onStopContinuousForward()
                onSendSingleFrame(forwardFrame60)
                lastSentTimestampMs = System.currentTimeMillis()
                stepFeedbackText = "步骤 ④：已单发一帧前进帧 (DD 77 00 3C 00 00 00 00) —— 若小车处于上锁状态，该帧被直接忽略，小车不动！"
            },
            enabled = enabledByWheelLift,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("btn_lab4_send_single_forward"),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, AccentSilver.copy(alpha = 0.6f))
        ) {
            Text("④ 发一帧前进帧（上锁时车不动）", color = AccentSilver, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }

        // 步骤 ⑤：发一帧空档帧解锁，再发一帧前进帧
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    onStopContinuousForward()
                    onSendSingleFrame(neutralFrame)
                    lastSentTimestampMs = System.currentTimeMillis()
                    stepFeedbackText = "步骤 ⑤-1：已请求发送全零空档帧 (DD 77 00 00 00 00 00 00)，请观察车端状态确认解锁，再尝试右侧「再发前进帧」。"
                },
                enabled = enabledByWheelLift,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_lab4_send_single_neutral"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SuccessGreen,
                    contentColor = AppBackground
                )
            ) {
                Text("⑤ 发一帧空档帧", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            Button(
                onClick = {
                    onSendSingleFrame(forwardFrame60)
                    lastSentTimestampMs = System.currentTimeMillis()
                    stepFeedbackText = "步骤 ⑤-2：已请求发送前进帧，请观察车端是否恢复前进。对应手动模式无有效控制超过 500ms 预计触发保护，必须核实实际状态。"
                },
                enabled = enabledByWheelLift,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_lab4_resume_forward"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentSilver,
                    contentColor = AppBackground
                )
            ) {
                Text("再发一帧前进帧", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        Text(
            text = stepFeedbackText,
            color = TextSecondary,
            fontSize = 12.sp
        )
    }
}

/**
 * 实验 5：非法帧会被忽略
 * 打开“允许非法值”（仅本实验可用），依次发送：A=2 的帧、X=120 的帧、帧头写错的帧；观察车和遥测没有任何反应。
 */
@Composable
private fun Lab5IllegalFrameExperimentContent(
    enabledByWheelLift: Boolean,
    bleState: BleManagerState,
    virtualCarState: VirtualCarState,
    onSendRawFrame: (ByteArray) -> Boolean
) {
    var allowIllegalValues by remember { mutableStateOf(true) }
    var lastSentIllegalBytes by remember {
        mutableStateOf(byteArrayOf(0xDD.toByte(), 0x77.toByte(), 0x00, 0x00, 0x02, 0x00, 0x00, 0x00))
    }
    var lastSentDesc by remember { mutableStateOf("尚未发送非法帧") }

    val dissection = remember(lastSentIllegalBytes) {
        FrameDissector.dissect(
            bytes = lastSentIllegalBytes,
            activeProtocol = SelectedProtocol.BuiltinGamepad,
            carSpeedLimitL = 40
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { allowIllegalValues = !allowIllegalValues },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "允许非法值（仅本实验可用）",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = "开启后允许构造并发送超出协议范围的字节",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
            Switch(
                checked = allowIllegalValues,
                onCheckedChange = { allowIllegalValues = it },
                modifier = Modifier.testTag("switch_lab5_allow_illegal")
            )
        }

        val buttonsEnabled = enabledByWheelLift && allowIllegalValues

        // 三个一键非法帧实验按钮
        Button(
            onClick = {
                val frame = byteArrayOf(0xDD.toByte(), 0x77.toByte(), 0x00, 0x3C, 0x02, 0x00, 0x00, 0x00)
                lastSentIllegalBytes = frame
                onSendRawFrame(frame)
                lastSentDesc = "已发送 A=2 的非法帧 (DD 77 00 3C 02 00 00 00) → 车端校验 A∉{0,1}，整帧丢弃"
            },
            enabled = buttonsEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("btn_lab5_send_a2"),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentSilver,
                contentColor = AppBackground
            )
        ) {
            Text("① 发送 A=2 的帧 (DD 77 00 3C 02 00 00 00)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }

        Button(
            onClick = {
                val frame = byteArrayOf(0xDD.toByte(), 0x77.toByte(), 120.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00)
                lastSentIllegalBytes = frame
                onSendRawFrame(frame)
                lastSentDesc = "已发送 X=120 的帧 (DD 77 78 00 00 00 00 00) → 车端校验 X>100，整帧丢弃"
            },
            enabled = buttonsEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("btn_lab5_send_x120"),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentSilver,
                contentColor = AppBackground
            )
        ) {
            Text("② 发送 X=120 的帧 (DD 77 78 00 00 00 00 00)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }

        Button(
            onClick = {
                val frame = byteArrayOf(0xAA.toByte(), 0x55.toByte(), 0x00, 0x3C, 0x00, 0x00, 0x00, 0x00)
                lastSentIllegalBytes = frame
                onSendRawFrame(frame)
                lastSentDesc = "已发送帧头写错的帧 (AA 55 00 3C 00 00 00 00) → 非 DD 77 帧头，直接忽略"
            },
            enabled = buttonsEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("btn_lab5_send_wrong_header"),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentSilver,
                contentColor = AppBackground
            )
        ) {
            Text("③ 发送帧头写错的帧 (AA 55 00 3C 00 00 00 00)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }

        Text(
            text = lastSentDesc,
            color = WarnAmber,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )

        val currentMotion = bleState.latestTelemetry?.motionArrowAndNameZh?.second
            ?: if (bleState.isVirtualDevice) virtualCarState.motionNameZh else "停止"
        val currentDuty = bleState.latestTelemetry?.dutyCyclePercent
            ?: if (bleState.isVirtualDevice) virtualCarState.dutyCyclePercent else 0

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = CardElevated
        ) {
            Text(
                text = "当前小车状态：动作 = $currentMotion，占空比 = ${currentDuty}%（非法帧不会改变小车状态）",
                color = SuccessGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(12.dp)
            )
        }

        FrameDissectorTableCard(
            result = dissection,
            directionLabel = "刚才构造的非法帧"
        )
    }
}

/**
 * 实验 6：管理帧与 CRC 校验
 * 本实验只允许发 OP=1（握手），不要提供切换模式、启动自动避障的入口。
 * 展示 CRC-8（多项式 0x07）实时计算、可展开逐字节计算过程、5 个标准测试向量校验，对比正确 CRC 应答 A,序号,1,0 与错误 CRC 无应答。
 */
@Composable
private fun Lab6ManagementCrcExperimentContent(
    bleState: BleManagerState,
    onClearAckLine: () -> Unit,
    onSendRawFrame: (ByteArray) -> Boolean
) {
    val scope = rememberCoroutineScope()
    // 严格遵守：本实验只允许发 OP=1（握手），ARG=0，绝不提供切换模式或自动避障入口
    val fixedOp = 1
    val fixedArg = 0
    var seqVal by remember { mutableIntStateOf(0) }
    var showStepByStepCrc by remember { mutableStateOf(false) }
    var showTestVectors by remember { mutableStateOf(true) }
    var lastSendStatusText by remember { mutableStateOf("点击下方按钮发送握手帧，观察小车应答。") }
    var waitingForWrongCrcTimeout by remember { mutableStateOf(false) }

    val first7Bytes = remember(seqVal) {
        byteArrayOf(
            0xDD.toByte(),
            0x78.toByte(),
            fixedOp.toByte(),
            (seqVal and 0xFF).toByte(),
            fixedArg.toByte(),
            0x00,
            0x00
        )
    }

    val (computedCrc, crcSteps) = remember(first7Bytes) {
        FrameDissector.computeCrc8WithSteps(first7Bytes, 7)
    }

    val validFrame8 = remember(first7Bytes, computedCrc) {
        first7Bytes + byteArrayOf(computedCrc.toByte())
    }
    val wrongCrcByte = remember(computedCrc) { (computedCrc xor 0xFF) and 0xFF }
    val wrongFrame8 = remember(first7Bytes, wrongCrcByte) {
        first7Bytes + byteArrayOf(wrongCrcByte.toByte())
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 管理帧编辑器（OP=1 握手固定，ARG=0 固定，SEQ 可调）
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = AppBackground,
            border = BorderStroke(1.dp, CardBorder)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("操作码 (OP)：1（握手，固定）", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("参数 (ARG)：0（固定）", color = TextSecondary, fontSize = 12.sp)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = String.format("序号 (SEQ)：%d (0x%02X)", seqVal, seqVal),
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { seqVal = (seqVal - 1).coerceIn(0, 255) },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("-1", color = AccentSilver, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { seqVal = (seqVal + 1).coerceIn(0, 255) },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("+1", color = AccentSilver, fontSize = 12.sp)
                        }
                    }
                }

                HorizontalDivider(color = CardBorder)

                Text(
                    text = "实时拼出的 8 字节握手管理帧：",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Text(
                    text = ProtocolPayloadEncoder.toHexString(validFrame8),
                    color = AccentSilver,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("lab6_valid_frame_hex")
                )
                Text(
                    text = String.format("实时算出的 CRC-8 (多项式 0x07)：0x%02X（十进制 %d）", computedCrc, computedCrc),
                    color = SuccessGreen,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }

        // 两个发送按钮：正确 CRC vs 故意算错 CRC
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    waitingForWrongCrcTimeout = false
                    onClearAckLine()
                    onSendRawFrame(validFrame8)
                    lastSendStatusText = String.format(
                        "已发送正确 CRC 握手帧 (%s)，期待应答：A,%d,1,0",
                        ProtocolPayloadEncoder.toHexString(validFrame8),
                        seqVal
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_lab6_send_valid_crc"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SuccessGreen,
                    contentColor = AppBackground
                )
            ) {
                Text("发送（正确 CRC）", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            Button(
                onClick = {
                    onClearAckLine()
                    onSendRawFrame(wrongFrame8)
                    waitingForWrongCrcTimeout = true
                    lastSendStatusText = String.format(
                        "已故意把 CRC 改为 0x%02X 发送 (%s)…",
                        wrongCrcByte,
                        ProtocolPayloadEncoder.toHexString(wrongFrame8)
                    )
                    scope.launch {
                        delay(350L)
                        if (waitingForWrongCrcTimeout && bleState.latestAckLine == null) {
                            lastSendStatusText = String.format(
                                "故意算错 CRC (0x%02X) 发送后：车端校验失败直接丢弃，没有收到任何应答！",
                                wrongCrcByte
                            )
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_lab6_send_wrong_crc"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = WarnAmber,
                    contentColor = AppBackground
                )
            ) {
                Text("故意算错 CRC 再发一次", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        // 应答观察面板
        val ackLine = bleState.latestAckLine
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = if (ackLine != null) SuccessGreen.copy(alpha = 0.14f) else CardElevated,
            border = BorderStroke(1.dp, if (ackLine != null) SuccessGreen else CardBorder)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = lastSendStatusText,
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (ackLine != null) {
                        "✓ 收到小车应答行：$ackLine"
                    } else {
                        "当前应答行：无应答"
                    },
                    color = if (ackLine != null) SuccessGreen else WarnAmber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("lab6_ack_result_text")
                )
            }
        }

        // 可展开：逐字节 CRC-8 计算过程
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(
                onClick = { showStepByStepCrc = !showStepByStepCrc },
                modifier = Modifier.testTag("btn_lab6_toggle_crc_steps")
            ) {
                Text(
                    text = if (showStepByStepCrc) "收起 CRC-8 逐字节计算过程" else "展开 CRC-8 逐字节计算过程",
                    color = AccentSilver,
                    fontSize = 12.sp
                )
            }
            TextButton(onClick = { showTestVectors = !showTestVectors }) {
                Text(
                    text = if (showTestVectors) "收起 5 个测试向量" else "查看 5 个测试向量",
                    color = AccentSilver,
                    fontSize = 12.sp
                )
            }
        }

        if (showStepByStepCrc) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = AppBackground,
                border = BorderStroke(1.dp, CardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "CRC-8 逐字节演算（多项式 0x07，初值 0x00）：",
                        color = AccentSilver,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    crcSteps.forEach { step ->
                        Text(
                            text = "字节 #${step.byteIndexOneBased} [${step.inputByteHex}]：初值 ${step.crcBeforeHex} ⊕ ${step.inputByteHex} = ${step.xorValueHex} → 8 次移位后 = ${step.crcAfter8ShiftsHex}",
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        if (showTestVectors) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = AppBackground,
                border = BorderStroke(1.dp, CardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "5 组标准测试向量自检（App 实时计算结果）：",
                        color = AccentSilver,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    FrameDissector.STANDARD_CRC8_TEST_VECTORS.forEach { vec ->
                        val actual = String.format("%02X", FrameDissector.computeCrc8(vec.bytes, 7))
                        val pass = actual == vec.expectedCrcHex
                        Text(
                            text = "${vec.input7BytesHex} → 算得 $actual（标准 ${vec.expectedCrcHex}） ${if (pass) "✓" else "✗"}",
                            color = if (pass) SuccessGreen else WarnRed,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

/**
 * 实验 7：我的协议自查（给用动作型档案的学生）
 * 选择自己的档案 → 连接虚拟小车 → 逐个点页面上每个动作的“发送”按钮 → 观察虚拟小车是否识别出对应动作；全部通过后，再连真车做一次协议向导。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Lab7ProtocolSelfCheckContent(
    enabledByWheelLift: Boolean,
    bleState: BleManagerState,
    settings: AppSettingsState,
    activeProtocol: SelectedProtocol,
    virtualCarState: VirtualCarState,
    onConnectVirtualCar: () -> Unit,
    onSelectCustomProtocol: (String) -> Unit,
    onClearActionSelfTest: () -> Unit,
    onSendRawFrame: (ByteArray) -> Boolean,
    onJumpToProtocolWizard: (ActionProtocolProfile) -> Unit
) {
    val customProfiles = settings.customProfiles
    val currentCustomProfile: ActionProtocolProfile? = when (activeProtocol) {
        is SelectedProtocol.CustomAction -> activeProtocol.profile
        is SelectedProtocol.BuiltinGamepad -> customProfiles.firstOrNull()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 步骤 1：选择学生自己的动作型档案
        Text(
            text = "步骤 1：选择你的动作型协议档案：",
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            customProfiles.forEach { prof ->
                val isSelected = (activeProtocol as? SelectedProtocol.CustomAction)?.profile?.id == prof.id
                Button(
                    onClick = { onSelectCustomProtocol(prof.id) },
                    modifier = Modifier.height(40.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) AccentSilver else CardElevated,
                        contentColor = if (isSelected) AppBackground else TextPrimary
                    )
                ) {
                    Text(prof.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 步骤 2：连接虚拟小车
        if (!bleState.isVirtualDevice || bleState.connectionStatus != BleConnectionStatus.CONNECTED) {
            Button(
                onClick = {
                    if (currentCustomProfile != null && activeProtocol !is SelectedProtocol.CustomAction) {
                        onSelectCustomProtocol(currentCustomProfile.id)
                    }
                    onConnectVirtualCar()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_lab7_connect_virtual"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = WarnAmber,
                    contentColor = AppBackground
                )
            ) {
                Text("步骤 2：点击连接虚拟小车开始自查", fontWeight = FontWeight.Bold)
            }
        }

        if (currentCustomProfile == null) {
            Text("暂无自定义动作协议档案，请先在蓝牙页协议管理中新建。", color = WarnAmber, fontSize = 12.sp)
        } else {
            val configuredActions = remember(currentCustomProfile) {
                ActionKey.entries.mapNotNull { k ->
                    val raw = currentCustomProfile.getAction(k)
                    if (!raw.isNullOrBlank()) k to raw else null
                }
            }

            val recognizedCounts = virtualCarState.recognizedActionCounts
            val recognizedActionCount = configuredActions.count { (k, _) ->
                (recognizedCounts[k.jsonKey] ?: 0) > 0
            }
            val allPassed = configuredActions.isNotEmpty() && recognizedActionCount == configuredActions.size

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "步骤 3：逐个点击「发送」自查（已识别 $recognizedActionCount / ${configuredActions.size}）",
                    color = if (allPassed) SuccessGreen else TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                TextButton(onClick = onClearActionSelfTest) {
                    Text("清零计数", color = TextSecondary, fontSize = 12.sp)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                configuredActions.forEach { (actionKey, rawVal) ->
                    val count = recognizedCounts[actionKey.jsonKey] ?: 0
                    val isRecognized = count > 0
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = AppBackground,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isRecognized) SuccessGreen.copy(alpha = 0.6f) else CardBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${actionKey.labelZh.replace("（必填）", "")}  [$rawVal]",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = if (isRecognized) "✓ 虚拟小车已识别 ($count 次)" else "待发送验证",
                                    color = if (isRecognized) SuccessGreen else TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                            Button(
                                onClick = {
                                    if (activeProtocol !is SelectedProtocol.CustomAction ||
                                        activeProtocol.profile.id != currentCustomProfile.id
                                    ) {
                                        onSelectCustomProtocol(currentCustomProfile.id)
                                    }
                                    if (!bleState.isVirtualDevice || bleState.connectionStatus != BleConnectionStatus.CONNECTED) {
                                        onConnectVirtualCar()
                                    }
                                    ProtocolPayloadEncoder.encodeAction(currentCustomProfile, rawVal)?.let { bytes ->
                                        onSendRawFrame(bytes)
                                    }
                                },
                                enabled = enabledByWheelLift,
                                modifier = Modifier
                                    .height(40.dp)
                                    .testTag("btn_lab7_send_${actionKey.jsonKey}"),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isRecognized) SuccessGreen else AccentSilver,
                                    contentColor = AppBackground
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp)
                            ) {
                                Text("发送", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (allPassed) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = SuccessGreen.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, SuccessGreen)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "🎉 全部已配置动作均被虚拟小车正确识别！现在可以连接真车做一次协议向导。",
                            color = SuccessGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        OutlinedButton(
                            onClick = { onJumpToProtocolWizard(currentCustomProfile) },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, SuccessGreen)
                        ) {
                            Text("去做真车四步协议向导", color = SuccessGreen, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
