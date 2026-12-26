package com.example.drive

import android.app.Activity
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.JoystickSessionState
import com.example.ble.BleConnectionStatus
import com.example.ble.BleManagerState
import com.example.ble.BlePacketLog
import com.example.ble.VirtualCarState
import com.example.data.AppSettingsState
import com.example.protocol.ActionKey
import com.example.protocol.FrameDissector
import com.example.protocol.ProtocolPayloadEncoder
import com.example.protocol.SelectedProtocol
import com.example.ui.FrameDissectorTableCard
import com.example.ui.components.AppDivider
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppTextActionButton
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateListOf
import com.example.ui.icons.AppIcons
import com.example.ui.theme.EmergencyStopWhite
import com.example.ui.theme.Theme
import com.example.vip.JoystickTrailPoint
import com.example.vip.drawCustomJoystickKnob
import com.example.vip.isSystemReduceMotionEnabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.hypot

/**
 * 3.2 摇杆页（横屏沉浸驾驶）：
 * - 进入摇杆页时隐藏底部导航栏与系统状态栏/导航栏
 * - 顶栏（44dp 高）：左侧返回箭头，中间状态文字（绿点+已连接·协议名称 或 灰点+未连接，13sp sub），右侧纯图标按钮「数据分解」「收发日志」
 * - 点「数据分解」从底部弹出半屏面板展示帧解剖表格，不在摇杆页常驻展开
 * - 摇杆底盘圆：card 填充，内圈 1dp ln 细环，中心十字参考线与死区虚线圆，不画 8 扇区分界线；手柄直径 84dp，ac 实心 + 6dp acs 外圈
 * - 中间状态区：顶部 13sp sub「当前动作」，下方 36sp Bold 动作名，再下方等宽字体最近发出内容（仅设置开启「数据分解」时显示），遥测紧凑单行 + 异常停车 dg 提示
 * - 右侧功能键：2×2 方形按钮（76dp，圆角 16dp，card 底，无边框，图标+12sp 名称，无副标题；未配置 40% 透明度且长按提示“协议里没有配置”）+ 下方 52dp 通栏 dg 实心「急停」
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoystickTabScreen(
    bleState: BleManagerState,
    virtualCarState: VirtualCarState,
    settings: AppSettingsState,
    activeProtocol: SelectedProtocol,
    sessionState: JoystickSessionState,
    hapticTickEvent: Long,
    isLowVoltageTriggered: Boolean = false,
    onStartSession: () -> Unit,
    onStopSession: () -> Unit,
    onJoystickVectorChanged: (Float, Float) -> Unit,
    onRotateButtonChanged: (Boolean, Boolean) -> Unit,
    onHornButtonChanged: (Boolean) -> Unit,
    onLightButtonClicked: () -> Unit,
    onEmergencyStopClicked: () -> Unit,
    onActionSpeedStepButton: (Boolean) -> Unit,
    onActionSpeedSliderChanged: (Int) -> Unit,
    onSelectSubMode: (Boolean) -> Unit = {},
    onConfirmFirstLineFollowDialog: () -> Unit = {},
    onStartLineFollowingClicked: () -> Unit = {},
    onStopLineFollowingClicked: () -> Unit = {},
    onBackFromJoystick: () -> Unit = {},
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    var showDissectSheet by remember { mutableStateOf(false) }
    var showLogSheet by remember { mutableStateOf(false) }
    var showLineFollowConfirmDialog by remember { mutableStateOf(false) }
    var nowClockMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // 隐藏系统状态栏和导航栏（横屏沉浸驾驶），离开时恢复
    DisposableEffect(view) {
        val activity = view.context as? Activity
        val window = activity?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowClockMs = System.currentTimeMillis()
            delay(500L)
        }
    }

    LaunchedEffect(hapticTickEvent) {
        if (hapticTickEvent > 0L && settings.hapticFeedbackEnabled) {
            runCatching {
                val vibrator = context.getSystemService(Vibrator::class.java)
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                } else {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onStartSession()
        onDispose {
            onStopSession()
        }
    }

    val isSimulatingVirtualCar = bleState.connectionStatus == BleConnectionStatus.CONNECTED && bleState.isVirtualDevice
    // 顶栏中间的〔手动 | 巡线〕分段开关在以下两种情况之一成立时显示：
    // 1. 使用内置手柄帧协议，且最近 3 秒内收到过 STC8L,1（非虚拟小车）
    // 2. 当前使用的是动作型协议，且 lineOn 和 lineOff 都已配置
    val isLineFollowEntryVisible = when (activeProtocol) {
        is SelectedProtocol.BuiltinGamepad ->
            bleState.connectionStatus == BleConnectionStatus.CONNECTED &&
                !bleState.isVirtualDevice &&
                bleState.lastLineFollowCapReceivedAtMs > 0L &&
                (nowClockMs - bleState.lastLineFollowCapReceivedAtMs <= 3000L)
        is SelectedProtocol.CustomAction ->
            activeProtocol.profile.hasValidLineFollowActions
    }

    LaunchedEffect(isLineFollowEntryVisible, sessionState.isLineFollowSubMode) {
        if (!isLineFollowEntryVisible && sessionState.isLineFollowSubMode) {
            onSelectSubMode(false)
        }
    }

    val handleRequestStartLineFollow = {
        if (!sessionState.hasConfirmedLineFollowDialogThisLaunch) {
            showLineFollowConfirmDialog = true
        } else {
            onStartLineFollowingClicked()
        }
    }

    val deadzoneFraction = when (activeProtocol) {
        is SelectedProtocol.BuiltinGamepad -> settings.appDeadzonePercent / 100f
        is SelectedProtocol.CustomAction -> ActionSectorDiscretizer.FIXED_DEADZONE
    }
    val reduceMotion = remember { isSystemReduceMotionEnabled(context) }
    val effectiveLightTrail = settings.vipJoystickLightTrail && !reduceMotion
    val effectiveBreathingGlow = settings.vipLightBreathingGlow && !reduceMotion

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("joystick_tab_root")
    ) {
        val isWideLandscape = maxWidth >= 500.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. 顶栏（44dp 高）
            JoystickTopBar(
                bleState = bleState,
                settings = settings,
                activeProtocol = activeProtocol,
                isLowVoltageTriggered = isLowVoltageTriggered,
                isLineFollowEntryVisible = isLineFollowEntryVisible,
                isLineFollowSubMode = sessionState.isLineFollowSubMode && isLineFollowEntryVisible,
                onSelectSubMode = onSelectSubMode,
                onBack = onBackFromJoystick,
                onOpenDissectSheet = { showDissectSheet = true },
                onOpenLogSheet = { showLogSheet = true }
            )

            // 2. 主操控区：巡线视图 vs 手动摇杆视图
            if (sessionState.isLineFollowSubMode && isLineFollowEntryVisible) {
                if (activeProtocol is SelectedProtocol.CustomAction) {
                    ActionProtocolLineFollowModeView(
                        profile = activeProtocol.profile,
                        sessionState = sessionState,
                        isSimulatingVirtualCar = isSimulatingVirtualCar,
                        virtualCarState = virtualCarState,
                        isWideLandscape = isWideLandscape,
                        onStartLineFollow = handleRequestStartLineFollow,
                        onStopLineFollow = onStopLineFollowingClicked,
                        onEmergencyStopClicked = onEmergencyStopClicked,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    LineFollowModeView(
                        bleState = bleState,
                        sessionState = sessionState,
                        nowClockMs = nowClockMs,
                        isWideLandscape = isWideLandscape,
                        onStartLineFollow = handleRequestStartLineFollow,
                        onStopLineFollow = onStopLineFollowingClicked,
                        onEmergencyStopClicked = onEmergencyStopClicked,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            } else if (isWideLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (settings.joystickOnLeft) {
                        Box(
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            JoystickOrDpadControl(
                                controlStyle = settings.controlStyle,
                                joystickShape = settings.vipJoystickShape,
                                enableLightTrail = effectiveLightTrail,
                                deadzone = deadzoneFraction,
                                emergencyLocked = sessionState.emergencyStopLocked,
                                onVectorChanged = onJoystickVectorChanged
                            )
                        }

                        CenterActionAndTelemetryArea(
                            bleState = bleState,
                            settings = settings,
                            activeProtocol = activeProtocol,
                            sessionState = sessionState,
                            isSimulatingVirtualCar = isSimulatingVirtualCar,
                            virtualCarState = virtualCarState,
                            nowClockMs = nowClockMs,
                            modifier = Modifier.weight(0.95f)
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            ControlButtonsSection(
                                activeProtocol = activeProtocol,
                                sessionState = sessionState,
                                enableBreathingGlow = effectiveBreathingGlow,
                                onRotateButtonChanged = onRotateButtonChanged,
                                onHornButtonChanged = onHornButtonChanged,
                                onLightButtonClicked = onLightButtonClicked,
                                onEmergencyStopClicked = onEmergencyStopClicked,
                                onActionSpeedStepButton = onActionSpeedStepButton,
                                onActionSpeedSliderChanged = onActionSpeedSliderChanged,
                                onUnconfiguredHint = onShowMessage
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            ControlButtonsSection(
                                activeProtocol = activeProtocol,
                                sessionState = sessionState,
                                enableBreathingGlow = effectiveBreathingGlow,
                                onRotateButtonChanged = onRotateButtonChanged,
                                onHornButtonChanged = onHornButtonChanged,
                                onLightButtonClicked = onLightButtonClicked,
                                onEmergencyStopClicked = onEmergencyStopClicked,
                                onActionSpeedStepButton = onActionSpeedStepButton,
                                onActionSpeedSliderChanged = onActionSpeedSliderChanged,
                                onUnconfiguredHint = onShowMessage
                            )
                        }

                        CenterActionAndTelemetryArea(
                            bleState = bleState,
                            settings = settings,
                            activeProtocol = activeProtocol,
                            sessionState = sessionState,
                            isSimulatingVirtualCar = isSimulatingVirtualCar,
                            virtualCarState = virtualCarState,
                            nowClockMs = nowClockMs,
                            modifier = Modifier.weight(0.95f)
                        )

                        Box(
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            JoystickOrDpadControl(
                                controlStyle = settings.controlStyle,
                                joystickShape = settings.vipJoystickShape,
                                enableLightTrail = effectiveLightTrail,
                                deadzone = deadzoneFraction,
                                emergencyLocked = sessionState.emergencyStopLocked,
                                onVectorChanged = onJoystickVectorChanged
                            )
                        }
                    }
                }
            } else {
                // 竖屏窄屏自适应排布
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CenterActionAndTelemetryArea(
                        bleState = bleState,
                        settings = settings,
                        activeProtocol = activeProtocol,
                        sessionState = sessionState,
                        isSimulatingVirtualCar = isSimulatingVirtualCar,
                        virtualCarState = virtualCarState,
                        nowClockMs = nowClockMs,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        JoystickOrDpadControl(
                            controlStyle = settings.controlStyle,
                            joystickShape = settings.vipJoystickShape,
                            enableLightTrail = effectiveLightTrail,
                            deadzone = deadzoneFraction,
                            emergencyLocked = sessionState.emergencyStopLocked,
                            onVectorChanged = onJoystickVectorChanged
                        )
                    }

                    ControlButtonsSection(
                        activeProtocol = activeProtocol,
                        sessionState = sessionState,
                        enableBreathingGlow = effectiveBreathingGlow,
                        onRotateButtonChanged = onRotateButtonChanged,
                        onHornButtonChanged = onHornButtonChanged,
                        onLightButtonClicked = onLightButtonClicked,
                        onEmergencyStopClicked = onEmergencyStopClicked,
                        onActionSpeedStepButton = onActionSpeedStepButton,
                        onActionSpeedSliderChanged = onActionSpeedSliderChanged,
                        onUnconfiguredHint = onShowMessage
                    )
                }
            }
        }
    }

    // 点「数据分解」从底部弹出半屏面板展示帧解剖表格，不在摇杆页常驻展开
    if (showDissectSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        val dissection = remember(sessionState.lastSentBytes, activeProtocol, settings.carSpeedLimitL) {
            FrameDissector.dissect(
                bytes = sessionState.lastSentBytes,
                activeProtocol = activeProtocol,
                directionLabel = "最近一次发出",
                carSpeedLimitL = settings.carSpeedLimitL
            )
        }
        ModalBottomSheet(
            onDismissRequest = { showDissectSheet = false },
            sheetState = sheetState,
            containerColor = Theme.card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "数据分解",
                        color = Theme.tx,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    AppTextActionButton(
                        text = "关闭",
                        onClick = { showDissectSheet = false }
                    )
                }
                FrameDissectorTableCard(
                    result = dissection,
                    compact = false
                )
            }
        }
    }

    // 点「收发日志」从底部弹出半屏面板
    if (showLogSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { showLogSheet = false },
            sheetState = sheetState,
            containerColor = Theme.card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "收发日志",
                        color = Theme.tx,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    AppTextActionButton(
                        text = "关闭",
                        onClick = { showLogSheet = false }
                    )
                }
                PacketLogSheetList(logs = bleState.packetLogs.take(30))
            }
        }
    }

    // 每个 App 启动周期第一次点「开始巡线」时弹出一次确认框
    if (showLineFollowConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showLineFollowConfirmDialog = false },
            containerColor = Theme.card,
            title = {
                Text(
                    text = "开始巡线前",
                    color = Theme.tx,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "请把小车放在黑线上，周围留出空间。巡线期间断开蓝牙或中断续期可能不会停车，巡线也不保证避障。随时准备按住车上 F1 停车，并确认车轮静止。",
                    color = Theme.tx,
                    fontSize = 15.sp
                )
            },
            dismissButton = {
                AppTextActionButton(
                    text = "取消",
                    onClick = { showLineFollowConfirmDialog = false },
                    modifier = Modifier.testTag("btn_line_follow_confirm_cancel")
                )
            },
            confirmButton = {
                AppTextActionButton(
                    text = "开始",
                    onClick = {
                        showLineFollowConfirmDialog = false
                        onConfirmFirstLineFollowDialog()
                        onStartLineFollowingClicked()
                    },
                    modifier = Modifier.testTag("btn_line_follow_confirm_start")
                )
            }
        )
    }
}

@Composable
private fun JoystickTopBar(
    bleState: BleManagerState,
    settings: AppSettingsState,
    activeProtocol: SelectedProtocol,
    isLowVoltageTriggered: Boolean,
    isLineFollowEntryVisible: Boolean,
    isLineFollowSubMode: Boolean,
    onSelectSubMode: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenDissectSheet: () -> Unit,
    onOpenLogSheet: () -> Unit
) {
    val isConnected = bleState.connectionStatus == BleConnectionStatus.CONNECTED
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .size(48.dp)
                .testTag("btn_joystick_back")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                tint = Theme.tx
            )
        }

        if (isLineFollowEntryVisible) {
            // 巡线入口可见时：在顶栏中间放两档分段开关〔手动 | 巡线〕（选中项 ac 实心底 + onAc 字），原来的连接状态缩短为「绿点 + 电池图标和电压」
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    com.example.ui.components.AppConnectionStatusDot(
                        status = bleState.connectionStatus,
                        coreSize = 8.dp
                    )
                    com.example.ui.components.AppCarBatteryVoltageIndicator(
                        smoothedVolts = bleState.smoothedBatteryVolts,
                        thresholdV = settings.lowVoltageThresholdV,
                        forceDangerColor = isLowVoltageTriggered
                    )
                }

                JoystickSubModeSegmentedControl(
                    isLineFollowSelected = isLineFollowSubMode,
                    onSelectSubMode = onSelectSubMode
                )
            }
        } else {
            // 中间状态文字（呼吸绿点 +「已连接 · 协议名称」+ 电池图标与电压，或灰点 +「未连接」，13sp sub）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.example.ui.components.AppConnectionStatusDot(
                    status = bleState.connectionStatus,
                    coreSize = 8.dp
                )
                Text(
                    text = if (isConnected) {
                        "已连接 · ${activeProtocol.displayName}"
                    } else {
                        "未连接"
                    },
                    color = Theme.sub,
                    fontSize = 13.sp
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
        }

        // 右侧两个纯图标按钮：「数据分解」和「收发日志」
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onOpenDissectSheet,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("btn_toggle_joystick_dissect")
            ) {
                Icon(
                    imageVector = AppIcons.DataDissect,
                    contentDescription = "数据分解",
                    tint = Theme.tx,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onOpenLogSheet,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("btn_toggle_debug_log")
            ) {
                Icon(
                    imageVector = AppIcons.RecordTimeline,
                    contentDescription = "收发日志",
                    tint = Theme.tx,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun JoystickSubModeSegmentedControl(
    isLineFollowSelected: Boolean,
    onSelectSubMode: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Theme.card)
            .border(width = 1.dp, color = Theme.ln, shape = RoundedCornerShape(10.dp))
            .padding(2.dp)
            .testTag("joystick_submode_segmented"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val manualSelected = !isLineFollowSelected
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (manualSelected) Theme.ac else Theme.card)
                .clickable { onSelectSubMode(false) }
                .padding(horizontal = 14.dp, vertical = 5.dp)
                .testTag("seg_btn_manual"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "手动",
                color = if (manualSelected) Theme.onAc else Theme.sub,
                fontSize = 13.sp,
                fontWeight = if (manualSelected) FontWeight.Bold else FontWeight.Normal
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isLineFollowSelected) Theme.ac else Theme.card)
                .clickable { onSelectSubMode(true) }
                .padding(horizontal = 14.dp, vertical = 5.dp)
                .testTag("seg_btn_line_follow"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "巡线",
                color = if (isLineFollowSelected) Theme.onAc else Theme.sub,
                fontSize = 13.sp,
                fontWeight = if (isLineFollowSelected) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

/**
 * 第 2 节：巡线界面（横屏，分为左、中、右三列）：
 * - 左侧：5 路传感器（横向 5 个圆点 L0..L4，直径 44dp，间距 12dp；压黑线=tx 实心圆，未压=ln 细线空心圆；预热 mask=-1 时虚线空心圆）
 * - 中间：状态与原因（13sp sub「巡线状态」、36sp Bold 状态名、13sp 停车或故障原因、13sp sub「动力 32% · 距离 45 cm」）
 * - 右侧：操作按钮（上方 76dp「开始巡线」或 dg 描边「停止巡线」，下方 52dp 通栏「急停」；不显示摇杆、旋转、喇叭、车灯按钮）
 */
@Composable
private fun LineFollowModeView(
    bleState: BleManagerState,
    sessionState: JoystickSessionState,
    nowClockMs: Long,
    isWideLandscape: Boolean,
    onStartLineFollow: () -> Unit,
    onStopLineFollow: () -> Unit,
    onEmergencyStopClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lfTelemetry = bleState.latestLineFollowTelemetry
    val carTelemetry = bleState.latestTelemetry
    val isCarTelemetryFresh = bleState.connectionStatus == BleConnectionStatus.CONNECTED &&
        carTelemetry != null &&
        (nowClockMs - carTelemetry.receivedAtMs <= 3000L)

    val isRunning = if (lfTelemetry != null && (nowClockMs - lfTelemetry.receivedAtMs <= 2000L)) {
        lfTelemetry.isRunningState || sessionState.isLineFollowRunning
    } else {
        sessionState.isLineFollowRunning
    }

    val stateNameZh = when {
        lfTelemetry != null -> lfTelemetry.stateNameZh
        sessionState.isLineFollowRunning -> "本地记录运行（未获遥测）"
        else -> "状态未确认"
    }

    // 停车或故障原因（只在停下时显示，故障时用 dg 色）
    val stopReasonPair: Pair<String, Boolean>? = if (!isRunning) {
        when {
            !sessionState.lineFollowCustomReasonText.isNullOrBlank() ->
                sessionState.lineFollowCustomReasonText to true
            lfTelemetry != null && lfTelemetry.isStoppedState && lfTelemetry.reasonCode != 0 ->
                lfTelemetry.reasonZh to lfTelemetry.isFaultOrAbnormalReason
            else -> null
        }
    } else {
        null
    }

    if (isWideLandscape) {
        Row(
            modifier = modifier.testTag("line_follow_mode_view"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧：5 路传感器
            Box(
                modifier = Modifier
                    .weight(1.05f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                LineFollowSensorRow(sensorMask = lfTelemetry?.sensorMask ?: 0)
            }

            // 中间：状态与原因
            LineFollowCenterStatusColumn(
                stateNameZh = stateNameZh,
                stopReasonPair = stopReasonPair,
                isCarTelemetryFresh = isCarTelemetryFresh,
                dutyCyclePercent = carTelemetry?.dutyCyclePercent ?: 0,
                distanceText = carTelemetry?.distanceValidCm?.let {
                    String.format(Locale.US, "%.0f cm", it)
                } ?: (carTelemetry?.distanceStatusZh ?: "无数据"),
                modifier = Modifier.weight(0.95f)
            )

            // 右侧：操作按钮
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                LineFollowActionButtonsColumn(
                    isRunning = isRunning,
                    isTransitioning = sessionState.isLineFollowTransitioning,
                    onStartLineFollow = onStartLineFollow,
                    onStopLineFollow = onStopLineFollow,
                    onEmergencyStopClicked = onEmergencyStopClicked
                )
            }
        }
    } else {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .testTag("line_follow_mode_view"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LineFollowCenterStatusColumn(
                stateNameZh = stateNameZh,
                stopReasonPair = stopReasonPair,
                isCarTelemetryFresh = isCarTelemetryFresh,
                dutyCyclePercent = carTelemetry?.dutyCyclePercent ?: 0,
                distanceText = carTelemetry?.distanceValidCm?.let {
                    String.format(Locale.US, "%.0f cm", it)
                } ?: (carTelemetry?.distanceStatusZh ?: "无数据"),
                modifier = Modifier.fillMaxWidth()
            )
            LineFollowSensorRow(sensorMask = lfTelemetry?.sensorMask ?: 0)
            LineFollowActionButtonsColumn(
                isRunning = isRunning,
                isTransitioning = sessionState.isLineFollowTransitioning,
                onStartLineFollow = onStartLineFollow,
                onStopLineFollow = onStopLineFollow,
                onEmergencyStopClicked = onEmergencyStopClicked
            )
        }
    }
}

@Composable
private fun LineFollowSensorRow(
    sensorMask: Int
) {
    val isWarmingUp = sensorMask == -1
    val txColor = Theme.tx
    val lnColor = Theme.ln

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .testTag("line_follow_sensor_row"),
        contentAlignment = Alignment.Center
    ) {
        val baseDiameter = 44.dp
        val baseSpacing = 12.dp
        val idealTotalWidth = baseDiameter * 5 + baseSpacing * 4 // 268.dp
        val scale = if (maxWidth > 0.dp && maxWidth < idealTotalWidth) {
            (maxWidth / idealTotalWidth).coerceIn(0.45f, 1f)
        } else {
            1f
        }
        val circleDiameter = baseDiameter * scale
        val circleSpacing = baseSpacing * scale

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(circleSpacing, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (index in 0..4) {
                    val isLit = !isWarmingUp && sensorMask in 0..31 && ((sensorMask shr index) and 1) == 1
                    Canvas(
                        modifier = Modifier
                            .requiredSize(circleDiameter)
                            .testTag("line_follow_sensor_L$index")
                    ) {
                        val strokePx = 1.5.dp.toPx()
                        val outerRadius = size.minDimension / 2f
                        val strokeRadius = (size.minDimension - strokePx) / 2f
                        when {
                            isWarmingUp -> {
                                drawCircle(
                                    color = lnColor,
                                    radius = strokeRadius,
                                    center = center,
                                    style = Stroke(
                                        width = strokePx,
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                                    )
                                )
                            }
                            isLit -> {
                                drawCircle(
                                    color = txColor,
                                    radius = outerRadius,
                                    center = center
                                )
                            }
                            else -> {
                                drawCircle(
                                    color = lnColor,
                                    radius = strokeRadius,
                                    center = center,
                                    style = Stroke(width = strokePx)
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = if (isWarmingUp) "传感器预热中" else "传感器（实心 = 黑线）",
                color = Theme.sub,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("line_follow_sensor_caption")
            )
        }
    }
}

@Composable
private fun LineFollowCenterStatusColumn(
    stateNameZh: String,
    stopReasonPair: Pair<String, Boolean>?,
    isCarTelemetryFresh: Boolean,
    dutyCyclePercent: Int,
    distanceText: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(horizontal = 4.dp)
            .testTag("line_follow_center_status"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "巡线状态（最近上报或本地记录）",
            color = Theme.sub,
            fontSize = 13.sp
        )

        Text(
            text = stateNameZh,
            color = Theme.tx,
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("line_follow_state_name_text")
        )

        if (stopReasonPair != null) {
            val (reasonText, isFault) = stopReasonPair
            Text(
                text = reasonText,
                color = if (isFault) Theme.dg else Theme.sub,
                fontSize = 13.sp,
                fontWeight = if (isFault) FontWeight.Bold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("line_follow_reason_text")
            )
        }

        if (isCarTelemetryFresh) {
            Text(
                text = "动力 ${dutyCyclePercent}% · 距离 $distanceText",
                color = Theme.sub,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("line_follow_telemetry_text")
            )
        }
    }
}

@Composable
private fun LineFollowActionButtonsColumn(
    isRunning: Boolean,
    isTransitioning: Boolean,
    onStartLineFollow: () -> Unit,
    onStopLineFollow: () -> Unit,
    onEmergencyStopClicked: () -> Unit
) {
    Column(
        modifier = Modifier.width(164.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isRunning) {
            OutlinedButton(
                onClick = onStopLineFollow,
                enabled = !isTransitioning,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .testTag("btn_stop_line_follow"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, Theme.dg),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Theme.card,
                    contentColor = Theme.dg
                )
            ) {
                Text(
                    text = "停止巡线",
                    color = Theme.dg,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        } else {
            Button(
                onClick = onStartLineFollow,
                enabled = !isTransitioning,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .testTag("btn_start_line_follow"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Theme.ac,
                    contentColor = Theme.onAc
                )
            ) {
                Text(
                    text = "开始巡线",
                    color = Theme.onAc,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        }

        // 下方保留原有的通栏「急停」按钮（样式与手动时完全一致）
        Button(
            onClick = onEmergencyStopClicked,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("btn_emergency_stop"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Theme.dg,
                contentColor = EmergencyStopWhite
            )
        ) {
            Text(
                text = "急停",
                color = EmergencyStopWhite,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        }
    }
}

/**
 * 动作型协议的巡线界面（第 4 节）：
 * - 不显示 5 个传感器圆点、不显示摇杆、旋转、喇叭、车灯按钮
 * - 中间：
 *   - 13sp sub「巡线」
 *   - 下方 36sp Bold 状态名：「未开始」或「已开启」
 *   - 再下方一行 13sp sub 说明：「状态以小车为准（这个协议没有回传）」
 *   - 再下方一行等宽小字显示最近一次发出的内容
 * - 右侧：
 *   - 一个大按钮（高度 76dp，占满右侧宽度）：未开始时显示 ac 实心底「开始巡线」；已开启时显示 dg 描边 + dg 字「停止巡线」
 *   - 下方保留通栏「急停」按钮（白色文字，dg 底，和手动模式一致）
 */
@Composable
private fun ActionProtocolLineFollowModeView(
    profile: com.example.protocol.ActionProtocolProfile,
    sessionState: JoystickSessionState,
    isSimulatingVirtualCar: Boolean,
    virtualCarState: VirtualCarState,
    isWideLandscape: Boolean,
    onStartLineFollow: () -> Unit,
    onStopLineFollow: () -> Unit,
    onEmergencyStopClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRunning = sessionState.isLineFollowRunning
    val stateNameZh = if (isRunning) "已开启" else "未开始"

    val normalizedHex = if (sessionState.lastSentBytes.isNotEmpty()) {
        ProtocolPayloadEncoder.toHexString(sessionState.lastSentBytes)
    } else {
        sessionState.lastSentHex.trim().replace(Regex("\\s+"), " ").ifBlank { "—" }
    }
    val isAscii = profile.format.equals("ascii", ignoreCase = true)
    val sentLine = if (isAscii && sessionState.lastSentBytes.isNotEmpty()) {
        val dotText = ProtocolPayloadEncoder.toDotAscii(sessionState.lastSentBytes)
        "发出 $normalizedHex · $dotText"
    } else if (isAscii && normalizedHex != "—") {
        val parsed = ProtocolPayloadEncoder.parseHexBytes(normalizedHex)
        if (parsed != null && parsed.isNotEmpty()) {
            "发出 ${ProtocolPayloadEncoder.toHexString(parsed)} · ${ProtocolPayloadEncoder.toDotAscii(parsed)}"
        } else {
            "发出 $normalizedHex"
        }
    } else {
        "发出 $normalizedHex"
    }

    if (isWideLandscape) {
        Row(
            modifier = modifier.testTag("action_line_follow_mode_view"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 中间状态区（占据左侧与中间空间，居中展示）
            ActionProtocolLineFollowCenterColumn(
                stateNameZh = stateNameZh,
                sentLine = sentLine,
                isSimulatingVirtualCar = isSimulatingVirtualCar,
                virtualRecognitionSummary = virtualCarState.lastReceivedCommandSummary,
                modifier = Modifier.weight(2f)
            )

            // 右侧操作按钮
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                LineFollowActionButtonsColumn(
                    isRunning = isRunning,
                    isTransitioning = false,
                    onStartLineFollow = onStartLineFollow,
                    onStopLineFollow = onStopLineFollow,
                    onEmergencyStopClicked = onEmergencyStopClicked
                )
            }
        }
    } else {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .testTag("action_line_follow_mode_view"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ActionProtocolLineFollowCenterColumn(
                stateNameZh = stateNameZh,
                sentLine = sentLine,
                isSimulatingVirtualCar = isSimulatingVirtualCar,
                virtualRecognitionSummary = virtualCarState.lastReceivedCommandSummary,
                modifier = Modifier.fillMaxWidth()
            )
            LineFollowActionButtonsColumn(
                isRunning = isRunning,
                isTransitioning = false,
                onStartLineFollow = onStartLineFollow,
                onStopLineFollow = onStopLineFollow,
                onEmergencyStopClicked = onEmergencyStopClicked
            )
        }
    }
}

@Composable
private fun ActionProtocolLineFollowCenterColumn(
    stateNameZh: String,
    sentLine: String,
    isSimulatingVirtualCar: Boolean,
    virtualRecognitionSummary: String,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Column(
        modifier = modifier
            .padding(horizontal = 4.dp)
            .testTag("action_line_follow_center_status"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "巡线",
            color = Theme.sub,
            fontSize = 13.sp
        )

        Text(
            text = stateNameZh,
            color = Theme.tx,
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("action_line_follow_state_name_text")
        )

        Text(
            text = "状态以小车为准（这个协议没有回传）",
            color = Theme.sub,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("action_line_follow_no_telemetry_hint")
        )

        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val maxWidthPx = constraints.maxWidth
            val width13Px = remember(sentLine) {
                textMeasurer.measure(
                    text = sentLine,
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    maxLines = 1,
                    softWrap = false
                ).size.width
            }
            val chosenFontSize = if (maxWidthPx in 1 until width13Px) 12.sp else 13.sp

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = sentLine,
                    color = Theme.ac,
                    fontSize = chosenFontSize,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("action_line_follow_sent_line_text")
                )
            }
        }

        if (isSimulatingVirtualCar && virtualRecognitionSummary.isNotBlank() && virtualRecognitionSummary != "—") {
            Text(
                text = "[模拟] $virtualRecognitionSummary",
                color = Theme.ok,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("action_line_follow_virtual_recognition_text")
            )
        }
    }
}

@Composable
private fun CenterActionAndTelemetryArea(
    bleState: BleManagerState,
    settings: AppSettingsState,
    activeProtocol: SelectedProtocol,
    sessionState: JoystickSessionState,
    isSimulatingVirtualCar: Boolean,
    virtualCarState: VirtualCarState,
    nowClockMs: Long,
    modifier: Modifier = Modifier
) {
    val telemetry = bleState.latestTelemetry
    val isTelemetryFresh = bleState.connectionStatus == BleConnectionStatus.CONNECTED &&
        telemetry != null &&
        (nowClockMs - telemetry.receivedAtMs <= 3000L)

    val panelTag = when (activeProtocol) {
        is SelectedProtocol.BuiltinGamepad -> "gamepad_telemetry_panel"
        is SelectedProtocol.CustomAction -> "action_protocol_info_panel"
    }

    Column(
        modifier = modifier
            .padding(horizontal = 4.dp)
            .testTag(panelTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "当前动作",
            color = Theme.sub,
            fontSize = 13.sp
        )

        Text(
            text = sessionState.currentActionNameZh,
            color = Theme.tx,
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        // 再下方一行等宽字体显示最近一次发出的内容，仅在设置里开启「数据分解」时显示：
        // - 内置手柄帧协议只显示十六进制（字节之间留一个空格）
        // - 动作型协议（ASCII）显示“十六进制 + 文本”，不可见字符用 · 代替
        // - 13sp 等宽字体单行不换行；放不下缩小到 12sp，仍放不下横向滚动
        if (settings.teachingDissectDefaultExpanded) {
            val normalizedHex = if (sessionState.lastSentBytes.isNotEmpty()) {
                ProtocolPayloadEncoder.toHexString(sessionState.lastSentBytes)
            } else {
                sessionState.lastSentHex.trim().replace(Regex("\\s+"), " ").ifBlank { "—" }
            }
            val sentLine = when (activeProtocol) {
                is SelectedProtocol.BuiltinGamepad -> "发出 $normalizedHex"
                is SelectedProtocol.CustomAction -> {
                    val isAscii = activeProtocol.profile.format.equals("ascii", ignoreCase = true)
                    if (isAscii && sessionState.lastSentBytes.isNotEmpty()) {
                        val dotText = ProtocolPayloadEncoder.toDotAscii(sessionState.lastSentBytes)
                        "发出 $normalizedHex · $dotText"
                    } else if (isAscii && normalizedHex != "—") {
                        val parsed = ProtocolPayloadEncoder.parseHexBytes(normalizedHex)
                        if (parsed != null && parsed.isNotEmpty()) {
                            "发出 ${ProtocolPayloadEncoder.toHexString(parsed)} · ${ProtocolPayloadEncoder.toDotAscii(parsed)}"
                        } else {
                            "发出 $normalizedHex"
                        }
                    } else {
                        "发出 $normalizedHex"
                    }
                }
            }

            val textMeasurer = rememberTextMeasurer()
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val maxWidthPx = constraints.maxWidth
                val width13Px = remember(sentLine) {
                    textMeasurer.measure(
                        text = sentLine,
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1,
                        softWrap = false
                    ).size.width
                }
                val chosenFontSize = if (maxWidthPx in 1 until width13Px) 12.sp else 13.sp

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = sentLine,
                        color = Theme.ac,
                        fontSize = chosenFontSize,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("joystick_sent_line_text")
                    )
                }
            }
        }

        // 手柄帧协议收到遥测时，在下方用一行紧凑文字显示：动力 32% · 距离 45 cm（13sp sub，不再重复电压）
        if (activeProtocol is SelectedProtocol.BuiltinGamepad) {
            if (isTelemetryFresh && telemetry != null) {
                val distStr = telemetry.distanceValidCm?.let {
                    String.format(Locale.US, "%.0f cm", it)
                } ?: telemetry.distanceStatusZh
                Text(
                    text = "动力 ${telemetry.dutyCyclePercent}% · 距离 $distStr",
                    color = Theme.sub,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }

            // 异常停车或急停时多显示一行 dg 色提示
            val stopAlertText = when {
                sessionState.emergencyStopLocked -> "手机端控制已锁定，再点一次解除；请确认车辆已停"
                sessionState.lockedReturnToCenterHint -> "请确认车辆已停，将摇杆回中再起步"
                isTelemetryFresh && telemetry != null && telemetry.stopReasonCode != 0 ->
                    telemetry.stopReasonZh
                else -> null
            }
            if (!stopAlertText.isNullOrBlank()) {
                Text(
                    text = stopAlertText,
                    color = Theme.dg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            // 动作协议的异常或未配置提示
            val actionAlert = when {
                sessionState.emergencyStopLocked -> "手机端控制已锁定，再点一次解除；请确认车辆已停"
                !sessionState.unconfiguredDirectionHint.isNullOrBlank() -> sessionState.unconfiguredDirectionHint
                else -> null
            }
            if (!actionAlert.isNullOrBlank()) {
                Text(
                    text = actionAlert,
                    color = Theme.dg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }

        // 连接了虚拟小车时提供紧凑俯视图预览
        if (isSimulatingVirtualCar) {
            VirtualCarArenaCanvas(
                carState = virtualCarState,
                compact = true,
                modifier = Modifier
                    .size(width = 128.dp, height = 84.dp)
                    .testTag("joystick_virtual_car_mini_arena")
            )
        }
    }
}

@Composable
private fun PacketLogSheetList(logs: List<BlePacketLog>) {
    if (logs.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("暂无收发记录", color = Theme.sub, fontSize = 13.sp)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(logs, key = { it.id }) { item ->
                val prefix = if (item.isTx) "TX →" else "RX ←"
                val simPrefix = if (item.isSimulated) "[模拟] " else ""
                val color = if (item.isTx) Theme.ac else Theme.ok
                Text(
                    text = "$simPrefix$prefix [${item.hex}]  \"${item.text}\"",
                    color = color,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun JoystickOrDpadControl(
    controlStyle: String,
    joystickShape: String,
    enableLightTrail: Boolean,
    deadzone: Float,
    emergencyLocked: Boolean,
    onVectorChanged: (Float, Float) -> Unit
) {
    if (controlStyle == "dpad") {
        EightWayDpadView(
            emergencyLocked = emergencyLocked,
            onVectorChanged = onVectorChanged
        )
    } else {
        SpringJoystickView(
            joystickShape = joystickShape,
            enableLightTrail = enableLightTrail,
            deadzone = deadzone,
            emergencyLocked = emergencyLocked,
            onVectorChanged = onVectorChanged
        )
    }
}

/**
 * 3.2 左侧摇杆：
 * - 占满左半屏高度（最大约 250dp）
 * - 底盘圆：填充 card，内圈 1dp ln 细环，画中心十字参考线与死区虚线圆，不画 8 扇区分界线
 * - 手柄：直径 84dp，ac 实心 + 外圈 6dp 的 acs 浅环（支持 VIP 光尾渐隐轨迹）
 */
@Composable
private fun SpringJoystickView(
    joystickShape: String,
    enableLightTrail: Boolean,
    deadzone: Float,
    emergencyLocked: Boolean,
    onVectorChanged: (Float, Float) -> Unit
) {
    val scope = rememberCoroutineScope()
    val knobPos = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val trailPoints = remember { mutableStateListOf<JoystickTrailPoint>() }

    LaunchedEffect(emergencyLocked) {
        if (emergencyLocked) {
            knobPos.snapTo(Offset.Zero)
            trailPoints.clear()
            onVectorChanged(0f, 0f)
        }
    }

    LaunchedEffect(enableLightTrail) {
        if (enableLightTrail) {
            while (isActive) {
                val now = System.currentTimeMillis()
                while (trailPoints.isNotEmpty() && now - trailPoints.first().timestampMs > 300L) {
                    trailPoints.removeAt(0)
                }
                delay(24L)
            }
        } else {
            trailPoints.clear()
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val diameter: Dp = min(maxWidth, maxHeight).coerceIn(170.dp, 250.dp)
        val cardColor = Theme.card
        val lnColor = Theme.ln
        val acColor = Theme.ac
        val onAcColor = Theme.onAc
        val acsColor = Theme.acs
        val dgColor = Theme.dg

        Canvas(
            modifier = Modifier
                .size(diameter)
                .testTag("virtual_joystick_canvas")
                .pointerInput(emergencyLocked, enableLightTrail) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId = down.id
                        val centerPx = Offset(size.width / 2f, size.height / 2f)
                        val maxRadiusPx = (size.width / 2f) * 0.78f

                        fun updateFromOffset(rawPos: Offset) {
                            if (emergencyLocked) {
                                onVectorChanged(0f, 0f)
                                return
                            }
                            val dx = rawPos.x - centerPx.x
                            val dy = centerPx.y - rawPos.y
                            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                            val clampedDist = dist.coerceAtMost(maxRadiusPx)
                            val scale = if (dist > 1e-4f) clampedDist / dist else 0f
                            val nx = ((dx * scale) / maxRadiusPx).coerceIn(-1f, 1f)
                            val ny = ((dy * scale) / maxRadiusPx).coerceIn(-1f, 1f)

                            if (enableLightTrail) {
                                trailPoints.add(JoystickTrailPoint(nx, ny, System.currentTimeMillis()))
                                while (trailPoints.size > 20) {
                                    trailPoints.removeAt(0)
                                }
                            }

                            scope.launch {
                                knobPos.snapTo(Offset(nx, ny))
                            }
                            onVectorChanged(nx, ny)
                        }

                        updateFromOffset(down.position)

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.find { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            updateFromOffset(change.position)
                            change.consume()
                        }

                        onVectorChanged(0f, 0f)
                        scope.launch {
                            knobPos.animateTo(
                                targetValue = Offset.Zero,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessHigh
                                )
                            )
                        }
                    }
                }
        ) {
            val baseRadius = (size.minDimension / 2f) * 0.82f
            val knobRadius = 42.dp.toPx().coerceAtMost(baseRadius * 0.42f) // 直径 84dp
            val outerRingWidth = 6.dp.toPx()

            // 底盘圆：填充 card，内圈 1dp ln 细环
            drawCircle(
                color = cardColor,
                radius = baseRadius,
                center = center
            )
            drawCircle(
                color = lnColor,
                radius = baseRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // 中心十字参考线（不画 8 扇区分界线）
            drawLine(
                color = lnColor,
                start = Offset(center.x - baseRadius * 0.85f, center.y),
                end = Offset(center.x + baseRadius * 0.85f, center.y),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = lnColor,
                start = Offset(center.x, center.y - baseRadius * 0.85f),
                end = Offset(center.x, center.y + baseRadius * 0.85f),
                strokeWidth = 1.dp.toPx()
            )

            // 死区虚线圆
            drawCircle(
                color = lnColor,
                radius = baseRadius * deadzone.coerceIn(0.05f, 0.35f),
                center = center,
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                )
            )

            val maxTravel = (baseRadius - knobRadius * 0.6f).coerceAtLeast(10f)

            // 光尾渐隐光迹（约 300ms 渐隐，最多保留最近 20 个点，颜色用 ac）
            if (enableLightTrail && trailPoints.isNotEmpty()) {
                val nowMs = System.currentTimeMillis()
                trailPoints.forEach { pt ->
                    val age = (nowMs - pt.timestampMs).coerceIn(0L, 300L)
                    val ratio = (1f - age / 300f).coerceIn(0f, 1f)
                    if (ratio > 0.04f) {
                        val trailOffset = Offset(
                            x = center.x + pt.normX * maxTravel,
                            y = center.y - pt.normY * maxTravel
                        )
                        drawCircle(
                            color = acColor.copy(alpha = ratio * 0.42f),
                            radius = knobRadius * (0.32f + 0.52f * ratio),
                            center = trailOffset
                        )
                    }
                }
            }

            val currentKnobCenter = Offset(
                x = center.x + knobPos.value.x * maxTravel,
                y = center.y - knobPos.value.y * maxTravel
            )

            // 手柄外圈 6dp 的 acs 浅环
            drawCircle(
                color = acsColor,
                radius = knobRadius + outerRingWidth,
                center = currentKnobCenter
            )

            // 手柄主体：直径 84dp，ac 实心（支持 VIP 自定义摇杆形状）
            drawCustomJoystickKnob(
                shapeId = joystickShape,
                knobCenter = currentKnobCenter,
                knobRadius = knobRadius,
                mainColor = if (emergencyLocked) dgColor else acColor,
                innerColor = onAcColor
            )
        }
    }
}

@Composable
private fun EightWayDpadView(
    emergencyLocked: Boolean,
    onVectorChanged: (Float, Float) -> Unit
) {
    val dirs = listOf(
        Triple("↖", -0.85f, 0.85f),
        Triple("↑", 0f, 1f),
        Triple("↗", 0.85f, 0.85f),
        Triple("←", -1f, 0f),
        Triple("●", 0f, 0f),
        Triple("→", 1f, 0f),
        Triple("↙", -0.85f, -0.85f),
        Triple("↓", 0f, -1f),
        Triple("↘", 0.85f, -0.85f)
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        for (row in 0 until 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0 until 3) {
                    val (label, vx, vy) = dirs[row * 3 + col]
                    val isCenter = vx == 0f && vy == 0f
                    SquareHoldableTile(
                        label = label,
                        icon = null,
                        configured = !isCenter,
                        emergencyLocked = emergencyLocked,
                        modifier = Modifier.size(62.dp),
                        testTag = "dpad_btn_${row}_$col",
                        onPressChanged = { pressed ->
                            if (pressed) onVectorChanged(vx, vy) else onVectorChanged(0f, 0f)
                        },
                        onUnconfiguredLongClick = {}
                    )
                }
            }
        }
    }
}

/**
 * 3.2 右侧功能键：
 * - 上方 2×2 方形按钮（76dp，圆角 16dp，card 底，不加边框）：上方图标 + 下方 12sp 名称，依次为 逆时针、顺时针、喇叭、灯
 * - 「灯」开启时按钮底变为 ac 实心、图标与文字变为 onAc
 * - 删掉按钮上的小字副标题
 * - 动作协议中未配置的按钮透明度 40% 且不可点，长按提示“协议里没有配置”
 * - 下方通栏「急停」按钮：高度 52dp，圆角 14dp，dg 实心底 + onAc 17sp Bold 文字「急停」，不加副标题
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ControlButtonsSection(
    activeProtocol: SelectedProtocol,
    sessionState: JoystickSessionState,
    enableBreathingGlow: Boolean,
    onRotateButtonChanged: (Boolean, Boolean) -> Unit,
    onHornButtonChanged: (Boolean) -> Unit,
    onLightButtonClicked: () -> Unit,
    onEmergencyStopClicked: () -> Unit,
    onActionSpeedStepButton: (Boolean) -> Unit,
    onActionSpeedSliderChanged: (Int) -> Unit,
    onUnconfiguredHint: (String) -> Unit
) {
    val actionProfile = (activeProtocol as? SelectedProtocol.CustomAction)?.profile

    val canRotateLeft = actionProfile == null || !actionProfile.getAction(ActionKey.ROTATE_LEFT).isNullOrBlank()
    val canRotateRight = actionProfile == null || !actionProfile.getAction(ActionKey.ROTATE_RIGHT).isNullOrBlank()
    val canHorn = actionProfile == null || !actionProfile.getAction(ActionKey.HORN_ON).isNullOrBlank()
    val canLight = actionProfile == null ||
        !actionProfile.getAction(ActionKey.LIGHT_TOGGLE).isNullOrBlank() ||
        !actionProfile.getAction(ActionKey.LIGHT_ON).isNullOrBlank() ||
        !actionProfile.getAction(ActionKey.LIGHT_OFF).isNullOrBlank()

    val hasSpeedUpDown = actionProfile != null && (
        !actionProfile.getAction(ActionKey.SPEED_UP).isNullOrBlank() ||
            !actionProfile.getAction(ActionKey.SPEED_DOWN).isNullOrBlank()
        )
    val speedTemplate = actionProfile?.speed

    val breathingTransition = rememberInfiniteTransition(label = "light_btn_breathing")
    val breathingAlpha by breathingTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lightBreathingAlpha"
    )

    Column(
        modifier = Modifier.width(164.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 第 1 排：逆时针、顺时针
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
        ) {
            SquareHoldableTile(
                label = "逆时针",
                icon = AppIcons.RotateCcw,
                configured = canRotateLeft,
                emergencyLocked = sessionState.emergencyStopLocked,
                modifier = Modifier.size(76.dp),
                testTag = "btn_rotate_ccw",
                onPressChanged = { pressed -> onRotateButtonChanged(true, pressed) },
                onUnconfiguredLongClick = { onUnconfiguredHint("协议里没有配置") }
            )

            SquareHoldableTile(
                label = "顺时针",
                icon = AppIcons.RotateCw,
                configured = canRotateRight,
                emergencyLocked = sessionState.emergencyStopLocked,
                modifier = Modifier.size(76.dp),
                testTag = "btn_rotate_cw",
                onPressChanged = { pressed -> onRotateButtonChanged(false, pressed) },
                onUnconfiguredLongClick = { onUnconfiguredHint("协议里没有配置") }
            )
        }

        // 第 2 排：喇叭、灯
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
        ) {
            SquareHoldableTile(
                label = "喇叭",
                icon = AppIcons.Horn,
                configured = canHorn,
                emergencyLocked = sessionState.emergencyStopLocked,
                modifier = Modifier.size(76.dp),
                testTag = "btn_horn",
                onPressChanged = onHornButtonChanged,
                onUnconfiguredLongClick = { onUnconfiguredHint("协议里没有配置") }
            )

            // 灯：点击切换，开启时 ac 实心底 + onAc 图标与文字；开启“灯的呼吸光”时外圈画 1.5s 周期呼吸光晕
            val isLightActive = canLight && sessionState.estimatedLightOn
            val lightBg = if (isLightActive) Theme.ac else Theme.card
            val lightContent = if (isLightActive) Theme.onAc else Theme.tx
            val acGlowColor = Theme.ac

            Box(
                modifier = Modifier.size(76.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isLightActive && enableBreathingGlow) {
                    Canvas(modifier = Modifier.size(86.dp)) {
                        drawRoundRect(
                            color = acGlowColor.copy(alpha = breathingAlpha),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx(), 20.dp.toPx())
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .alpha(if (canLight) 1f else 0.4f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(lightBg)
                        .testTag("btn_light_toggle")
                        .combinedClickable(
                            onClick = {
                                if (canLight && !sessionState.emergencyStopLocked) {
                                    onLightButtonClicked()
                                }
                            },
                            onLongClick = {
                                if (!canLight) {
                                    onUnconfiguredHint("协议里没有配置")
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Lightbulb,
                            contentDescription = "灯",
                            tint = lightContent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "灯",
                            color = if (isLightActive) Theme.onAc else Theme.sub,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // 下方通栏「急停」按钮：高度 52dp，圆角 14dp，dg 实心底 + 固定纯白 #FFFFFF 17sp Bold 文字「急停」，不加副标题
        Button(
            onClick = onEmergencyStopClicked,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("btn_emergency_stop"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Theme.dg,
                contentColor = EmergencyStopWhite
            )
        ) {
            Text(
                text = if (sessionState.emergencyStopLocked) "解除急停" else "急停",
                color = EmergencyStopWhite,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        }

        // 动作型档案可选加速/减速与档位
        if (hasSpeedUpDown && actionProfile != null) {
            val hasUp = !actionProfile.getAction(ActionKey.SPEED_UP).isNullOrBlank()
            val hasDown = !actionProfile.getAction(ActionKey.SPEED_DOWN).isNullOrBlank()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AppTextActionButton(
                    text = "减速",
                    enabled = hasDown && !sessionState.emergencyStopLocked,
                    onClick = { onActionSpeedStepButton(false) },
                    modifier = Modifier.testTag("btn_action_speed_down")
                )
                AppTextActionButton(
                    text = "加速",
                    enabled = hasUp && !sessionState.emergencyStopLocked,
                    onClick = { onActionSpeedStepButton(true) },
                    modifier = Modifier.testTag("btn_action_speed_up")
                )
            }
        }

        if (speedTemplate != null) {
            AppSectionCard {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("档位", color = Theme.sub, fontSize = 12.sp)
                        Text(
                            text = "${sessionState.currentSpeedStep}",
                            color = Theme.ac,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    val rangeSpan = (speedTemplate.max - speedTemplate.min).coerceAtLeast(1)
                    Slider(
                        value = sessionState.currentSpeedStep.toFloat(),
                        onValueChange = { onActionSpeedSliderChanged(it.toInt()) },
                        valueRange = speedTemplate.min.toFloat()..speedTemplate.max.toFloat(),
                        steps = (rangeSpan - 1).coerceAtLeast(0),
                        colors = SliderDefaults.colors(
                            thumbColor = Theme.ac,
                            activeTrackColor = Theme.ac
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SquareHoldableTile(
    label: String,
    icon: ImageVector?,
    configured: Boolean,
    emergencyLocked: Boolean,
    modifier: Modifier = Modifier,
    testTag: String,
    onPressChanged: (Boolean) -> Unit,
    onUnconfiguredLongClick: () -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    val enabled = configured && !emergencyLocked

    val bgColor = if (isPressed && enabled) Theme.ac else Theme.card
    val iconColor = if (isPressed && enabled) Theme.onAc else Theme.tx
    val labelColor = if (isPressed && enabled) Theme.onAc else Theme.sub

    val gestureModifier = if (configured) {
        Modifier.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val id = down.id
                isPressed = true
                onPressChanged(true)
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.find { it.id == id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    change.consume()
                }
                isPressed = false
                onPressChanged(false)
            }
        }
    } else {
        Modifier.combinedClickable(
            onClick = {},
            onLongClick = onUnconfiguredLongClick
        )
    }

    Box(
        modifier = modifier
            .alpha(if (configured) 1f else 0.4f)
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .testTag(testTag)
            .then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = label,
                color = if (icon == null) iconColor else labelColor,
                fontSize = if (icon == null) 16.sp else 12.sp,
                fontWeight = if (icon == null) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}
