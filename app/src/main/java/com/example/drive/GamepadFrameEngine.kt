package com.example.drive

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

data class GamepadFrameOutput(
    val bytes: ByteArray,
    val x: Int,
    val y: Int,
    val a: Int,
    val b: Int,
    val c: Int,
    val d: Int,
    val rRadius: Int,
    val targetDuty: Float,
    val sectorIndex: Int // -1 = 中心死区, 0..7 = 8方向扇区（用于触觉反馈触发）
) {
    val hexString: String
        get() = bytes.joinToString(" ") { String.format("%02X", it.toInt() and 0xFF) }
}

/**
 * 「黑马赛车杯·手柄帧」核心换算引擎（严格遵循 7.1.1 与 7.1.3 节算法）
 */
class GamepadFrameEngine {

    private var smoothedDuty: Float = 0f

    fun reset() {
        smoothedDuty = 0f
    }

    /**
     * 计算单帧 8 字节指令：DD 77 X Y A B C D
     *
     * @param normX 摇杆归一化水平位移 (-1..1)，向右为正
     * @param normY 摇杆归一化垂直位移 (-1..1)，向上（前进）为正
     * @param deadzone App 死区 (默认 0.10f)
     * @param speedCurve "exponential" (轻微指数 u^1.4) 或 "linear"
     * @param limitL 车端限速 L (默认 40)
     * @param dutyMin 最小起步占空比 (默认 25)
     * @param horizontalBehavior "strafe" (平移，默认) 或 "rotate" (旋转，遥控车风格)
     * @param rotateCcwPressed 逆时针旋转按钮按住 (A)
     * @param rotateCwPressed 顺时针旋转按钮按住 (B)
     * @param hornPressed 喇叭按钮按住 (C)
     * @param lightPulseActive 当前帧是否处于车灯切换脉冲 (D=1 连续 2 帧)
     * @param emergencyStopped 是否处于急停锁定状态
     */
    fun computeNextFrame(
        normX: Float,
        normY: Float,
        deadzone: Float,
        speedCurve: String,
        limitL: Int,
        dutyMin: Int,
        horizontalBehavior: String,
        rotateCcwPressed: Boolean,
        rotateCwPressed: Boolean,
        hornPressed: Boolean,
        lightPulseActive: Boolean,
        emergencyStopped: Boolean
    ): GamepadFrameOutput {
        if (emergencyStopped) {
            smoothedDuty = 0f
            return buildRawFrame(x = 0, y = 0, a = 0, b = 0, c = 0, d = 0, rRadius = 0, duty = 0f, sector = -1)
        }

        val safeDeadzone = deadzone.coerceIn(0.05f, 0.35f)
        val safeL = limitL.coerceIn(10, 100)
        val safeDutyMin = dutyMin.coerceIn(0, safeL)

        // 1. 手柄偏移量 m (0..1，被限制在底盘圆内)
        val rawM = hypot(normX.toDouble(), normY.toDouble()).toFloat()
        val m = rawM.coerceIn(0f, 1f)

        var outX = 0
        var outY = 0
        var outR = 0
        var sector = -1
        var joyRotateCcw = false
        var joyRotateCw = false

        if (m < safeDeadzone) {
            // 6. m 在死区内时立刻发 X=0, Y=0（松手立刻变空档）
            smoothedDuty = 0f
            outX = 0
            outY = 0
            outR = 0
            sector = -1
        } else {
            // 计算当前角度与 8 扇区编号（用于进入新方向时触发轻微触觉反馈）
            val angleRad = atan2(normY.toDouble(), normX.toDouble())
            val angleDeg = ((Math.toDegrees(angleRad) + 360.0) % 360.0)
            sector = (((angleDeg + 22.5) % 360.0) / 45.0).toInt().coerceIn(0, 7)

            // 2. u = (m - deadzone) / (1 - deadzone)，再过速度曲线
            val u = ((m - safeDeadzone) / (1f - safeDeadzone)).coerceIn(0f, 1f)
            val curvedU = if (speedCurve == "linear") {
                u
            } else {
                u.toDouble().pow(1.4).toFloat()
            }

            // 3. 目标占空比 duty = dutyMin + (L - dutyMin) * 曲线(u)；若 dutyMin >= L 则 duty = L
            val rawTargetDuty = if (safeDutyMin >= safeL) {
                safeL.toFloat()
            } else {
                safeDutyMin + (safeL - safeDutyMin) * curvedU
            }

            // 占空比变化做限幅平滑（每帧最多变化 8 个单位，防止突变）
            smoothedDuty = if (smoothedDuty <= 0f) {
                rawTargetDuty.coerceAtMost(safeDutyMin + 8f)
            } else {
                val delta = (rawTargetDuty - smoothedDuty).coerceIn(-8f, 8f)
                (smoothedDuty + delta).coerceIn(safeDutyMin.toFloat(), safeL.toFloat())
            }

            // 4. 反推车端要的最大值范数半径：r = 20 + 80 * duty / L，限制在 21..100
            val rFloat = (20f + 80f * smoothedDuty / safeL.toFloat()).coerceIn(21f, 100f)
            outR = rFloat.roundToInt().coerceIn(21, 100)

            // 5. 保持方向不变，按最大值范数缩放
            val cosTheta = cos(angleRad).toFloat()
            val sinTheta = sin(angleRad).toFloat()
            val k = max(abs(cosTheta), abs(sinTheta)).coerceAtLeast(1e-5f)

            if (horizontalBehavior == "rotate") {
                // 旋转（遥控车风格）：摇杆只发前进/后退（X=0），左右推到底时改为发 A / B 旋转
                if (abs(normX) >= 0.72f && abs(normX) > abs(normY) * 1.2f) {
                    outX = 0
                    outY = 0
                    outR = 0
                    if (normX < 0f) joyRotateCcw = true else joyRotateCw = true
                } else if (abs(normY) >= safeDeadzone) {
                    val yU = ((abs(normY).coerceAtMost(1f) - safeDeadzone) / (1f - safeDeadzone)).coerceIn(0f, 1f)
                    val yCurved = if (speedCurve == "linear") yU else yU.toDouble().pow(1.4).toFloat()
                    val yDuty = if (safeDutyMin >= safeL) safeL.toFloat() else safeDutyMin + (safeL - safeDutyMin) * yCurved
                    val yR = (20f + 80f * yDuty / safeL.toFloat()).roundToInt().coerceIn(21, 100)
                    outX = 0
                    outY = if (normY > 0f) yR else -yR
                    outR = yR
                }
            } else {
                // 平移（默认）：推左右就是左右平移，正确适配麦轮车
                outX = (rFloat * cosTheta / k).roundToInt().coerceIn(-100, 100)
                outY = (rFloat * sinTheta / k).roundToInt().coerceIn(-100, 100)
            }
        }

        val aBit = if (rotateCcwPressed || joyRotateCcw) 1 else 0
        val bBit = if (rotateCwPressed || joyRotateCw) 1 else 0
        val cBit = if (hornPressed) 1 else 0
        val dBit = if (lightPulseActive) 1 else 0

        return buildRawFrame(
            x = outX,
            y = outY,
            a = aBit,
            b = bBit,
            c = cBit,
            d = dBit,
            rRadius = outR,
            duty = smoothedDuty,
            sector = sector
        )
    }

    companion object {
        val NEUTRAL_FRAME_BYTES: ByteArray = byteArrayOf(
            0xDD.toByte(),
            0x77.toByte(),
            0x00,
            0x00,
            0x00,
            0x00,
            0x00,
            0x00
        )

        val HORN_FRAME_BYTES: ByteArray = byteArrayOf(
            0xDD.toByte(),
            0x77.toByte(),
            0x00,
            0x00,
            0x00,
            0x00,
            0x01,
            0x00
        )

        fun buildRawFrame(
            x: Int,
            y: Int,
            a: Int,
            b: Int,
            c: Int,
            d: Int,
            rRadius: Int = max(abs(x), abs(y)),
            duty: Float = 0f,
            sector: Int = -1
        ): GamepadFrameOutput {
            val clampedX = x.coerceIn(-100, 100)
            val clampedY = y.coerceIn(-100, 100)
            val cleanA = if (a != 0) 1 else 0
            val cleanB = if (b != 0) 1 else 0
            val cleanC = if (c != 0) 1 else 0
            val cleanD = if (d != 0) 1 else 0

            val bytes = byteArrayOf(
                0xDD.toByte(),
                0x77.toByte(),
                clampedX.toByte(),
                clampedY.toByte(),
                cleanA.toByte(),
                cleanB.toByte(),
                cleanC.toByte(),
                cleanD.toByte()
            )
            return GamepadFrameOutput(
                bytes = bytes,
                x = clampedX,
                y = clampedY,
                a = cleanA,
                b = cleanB,
                c = cleanC,
                d = cleanD,
                rRadius = rRadius,
                targetDuty = duty,
                sectorIndex = sector
            )
        }
    }
}
