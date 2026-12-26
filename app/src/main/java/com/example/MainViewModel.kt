package com.example

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ble.BleCharacteristicInfo
import com.example.ble.BleConnectionStatus
import com.example.ble.BleManager
import com.example.ble.BleManagerState
import com.example.ble.ManagementAck
import com.example.ble.ManagementFrameBuilder
import com.example.ble.VIRTUAL_CAR_MAC
import com.example.ble.VirtualCarState
import com.example.data.AppPreferencesRepository
import com.example.data.AppSettingsState
import com.example.data.HornSynthesizer
import com.example.debug.DebugHexCodec
import com.example.debug.DebugKeypadButton
import com.example.debug.DebugSerialChunk
import com.example.debug.DebugTab
import com.example.debug.EchoCheckStatus
import com.example.debug.RecordFilterMode
import com.example.drive.ActionSectorDiscretizer
import com.example.drive.GamepadFrameEngine
import com.example.protocol.ActionKey
import com.example.protocol.ActionProtocolProfile
import com.example.protocol.BUILTIN_GAMEPAD_PROTOCOL_ID
import com.example.protocol.ProtocolPayloadEncoder
import com.example.protocol.ProtocolValidator
import com.example.protocol.SelectedProtocol
import com.example.vip.DrivingReportRecord
import com.example.vip.ReportDirectionKey
import com.example.vip.VipMedalEvaluator
import com.example.vip.VipMedalStatus
import com.example.vip.VipTitleEvaluator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot

enum class AppMode(val routeKey: String, val titleZh: String) {
    MODE_SELECT("mode_select", "模式选择"),
    DRIVE("drive", "驾驶模式"),
    DEBUG("debug", "调试模式"),
    LAB("lab", "课堂实验")
}

enum class DriveTab(val labelZh: String) {
    BLE("蓝牙"),
    JOYSTICK("摇杆"),
    SETTINGS("设置"),
    VIP("VIP")
}

sealed class DriveSubScreen {
    data object MainTabs : DriveSubScreen()
    data object ProtocolList : DriveSubScreen()
    data class ProtocolEdit(val profile: ActionProtocolProfile, val isNew: Boolean) : DriveSubScreen()
    data class ProtocolWizard(val initialProfile: ActionProtocolProfile, val isNew: Boolean) : DriveSubScreen()
    data object VirtualCarConsole : DriveSubScreen()
}

data class JoystickSessionState(
    val isJoystickPageActive: Boolean = false,
    val normX: Float = 0f,
    val normY: Float = 0f,
    val rotateCcwPressed: Boolean = false,
    val rotateCwPressed: Boolean = false,
    val hornPressed: Boolean = false,
    val emergencyStopLocked: Boolean = false,
    val estimatedLightOn: Boolean = false,
    val lastSentHex: String = "—",
    val lastSentText: String = "—",
    val lastSentBytes: ByteArray = ByteArray(0),
    val currentActionNameZh: String = "停止",
    val unconfiguredDirectionHint: String? = null,
    val lockedReturnToCenterHint: Boolean = false,
    val actualSendHz: Int = 0,
    val currentSpeedStep: Int = 0,
    val actionLightAlternatingOn: Boolean = false,
    val isLineFollowSubMode: Boolean = false,
    val isLineFollowRunning: Boolean = false,
    val isLineFollowTransitioning: Boolean = false,
    val lineFollowSessionId: Int = -1,
    val lineFollowCustomReasonText: String? = null,
    val hasConfirmedLineFollowDialogThisLaunch: Boolean = false
)

data class DebugSessionState(
    val rxSegments: List<DebugSerialChunk> = emptyList(),
    val rxTotalBytes: Long = 0L,
    val isRxPaused: Boolean = false,
    val isRxHexMode: Boolean = false,
    val parseTelemetryCardEnabled: Boolean = false,
    val lastSentDisplaySummary: String = "—",
    val lastSentRawBytes: ByteArray = ByteArray(0),
    val lastReceivedRawBytes: ByteArray = ByteArray(0),
    val echoStatus: EchoCheckStatus = EchoCheckStatus.IDLE,
    val latchedButtonIds: Set<String> = emptySet(),
    val recordFilter: RecordFilterMode = RecordFilterMode.ALL
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val repository = AppPreferencesRepository(application.applicationContext)
    private val hornSynthesizer = HornSynthesizer(viewModelScope)

    val bleManager = BleManager(
        context = application.applicationContext,
        onStandardCarRecognized = { mac ->
            handleStandardCarRecognized(mac)
        },
        onRawRxChunk = { bytes, isSimulated ->
            handleDebugRawRxChunk(bytes, isSimulated)
        }
    )

    val settingsState: StateFlow<AppSettingsState> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettingsState()
    )

    val bleState: StateFlow<BleManagerState> = bleManager.state
    val virtualCarState: StateFlow<VirtualCarState> = bleManager.virtualCarSimulator.state

    // 冷启动开屏状态（只在冷启动播放一次）
    private val _showSplash = MutableStateFlow(true)
    val showSplash: StateFlow<Boolean> = _showSplash.asStateFlow()

    private val _currentMode = MutableStateFlow(AppMode.MODE_SELECT)
    val currentMode: StateFlow<AppMode> = _currentMode.asStateFlow()

    private val _currentDriveTab = MutableStateFlow(DriveTab.BLE)
    val currentDriveTab: StateFlow<DriveTab> = _currentDriveTab.asStateFlow()
    private var previousNonJoystickDriveTab: DriveTab = DriveTab.BLE

    private val _driveSubScreen = MutableStateFlow<DriveSubScreen>(DriveSubScreen.MainTabs)
    val driveSubScreen: StateFlow<DriveSubScreen> = _driveSubScreen.asStateFlow()

    private val _currentDebugTab = MutableStateFlow(DebugTab.SERIAL)
    val currentDebugTab: StateFlow<DebugTab> = _currentDebugTab.asStateFlow()

    private val _debugSession = MutableStateFlow(DebugSessionState())
    val debugSession: StateFlow<DebugSessionState> = _debugSession.asStateFlow()

    // 本次运行是否已确认过“请先把小车架空，轮子离地”
    private val _hasConfirmedWheelLiftThisSession = MutableStateFlow(false)
    val hasConfirmedWheelLiftThisSession: StateFlow<Boolean> = _hasConfirmedWheelLiftThisSession.asStateFlow()

    private val _uiToastBanner = MutableStateFlow<String?>(null)
    val uiToastBanner: StateFlow<String?> = _uiToastBanner.asStateFlow()

    private val _newlyUnlockedTitleBanner = MutableStateFlow<String?>(null)
    val newlyUnlockedTitleBanner: StateFlow<String?> = _newlyUnlockedTitleBanner.asStateFlow()

    // 顶部 2 秒自动收起的勋章解锁浮层提示（不挡急停按钮、不拦截手势）
    private val _newlyUnlockedMedalToast = MutableStateFlow<VipMedalStatus?>(null)
    val newlyUnlockedMedalToast: StateFlow<VipMedalStatus?> = _newlyUnlockedMedalToast.asStateFlow()
    private var medalToastDismissJob: Job? = null

    // 低电压提醒（App 内顶部横幅 8 秒自动收起 + 保持红色状态 + 200ms 震动事件）
    private val _lowVoltageBannerText = MutableStateFlow<String?>(null)
    val lowVoltageBannerText: StateFlow<String?> = _lowVoltageBannerText.asStateFlow()
    private val _isLowVoltageTriggered = MutableStateFlow(false)
    val isLowVoltageTriggered: StateFlow<Boolean> = _isLowVoltageTriggered.asStateFlow()
    private val _lowVoltageVibrateEvent = MutableStateFlow(0L)
    val lowVoltageVibrateEvent: StateFlow<Long> = _lowVoltageVibrateEvent.asStateFlow()
    private var lowVoltageBannerAutoDismissJob: Job? = null
    private var belowThresholdAccumulatedMs: Long = 0L
    private var aboveRecoveryAccumulatedMs: Long = 0L
    private var hasTriggeredLowVoltageThisCycle: Boolean = false

    private val _joystickSession = MutableStateFlow(JoystickSessionState())
    val joystickSession: StateFlow<JoystickSessionState> = _joystickSession.asStateFlow()

    // 当前生效的协议档案（按当前连接设备 MAC 优先，否则取默认）
    val activeProtocol: StateFlow<SelectedProtocol> = combine(
        settingsState,
        bleState
    ) { settings, ble ->
        val mac = ble.connectedDeviceMac
        val targetId = if (!mac.isNullOrBlank() && settings.macToProtocolId.containsKey(mac)) {
            settings.macToProtocolId[mac] ?: settings.defaultProtocolId
        } else {
            settings.defaultProtocolId
        }
        if (targetId == BUILTIN_GAMEPAD_PROTOCOL_ID) {
            SelectedProtocol.BuiltinGamepad
        } else {
            val found = settings.customProfiles.find { it.id == targetId }
            if (found != null) {
                SelectedProtocol.CustomAction(found)
            } else {
                SelectedProtocol.BuiltinGamepad
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SelectedProtocol.BuiltinGamepad
    )

    private val gamepadEngine = GamepadFrameEngine()
    private val actionDiscretizer = ActionSectorDiscretizer()

    private var gamepadHeartbeatJob: Job? = null
    private var lineFollowControlJob: Job? = null
    private var lineFollowRenewalJob: Job? = null
    private var managementSeqCounter: Int = (0..255).random()
    private var actionRepeatJob: Job? = null
    private var trialSendJob: Job? = null
    private var findCarJob: Job? = null
    private var debugSendJob: Job? = null
    private var echoCheckJob: Job? = null
    private var expectedEchoBytes: ByteArray = ByteArray(0)
    private val echoRxAccumulator = ByteArrayOutputStream()
    private val debugChunkIdGenerator = AtomicLong(1L)

    private var lightPulseFramesRemaining: Int = 0
    private var lastHapticSector: Int = -1
    private var lastActionDirection: ActionKey? = null
    private var knownUnlockedTitleIds: Set<String>? = null
    private val recentDirectionSwitchTimestampsMs = ArrayDeque<Long>()

    // 单次驾驶会话统计（满 20 秒非空档驾驶自动生成一条驾驶报告）
    private var sessionStartTimeMs: Long = 0L
    private var sessionActiveAccumulatedMs: Long = 0L
    private var sessionCurrentContActiveMs: Long = 0L
    private var sessionLongestContActiveMs: Long = 0L
    private val sessionDirDurationsMs = mutableMapOf<String, Long>()
    private var sessionDirectionSwitches: Int = 0
    private var sessionHornCount: Int = 0
    private var sessionLightToggleCount: Int = 0
    private val sessionUnlockedMedalIds = mutableSetOf<String>()
    private var sessionIsRealCar: Boolean = false

    // 自动学习车端限速 L 的连续稳定计数器
    private val recentFullDutySamples = ArrayDeque<Int>(5)
    private var lastObservedConnectionStatus = BleConnectionStatus.DISCONNECTED
    private var hasAttemptedStartupAutoReconnect = false

    // 摇杆进入了新扇区时的触觉反馈事件计数
    private val _hapticTickEvent = MutableStateFlow(0L)
    val hapticTickEvent: StateFlow<Long> = _hapticTickEvent.asStateFlow()

    init {
        viewModelScope.launch {
            repository.migrateLegacyThemeOnStartup()
        }
        bleManager.virtualCarSimulator.currentProtocolProvider = { activeProtocol.value }
        observeTelemetryAndConnectionForSafety()
        observeVipTitlesAndDrivingStats()
    }

    private fun observeVipTitlesAndDrivingStats() {
        viewModelScope.launch {
            settingsState.collect { s ->
                val evaluated = VipMedalEvaluator.evaluateAll(
                    stats = s.vipStats,
                    completedLabCount = s.completedLabIds.size,
                    unlockDates = s.vipMedalUnlockDates
                )
                val currentUnlocked = evaluated.filter { it.unlocked }.map { it.id }.toSet()

                val prev = knownUnlockedTitleIds
                if (prev == null) {
                    knownUnlockedTitleIds = currentUnlocked
                    if (currentUnlocked.isNotEmpty()) {
                        repository.recordMedalUnlockDates(currentUnlocked, VipMedalEvaluator.todayDateString())
                    }
                } else {
                    val newly = currentUnlocked - prev
                    knownUnlockedTitleIds = currentUnlocked
                    if (newly.isNotEmpty()) {
                        repository.recordMedalUnlockDates(newly, VipMedalEvaluator.todayDateString())
                        if (_joystickSession.value.isJoystickPageActive && sessionIsRealCar) {
                            sessionUnlockedMedalIds.addAll(newly)
                        }
                        val firstUnlocked = evaluated.find { it.id in newly }
                        if (firstUnlocked != null) {
                            _newlyUnlockedTitleBanner.value = "解锁新称号：「${firstUnlocked.titleZh}」（${firstUnlocked.conditionZh}）"
                            triggerMedalUnlockToast(firstUnlocked)
                        }
                    }
                }
            }
        }

        // 每 1000ms 统计真车连续连接时长（稳如泰山 5m / 零掉线 10m）与真车驾驶时长
        viewModelScope.launch {
            var continuousDrivingSecs = 0L
            var continuousConnectedSecs = 0L
            while (isActive) {
                delay(1000L)
                val ble = bleState.value
                val isRealConnected = ble.connectionStatus == BleConnectionStatus.CONNECTED && !ble.isVirtualDevice
                if (isRealConnected) {
                    continuousConnectedSecs += 1L
                    repository.recordVipConnectedDurationSeconds(continuousConnectedSecs)
                } else {
                    continuousConnectedSecs = 0L
                }

                val js = _joystickSession.value
                // 巡线期间不累计 VIP 驾驶时长
                val isDrivingActive = isRealConnected && js.isJoystickPageActive && !js.emergencyStopLocked && !js.isLineFollowSubMode
                if (isDrivingActive) {
                    continuousDrivingSecs += 1L
                    repository.recordVipDrivingTickSeconds(
                        addedSeconds = 1L,
                        currentSessionSeconds = continuousDrivingSecs
                    )
                } else {
                    continuousDrivingSecs = 0L
                }
            }
        }

        // 每 200ms 采样当前摇杆/按键发出的方向指令，仅连接真车且不在巡线期间时用于生成单次驾驶报告
        viewModelScope.launch {
            val sampleStepMs = 200L
            while (isActive) {
                delay(sampleStepMs)
                val ble = bleState.value
                val isRealConnected = ble.connectionStatus == BleConnectionStatus.CONNECTED && !ble.isVirtualDevice
                val js = _joystickSession.value
                if (isRealConnected && js.isJoystickPageActive && !js.emergencyStopLocked && !js.isLineFollowSubMode) {
                    sessionIsRealCar = true
                    val activeDirKey = resolveCurrentReportDirectionKey(js)
                    if (activeDirKey != null) {
                        sessionActiveAccumulatedMs += sampleStepMs
                        sessionCurrentContActiveMs += sampleStepMs
                        if (sessionCurrentContActiveMs > sessionLongestContActiveMs) {
                            sessionLongestContActiveMs = sessionCurrentContActiveMs
                        }
                        sessionDirDurationsMs[activeDirKey] =
                            (sessionDirDurationsMs[activeDirKey] ?: 0L) + sampleStepMs
                    } else {
                        sessionCurrentContActiveMs = 0L
                    }
                } else {
                    sessionCurrentContActiveMs = 0L
                }
            }
        }
    }

    private fun triggerMedalUnlockToast(medal: VipMedalStatus) {
        medalToastDismissJob?.cancel()
        _newlyUnlockedMedalToast.value = medal
        medalToastDismissJob = viewModelScope.launch {
            delay(2000L)
            _newlyUnlockedMedalToast.value = null
        }
    }

    private fun resolveCurrentReportDirectionKey(js: JoystickSessionState): String? {
        if (js.rotateCcwPressed xor js.rotateCwPressed) {
            return ReportDirectionKey.ROTATE.key
        }
        val settings = settingsState.value
        val deadzone = when (activeProtocol.value) {
            is SelectedProtocol.BuiltinGamepad -> settings.appDeadzonePercent / 100f
            is SelectedProtocol.CustomAction -> ActionSectorDiscretizer.FIXED_DEADZONE
        }
        val m = hypot(js.normX.toDouble(), js.normY.toDouble()).toFloat()
        if (m < deadzone) return null
        val deg = ((Math.toDegrees(kotlin.math.atan2(js.normY.toDouble(), js.normX.toDouble())) + 360.0) % 360.0)
        val sector = (((deg + 22.5) % 360.0) / 45.0).toInt().coerceIn(0, 7)
        return when (sector) {
            0 -> if (activeProtocol.value is SelectedProtocol.BuiltinGamepad && settings.horizontalBehavior == "rotate") {
                ReportDirectionKey.ROTATE.key
            } else {
                ReportDirectionKey.RIGHT.key
            }
            1 -> ReportDirectionKey.UP_RIGHT.key
            2 -> ReportDirectionKey.UP.key
            3 -> ReportDirectionKey.UP_LEFT.key
            4 -> if (activeProtocol.value is SelectedProtocol.BuiltinGamepad && settings.horizontalBehavior == "rotate") {
                ReportDirectionKey.ROTATE.key
            } else {
                ReportDirectionKey.LEFT.key
            }
            5 -> ReportDirectionKey.DOWN_LEFT.key
            6 -> ReportDirectionKey.DOWN.key
            7 -> ReportDirectionKey.DOWN_RIGHT.key
            else -> null
        }
    }

    private fun observeTelemetryAndConnectionForSafety() {
        viewModelScope.launch {
            bleState.collect { ble ->
                // 连接状态变化处理
                if (ble.connectionStatus != lastObservedConnectionStatus) {
                    resetLowVoltageTrackingState()
                    if (ble.connectionStatus == BleConnectionStatus.CONNECTED) {
                        // 每次建立蓝牙连接时用随机初值初始化 0..255 的管理帧 SEQ 计数器
                        managementSeqCounter = (0..255).random()
                        // 连接成功：灯状态重置为“关”，保存最近连接 MAC，并累计本地连接次数
                        _joystickSession.update {
                            it.copy(
                                estimatedLightOn = false,
                                lockedReturnToCenterHint = false,
                                isLineFollowSubMode = false,
                                isLineFollowRunning = false,
                                isLineFollowTransitioning = false,
                                lineFollowSessionId = -1,
                                lineFollowCustomReasonText = null
                            )
                        }
                        ble.connectedDeviceMac?.let { mac ->
                            repository.setLastConnectedMac(mac)
                        }
                        if (!ble.isVirtualDevice && ble.connectedDeviceMac != VIRTUAL_CAR_MAC) {
                            repository.incrementVipConnectionCount()
                        }
                    } else if (ble.connectionStatus == BleConnectionStatus.DISCONNECTED) {
                        val wasLineFollowRunning = _joystickSession.value.isLineFollowRunning
                        val isCustomActionProto = activeProtocol.value is SelectedProtocol.CustomAction
                        stopLineFollowRenewalJob()
                        lineFollowControlJob?.cancel()
                        lineFollowControlJob = null
                        stopActionRepeatJob()
                        _joystickSession.update {
                            it.copy(
                                estimatedLightOn = false,
                                lockedReturnToCenterHint = false,
                                isLineFollowRunning = false,
                                isLineFollowTransitioning = false,
                                lineFollowSessionId = -1,
                                lineFollowCustomReasonText = if (wasLineFollowRunning && !isCustomActionProto) {
                                    "巡线通信中断，车辆可能继续运动！请用车上 F1 停车并确认。"
                                } else {
                                    null
                                },
                                currentActionNameZh = if (isCustomActionProto && it.isLineFollowSubMode) "未开始" else "停止"
                            )
                        }
                        if (wasLineFollowRunning && !isCustomActionProto) {
                            showToastBanner("巡线通信中断，车辆可能继续运动！请用车上 F1 停车并确认。")
                        }
                    }
                    lastObservedConnectionStatus = ble.connectionStatus
                }

                // 巡线遥测处理：小车自己在巡线中停下时（遥测状态变成 0、1 或 4），立刻停掉续期循环，恢复“开始巡线”按钮并显示原因
                val lfTelemetry = ble.latestLineFollowTelemetry
                if (lfTelemetry != null) {
                    val js = _joystickSession.value
                    if (js.isLineFollowRunning && !js.isLineFollowTransitioning && lfTelemetry.isStoppedState) {
                        stopLineFollowRenewalJob()
                        _joystickSession.update {
                            it.copy(
                                isLineFollowRunning = false,
                                lineFollowCustomReasonText = null
                            )
                        }
                    }
                }

                // 遥测处理：停车原因非 0 时灯状态重置为关，以及检测上锁需回中提示、自动学习车端限速 L
                val telemetry = ble.latestTelemetry
                if (telemetry != null) {
                    if (telemetry.stopReasonCode != 0) {
                        val js = _joystickSession.value
                        val deadzone = settingsState.value.appDeadzonePercent / 100f
                        val m = hypot(js.normX.toDouble(), js.normY.toDouble()).toFloat()
                        val stillPushing = m >= deadzone || js.rotateCcwPressed || js.rotateCwPressed
                        _joystickSession.update {
                            it.copy(
                                estimatedLightOn = false,
                                lockedReturnToCenterHint = stillPushing
                            )
                        }
                    }
                }
            }
        }

        // 每 200ms 检测平滑后的电池电压是否连续 3 秒低于阈值，或回升到“阈值 + 0.3 V”以上保持 10 秒恢复
        viewModelScope.launch {
            val stepMs = 200L
            while (isActive) {
                delay(stepMs)
                val ble = bleState.value
                val settings = settingsState.value
                val isConnected = ble.connectionStatus == BleConnectionStatus.CONNECTED
                val smoothedVolts = ble.smoothedBatteryVolts

                if (!isConnected || !settings.lowVoltageAlertEnabled || smoothedVolts == null || smoothedVolts <= 0f) {
                    belowThresholdAccumulatedMs = 0L
                    aboveRecoveryAccumulatedMs = 0L
                    _isLowVoltageTriggered.value = false
                    if (!isConnected || !settings.lowVoltageAlertEnabled) {
                        dismissLowVoltageBanner()
                    }
                    continue
                }

                val threshold = settings.lowVoltageThresholdV
                if (smoothedVolts < threshold) {
                    aboveRecoveryAccumulatedMs = 0L
                    belowThresholdAccumulatedMs += stepMs
                    if (belowThresholdAccumulatedMs >= 3000L) {
                        _isLowVoltageTriggered.value = true
                        if (!hasTriggeredLowVoltageThisCycle) {
                            hasTriggeredLowVoltageThisCycle = true
                            val voltStr = String.format(java.util.Locale.US, "%.1f V", smoothedVolts)
                            triggerLowVoltageBanner("电池电压偏低（$voltStr），请尽快更换或充电")
                            if (settings.hapticFeedbackEnabled) {
                                _lowVoltageVibrateEvent.value = System.currentTimeMillis()
                            }
                        }
                    }
                } else {
                    belowThresholdAccumulatedMs = 0L
                    if (hasTriggeredLowVoltageThisCycle) {
                        if (smoothedVolts >= threshold + 0.3f - 1e-4f) {
                            _isLowVoltageTriggered.value = false
                            aboveRecoveryAccumulatedMs += stepMs
                            if (aboveRecoveryAccumulatedMs >= 10_000L) {
                                hasTriggeredLowVoltageThisCycle = false
                                aboveRecoveryAccumulatedMs = 0L
                            }
                        } else {
                            aboveRecoveryAccumulatedMs = 0L
                            _isLowVoltageTriggered.value = true
                        }
                    } else {
                        _isLowVoltageTriggered.value = false
                    }
                }
            }
        }
    }

    private fun resetLowVoltageTrackingState() {
        belowThresholdAccumulatedMs = 0L
        aboveRecoveryAccumulatedMs = 0L
        hasTriggeredLowVoltageThisCycle = false
        _isLowVoltageTriggered.value = false
        dismissLowVoltageBanner()
    }

    private fun triggerLowVoltageBanner(message: String) {
        lowVoltageBannerAutoDismissJob?.cancel()
        _lowVoltageBannerText.value = message
        lowVoltageBannerAutoDismissJob = viewModelScope.launch {
            delay(8000L)
            _lowVoltageBannerText.value = null
        }
    }

    fun dismissLowVoltageBanner() {
        lowVoltageBannerAutoDismissJob?.cancel()
        lowVoltageBannerAutoDismissJob = null
        _lowVoltageBannerText.value = null
    }

    /**
     * 开屏结束（或被点击跳过）后进入模式选择页（若开启了“下次启动直接进入上次的模式”则直接进入该模式）
     */
    fun onSplashFinished() {
        if (!_showSplash.value) return
        _showSplash.value = false
        viewModelScope.launch {
            val s = repository.settingsFlow.first()
            if (s.enterLastModeOnStartup) {
                _currentMode.value = when (s.lastSelectedMode) {
                    "debug" -> AppMode.DEBUG
                    "lab" -> AppMode.LAB
                    else -> AppMode.DRIVE
                }
            } else {
                _currentMode.value = AppMode.MODE_SELECT
            }

            // 如果开启了自动重连上次设备且有权限，自动尝试连接
            if (!hasAttemptedStartupAutoReconnect && s.autoReconnectLastDevice && s.lastConnectedMac.isNotBlank()) {
                hasAttemptedStartupAutoReconnect = true
                if (bleManager.hasRequiredBlePermissions()) {
                    val savedChar = s.macToCharacteristic[s.lastConnectedMac]
                    bleManager.connect(s.lastConnectedMac, savedChar)
                }
            }
        }
    }

    fun selectMode(mode: AppMode) {
        if (_currentMode.value != mode) {
            // 从任何模式离开前，如果正在发送驾驶心跳，必须先停掉心跳并发停止指令
            stopDrivingAndSendSafetyStop()
            _currentMode.value = mode
            if (mode != AppMode.MODE_SELECT) {
                viewModelScope.launch {
                    repository.setLastSelectedMode(mode.routeKey)
                }
            }
        }
    }

    fun returnToModeSelection() {
        stopDrivingAndSendSafetyStop()
        _driveSubScreen.value = DriveSubScreen.MainTabs
        _currentMode.value = AppMode.MODE_SELECT
    }

    fun selectDriveTab(tab: DriveTab) {
        if (tab == DriveTab.JOYSTICK) {
            if (_currentDriveTab.value != DriveTab.JOYSTICK) {
                previousNonJoystickDriveTab = _currentDriveTab.value
            }
            // 校验当前协议是否允许进入摇杆页
            when (val proto = activeProtocol.value) {
                is SelectedProtocol.CustomAction -> {
                    val validation = ProtocolValidator.validate(proto.profile)
                    if (validation.unsupportedFormatError) {
                        showToastBanner("这个协议暂不支持，请到调试模式手动发送")
                        return
                    }
                    if (validation.missingStopError || !validation.isValidToDrive) {
                        showToastBanner("请先配置停止指令")
                        _driveSubScreen.value = DriveSubScreen.ProtocolEdit(proto.profile, isNew = false)
                        return
                    }
                }
                is SelectedProtocol.BuiltinGamepad -> {
                    // 内置档案始终有效
                }
            }
            _driveSubScreen.value = DriveSubScreen.MainTabs
            _currentDriveTab.value = DriveTab.JOYSTICK
            startJoystickSession()
        } else {
            if (_currentDriveTab.value == DriveTab.JOYSTICK) {
                stopDrivingAndSendSafetyStop()
            }
            previousNonJoystickDriveTab = tab
            _driveSubScreen.value = DriveSubScreen.MainTabs
            _currentDriveTab.value = tab
        }
    }

    fun exitJoystickTab() {
        val targetTab = if (previousNonJoystickDriveTab == DriveTab.JOYSTICK) {
            DriveTab.BLE
        } else {
            previousNonJoystickDriveTab
        }
        selectDriveTab(targetTab)
    }

    fun openProtocolManagement() {
        if (_currentDriveTab.value == DriveTab.JOYSTICK) {
            stopDrivingAndSendSafetyStop()
        }
        _driveSubScreen.value = DriveSubScreen.ProtocolList
    }

    fun openProtocolEdit(profile: ActionProtocolProfile, isNew: Boolean) {
        _driveSubScreen.value = DriveSubScreen.ProtocolEdit(profile, isNew)
    }

    fun openProtocolWizard(profile: ActionProtocolProfile, isNew: Boolean) {
        _driveSubScreen.value = DriveSubScreen.ProtocolWizard(profile, isNew)
    }

    fun openVirtualCarConsole() {
        if (_currentDriveTab.value == DriveTab.JOYSTICK) {
            stopDrivingAndSendSafetyStop()
        }
        _driveSubScreen.value = DriveSubScreen.VirtualCarConsole
    }

    fun connectToVirtualCar() {
        connectToDevice(VIRTUAL_CAR_MAC)
    }

    fun closeProtocolSubScreen() {
        trialSendJob?.cancel()
        _driveSubScreen.value = DriveSubScreen.MainTabs
    }

    fun showToastBanner(message: String) {
        _uiToastBanner.value = message
    }

    fun clearToastBanner() {
        _uiToastBanner.value = null
    }

    fun clearNewlyUnlockedTitleBanner() {
        _newlyUnlockedTitleBanner.value = null
    }

    fun unlockProtocolEngineerMedal() {
        val ble = bleState.value
        if (ble.connectionStatus == BleConnectionStatus.CONNECTED && !ble.isVirtualDevice) {
            viewModelScope.launch {
                repository.unlockVipProtocolEngineer()
            }
        }
    }

    fun confirmWheelLiftForSession() {
        _hasConfirmedWheelLiftThisSession.value = true
    }

    private fun handleStandardCarRecognized(mac: String) {
        viewModelScope.launch {
            val s = settingsState.value
            // 如果这个设备还没有保存过协议档案，就自动选中内置的「黑马赛车杯·手柄帧」
            if (!s.macToProtocolId.containsKey(mac)) {
                repository.setProtocolForDevice(mac, BUILTIN_GAMEPAD_PROTOCOL_ID)
            }
            val msg = if (bleState.value.hasReceivedLineFollowCap) {
                "已识别：标准小车（协议 v1，支持巡线）"
            } else {
                "已识别：标准小车（协议 v1）"
            }
            showToastBanner(msg)
        }
    }

    fun connectToDevice(mac: String) {
        val savedChar = settingsState.value.macToCharacteristic[mac]
        bleManager.connect(mac, savedChar)
    }

    fun disconnectBle() {
        val js = _joystickSession.value
        if (js.isLineFollowRunning || js.isLineFollowSubMode) {
            when (val proto = activeProtocol.value) {
                is SelectedProtocol.BuiltinGamepad -> {
                    viewModelScope.launch {
                        stopLineFollowRenewalJob()
                        lineFollowControlJob?.cancel()
                        lineFollowControlJob = null
                        sendManagementCommandWithRetries(
                            op = ManagementFrameBuilder.OP_STOP,
                            arg = 0,
                            seq = allocateNextManagementSeq()
                        )
                        sendManagementCommandWithRetries(
                            op = ManagementFrameBuilder.OP_SWITCH_MODE,
                            arg = ManagementFrameBuilder.MODE_ARG_MANUAL_SPEED,
                            seq = allocateNextManagementSeq()
                        )
                        stopDrivingAndSendSafetyStop()
                        bleManager.disconnect()
                    }
                }
                is SelectedProtocol.CustomAction -> {
                    viewModelScope.launch {
                        stopLineFollowRenewalJob()
                        stopActionRepeatJob()
                        lineFollowControlJob?.cancel()
                        lineFollowControlJob = null
                        _joystickSession.update {
                            it.copy(
                                isJoystickPageActive = false,
                                isLineFollowSubMode = false,
                                isLineFollowRunning = false,
                                isLineFollowTransitioning = false,
                                lineFollowSessionId = -1,
                                lineFollowCustomReasonText = null,
                                currentActionNameZh = "停止"
                            )
                        }
                        executeActionLineOffAndStopTriple(proto.profile)
                        bleManager.disconnect()
                    }
                }
            }
        } else {
            stopDrivingAndSendSafetyStop()
            bleManager.disconnect()
        }
    }

    fun confirmWriteCharacteristic(info: BleCharacteristicInfo) {
        bleManager.selectWriteCharacteristic(info)
        val mac = bleState.value.connectedDeviceMac
        if (!mac.isNullOrBlank()) {
            viewModelScope.launch {
                repository.setCharacteristicForDevice(mac, info.serviceUuid, info.characteristicUuid)
            }
        }
    }

    fun triggerReselectCharacteristicFromSettings() {
        if (_currentDriveTab.value == DriveTab.JOYSTICK) {
            stopDrivingAndSendSafetyStop()
        }
        _driveSubScreen.value = DriveSubScreen.MainTabs
        _currentDriveTab.value = DriveTab.BLE
        bleManager.requestReselectCharacteristic()
    }

    /**
     * 当前协议是否配置了喇叭指令（用于蓝牙特征列表“测试”按钮可用性判断）
     */
    fun currentProtocolHasHorn(): Boolean {
        return when (val proto = activeProtocol.value) {
            is SelectedProtocol.BuiltinGamepad -> true
            is SelectedProtocol.CustomAction -> !proto.profile.getAction(ActionKey.HORN_ON).isNullOrBlank()
        }
    }

    /**
     * 查询某台设备 MAC 已保存的协议档案（若还没保存过协议档案就按内置档案）
     */
    fun protocolForDeviceMac(mac: String): SelectedProtocol {
        val s = settingsState.value
        val savedId = s.macToProtocolId[mac] ?: BUILTIN_GAMEPAD_PROTOCOL_ID
        return if (savedId == BUILTIN_GAMEPAD_PROTOCOL_ID) {
            SelectedProtocol.BuiltinGamepad
        } else {
            val found = s.customProfiles.find { it.id == savedId }
            if (found != null) SelectedProtocol.CustomAction(found) else SelectedProtocol.BuiltinGamepad
        }
    }

    /**
     * 判断某台设备 MAC 对应的协议是否包含喇叭指令（用于设备列表“找车”按钮可用性判断）
     */
    fun protocolHasHornForMac(mac: String): Boolean {
        return when (val proto = protocolForDeviceMac(mac)) {
            is SelectedProtocol.BuiltinGamepad -> true
            is SelectedProtocol.CustomAction -> !proto.profile.getAction(ActionKey.HORN_ON).isNullOrBlank()
        }
    }

    /**
     * 第 2 节：设备列表每一行右侧“找车”按钮：
     * 连上这台车 -> 按它已保存的协议档案发一次喇叭测试（若还没保存过协议档案就按内置档案发） -> 断开。
     * 「找车」只发喇叭，绝不发任何运动指令。
     */
    fun findCarByHorn(mac: String) {
        if (!protocolHasHornForMac(mac)) {
            showToastBanner("这辆车的协议里没有喇叭指令")
            return
        }
        findCarJob?.cancel()
        findCarJob = viewModelScope.launch {
            val proto = protocolForDeviceMac(mac)
            val alreadyConnectedToTarget =
                bleState.value.connectionStatus == BleConnectionStatus.CONNECTED &&
                    bleState.value.connectedDeviceMac == mac

            if (!alreadyConnectedToTarget) {
                val savedChar = settingsState.value.macToCharacteristic[mac]
                bleManager.connect(mac, savedChar)
                var waitedMs = 0L
                while (waitedMs < 4000L && isActive) {
                    if (bleState.value.connectionStatus == BleConnectionStatus.CONNECTED &&
                        bleState.value.connectedDeviceMac == mac
                    ) {
                        break
                    }
                    delay(50L)
                    waitedMs += 50L
                }
                if (bleState.value.connectionStatus != BleConnectionStatus.CONNECTED ||
                    bleState.value.connectedDeviceMac != mac
                ) {
                    showToastBanner("找车连接超时，请确认小车已上电且未被占用")
                    return@launch
                }
            }

            // 只发喇叭，绝不发任何运动指令
            when (proto) {
                is SelectedProtocol.BuiltinGamepad -> {
                    repeat(3) {
                        bleManager.enqueueWrite(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                        delay(50L)
                    }
                    repeat(6) {
                        bleManager.enqueueWrite(GamepadFrameEngine.HORN_FRAME_BYTES)
                        delay(50L)
                    }
                    bleManager.enqueueWrite(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                }
                is SelectedProtocol.CustomAction -> {
                    val profile = proto.profile
                    val hornOnRaw = profile.getAction(ActionKey.HORN_ON)
                    val hornOffRaw = profile.getAction(ActionKey.HORN_OFF)
                    if (!hornOnRaw.isNullOrBlank()) {
                        ProtocolPayloadEncoder.encodeAction(profile, hornOnRaw)?.let { onBytes ->
                            bleManager.enqueueWrite(onBytes)
                        }
                    }
                    delay(300L)
                    if (!hornOffRaw.isNullOrBlank()) {
                        ProtocolPayloadEncoder.encodeAction(profile, hornOffRaw)?.let { offBytes ->
                            bleManager.enqueueWrite(offBytes)
                        }
                    }
                }
            }

            if (mac != VIRTUAL_CAR_MAC && !bleState.value.isVirtualDevice) {
                repository.incrementVipHornCount()
            }
            delay(150L)

            val nick = settingsState.value.macToNickname[mac]?.takeIf { it.isNotBlank() }
            if (!alreadyConnectedToTarget) {
                bleManager.disconnect()
                showToastBanner("已对「${nick ?: mac}」发送找车鸣笛并断开")
            } else {
                showToastBanner("已对「${nick ?: mac}」发送找车鸣笛")
            }
        }
    }

    /**
     * 对指定特征发送一次短促的喇叭指令测试（第 5 节要求）：
     * - 手柄帧协议：先发 3 帧空档帧，再以每 50ms 一帧连发约 300ms 的喇叭帧，最后发空档帧
     * - 动作协议：发“喇叭开”，300ms 后发“喇叭关”（若无喇叭关则发停止）
     */
    fun testCharacteristicWithHorn(targetChar: BleCharacteristicInfo) {
        if (!currentProtocolHasHorn()) {
            showToastBanner("当前协议没有喇叭指令")
            return
        }
        viewModelScope.launch {
            when (val proto = activeProtocol.value) {
                is SelectedProtocol.BuiltinGamepad -> {
                    repeat(3) {
                        bleManager.enqueueWrite(GamepadFrameEngine.NEUTRAL_FRAME_BYTES, targetChar)
                        delay(50L)
                    }
                    repeat(6) {
                        bleManager.enqueueWrite(GamepadFrameEngine.HORN_FRAME_BYTES, targetChar)
                        delay(50L)
                    }
                    bleManager.enqueueWrite(GamepadFrameEngine.NEUTRAL_FRAME_BYTES, targetChar)
                }
                is SelectedProtocol.CustomAction -> {
                    val profile = proto.profile
                    val hornOnRaw = profile.getAction(ActionKey.HORN_ON) ?: return@launch
                    val hornOffRaw = profile.getAction(ActionKey.HORN_OFF) ?: profile.getAction(ActionKey.STOP)
                    val onBytes = ProtocolPayloadEncoder.encodeAction(profile, hornOnRaw)
                    if (onBytes != null) {
                        bleManager.enqueueWrite(onBytes, targetChar)
                    }
                    delay(300L)
                    if (hornOffRaw != null) {
                        ProtocolPayloadEncoder.encodeAction(profile, hornOffRaw)?.let { offBytes ->
                            bleManager.enqueueWrite(offBytes, targetChar)
                        }
                    }
                }
            }
            if (!bleState.value.isVirtualDevice) {
                repository.incrementVipHornCount()
            }
            showToastBanner("已向特征 ${targetChar.shortCharUuid} 发送喇叭测试指令")
        }
    }

    /**
     * 编辑页 / 协议向导中的单条动作“试发”：
     * 发送该动作内容 600ms（“按住重复”协议则按间隔重复发送），然后发 3 次停止。
     */
    fun trialSendAction(profile: ActionProtocolProfile, actionKey: ActionKey, onFinished: (() -> Unit)? = null) {
        val rawContent = profile.getAction(actionKey)
        if (rawContent.isNullOrBlank()) {
            showToastBanner("「${actionKey.labelZh}」尚未填写内容")
            return
        }
        val payload = ProtocolPayloadEncoder.encodeAction(profile, rawContent)
        if (payload == null) {
            showToastBanner("「${actionKey.labelZh}」内容格式不合法，无法发送")
            return
        }
        val stopRaw = profile.getAction(ActionKey.STOP)
        val stopBytes = if (!stopRaw.isNullOrBlank()) {
            ProtocolPayloadEncoder.encodeAction(profile, stopRaw)
        } else null

        trialSendJob?.cancel()
        trialSendJob = viewModelScope.launch {
            if (profile.send.behavior == "repeat") {
                val interval = profile.send.repeatMs.coerceIn(30, 500).toLong()
                var elapsed = 0L
                while (elapsed < 600L && isActive) {
                    bleManager.enqueueWrite(payload)
                    val step = interval.coerceAtMost(600L - elapsed).coerceAtLeast(10L)
                    delay(step)
                    elapsed += step
                }
            } else {
                bleManager.enqueueWrite(payload)
                delay(600L)
            }

            if (stopBytes != null) {
                repeat(3) {
                    bleManager.enqueueWrite(stopBytes)
                    delay(50L)
                }
            }
            onFinished?.invoke()
        }
    }

    /**
     * 协议向导第 ③ 步“巡线测试”：
     * 点“发送测试”后，发 lineOn，持续 3 秒后自动发 lineOff 和 3 次 stop。
     */
    fun trialSendWizardLineFollow(profile: ActionProtocolProfile, onFinished: (() -> Unit)? = null) {
        val lineOnRaw = profile.getAction(ActionKey.LINE_ON)
        val lineOffRaw = profile.getAction(ActionKey.LINE_OFF)
        if (lineOnRaw.isNullOrBlank() || lineOffRaw.isNullOrBlank()) {
            showToastBanner(ProtocolValidator.INCOMPLETE_LINE_FOLLOW_MESSAGE)
            return
        }
        val lineOnBytes = ProtocolPayloadEncoder.encodeAction(profile, lineOnRaw)
        val lineOffBytes = ProtocolPayloadEncoder.encodeAction(profile, lineOffRaw)
        if (lineOnBytes == null || lineOffBytes == null) {
            showToastBanner("巡线指令格式不合法，无法发送")
            return
        }
        val stopBytes = profile.getAction(ActionKey.STOP)?.let {
            ProtocolPayloadEncoder.encodeAction(profile, it)
        }

        trialSendJob?.cancel()
        trialSendJob = viewModelScope.launch {
            if (profile.send.behavior == "repeat") {
                val interval = profile.send.repeatMs.coerceIn(30, 500).toLong()
                var elapsed = 0L
                while (elapsed < 3000L && isActive) {
                    bleManager.enqueueWrite(lineOnBytes)
                    val step = interval.coerceAtMost(3000L - elapsed).coerceAtLeast(10L)
                    delay(step)
                    elapsed += step
                }
            } else {
                bleManager.enqueueWrite(lineOnBytes)
                delay(3000L)
            }

            bleManager.enqueueWrite(lineOffBytes)
            delay(50L)
            if (stopBytes != null) {
                repeat(3) {
                    bleManager.enqueueWrite(stopBytes)
                    delay(50L)
                }
            }
            onFinished?.invoke()
        }
    }

    // ==================== 摇杆页核心控制逻辑 ====================

    fun startJoystickSession() {
        gamepadHeartbeatJob?.cancel()
        stopActionRepeatJob()
        gamepadEngine.reset()
        actionDiscretizer.reset()
        lastHapticSector = -1
        lastActionDirection = null
        lightPulseFramesRemaining = 0
        recentFullDutySamples.clear()

        // 初始化单次驾驶会话统计（仅统计真车）
        val ble = bleState.value
        sessionIsRealCar = ble.connectionStatus == BleConnectionStatus.CONNECTED && !ble.isVirtualDevice
        sessionStartTimeMs = System.currentTimeMillis()
        sessionActiveAccumulatedMs = 0L
        sessionCurrentContActiveMs = 0L
        sessionLongestContActiveMs = 0L
        sessionDirDurationsMs.clear()
        sessionDirectionSwitches = 0
        sessionHornCount = 0
        sessionLightToggleCount = 0
        sessionUnlockedMedalIds.clear()

        val initialStep = when (val proto = activeProtocol.value) {
            is SelectedProtocol.CustomAction -> proto.profile.speed?.min ?: 0
            else -> 0
        }

        _joystickSession.update {
            it.copy(
                isJoystickPageActive = true,
                normX = 0f,
                normY = 0f,
                rotateCcwPressed = false,
                rotateCwPressed = false,
                hornPressed = false,
                emergencyStopLocked = false,
                currentActionNameZh = "停止",
                unconfiguredDirectionHint = null,
                lockedReturnToCenterHint = false,
                currentSpeedStep = initialStep,
                isLineFollowSubMode = false,
                isLineFollowRunning = false,
                isLineFollowTransitioning = false,
                lineFollowSessionId = -1,
                lineFollowCustomReasonText = null
            )
        }

        startManualGamepadHeartbeatIfEligible()
    }

    private fun startManualGamepadHeartbeatIfEligible() {
        gamepadHeartbeatJob?.cancel()
        gamepadHeartbeatJob = viewModelScope.launch {
            var frameCountInWindow = 0
            var windowStartMs = System.currentTimeMillis()

            while (isActive && _joystickSession.value.isJoystickPageActive) {
                val js = _joystickSession.value
                // 巡线期间绝不能发送任何 DD 77 手动帧
                if (js.isLineFollowSubMode || js.isLineFollowRunning || js.isLineFollowTransitioning) {
                    delay(50L)
                    continue
                }

                val proto = activeProtocol.value
                val settings = settingsState.value
                val intervalMs = (1000L / settings.sendFrequencyHz.coerceIn(10, 30)).coerceIn(33L, 100L)

                if (proto is SelectedProtocol.BuiltinGamepad) {
                    val pulseLight = lightPulseFramesRemaining > 0
                    if (lightPulseFramesRemaining > 0) {
                        lightPulseFramesRemaining--
                    }

                    val frameOut = gamepadEngine.computeNextFrame(
                        normX = js.normX,
                        normY = js.normY,
                        deadzone = settings.appDeadzonePercent / 100f,
                        speedCurve = settings.speedCurve,
                        limitL = settings.carSpeedLimitL,
                        dutyMin = settings.minStartDuty,
                        horizontalBehavior = settings.horizontalBehavior,
                        rotateCcwPressed = js.rotateCcwPressed,
                        rotateCwPressed = js.rotateCwPressed,
                        hornPressed = js.hornPressed,
                        lightPulseActive = pulseLight,
                        emergencyStopped = js.emergencyStopLocked
                    )

                    bleManager.enqueueWrite(frameOut.bytes)

                    // 统计实际发送频率
                    frameCountInWindow++
                    val now = System.currentTimeMillis()
                    val elapsed = now - windowStartMs
                    val computedHz = if (elapsed >= 500L) {
                        val hz = ((frameCountInWindow * 1000f) / elapsed).toInt()
                        frameCountInWindow = 0
                        windowStartMs = now
                        hz
                    } else {
                        js.actualSendHz.takeIf { it > 0 } ?: settings.sendFrequencyHz
                    }

                    // 如果摇杆已经回到死区且未按旋转，解除“请把摇杆回到中心再起步”提示
                    val isAtCenter = frameOut.x == 0 && frameOut.y == 0 && frameOut.a == 0 && frameOut.b == 0
                    val clearLockHint = if (isAtCenter) false else js.lockedReturnToCenterHint
                    val actionLabel = when {
                        js.emergencyStopLocked -> "急停"
                        frameOut.a == 1 && frameOut.b == 0 -> "逆时针旋转"
                        frameOut.b == 1 && frameOut.a == 0 -> "顺时针旋转"
                        frameOut.sectorIndex == 0 -> "右平移"
                        frameOut.sectorIndex == 1 -> "右前平移"
                        frameOut.sectorIndex == 2 -> "前进"
                        frameOut.sectorIndex == 3 -> "左前平移"
                        frameOut.sectorIndex == 4 -> "左平移"
                        frameOut.sectorIndex == 5 -> "左后平移"
                        frameOut.sectorIndex == 6 -> "后退"
                        frameOut.sectorIndex == 7 -> "右后平移"
                        else -> "停止"
                    }

                    _joystickSession.update {
                        it.copy(
                            lastSentHex = frameOut.hexString,
                            lastSentText = "",
                            lastSentBytes = frameOut.bytes,
                            currentActionNameZh = actionLabel,
                            actualSendHz = computedHz,
                            lockedReturnToCenterHint = clearLockHint
                        )
                    }

                    // 自动学习车端限速 L：当 App 发出的 r = 100（推满）或在按旋转按钮时，
                    // 如果遥测的占空比连续 5 次稳定且大于 0，就把它当作当前车端限速 L 并保存
                    val isFullOutputRequest = !js.emergencyStopLocked &&
                        (frameOut.rRadius >= 100 || (frameOut.a == 1) xor (frameOut.b == 1))
                    val latestTelemetry = bleState.value.latestTelemetry
                    if (isFullOutputRequest && latestTelemetry != null &&
                        System.currentTimeMillis() - latestTelemetry.receivedAtMs < 1000L &&
                        latestTelemetry.dutyCyclePercent in 10..100
                    ) {
                        if (recentFullDutySamples.size >= 5) {
                            recentFullDutySamples.removeFirst()
                        }
                        recentFullDutySamples.addLast(latestTelemetry.dutyCyclePercent)
                        if (recentFullDutySamples.size == 5 &&
                            recentFullDutySamples.distinct().size == 1
                        ) {
                            val learnedL = recentFullDutySamples.first()
                            if (learnedL != settings.carSpeedLimitL) {
                                repository.setCarSpeedLimitL(learnedL)
                            }
                        }
                    } else {
                        recentFullDutySamples.clear()
                    }
                }

                delay(intervalMs)
            }
        }
    }

    // ==================== 巡线管理帧控制与续期（第 3–4 节） ====================

    private fun allocateNextManagementSeq(): Int {
        managementSeqCounter = (managementSeqCounter + 1) and 0xFF
        return managementSeqCounter
    }

    /**
     * 发送一条需要应答的管理帧（OP=2、3、4）：
     * - 发送后 300ms 内没收到对应 SEQ 的应答，用同一个 SEQ 重发（最多重发 3 次）。
     */
    private suspend fun sendManagementCommandWithRetries(
        op: Int,
        arg: Int,
        seq: Int
    ): ManagementAck? {
        val frame = ManagementFrameBuilder.buildFrame(op = op, seq = seq, arg = arg)
        val hex = ProtocolPayloadEncoder.toHexString(frame)

        for (attempt in 0..3) {
            if (bleState.value.connectionStatus != BleConnectionStatus.CONNECTED) {
                return null
            }
            val wrote = bleManager.enqueueHighPriorityWrite(frame)
            if (!wrote) {
                return null
            }
            _joystickSession.update {
                it.copy(
                    lastSentHex = hex,
                    lastSentText = "",
                    lastSentBytes = frame
                )
            }

            val ack = withTimeoutOrNull(300L) {
                bleManager.ackFlow.first { it.seq == (seq and 0xFF) && it.op == (op and 0xFF) }
            }
            if (ack != null) {
                return ack
            }
        }
        return null
    }

    private fun stopLineFollowRenewalJob() {
        lineFollowRenewalJob?.cancel()
        lineFollowRenewalJob = null
    }

    private fun startLineFollowRenewalLoop(sessionId: Int) {
        stopLineFollowRenewalJob()
        lineFollowRenewalJob = viewModelScope.launch {
            while (isActive && _joystickSession.value.isLineFollowRunning) {
                delay(150L)
                if (!_joystickSession.value.isLineFollowRunning) break
                if (bleState.value.connectionStatus != BleConnectionStatus.CONNECTED) {
                    stopLineFollowRenewalJob()
                    _joystickSession.update {
                        it.copy(
                            isLineFollowRunning = false,
                            lineFollowCustomReasonText = "巡线通信中断，车辆可能继续运动！请用车上 F1 停车并确认。"
                        )
                    }
                    break
                }
                val seq = allocateNextManagementSeq()
                val renewFrame = ManagementFrameBuilder.buildFrame(
                    op = ManagementFrameBuilder.OP_LINE_FOLLOW_RENEW,
                    seq = seq,
                    arg = sessionId and 0xFF
                )
                val ok = bleManager.enqueueHighPriorityWrite(renewFrame)
                if (!ok) {
                    stopLineFollowRenewalJob()
                    _joystickSession.update {
                        it.copy(
                            isLineFollowRunning = false,
                            lineFollowCustomReasonText = "巡线通信中断，车辆可能继续运动！请用车上 F1 停车并确认。"
                        )
                    }
                    break
                }
                _joystickSession.update {
                    it.copy(
                        lastSentHex = ProtocolPayloadEncoder.toHexString(renewFrame),
                        lastSentText = "",
                        lastSentBytes = renewFrame
                    )
                }
            }
        }
    }

    fun confirmLineFollowFirstStartDialog() {
        _joystickSession.update { it.copy(hasConfirmedLineFollowDialogThisLaunch = true) }
    }

    /**
     * 切换摇杆页顶栏的〔手动 | 巡线〕分段开关
     */
    fun onSelectJoystickSubMode(lineFollow: Boolean) {
        val current = _joystickSession.value
        if (current.isLineFollowSubMode == lineFollow) return

        when (activeProtocol.value) {
            is SelectedProtocol.BuiltinGamepad -> {
                if (lineFollow) {
                    // 切换到巡线视图（先停掉手动 20Hz 心跳，连发 3 帧空档帧）
                    gamepadHeartbeatJob?.cancel()
                    gamepadHeartbeatJob = null
                    stopActionRepeatJob()
                    _joystickSession.update {
                        it.copy(
                            isLineFollowSubMode = true,
                            isLineFollowRunning = false,
                            isLineFollowTransitioning = false,
                            lineFollowCustomReasonText = null,
                            emergencyStopLocked = false,
                            normX = 0f,
                            normY = 0f,
                            rotateCcwPressed = false,
                            rotateCwPressed = false,
                            hornPressed = false
                        )
                    }
                    viewModelScope.launch {
                        val neutralHex = ProtocolPayloadEncoder.toHexString(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                        repeat(3) {
                            bleManager.enqueueHighPriorityWrite(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                            _joystickSession.update {
                                it.copy(
                                    lastSentHex = neutralHex,
                                    lastSentBytes = GamepadFrameEngine.NEUTRAL_FRAME_BYTES
                                )
                            }
                            delay(20L)
                        }
                    }
                } else {
                    // 切回手动视图：按 4.3 节执行停止并回到手动
                    stopLineFollowingAndReturnToManual(
                        keepLineFollowSubMode = false,
                        isEmergencyStop = false
                    )
                }
            }

            is SelectedProtocol.CustomAction -> {
                if (lineFollow) {
                    gamepadHeartbeatJob?.cancel()
                    gamepadHeartbeatJob = null
                    stopActionRepeatJob()
                    stopLineFollowRenewalJob()
                    lineFollowControlJob?.cancel()
                    lineFollowControlJob = null
                    lastActionDirection = null
                    _joystickSession.update {
                        it.copy(
                            isLineFollowSubMode = true,
                            isLineFollowRunning = false,
                            isLineFollowTransitioning = false,
                            lineFollowCustomReasonText = null,
                            emergencyStopLocked = false,
                            normX = 0f,
                            normY = 0f,
                            rotateCcwPressed = false,
                            rotateCwPressed = false,
                            hornPressed = false,
                            currentActionNameZh = "未开始"
                        )
                    }
                } else {
                    stopLineFollowingAndReturnToManual(
                        keepLineFollowSubMode = false,
                        isEmergencyStop = false
                    )
                }
            }
        }
    }

    /**
     * 开始巡线：
     * - 内置手柄帧协议：按 4.1 节发 OP=2 ARG=8 -> OP=3 ARG=0 -> 150ms 续期循环
     * - 动作型协议：先发一次 stop，接着发 lineOn（repeat 协议按 repeatMs 持续重复发送，edge 协议只发一次）
     */
    fun onStartLineFollowingClicked() {
        when (val proto = activeProtocol.value) {
            is SelectedProtocol.CustomAction -> {
                startActionProtocolLineFollowing(proto.profile)
                return
            }
            is SelectedProtocol.BuiltinGamepad -> {
                // 继续走下方内置手柄帧协议的 4.1 流程
            }
        }

        val js = _joystickSession.value
        if (js.isLineFollowTransitioning || js.isLineFollowRunning) return

        lineFollowControlJob?.cancel()
        lineFollowControlJob = viewModelScope.launch {
            // 1. 停掉 20Hz 手动帧，连发 3 帧空档帧
            gamepadHeartbeatJob?.cancel()
            gamepadHeartbeatJob = null
            stopLineFollowRenewalJob()

            _joystickSession.update {
                it.copy(
                    isLineFollowSubMode = true,
                    isLineFollowRunning = false,
                    isLineFollowTransitioning = true,
                    lineFollowCustomReasonText = null,
                    emergencyStopLocked = false
                )
            }

            val neutralHex = ProtocolPayloadEncoder.toHexString(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
            repeat(3) {
                bleManager.enqueueHighPriorityWrite(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                _joystickSession.update {
                    it.copy(
                        lastSentHex = neutralHex,
                        lastSentBytes = GamepadFrameEngine.NEUTRAL_FRAME_BYTES
                    )
                }
                delay(20L)
            }

            // 2. 取新序号 s，发「切换到巡线模式」（OP=2, ARG=8, SEQ=s），等待 A,s,2,<结果>
            val s = allocateNextManagementSeq()
            val switchAck = sendManagementCommandWithRetries(
                op = ManagementFrameBuilder.OP_SWITCH_MODE,
                arg = ManagementFrameBuilder.MODE_ARG_LINE_FOLLOW,
                seq = s
            )

            if (switchAck == null) {
                val msg = "响应未确认，车辆可能继续运动。请用车上 F1 停车并确认。"
                showToastBanner(msg)
                _joystickSession.update {
                    it.copy(
                        isLineFollowSubMode = false,
                        isLineFollowRunning = false,
                        isLineFollowTransitioning = false,
                        lineFollowCustomReasonText = msg
                    )
                }
                startManualGamepadHeartbeatIfEligible()
                return@launch
            }

            if (switchAck.result != 0) {
                val failMsg = mapStartFailureMessage(switchAck.result)
                _joystickSession.update {
                    it.copy(
                        isLineFollowRunning = false,
                        isLineFollowTransitioning = false,
                        lineFollowCustomReasonText = failMsg
                    )
                }
                executeStopAndReturnToManualFrames()
                return@launch
            }

            // 3. 收到 A,s,2,0 后立刻（不超过 800ms）发「启动巡线」（OP=3, ARG=0, SEQ=(s+1)&0xFF）
            val sStart = (s + 1) and 0xFF
            managementSeqCounter = sStart
            val startAck = sendManagementCommandWithRetries(
                op = ManagementFrameBuilder.OP_START,
                arg = 0,
                seq = sStart
            )

            if (startAck == null) {
                val msg = "响应未确认，车辆可能继续运动。请用车上 F1 停车并确认。"
                showToastBanner(msg)
                executeStopAndReturnToManualFrames()
                _joystickSession.update {
                    it.copy(
                        isLineFollowSubMode = false,
                        isLineFollowRunning = false,
                        isLineFollowTransitioning = false,
                        lineFollowCustomReasonText = msg
                    )
                }
                startManualGamepadHeartbeatIfEligible()
                return@launch
            }

            if (startAck.result == 0) {
                // 4. 启动成功！记录本次会话号 session = (s+1)&0xFF，开始 4.2 续期循环，按钮变成「停止巡线」
                val sessionId = sStart
                _joystickSession.update {
                    it.copy(
                        isLineFollowRunning = true,
                        isLineFollowTransitioning = false,
                        lineFollowSessionId = sessionId,
                        lineFollowCustomReasonText = null
                    )
                }
                startLineFollowRenewalLoop(sessionId)
            } else {
                // 5. 启动失败：只保留状态下面的红字提示原因，按 4.3 节发「回到手动」，按钮恢复为「开始巡线」
                val failMsg = mapStartFailureMessage(startAck.result)
                _joystickSession.update {
                    it.copy(
                        isLineFollowRunning = false,
                        isLineFollowTransitioning = false,
                        lineFollowSessionId = -1,
                        lineFollowCustomReasonText = failMsg
                    )
                }
                executeStopAndReturnToManualFrames()
            }
        }
    }

    private fun startActionProtocolLineFollowing(profile: ActionProtocolProfile) {
        val lineOnRaw = profile.getAction(ActionKey.LINE_ON) ?: return
        val lineOnBytes = ProtocolPayloadEncoder.encodeAction(profile, lineOnRaw) ?: return
        val stopBytes = profile.getAction(ActionKey.STOP)?.let {
            ProtocolPayloadEncoder.encodeAction(profile, it)
        }

        gamepadHeartbeatJob?.cancel()
        gamepadHeartbeatJob = null
        stopActionRepeatJob()
        stopLineFollowRenewalJob()
        lineFollowControlJob?.cancel()
        lastActionDirection = null

        _joystickSession.update {
            it.copy(
                isLineFollowSubMode = true,
                isLineFollowRunning = true,
                isLineFollowTransitioning = false,
                lineFollowSessionId = -1,
                lineFollowCustomReasonText = null,
                emergencyStopLocked = false,
                normX = 0f,
                normY = 0f,
                rotateCcwPressed = false,
                rotateCwPressed = false,
                hornPressed = false,
                currentActionNameZh = "已开启"
            )
        }

        lineFollowControlJob = viewModelScope.launch {
            if (stopBytes != null) {
                sendActionBytesAndRecord(stopBytes, "已开启")
                delay(35L)
            }
            if (!_joystickSession.value.isLineFollowRunning) return@launch

            sendActionBytesAndRecord(lineOnBytes, "已开启")

            if (profile.send.behavior == "repeat") {
                val intervalMs = profile.send.repeatMs.coerceIn(30, 500).toLong()
                while (isActive && _joystickSession.value.isLineFollowRunning) {
                    delay(intervalMs)
                    if (!_joystickSession.value.isLineFollowRunning) break
                    sendActionBytesAndRecord(lineOnBytes, "已开启")
                }
            }
        }
    }

    private suspend fun executeActionLineOffAndStopTriple(profile: ActionProtocolProfile) {
        val label = if (_joystickSession.value.isLineFollowSubMode) "未开始" else "停止"
        val lineOffBytes = profile.getAction(ActionKey.LINE_OFF)?.let {
            ProtocolPayloadEncoder.encodeAction(profile, it)
        }
        val stopBytes = profile.getAction(ActionKey.STOP)?.let {
            ProtocolPayloadEncoder.encodeAction(profile, it)
        }

        if (lineOffBytes != null) {
            sendActionBytesAndRecord(lineOffBytes, label)
            delay(50L)
        }
        if (stopBytes != null) {
            repeat(3) { index ->
                sendActionBytesAndRecord(stopBytes, label)
                if (index < 2) {
                    delay(50L)
                }
            }
        }
    }

    private fun mapStartFailureMessage(resultCode: Int): String {
        return when (resultCode) {
            2 -> "还不能启动：请检查巡线采样是否就绪、速度上限、F1 是否释放，并重新建立巡线会话。巡线不保证避障。"
            3 -> "车上的 F1 键被按住，请松开后重试。"
            else -> "启动失败，请重试"
        }
    }

    private suspend fun executeStopAndReturnToManualFrames(): Boolean {
        val stopAck = sendManagementCommandWithRetries(
            op = ManagementFrameBuilder.OP_STOP,
            arg = 0,
            seq = allocateNextManagementSeq()
        )
        val manualAck = sendManagementCommandWithRetries(
            op = ManagementFrameBuilder.OP_SWITCH_MODE,
            arg = ManagementFrameBuilder.MODE_ARG_MANUAL_SPEED,
            seq = allocateNextManagementSeq()
        )
        return stopAck != null && manualAck != null
    }

    /**
     * 停止巡线并回到手动：
     * - 内置手柄帧协议：停掉续期循环 → 发「停止」（OP=4, ARG=0） → 发「回到手动」（OP=2, ARG=6） → 恢复 20Hz 手动空档帧心跳。
     * - 动作型协议：先停掉所有重复发送，然后发一次 lineOff，再连发 3 次 stop（间隔 50ms）。
     */
    fun stopLineFollowingAndReturnToManual(
        keepLineFollowSubMode: Boolean = true,
        isEmergencyStop: Boolean = false
    ) {
        when (val proto = activeProtocol.value) {
            is SelectedProtocol.CustomAction -> {
                stopLineFollowRenewalJob()
                stopActionRepeatJob()
                lineFollowControlJob?.cancel()
                lineFollowControlJob = null
                lastActionDirection = null

                _joystickSession.update {
                    it.copy(
                        isLineFollowSubMode = keepLineFollowSubMode,
                        isLineFollowRunning = false,
                        isLineFollowTransitioning = false,
                        lineFollowSessionId = -1,
                        lineFollowCustomReasonText = null,
                        emergencyStopLocked = false,
                        normX = 0f,
                        normY = 0f,
                        rotateCcwPressed = false,
                        rotateCwPressed = false,
                        hornPressed = false,
                        currentActionNameZh = if (keepLineFollowSubMode) "未开始" else "停止"
                    )
                }

                lineFollowControlJob = viewModelScope.launch {
                    executeActionLineOffAndStopTriple(proto.profile)
                }
                return
            }
            is SelectedProtocol.BuiltinGamepad -> {
                // 继续走下方内置手柄帧协议的 4.3 流程
            }
        }

        stopLineFollowRenewalJob()
        lineFollowControlJob?.cancel()
        lineFollowControlJob = viewModelScope.launch {
            _joystickSession.update {
                it.copy(
                    isLineFollowSubMode = keepLineFollowSubMode,
                    isLineFollowRunning = false,
                    isLineFollowTransitioning = true,
                    lineFollowSessionId = -1,
                    lineFollowCustomReasonText = if (isEmergencyStop) "已请求急停，请确认车轮静止" else null
                )
            }

            if (isEmergencyStop) {
                // 在巡线界面点「急停」时：先立刻连发 2 帧空档帧（DD 77 00 00 00 00 00 00，不等应答），再执行停止流程
                val neutralHex = ProtocolPayloadEncoder.toHexString(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                repeat(2) {
                    bleManager.enqueueHighPriorityWrite(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                    _joystickSession.update {
                        it.copy(
                            lastSentHex = neutralHex,
                            lastSentBytes = GamepadFrameEngine.NEUTRAL_FRAME_BYTES
                        )
                    }
                }
            }

            val ackOk = executeStopAndReturnToManualFrames()
            if (!ackOk && bleState.value.connectionStatus == BleConnectionStatus.CONNECTED) {
                showToastBanner("响应未确认，车辆可能继续运动。请用车上 F1 停车并确认。")
            }

            _joystickSession.update {
                it.copy(
                    isLineFollowSubMode = if (!ackOk) false else keepLineFollowSubMode,
                    isLineFollowRunning = false,
                    isLineFollowTransitioning = false
                )
            }

            if (!keepLineFollowSubMode || !ackOk) {
                startManualGamepadHeartbeatIfEligible()
            }
        }
    }

    /**
     * 通用安全规则（两类协议都必须遵守）：
     * 连接断开、App 进入后台、离开摇杆页、切换模式时，立刻发送停止
     * （若在巡线中则停掉续期并发 OP=4、OP=2 ARG=6；动作协议巡线中发 lineOff + 3 次 stop；手柄帧发 3 帧空档帧；动作协议发 3 次 stop）。
     */
    fun stopDrivingAndSendSafetyStop() {
        val prevJs = _joystickSession.value
        val wasActive = prevJs.isJoystickPageActive
        val wasLineFollow = prevJs.isLineFollowSubMode || prevJs.isLineFollowRunning || prevJs.isLineFollowTransitioning
        if (wasActive) {
            finalizeDrivingSessionReportIfEligible()
        }
        stopLineFollowRenewalJob()
        lineFollowControlJob?.cancel()
        lineFollowControlJob = null
        gamepadHeartbeatJob?.cancel()
        gamepadHeartbeatJob = null
        stopActionRepeatJob()
        trialSendJob?.cancel()
        hornSynthesizer.stopHorn()
        gamepadEngine.reset()
        actionDiscretizer.reset()
        lastActionDirection = null

        _joystickSession.update {
            it.copy(
                isJoystickPageActive = false,
                normX = 0f,
                normY = 0f,
                rotateCcwPressed = false,
                rotateCwPressed = false,
                hornPressed = false,
                isLineFollowSubMode = false,
                isLineFollowRunning = false,
                isLineFollowTransitioning = false,
                lineFollowSessionId = -1,
                lineFollowCustomReasonText = null
            )
        }

        if (wasLineFollow) {
            when (val proto = activeProtocol.value) {
                is SelectedProtocol.BuiltinGamepad -> {
                    if (bleState.value.connectionStatus == BleConnectionStatus.CONNECTED) {
                        viewModelScope.launch {
                            executeStopAndReturnToManualFrames()
                            sendImmediateStopBurst()
                        }
                    }
                }
                is SelectedProtocol.CustomAction -> {
                    viewModelScope.launch {
                        executeActionLineOffAndStopTriple(proto.profile)
                    }
                }
            }
        } else if (wasActive) {
            sendImmediateStopBurst()
        }
    }

    private fun finalizeDrivingSessionReportIfEligible() {
        val activeSeconds = (sessionActiveAccumulatedMs / 1000L).toInt()
        if (!sessionIsRealCar || bleState.value.isVirtualDevice || activeSeconds < DrivingReportRecord.MIN_DRIVING_SECONDS_TO_RECORD) {
            sessionActiveAccumulatedMs = 0L
            return
        }

        val now = System.currentTimeMillis()
        val totalSecs = ((now - sessionStartTimeMs).coerceAtLeast(sessionActiveAccumulatedMs) / 1000L).toInt()
        val longestContSecs = (sessionLongestContActiveMs / 1000L).toInt().coerceAtLeast(1)
        val dirSecMap = sessionDirDurationsMs.mapValues { (_, ms) -> ms / 1000f }
        val protoName = activeProtocol.value.displayName
        val unlockedInSession = sessionUnlockedMedalIds.toList()
        val startMs = sessionStartTimeMs.takeIf { it > 0L } ?: now
        val switches = sessionDirectionSwitches
        val horns = sessionHornCount
        val lights = sessionLightToggleCount

        // 防止重复保存同一会话
        sessionActiveAccumulatedMs = 0L

        val record = DrivingReportRecord(
            id = UUID.randomUUID().toString(),
            startTimeMs = startMs,
            totalDurationSec = totalSecs,
            drivingDurationSec = activeSeconds,
            directionSwitchCount = switches,
            longestContinuousDriveSec = longestContSecs,
            dirDurationsSec = dirSecMap,
            hornCount = horns,
            lightToggleCount = lights,
            protocolName = protoName,
            isVirtualCar = false,
            unlockedMedalIds = unlockedInSession
        )
        viewModelScope.launch {
            repository.addDrivingReport(record)
        }
    }

    private fun sendImmediateStopBurst() {
        viewModelScope.launch {
            when (val proto = activeProtocol.value) {
                is SelectedProtocol.BuiltinGamepad -> {
                    val neutralHex = ProtocolPayloadEncoder.toHexString(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                    repeat(3) {
                        bleManager.enqueueWrite(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                        _joystickSession.update {
                            it.copy(
                                lastSentHex = neutralHex,
                                lastSentBytes = GamepadFrameEngine.NEUTRAL_FRAME_BYTES,
                                currentActionNameZh = "停止"
                            )
                        }
                        delay(45L)
                    }
                }
                is SelectedProtocol.CustomAction -> {
                    val stopRaw = proto.profile.getAction(ActionKey.STOP) ?: return@launch
                    val stopBytes = ProtocolPayloadEncoder.encodeAction(proto.profile, stopRaw) ?: return@launch
                    val hex = ProtocolPayloadEncoder.toHexString(stopBytes)
                    val txt = if (proto.profile.format.equals("ascii", ignoreCase = true)) {
                        ProtocolPayloadEncoder.toDotAscii(stopBytes)
                    } else {
                        ""
                    }
                    repeat(3) {
                        bleManager.enqueueWrite(stopBytes)
                        _joystickSession.update {
                            it.copy(
                                lastSentHex = hex,
                                lastSentText = txt,
                                lastSentBytes = stopBytes,
                                currentActionNameZh = "停止"
                            )
                        }
                        delay(50L)
                    }
                }
            }
        }
    }

    fun onJoystickVectorChanged(normX: Float, normY: Float) {
        val js = _joystickSession.value
        if (js.emergencyStopLocked) {
            // 急停锁定期间忽略摇杆
            _joystickSession.update { it.copy(normX = 0f, normY = 0f) }
            return
        }

        val clampedX = normX.coerceIn(-1f, 1f)
        val clampedY = normY.coerceIn(-1f, 1f)
        _joystickSession.update { it.copy(normX = clampedX, normY = clampedY) }

        val settings = settingsState.value
        when (val proto = activeProtocol.value) {
            is SelectedProtocol.BuiltinGamepad -> {
                val deadzone = settings.appDeadzonePercent / 100f
                val m = hypot(clampedX.toDouble(), clampedY.toDouble()).toFloat()
                val newSector = if (m < deadzone) {
                    -1
                } else {
                    val deg = ((Math.toDegrees(kotlin.math.atan2(clampedY.toDouble(), clampedX.toDouble())) + 360.0) % 360.0)
                    (((deg + 22.5) % 360.0) / 45.0).toInt().coerceIn(0, 7)
                }
                if (newSector != lastHapticSector) {
                    if (newSector >= 0) {
                        if (settings.hapticFeedbackEnabled) {
                            _hapticTickEvent.update { it + 1L }
                        }
                        recordDirectionSwitchAndSpeedHandWindow()
                    }
                    lastHapticSector = newSector
                }
            }

            is SelectedProtocol.CustomAction -> {
                handleActionJoystickDirection(proto.profile, clampedX, clampedY, settings.hapticFeedbackEnabled)
            }
        }
    }

    private fun recordDirectionSwitchAndSpeedHandWindow() {
        val ble = bleState.value
        if (ble.connectionStatus != BleConnectionStatus.CONNECTED || ble.isVirtualDevice) return

        sessionDirectionSwitches += 1
        val now = System.currentTimeMillis()
        recentDirectionSwitchTimestampsMs.addLast(now)
        while (recentDirectionSwitchTimestampsMs.isNotEmpty() &&
            now - recentDirectionSwitchTimestampsMs.first() > 60_000L
        ) {
            recentDirectionSwitchTimestampsMs.removeFirst()
        }
        val windowCount = recentDirectionSwitchTimestampsMs.size
        viewModelScope.launch {
            repository.incrementVipDirectionSwitchCount(switchesInLast60s = windowCount)
        }
    }

    private fun handleActionJoystickDirection(
        profile: ActionProtocolProfile,
        normX: Float,
        normY: Float,
        hapticEnabled: Boolean
    ) {
        val newDir = actionDiscretizer.evaluateDirection(normX, normY)
        if (newDir == lastActionDirection) return

        val prevDir = lastActionDirection
        lastActionDirection = newDir

        if (newDir != null) {
            if (hapticEnabled) {
                _hapticTickEvent.update { it + 1L }
            }
            recordDirectionSwitchAndSpeedHandWindow()
        }

        stopActionRepeatJob()

        if (newDir == null) {
            // 摇杆回中（进入死区）时：连发 3 次 stop（间隔 50ms），并停止重复发送
            _joystickSession.update {
                it.copy(
                    currentActionNameZh = "停止",
                    unconfiguredDirectionHint = null
                )
            }
            sendActionStopTriple(profile)
            return
        }

        // 进入新方向
        val rawAction = profile.getAction(newDir)
        if (rawAction.isNullOrBlank()) {
            // 某个方向的动作为 null 时，推到该方向不发送任何内容，并在信息面板提示"协议里没有配置：左前"
            _joystickSession.update {
                it.copy(
                    currentActionNameZh = "${newDir.labelZh}（未配置）",
                    unconfiguredDirectionHint = "协议里没有配置：${newDir.labelZh}"
                )
            }
            return
        }

        val actionBytes = ProtocolPayloadEncoder.encodeAction(profile, rawAction) ?: return

        actionRepeatJob = viewModelScope.launch {
            // 方向直接切换时如果 stopBetween 为真，先发一次 stop
            if (prevDir != null && profile.stopBetween) {
                profile.getAction(ActionKey.STOP)?.let { stopRaw ->
                    ProtocolPayloadEncoder.encodeAction(profile, stopRaw)?.let { stopBytes ->
                        bleManager.enqueueWrite(stopBytes)
                        delay(35L)
                    }
                }
            }

            _joystickSession.update {
                it.copy(
                    currentActionNameZh = newDir.labelZh,
                    unconfiguredDirectionHint = null
                )
            }

            if (profile.send.behavior == "repeat") {
                val repeatInterval = profile.send.repeatMs.coerceIn(30, 500).toLong()
                while (isActive) {
                    sendActionBytesAndRecord(actionBytes, newDir.labelZh)
                    delay(repeatInterval)
                }
            } else {
                sendActionBytesAndRecord(actionBytes, newDir.labelZh)
            }
        }
    }

    fun onRotateButtonChanged(isCcw: Boolean, pressed: Boolean) {
        val js = _joystickSession.value
        if (js.emergencyStopLocked && pressed) return

        _joystickSession.update {
            if (isCcw) it.copy(rotateCcwPressed = pressed) else it.copy(rotateCwPressed = pressed)
        }

        val proto = activeProtocol.value
        if (proto is SelectedProtocol.CustomAction) {
            val profile = proto.profile
            val key = if (isCcw) ActionKey.ROTATE_LEFT else ActionKey.ROTATE_RIGHT
            val raw = profile.getAction(key) ?: return
            val bytes = ProtocolPayloadEncoder.encodeAction(profile, raw) ?: return

            stopActionRepeatJob()
            if (pressed) {
                actionRepeatJob = viewModelScope.launch {
                    if (profile.send.behavior == "repeat") {
                        val interval = profile.send.repeatMs.coerceIn(30, 500).toLong()
                        while (isActive) {
                            sendActionBytesAndRecord(bytes, key.labelZh)
                            delay(interval)
                        }
                    } else {
                        sendActionBytesAndRecord(bytes, key.labelZh)
                    }
                }
            } else {
                sendActionStopTriple(profile)
            }
        }
    }

    fun onHornButtonChanged(pressed: Boolean) {
        val js = _joystickSession.value
        if (js.emergencyStopLocked && pressed) return

        _joystickSession.update { it.copy(hornPressed = pressed) }
        val ble = bleState.value
        if (pressed && ble.connectionStatus == BleConnectionStatus.CONNECTED && !ble.isVirtualDevice) {
            sessionHornCount += 1
            viewModelScope.launch {
                repository.incrementVipHornCount()
            }
        }

        val settings = settingsState.value
        when (val proto = activeProtocol.value) {
            is SelectedProtocol.BuiltinGamepad -> {
                if (pressed) {
                    if (settings.phoneHornSoundEnabled) {
                        hornSynthesizer.startHorn(settings.phoneHornTone)
                    }
                } else {
                    hornSynthesizer.stopHorn()
                }
            }

            is SelectedProtocol.CustomAction -> {
                val profile = proto.profile
                val hornOnRaw = profile.getAction(ActionKey.HORN_ON) ?: return
                val hornOffRaw = profile.getAction(ActionKey.HORN_OFF)

                if (!hornOffRaw.isNullOrBlank()) {
                    // 同时有 hornOn 和 hornOff 时，按住发 hornOn、松开发 hornOff
                    if (pressed) {
                        if (settings.phoneHornSoundEnabled) {
                            hornSynthesizer.startHorn(settings.phoneHornTone)
                        }
                        ProtocolPayloadEncoder.encodeAction(profile, hornOnRaw)?.let {
                            sendActionBytesAndRecord(it, ActionKey.HORN_ON.labelZh)
                        }
                    } else {
                        hornSynthesizer.stopHorn()
                        ProtocolPayloadEncoder.encodeAction(profile, hornOffRaw)?.let {
                            sendActionBytesAndRecord(it, ActionKey.HORN_OFF.labelZh)
                        }
                    }
                } else {
                    // 只有 hornOn 时，点一下（按下瞬间）发一次
                    if (pressed) {
                        if (settings.phoneHornSoundEnabled) {
                            hornSynthesizer.playShortBurst(settings.phoneHornTone)
                        }
                        ProtocolPayloadEncoder.encodeAction(profile, hornOnRaw)?.let {
                            sendActionBytesAndRecord(it, ActionKey.HORN_ON.labelZh)
                        }
                    }
                }
            }
        }
    }

    fun onLightButtonClicked() {
        val js = _joystickSession.value
        if (js.emergencyStopLocked) return
        sessionLightToggleCount += 1

        when (val proto = activeProtocol.value) {
            is SelectedProtocol.BuiltinGamepad -> {
                // 由 00 变成 01 的那一刻，车灯切换一次（开↔关）；所以按一下灯要发 D=01 至少 2 帧，再恢复 00
                lightPulseFramesRemaining = 2
                _joystickSession.update { it.copy(estimatedLightOn = !it.estimatedLightOn) }
            }

            is SelectedProtocol.CustomAction -> {
                val profile = proto.profile
                val toggleRaw = profile.getAction(ActionKey.LIGHT_TOGGLE)
                val lightOnRaw = profile.getAction(ActionKey.LIGHT_ON)
                val lightOffRaw = profile.getAction(ActionKey.LIGHT_OFF)

                when {
                    !toggleRaw.isNullOrBlank() -> {
                        ProtocolPayloadEncoder.encodeAction(profile, toggleRaw)?.let {
                            sendActionBytesAndRecord(it, ActionKey.LIGHT_TOGGLE.labelZh)
                        }
                        _joystickSession.update { it.copy(estimatedLightOn = !it.estimatedLightOn) }
                    }
                    !lightOnRaw.isNullOrBlank() && !lightOffRaw.isNullOrBlank() -> {
                        val nextOn = !js.actionLightAlternatingOn
                        val raw = if (nextOn) lightOnRaw else lightOffRaw
                        val label = if (nextOn) ActionKey.LIGHT_ON.labelZh else ActionKey.LIGHT_OFF.labelZh
                        ProtocolPayloadEncoder.encodeAction(profile, raw)?.let {
                            sendActionBytesAndRecord(it, label)
                        }
                        _joystickSession.update {
                            it.copy(
                                actionLightAlternatingOn = nextOn,
                                estimatedLightOn = nextOn
                            )
                        }
                    }
                    !lightOnRaw.isNullOrBlank() -> {
                        ProtocolPayloadEncoder.encodeAction(profile, lightOnRaw)?.let {
                            sendActionBytesAndRecord(it, ActionKey.LIGHT_ON.labelZh)
                        }
                        _joystickSession.update { it.copy(estimatedLightOn = true) }
                    }
                    !lightOffRaw.isNullOrBlank() -> {
                        ProtocolPayloadEncoder.encodeAction(profile, lightOffRaw)?.let {
                            sendActionBytesAndRecord(it, ActionKey.LIGHT_OFF.labelZh)
                        }
                        _joystickSession.update { it.copy(estimatedLightOn = false) }
                    }
                }
            }
        }
    }

    /**
     * 急停按钮：
     * 按下后立刻发停止（手柄帧连发 3 帧空档帧；动作协议连发 3 次 stop），
     * 之后忽略摇杆，直到手指松开再点一次解除。
     */
    fun onEmergencyStopClicked() {
        val js = _joystickSession.value
        if (js.isLineFollowSubMode) {
            hornSynthesizer.stopHorn()
            stopLineFollowingAndReturnToManual(
                keepLineFollowSubMode = true,
                isEmergencyStop = true
            )
            return
        }

        val currentlyLocked = js.emergencyStopLocked
        if (!currentlyLocked) {
            stopActionRepeatJob()
            hornSynthesizer.stopHorn()
            gamepadEngine.reset()
            actionDiscretizer.reset()
            lastActionDirection = null
            lightPulseFramesRemaining = 0

            _joystickSession.update {
                it.copy(
                    emergencyStopLocked = true,
                    normX = 0f,
                    normY = 0f,
                    rotateCcwPressed = false,
                    rotateCwPressed = false,
                    hornPressed = false,
                    estimatedLightOn = false,
                    currentActionNameZh = "手机端急停控制已锁定"
                )
            }
            sendImmediateStopBurst()
        } else {
            // 再次点击解除急停
            _joystickSession.update {
                it.copy(
                    emergencyStopLocked = false,
                    normX = 0f,
                    normY = 0f,
                    currentActionNameZh = "停止"
                )
            }
        }
    }

    fun onActionSpeedStepButton(isSpeedUp: Boolean) {
        val js = _joystickSession.value
        if (js.emergencyStopLocked) return
        val proto = activeProtocol.value as? SelectedProtocol.CustomAction ?: return
        val key = if (isSpeedUp) ActionKey.SPEED_UP else ActionKey.SPEED_DOWN
        val raw = proto.profile.getAction(key) ?: return
        val bytes = ProtocolPayloadEncoder.encodeAction(proto.profile, raw) ?: return
        sendActionBytesAndRecord(bytes, key.labelZh)
    }

    fun onActionSpeedSliderChanged(newStep: Int) {
        val js = _joystickSession.value
        if (js.emergencyStopLocked) return
        val proto = activeProtocol.value as? SelectedProtocol.CustomAction ?: return
        val speedCfg = proto.profile.speed ?: return
        val clamped = newStep.coerceIn(speedCfg.min, speedCfg.max)
        if (clamped == js.currentSpeedStep) return

        _joystickSession.update { it.copy(currentSpeedStep = clamped) }
        val bytes = ProtocolPayloadEncoder.encodeSpeed(proto.profile, clamped) ?: return
        sendActionBytesAndRecord(bytes, "调速档位 $clamped")
    }

    private fun stopActionRepeatJob() {
        actionRepeatJob?.cancel()
        actionRepeatJob = null
    }

    private fun sendActionStopTriple(profile: ActionProtocolProfile) {
        val stopRaw = profile.getAction(ActionKey.STOP) ?: return
        val stopBytes = ProtocolPayloadEncoder.encodeAction(profile, stopRaw) ?: return
        viewModelScope.launch {
            repeat(3) {
                sendActionBytesAndRecord(stopBytes, "停止")
                delay(50L)
            }
        }
    }

    private fun sendActionBytesAndRecord(bytes: ByteArray, actionLabelZh: String) {
        bleManager.enqueueWrite(bytes)
        val isAscii = (activeProtocol.value as? SelectedProtocol.CustomAction)
            ?.profile?.format.equals("ascii", ignoreCase = true)
        _joystickSession.update {
            it.copy(
                lastSentHex = ProtocolPayloadEncoder.toHexString(bytes),
                lastSentText = if (isAscii) ProtocolPayloadEncoder.toDotAscii(bytes) else "",
                lastSentBytes = bytes,
                currentActionNameZh = actionLabelZh
            )
        }
    }

    // ==================== 调试模式（串口 / 记录 / 帮助） ====================

    fun selectDebugTab(tab: DebugTab) {
        _currentDebugTab.value = tab
    }

    fun setDebugRxPaused(paused: Boolean) {
        _debugSession.update { it.copy(isRxPaused = paused) }
    }

    fun setDebugRxHexMode(hexMode: Boolean) {
        _debugSession.update { it.copy(isRxHexMode = hexMode) }
    }

    fun setDebugParseTelemetryCardEnabled(enabled: Boolean) {
        _debugSession.update { it.copy(parseTelemetryCardEnabled = enabled) }
    }

    fun clearDebugRxArea() {
        _debugSession.update {
            it.copy(
                rxSegments = emptyList(),
                rxTotalBytes = 0L
            )
        }
    }

    fun setRecordFilterMode(mode: RecordFilterMode) {
        _debugSession.update { it.copy(recordFilter = mode) }
    }

    /**
     * 处理来自 BLE 或虚拟小车的原始接收小包：
     * 1. 回显检测：在发送后 500ms 窗口内累积收到的字节，若等于刚发送的内容则显示绿色“✓ 小车已回显”
     * 2. 接收区累积：合并同源连续字节段，避免 BLE 20 字节拆包导致的 UTF-8/GBK 汉字截断乱码或异常断行；
     *    同时按接收区缓存大小上限自动丢弃最早的内容。
     */
    private fun handleDebugRawRxChunk(bytes: ByteArray, isSimulated: Boolean) {
        if (bytes.isEmpty()) return

        // 更新最近一次收到的字节（供“分解”按钮使用）
        _debugSession.update { it.copy(lastReceivedRawBytes = bytes) }

        // 检查回显检测
        if (_debugSession.value.echoStatus == EchoCheckStatus.WAITING && expectedEchoBytes.isNotEmpty()) {
            echoRxAccumulator.write(bytes)
            val acc = echoRxAccumulator.toByteArray()
            if (acc.contentEquals(expectedEchoBytes) || containsSubArray(acc, expectedEchoBytes)) {
                echoCheckJob?.cancel()
                _debugSession.update { it.copy(echoStatus = EchoCheckStatus.ECHOED) }
            }
        }

        // 若接收区暂停，则不追加到接收区显示缓存
        if (_debugSession.value.isRxPaused) return

        val maxChars = settingsState.value.debugRxBufferLimit
        val maxBytesApprox = if (maxChars > 0) (maxChars * 2).coerceAtLeast(128) else 0

        _debugSession.update { current ->
            val newTotal = current.rxTotalBytes + bytes.size
            val segments = current.rxSegments.toMutableList()
            val lastSeg = segments.lastOrNull()
            if (lastSeg != null && lastSeg.isSimulated == isSimulated) {
                // 合并到同一来源的字节段，彻底防止多字节字符被拆包截断或异常断行
                val combined = ByteArray(lastSeg.bytes.size + bytes.size)
                System.arraycopy(lastSeg.bytes, 0, combined, 0, lastSeg.bytes.size)
                System.arraycopy(bytes, 0, combined, lastSeg.bytes.size, bytes.size)
                segments[segments.lastIndex] = lastSeg.copy(bytes = combined)
            } else {
                segments.add(
                    DebugSerialChunk(
                        id = debugChunkIdGenerator.getAndIncrement(),
                        timestampMs = System.currentTimeMillis(),
                        bytes = bytes,
                        isSimulated = isSimulated
                    )
                )
            }

            // 按缓存上限裁剪最早的数据（0 表示不限制）
            if (maxBytesApprox > 0) {
                var totalBuffered = segments.sumOf { it.bytes.size }
                while (totalBuffered > maxBytesApprox && segments.isNotEmpty()) {
                    val excess = totalBuffered - maxBytesApprox
                    val first = segments.first()
                    if (first.bytes.size <= excess) {
                        totalBuffered -= first.bytes.size
                        segments.removeAt(0)
                    } else {
                        val trimmed = first.bytes.copyOfRange(excess, first.bytes.size)
                        segments[0] = first.copy(bytes = trimmed)
                        totalBuffered -= excess
                    }
                }
            }

            current.copy(
                rxSegments = segments,
                rxTotalBytes = newTotal
            )
        }
    }

    private fun containsSubArray(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }

    /**
     * 调试模式主动发送（文本或 HEX）：
     * - 文本模式：自动在末尾追加设置里的“换行格式”
     * - HEX 模式：校验格式，不合法提示“HEX 格式不正确”且不发送，不追加换行
     * - 大量数据按“发送间隔”每次 20 字节分包发送
     */
    fun sendDebugManualInput(input: String, isHexMode: Boolean): Boolean {
        val settings = settingsState.value
        val payload: ByteArray
        val summaryLabel: String

        if (isHexMode) {
            val parsed = DebugHexCodec.parseFlexibleHex(input)
            if (parsed == null) {
                showToastBanner("HEX 格式不正确")
                return false
            }
            payload = parsed
            summaryLabel = "HEX: ${ProtocolPayloadEncoder.toHexString(parsed)}"
        } else {
            if (input.isEmpty()) {
                showToastBanner("请输入要发送的文本")
                return false
            }
            val withNewline = input + settings.debugNewline
            val charset = DebugHexCodec.resolveCharset(settings.debugCharset)
            payload = withNewline.toByteArray(charset)
            summaryLabel = "文本: ${ProtocolPayloadEncoder.toPrintableAscii(payload)} (${ProtocolPayloadEncoder.toHexString(payload)})"
        }

        if (bleState.value.connectionStatus != BleConnectionStatus.CONNECTED) {
            showToastBanner("当前未连接设备，请先连接小车或虚拟小车")
            return false
        }

        if (isHexMode && !bleState.value.isVirtualDevice) {
            viewModelScope.launch {
                repository.incrementVipDebugHexSentCount()
            }
        }

        dispatchDebugBytesWithChunking(payload, summaryLabel)
        return true
    }

    /**
     * 调试模式按键触发（支持自锁与非自锁）：
     * - 非自锁：按下触发“按下发送”，松开触发“松开发送”；若按下和松开都有内容且极短时间内连续触发，中间自动加入“发送间隔”
     * - 自锁：完整点一次触发“按下发送”，再完整点一次触发“松开发送”
     */
    fun onDebugKeypadHoldChanged(button: DebugKeypadButton, pressed: Boolean) {
        if (button.isLatching) return
        val raw = if (pressed) button.pressPayload else button.releasePayload
        val isHex = if (pressed) button.pressIsHex else button.releaseIsHex
        if (raw.isBlank()) return

        val bytes = encodeDebugKeypadPayload(raw, isHex) ?: return
        if (isHex && bleState.value.connectionStatus == BleConnectionStatus.CONNECTED && !bleState.value.isVirtualDevice) {
            viewModelScope.launch {
                repository.incrementVipDebugHexSentCount()
            }
        }
        val actionTitle = "${button.label}${if (pressed) "(按下)" else "(松开)"}: ${ProtocolPayloadEncoder.toHexString(bytes)}"
        val intervalMs = settingsState.value.debugTxIntervalMs.toLong()
        dispatchDebugBytesWithChunking(
            payload = bytes,
            summaryLabel = actionTitle,
            preDelayMs = if (!pressed && button.pressPayload.isNotBlank() && intervalMs > 0) intervalMs else 0L
        )
    }

    fun onDebugKeypadLatchClicked(button: DebugKeypadButton) {
        if (!button.isLatching) return
        val currentlyLatched = _debugSession.value.latchedButtonIds.contains(button.id)
        val nextLatched = !currentlyLatched
        _debugSession.update { state ->
            val updated = state.latchedButtonIds.toMutableSet()
            if (nextLatched) updated.add(button.id) else updated.remove(button.id)
            state.copy(latchedButtonIds = updated)
        }

        val raw = if (nextLatched) button.pressPayload else button.releasePayload
        val isHex = if (nextLatched) button.pressIsHex else button.releaseIsHex
        if (raw.isBlank()) return

        val bytes = encodeDebugKeypadPayload(raw, isHex) ?: return
        if (isHex && bleState.value.connectionStatus == BleConnectionStatus.CONNECTED && !bleState.value.isVirtualDevice) {
            viewModelScope.launch {
                repository.incrementVipDebugHexSentCount()
            }
        }
        val actionTitle = "${button.label}${if (nextLatched) "(自锁开)" else "(自锁关)"}: ${ProtocolPayloadEncoder.toHexString(bytes)}"
        dispatchDebugBytesWithChunking(bytes, actionTitle)
    }

    private fun encodeDebugKeypadPayload(raw: String, isHex: Boolean): ByteArray? {
        return if (isHex) {
            val parsed = DebugHexCodec.parseFlexibleHex(raw)
            if (parsed == null) {
                showToastBanner("按键 HEX 格式不正确：$raw")
            }
            parsed
        } else {
            val charset = DebugHexCodec.resolveCharset(settingsState.value.debugCharset)
            raw.toByteArray(charset)
        }
    }

    private fun dispatchDebugBytesWithChunking(
        payload: ByteArray,
        summaryLabel: String,
        preDelayMs: Long = 0L
    ) {
        if (payload.isEmpty()) return
        if (bleState.value.connectionStatus != BleConnectionStatus.CONNECTED) {
            showToastBanner("当前未连接设备，请先连接小车或虚拟小车")
            return
        }

        val settings = settingsState.value
        val intervalMs = settings.debugTxIntervalMs.coerceAtLeast(0).toLong()

        // 启动 500ms 回显检测
        echoCheckJob?.cancel()
        if (settings.debugEchoDetection) {
            expectedEchoBytes = payload.copyOf()
            echoRxAccumulator.reset()
            _debugSession.update {
                it.copy(
                    lastSentDisplaySummary = summaryLabel,
                    lastSentRawBytes = payload.copyOf(),
                    echoStatus = EchoCheckStatus.WAITING
                )
            }
            echoCheckJob = viewModelScope.launch {
                delay(500L)
                _debugSession.update { state ->
                    if (state.echoStatus == EchoCheckStatus.WAITING) {
                        state.copy(echoStatus = EchoCheckStatus.NOT_ECHOED)
                    } else state
                }
            }
        } else {
            _debugSession.update {
                it.copy(
                    lastSentDisplaySummary = summaryLabel,
                    lastSentRawBytes = payload.copyOf(),
                    echoStatus = EchoCheckStatus.IDLE
                )
            }
        }

        debugSendJob = viewModelScope.launch {
            if (preDelayMs > 0L) {
                delay(preDelayMs)
            }
            var offset = 0
            while (offset < payload.size && isActive) {
                val end = (offset + 20).coerceAtMost(payload.size)
                val chunk = payload.copyOfRange(offset, end)
                bleManager.enqueueWrite(chunk)
                offset = end
                if (offset < payload.size && intervalMs > 0L) {
                    delay(intervalMs)
                }
            }
        }
    }

    // ==================== 协议档案增删改查 ====================

    fun useProtocolProfile(protocolId: String) {
        val mac = bleState.value.connectedDeviceMac
        viewModelScope.launch {
            repository.setProtocolForDevice(mac, protocolId)
            showToastBanner("已切换当前协议")
            _driveSubScreen.value = DriveSubScreen.MainTabs
        }
    }

    fun saveProtocolProfile(
        profile: ActionProtocolProfile,
        selectImmediately: Boolean = true,
        onSaved: ((ActionProtocolProfile) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val currentList = settingsState.value.customProfiles.toMutableList()
            val idx = currentList.indexOfFirst { it.id == profile.id }
            if (idx >= 0) {
                currentList[idx] = profile
            } else {
                currentList.add(0, profile)
            }
            repository.saveCustomProfiles(currentList)
            if (selectImmediately) {
                val mac = bleState.value.connectedDeviceMac
                repository.setProtocolForDevice(mac, profile.id)
            }
            onSaved?.invoke(profile)
        }
    }

    fun duplicateProtocolProfile(profile: ActionProtocolProfile) {
        val copy = profile.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = "${profile.name} (副本)"
        )
        saveProtocolProfile(copy, selectImmediately = false)
        showToastBanner("已复制档案「${copy.name}」")
    }

    fun deleteProtocolProfile(profileId: String) {
        viewModelScope.launch {
            val currentList = settingsState.value.customProfiles.filterNot { it.id == profileId }
            repository.saveCustomProfiles(currentList)
            if (activeProtocol.value.profileId == profileId) {
                val mac = bleState.value.connectedDeviceMac
                repository.setProtocolForDevice(mac, BUILTIN_GAMEPAD_PROTOCOL_ID)
            }
            showToastBanner("已删除协议档案")
        }
    }

    // ==================== 课堂实验辅助方法 ====================

    /**
     * 课堂实验急停 / 离开页面安全规则：连发 3 帧空档帧 (DD 77 00 00 00 00 00 00)
     */
    fun sendLabSafetyNeutralBurst() {
        viewModelScope.launch {
            repeat(3) {
                bleManager.enqueueWrite(GamepadFrameEngine.NEUTRAL_FRAME_BYTES)
                delay(45L)
            }
        }
    }

    /**
     * 标记某个课堂实验为“已完成”并持久化保存
     */
    fun completeLabExperiment(labId: Int) {
        viewModelScope.launch {
            repository.markLabCompleted(labId)
            showToastBanner("已完成实验 $labId！")
        }
    }

    override fun onCleared() {
        super.onCleared()
        hornSynthesizer.stopHorn()
        bleManager.close()
    }
}
