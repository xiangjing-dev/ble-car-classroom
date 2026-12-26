package com.example.ble

import com.example.protocol.ActionKey
import com.example.protocol.ActionProtocolProfile
import com.example.protocol.FrameDissector
import com.example.protocol.ProtocolPayloadEncoder
import com.example.protocol.SelectedProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

const val VIRTUAL_CAR_MAC = "VIRTUAL:00:00:00:00:01"
const val VIRTUAL_CAR_NAME = "虚拟小车（模拟，无需硬件）"

data class VirtualCarState(
    val isRunning: Boolean = false,
    // 场地俯视图位置与朝向：posX, posY 范围 [-1f, 1f]，headingDeg 为车头朝向角度（0°=向上/正前方，顺时针为正）
    val posX: Float = 0f,
    val posY: Float = 0f,
    val headingDeg: Float = 0f,
    // 运动与外设状态
    val motionCode: Int = 0, // 0停止,1前,2后,3左移,4右移,5左前,6右前,7左后,8右后,9逆时针,10顺时针
    val dutyCyclePercent: Int = 0,
    val hornOn: Boolean = false,
    val lightOn: Boolean = false,
    val isLocked: Boolean = false,
    val stopReasonCode: Int = 0, // 0正常, 1车上F1按键, 3蓝牙信号丢失
    val lastReceivedCommandSummary: String = "—",
    // 可调模拟参数（滑杆与按键）
    val obstacleDistanceMm: Int = 800, // 20..2000mm，默认 800
    val batteryMv: Int = 7600,         // 6000..8400mV，默认 7600
    val carSpeedLimitL: Int = 40,      // 默认 40，范围 0..100（模拟 F3/F4 ±10）
    val simulatedF1Pressed: Boolean = false,
    val echoSerialData: Boolean = true, // 串口/动作指令原样回显开关（用于调试模式回显检测演示）
    // 动作型档案自测统计
    val recognizedActionCounts: Map<String, Int> = emptyMap(),
    val actionRecognitionLogs: List<String> = emptyList()
) {
    val motionNameZh: String
        get() = when (motionCode) {
            0 -> "停止"
            1 -> "前进"
            2 -> "后退"
            3 -> "左平移"
            4 -> "右平移"
            5 -> "左前平移"
            6 -> "右前平移"
            7 -> "左后平移"
            8 -> "右后平移"
            9 -> "逆时针旋转"
            10 -> "顺时针旋转"
            else -> "停止"
        }

    val stopReasonZh: String
        get() = when (stopReasonCode) {
            0 -> "正常 / 命令"
            1 -> "车上 F1 按键急停"
            3 -> "蓝牙信号丢失 (500ms)"
            else -> "其他 ($stopReasonCode)"
        }
}

/**
 * 第 1 节：虚拟小车模拟器（同时支持 1.1 内置手柄帧协议与 1.2 学生动作型档案自测）
 */
class VirtualCarSimulator(
    private val onEmitBytesToApp: (ByteArray) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(VirtualCarState())
    val state: StateFlow<VirtualCarState> = _state.asStateFlow()

    var currentProtocolProvider: () -> SelectedProtocol = { SelectedProtocol.BuiltinGamepad }

    private var simLoopJob: Job? = null
    private var actionUnrecognizedTimeoutJob: Job? = null

    private val gamepadBuffer = ArrayList<Byte>(32)
    private val actionBuffer = ByteArrayOutputStream(64)

    private var prevDBit: Int = 0
    private var lastValidFrameTimeMs: Long = 0L
    private var hasReceivedActiveFrameSinceUnlock: Boolean = false
    private var telemetrySeq: Int = 1
    private var actionModeCustomDuty: Int = 40

    fun start() {
        stop()
        gamepadBuffer.clear()
        actionBuffer.reset()
        prevDBit = 0
        lastValidFrameTimeMs = System.currentTimeMillis()
        hasReceivedActiveFrameSinceUnlock = false
        telemetrySeq = 1
        actionModeCustomDuty = _state.value.carSpeedLimitL.coerceAtLeast(25)

        _state.update {
            it.copy(
                isRunning = true,
                motionCode = 0,
                dutyCyclePercent = 0,
                hornOn = false,
                lightOn = false,
                isLocked = false,
                stopReasonCode = 0,
                simulatedF1Pressed = false,
                lastReceivedCommandSummary = "—"
            )
        }

        simLoopJob = scope.launch {
            var tickCount = 0
            while (isActive && _state.value.isRunning) {
                val now = System.currentTimeMillis()
                updatePhysicsAndSafety(now)

                // 每 200ms (4 * 50ms) 发送一行遥测 T,1,...
                if (tickCount % 4 == 0) {
                    val s = _state.value
                    val seq = telemetrySeq++
                    val line = "T,1,$seq,6,${s.motionCode},${s.dutyCyclePercent},${s.obstacleDistanceMm},1,${s.stopReasonCode},${s.batteryMv},0\r\n"
                    onEmitBytesToApp(line.toByteArray(Charsets.UTF_8))
                }

                // 每 1000ms (20 * 50ms) 发送一行能力广播 STC8C,1,15
                if (tickCount % 20 == 2) {
                    onEmitBytesToApp("STC8C,1,15\r\n".toByteArray(Charsets.UTF_8))
                }

                tickCount++
                delay(50L)
            }
        }
    }

    fun stop() {
        simLoopJob?.cancel()
        simLoopJob = null
        actionUnrecognizedTimeoutJob?.cancel()
        actionUnrecognizedTimeoutJob = null
        _state.update {
            it.copy(
                isRunning = false,
                motionCode = 0,
                dutyCyclePercent = 0,
                hornOn = false
            )
        }
    }

    fun resetPosition() {
        _state.update {
            it.copy(
                posX = 0f,
                posY = 0f,
                headingDeg = 0f
            )
        }
    }

    fun setObstacleDistanceMm(mm: Int) {
        _state.update { it.copy(obstacleDistanceMm = mm.coerceIn(20, 2000)) }
    }

    fun setBatteryMv(mv: Int) {
        _state.update { it.copy(batteryMv = mv.coerceIn(6000, 8400)) }
    }

    fun adjustCarSpeedLimitL(delta: Int) {
        _state.update {
            val nextL = (it.carSpeedLimitL + delta).coerceIn(0, 100)
            actionModeCustomDuty = nextL.coerceAtLeast(20)
            it.copy(carSpeedLimitL = nextL)
        }
    }

    fun setSimulatedF1Pressed(pressed: Boolean) {
        _state.update { current ->
            if (pressed) {
                // 模拟 F1 被按下 → 停车，停车原因记为 1，并上锁，车灯自动关闭
                current.copy(
                    simulatedF1Pressed = true,
                    motionCode = 0,
                    dutyCyclePercent = 0,
                    hornOn = false,
                    lightOn = false,
                    isLocked = true,
                    stopReasonCode = 1
                )
            } else {
                current.copy(simulatedF1Pressed = false)
            }
        }
    }

    fun setEchoSerialData(enabled: Boolean) {
        _state.update { it.copy(echoSerialData = enabled) }
    }

    fun clearActionSelfTestStats() {
        _state.update {
            it.copy(
                recognizedActionCounts = emptyMap(),
                actionRecognitionLogs = emptyList()
            )
        }
    }

    /**
     * 接收来自 App 发送的字节流
     */
    @Synchronized
    fun onReceiveBytesFromApp(bytes: ByteArray) {
        if (bytes.isEmpty() || !_state.value.isRunning) return

        val isBinaryFrameHeader = bytes.size >= 2 &&
            (bytes[0].toInt() and 0xFF) == 0xDD &&
            ((bytes[1].toInt() and 0xFF) == 0x77 || (bytes[1].toInt() and 0xFF) == 0x78)

        val proto = currentProtocolProvider()
        if (proto is SelectedProtocol.CustomAction && !isBinaryFrameHeader) {
            // 若开启了回显检测演示，把收到的非二进制帧数据原样回发给接收端
            if (_state.value.echoSerialData) {
                scope.launch {
                    delay(12L)
                    onEmitBytesToApp(bytes)
                }
            }
            processActionProtocolBytes(bytes, proto.profile)
        } else {
            // 如果在内置协议下收到非 DD 77 / DD 78 的普通可打印串口文本且开启了回显，支持原样回显
            val isPrintableAscii = bytes.all {
                val u = it.toInt() and 0xFF
                u in 32..126 || u == 0x0D || u == 0x0A || u == 0x09
            }
            if (!isBinaryFrameHeader && isPrintableAscii && _state.value.echoSerialData && gamepadBuffer.isEmpty()) {
                scope.launch {
                    delay(12L)
                    onEmitBytesToApp(bytes)
                }
            }
            processBinaryFrameStream(bytes)
        }
    }

    private fun processBinaryFrameStream(incoming: ByteArray) {
        for (b in incoming) {
            gamepadBuffer.add(b)
        }

        // 丢弃缓冲区头部所有非 0xDD 的字节
        while (gamepadBuffer.isNotEmpty() && (gamepadBuffer[0].toInt() and 0xFF) != 0xDD) {
            gamepadBuffer.removeAt(0)
        }

        // 扫描缓冲区寻找 DD 77 或 DD 78 开头的 8 字节帧
        while (gamepadBuffer.size >= 2) {
            val b0 = gamepadBuffer[0].toInt() and 0xFF
            val b1 = gamepadBuffer[1].toInt() and 0xFF
            if (b0 != 0xDD || (b1 != 0x77 && b1 != 0x78)) {
                gamepadBuffer.removeAt(0)
                while (gamepadBuffer.isNotEmpty() && (gamepadBuffer[0].toInt() and 0xFF) != 0xDD) {
                    gamepadBuffer.removeAt(0)
                }
                continue
            }
            if (gamepadBuffer.size < 8) {
                break // 等待后续字节凑齐 8 字节
            }

            val frame = ByteArray(8) { i -> gamepadBuffer[i] }
            repeat(8) { gamepadBuffer.removeAt(0) }

            if (b1 == 0x77) {
                handleGamepadControlFrame(frame)
            } else if (b1 == 0x78) {
                handleManagementFrame(frame)
            }

            while (gamepadBuffer.isNotEmpty() && (gamepadBuffer[0].toInt() and 0xFF) != 0xDD) {
                gamepadBuffer.removeAt(0)
            }
        }
    }

    private fun handleGamepadControlFrame(frame: ByteArray) {
        val x = frame[2].toInt() // 有符号 -128..127
        val y = frame[3].toInt()
        val a = frame[4].toInt() and 0xFF
        val b = frame[5].toInt() and 0xFF
        val c = frame[6].toInt() and 0xFF
        val d = frame[7].toInt() and 0xFF

        // X、Y 超出 -100..100 或 A/B/C/D 不是 0 或 1 时，整帧丢弃
        if (x !in -100..100 || y !in -100..100 ||
            a !in 0..1 || b !in 0..1 || c !in 0..1 || d !in 0..1
        ) {
            return
        }

        val now = System.currentTimeMillis()
        lastValidFrameTimeMs = now
        val hexStr = ProtocolPayloadEncoder.toHexString(frame)

        _state.update { current ->
            if (current.simulatedF1Pressed) {
                // F1 按住期间保持停车与上锁
                return@update current.copy(
                    motionCode = 0,
                    dutyCyclePercent = 0,
                    hornOn = false,
                    lightOn = false,
                    isLocked = true,
                    stopReasonCode = 1,
                    lastReceivedCommandSummary = hexStr
                )
            }

            val isNeutralFrame = abs(x) <= 20 && abs(y) <= 20 && a == 0 && b == 0 && c == 0 && d == 0

            if (current.isLocked) {
                // 上锁状态：只有空档帧且 F1 未按住时才能解锁；解锁的那一帧本身不产生运动，其他帧一律忽略
                if (isNeutralFrame) {
                    prevDBit = 0
                    hasReceivedActiveFrameSinceUnlock = true
                    current.copy(
                        isLocked = false,
                        stopReasonCode = 0,
                        motionCode = 0,
                        dutyCyclePercent = 0,
                        hornOn = false,
                        lastReceivedCommandSummary = "$hexStr (已解锁)"
                    )
                } else {
                    current.copy(lastReceivedCommandSummary = "$hexStr (已上锁忽略)")
                }
            } else {
                hasReceivedActiveFrameSinceUnlock = true
                val limitL = current.carSpeedLimitL.coerceIn(0, 100)

                val (motion, duty) = when {
                    a == 1 && b == 1 -> 0 to 0
                    a == 1 -> 9 to limitL
                    b == 1 -> 10 to limitL
                    abs(x) <= 20 && abs(y) <= 20 -> 0 to 0
                    else -> {
                        val sectorMotion = computeEightSectorMotionCode(x, y)
                        val maxNorm = max(abs(x), abs(y))
                        val computedDuty = floor(limitL * (maxNorm - 20) / 80.0).toInt().coerceIn(0, 100)
                        sectorMotion to computedDuty
                    }
                }

                // 车灯：D 由 0 变 1 的那一帧切换一次开关
                val toggledLight = if (prevDBit == 0 && d == 1) !current.lightOn else current.lightOn
                prevDBit = d

                current.copy(
                    motionCode = motion,
                    dutyCyclePercent = duty,
                    hornOn = (c == 1),
                    lightOn = toggledLight,
                    stopReasonCode = 0,
                    lastReceivedCommandSummary = hexStr
                )
            }
        }
    }

    private fun computeEightSectorMotionCode(x: Int, y: Int): Int {
        val deg = ((Math.toDegrees(atan2(y.toDouble(), x.toDouble())) + 360.0) % 360.0)
        val sector = (((deg + 22.5) % 360.0) / 45.0).toInt().coerceIn(0, 7)
        return when (sector) {
            0 -> 4 // 右平移
            1 -> 6 // 右前
            2 -> 1 // 前进
            3 -> 5 // 左前
            4 -> 3 // 左平移
            5 -> 7 // 左后
            6 -> 2 // 后退
            else -> 8 // 右后
        }
    }

    private fun handleManagementFrame(frame: ByteArray) {
        // DD 78 OP SEQ ARG 00 00 CRC
        val op = frame[2].toInt() and 0xFF
        val seq = frame[3].toInt() and 0xFF
        val arg = frame[4].toInt() and 0xFF
        val crcActual = frame[7].toInt() and 0xFF
        val crcExpected = FrameDissector.computeCrc8(frame, 7)
        if (crcActual != crcExpected) {
            return // CRC 不对则忽略
        }
        val reply = if (op == 1 && arg == 0) {
            "A,$seq,1,0\r\n"
        } else {
            "A,$seq,$op,4\r\n"
        }
        onEmitBytesToApp(reply.toByteArray(Charsets.UTF_8))
    }

    // ==================== 1.2 模拟动作型档案 ====================

    private data class CandidateMatcher(
        val key: String,
        val labelZh: String,
        val actionKey: ActionKey?,
        val speedLevel: Int?,
        val pattern: ByteArray
    )

    private fun processActionProtocolBytes(incoming: ByteArray, profile: ActionProtocolProfile) {
        actionUnrecognizedTimeoutJob?.cancel()
        actionBuffer.write(incoming)

        // 构建候选匹配表（按字节长度从长到短排序：优先匹配最长的）
        val candidates = mutableListOf<CandidateMatcher>()
        for (k in ActionKey.entries) {
            val raw = profile.getAction(k) ?: continue
            val encoded = ProtocolPayloadEncoder.encodeAction(profile, raw) ?: continue
            if (encoded.isNotEmpty()) {
                candidates.add(
                    CandidateMatcher(
                        key = k.jsonKey,
                        labelZh = k.labelZh.replace("（必填）", ""),
                        actionKey = k,
                        speedLevel = null,
                        pattern = encoded
                    )
                )
            }
        }
        val speedCfg = profile.speed
        if (speedCfg != null) {
            for (lv in speedCfg.min..speedCfg.max) {
                val encoded = ProtocolPayloadEncoder.encodeSpeed(profile, lv) ?: continue
                if (encoded.isNotEmpty()) {
                    candidates.add(
                        CandidateMatcher(
                            key = "speed_$lv",
                            labelZh = "调速档位 $lv",
                            actionKey = null,
                            speedLevel = lv,
                            pattern = encoded
                        )
                    )
                }
            }
        }
        candidates.sortByDescending { it.pattern.size }

        var currentBytes = actionBuffer.toByteArray()
        while (currentBytes.isNotEmpty()) {
            // 优先匹配最长的完整指令
            val exactMatch = candidates.firstOrNull { cand ->
                startsWithBytes(currentBytes, cand.pattern)
            }
            if (exactMatch != null) {
                applyMatchedActionToCar(exactMatch, profile)
                val remaining = currentBytes.copyOfRange(exactMatch.pattern.size, currentBytes.size)
                actionBuffer.reset()
                actionBuffer.write(remaining)
                currentBytes = remaining
                continue
            }

            // 检查当前缓冲区是否仍然是某个更长候选指令的前缀
            val isPrefixOfAny = candidates.any { cand ->
                cand.pattern.size > currentBytes.size && startsWithBytes(cand.pattern, currentBytes)
            }

            val snapshotHex = ProtocolPayloadEncoder.toHexString(currentBytes)
            // 如果不可能再匹配任何动作（或等待后续分包超时），等 300ms 后记“未识别：<十六进制>”并清空
            actionUnrecognizedTimeoutJob = scope.launch {
                delay(300L)
                synchronized(this@VirtualCarSimulator) {
                    val pending = actionBuffer.toByteArray()
                    if (pending.isNotEmpty()) {
                        val hex = ProtocolPayloadEncoder.toHexString(pending)
                        actionBuffer.reset()
                        appendActionLog("未识别：$hex", summary = "未识别 ($hex)")
                    }
                }
            }
            if (!isPrefixOfAny) {
                break
            } else {
                break
            }
        }
    }

    private fun applyMatchedActionToCar(match: CandidateMatcher, profile: ActionProtocolProfile) {
        val logLine = "识别到：${match.labelZh}"
        val activeDuty = actionModeCustomDuty.coerceIn(15, 100)

        _state.update { current ->
            val updatedCounts = current.recognizedActionCounts.toMutableMap()
            if (match.actionKey != null) {
                val prev = updatedCounts[match.actionKey.jsonKey] ?: 0
                updatedCounts[match.actionKey.jsonKey] = prev + 1
            }

            var nextMotion = current.motionCode
            var nextDuty = current.dutyCyclePercent
            var nextHorn = current.hornOn
            var nextLight = current.lightOn

            when (match.actionKey) {
                ActionKey.FORWARD -> { nextMotion = 1; nextDuty = activeDuty }
                ActionKey.BACKWARD -> { nextMotion = 2; nextDuty = activeDuty }
                ActionKey.LEFT -> { nextMotion = 3; nextDuty = activeDuty }
                ActionKey.RIGHT -> { nextMotion = 4; nextDuty = activeDuty }
                ActionKey.FORWARD_LEFT -> { nextMotion = 5; nextDuty = activeDuty }
                ActionKey.FORWARD_RIGHT -> { nextMotion = 6; nextDuty = activeDuty }
                ActionKey.BACKWARD_LEFT -> { nextMotion = 7; nextDuty = activeDuty }
                ActionKey.BACKWARD_RIGHT -> { nextMotion = 8; nextDuty = activeDuty }
                ActionKey.ROTATE_LEFT -> { nextMotion = 9; nextDuty = activeDuty }
                ActionKey.ROTATE_RIGHT -> { nextMotion = 10; nextDuty = activeDuty }
                ActionKey.STOP -> { nextMotion = 0; nextDuty = 0 }
                ActionKey.HORN_ON -> { nextHorn = true }
                ActionKey.HORN_OFF -> { nextHorn = false }
                ActionKey.LIGHT_ON -> { nextLight = true }
                ActionKey.LIGHT_OFF -> { nextLight = false }
                ActionKey.LIGHT_TOGGLE -> { nextLight = !nextLight }
                ActionKey.LINE_ON -> { nextMotion = 0; nextDuty = 0 }
                ActionKey.LINE_OFF -> { nextMotion = 0; nextDuty = 0 }
                ActionKey.SPEED_UP -> {
                    actionModeCustomDuty = (actionModeCustomDuty + 10).coerceIn(15, 100)
                    if (nextMotion != 0) nextDuty = actionModeCustomDuty
                }
                ActionKey.SPEED_DOWN -> {
                    actionModeCustomDuty = (actionModeCustomDuty - 10).coerceIn(15, 100)
                    if (nextMotion != 0) nextDuty = actionModeCustomDuty
                }
                null -> {
                    val lv = match.speedLevel
                    val sp = profile.speed
                    if (lv != null && sp != null) {
                        val span = (sp.max - sp.min).coerceAtLeast(1)
                        val ratio = (lv - sp.min).toFloat() / span
                        actionModeCustomDuty = (20 + (80 * ratio).toInt()).coerceIn(15, 100)
                        if (nextMotion != 0) nextDuty = actionModeCustomDuty
                    }
                }
            }

            val updatedLogs = (listOf(logLine) + current.actionRecognitionLogs).take(30)
            current.copy(
                motionCode = nextMotion,
                dutyCyclePercent = nextDuty,
                hornOn = nextHorn,
                lightOn = nextLight,
                isLocked = false,
                stopReasonCode = 0,
                lastReceivedCommandSummary = logLine,
                recognizedActionCounts = updatedCounts,
                actionRecognitionLogs = updatedLogs
            )
        }
    }

    private fun appendActionLog(logLine: String, summary: String) {
        _state.update { current ->
            val updatedLogs = (listOf(logLine) + current.actionRecognitionLogs).take(30)
            current.copy(
                lastReceivedCommandSummary = summary,
                actionRecognitionLogs = updatedLogs
            )
        }
    }

    private fun startsWithBytes(source: ByteArray, prefix: ByteArray): Boolean {
        if (source.size < prefix.size) return false
        for (i in prefix.indices) {
            if (source[i] != prefix[i]) return false
        }
        return true
    }

    private fun updatePhysicsAndSafety(nowMs: Long) {
        val proto = currentProtocolProvider()
        _state.update { current ->
            // 1. 检查内置手柄帧模式下的 500ms 丢信号保护
            if (proto is SelectedProtocol.BuiltinGamepad &&
                !current.isLocked &&
                hasReceivedActiveFrameSinceUnlock &&
                (nowMs - lastValidFrameTimeMs > 500L)
            ) {
                return@update current.copy(
                    motionCode = 0,
                    dutyCyclePercent = 0,
                    hornOn = false,
                    lightOn = false,
                    isLocked = true,
                    stopReasonCode = 3 // 信号丢失
                )
            }

            if (current.motionCode == 0 || current.dutyCyclePercent <= 0) {
                return@update current
            }

            // 2. 根据当前动作与占空比更新小车在场地上的位置与朝向（速度正比于占空比，碰到边缘停住）
            val speedFactor = (current.dutyCyclePercent / 100f) * 0.042f
            val diagFactor = speedFactor * 0.7071f

            // 相对于车头朝向的局部速度 (localVx 向右为正, localVy 向前为正)
            var localVx = 0f
            var localVy = 0f
            var dHeading = 0f

            when (current.motionCode) {
                1 -> localVy = speedFactor                          // 前进
                2 -> localVy = -speedFactor                         // 后退
                3 -> localVx = -speedFactor                         // 左平移
                4 -> localVx = speedFactor                          // 右平移
                5 -> { localVx = -diagFactor; localVy = diagFactor } // 左前
                6 -> { localVx = diagFactor; localVy = diagFactor }  // 右前
                7 -> { localVx = -diagFactor; localVy = -diagFactor }// 左后
                8 -> { localVx = diagFactor; localVy = -diagFactor } // 右后
                9 -> dHeading = -(current.dutyCyclePercent / 100f) * 9.0f // 逆时针旋转
                10 -> dHeading = (current.dutyCyclePercent / 100f) * 9.0f // 顺时针旋转
            }

            val newHeading = (current.headingDeg + dHeading + 360f) % 360f
            val rad = Math.toRadians(newHeading.toDouble())
            val cosH = cos(rad).toFloat()
            val sinH = sin(rad).toFloat()

            // 转换到场地全局坐标（场地 Y 向上为正，X 向右为正；heading=0 时车头朝上 +Y）
            val worldDx = localVx * cosH + localVy * sinH
            val worldDy = -localVx * sinH + localVy * cosH

            val nextX = (current.posX + worldDx).coerceIn(-0.88f, 0.88f)
            val nextY = (current.posY + worldDy).coerceIn(-0.88f, 0.88f)

            current.copy(
                posX = nextX,
                posY = nextY,
                headingDeg = newHeading
            )
        }
    }
}
