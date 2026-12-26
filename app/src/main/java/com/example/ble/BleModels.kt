package com.example.ble

import java.util.UUID

val UUID_DEFAULT_SERVICE: UUID = UUID.fromString("0000FFF0-0000-1000-8000-00805F9B34FB")
val UUID_DEFAULT_WRITE_CHAR: UUID = UUID.fromString("0000FFF1-0000-1000-8000-00805F9B34FB")

val UUID_FALLBACK_SERVICE: UUID = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB")
val UUID_FALLBACK_WRITE_CHAR: UUID = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB")

val UUID_CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

enum class BleConnectionStatus(val labelZh: String) {
    DISCONNECTED("未连接"),
    CONNECTING("连接中"),
    CONNECTED("已连接")
}

data class ScannedBleDevice(
    val name: String?,
    val mac: String,
    val rssi: Int,
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class BleCharacteristicInfo(
    val serviceUuid: String,
    val characteristicUuid: String,
    val supportsWriteNoResponse: Boolean,
    val supportsWrite: Boolean,
    val supportsNotify: Boolean,
    val supportsIndicate: Boolean
) {
    val isWritable: Boolean
        get() = supportsWriteNoResponse || supportsWrite

    val shortServiceUuid: String
        get() = shortenUuid(serviceUuid)

    val shortCharUuid: String
        get() = shortenUuid(characteristicUuid)

    val propertiesSummaryZh: String
        get() {
            val parts = mutableListOf<String>()
            if (supportsWriteNoResponse) parts.add("无响应写")
            if (supportsWrite) parts.add("写")
            if (supportsNotify) parts.add("通知")
            if (supportsIndicate) parts.add("指示")
            return if (parts.isEmpty()) "只读" else parts.joinToString(" + ")
        }

    companion object {
        fun shortenUuid(uuid: String): String {
            val upper = uuid.uppercase()
            return if (upper.startsWith("0000") && upper.endsWith("-0000-1000-8000-00805F9B34FB") && upper.length >= 8) {
                "0x" + upper.substring(4, 8)
            } else {
                upper.take(8) + "…"
            }
        }
    }
}

data class BlePacketLog(
    val id: Long,
    val timestampMs: Long,
    val isTx: Boolean, // true = 发送(TX), false = 接收(RX)
    val hex: String,
    val text: String,
    val bytes: ByteArray = ByteArray(0),
    val isSimulated: Boolean = false,
    val deviceMac: String? = null,
    val deviceName: String? = null
)

/**
 * 标准小车遥测帧解析结果（绝不伪造任何演示数据，只有真车发来 T,1,... 时才有值）
 */
data class CarTelemetry(
    val sequence: Int,
    val modeCode: Int,
    val motionCode: Int,
    val dutyCyclePercent: Int, // 0..100
    val distanceMm: Int,       // -1 表示无数据
    val distanceStatus: Int,   // 只有为 1 时距离才有效
    val stopReasonCode: Int,
    val batteryMv: Int,        // -1 表示无数据
    val autoStateCode: Int,
    val receivedAtMs: Long = System.currentTimeMillis()
) {
    val modeNameZh: String
        get() = when (modeCode) {
            0 -> "USB"
            1 -> "桥接"
            2 -> "ASCII"
            3 -> "按键"
            4 -> "四方向"
            5 -> "八方向"
            6 -> "速度跟随力度"
            7 -> "自动"
            8 -> "巡线"
            else -> "未知($modeCode)"
        }

    val motionArrowAndNameZh: Pair<String, String>
        get() = when (motionCode) {
            0 -> "■" to "停止"
            1 -> "↑" to "前进"
            2 -> "↓" to "后退"
            3 -> "←" to "左平移"
            4 -> "→" to "右平移"
            5 -> "↖" to "左前"
            6 -> "↗" to "右前"
            7 -> "↙" to "左后"
            8 -> "↘" to "右后"
            9 -> "↺" to "逆时针旋转"
            10 -> "↻" to "顺时针旋转"
            else -> "•" to "未知($motionCode)"
        }

    val distanceValidCm: Float?
        get() = if (distanceStatus == 1 && distanceMm >= 0) distanceMm / 10.0f else null

    val distanceStatusZh: String
        get() = when (distanceStatus) {
            0 -> "初始化"
            1 -> "有效"
            2 -> "无回波"
            3 -> "超出量程"
            4 -> "数据卡死"
            5 -> "过期"
            else -> "无数据"
        }

    val stopReasonZh: String
        get() = when (stopReasonCode) {
            0 -> "正常 / 命令"
            1 -> "车上按键急停"
            2 -> "切换模式"
            3 -> "车端报告信号丢失停车"
            4 -> "缓冲溢出"
            5 -> "无效数据"
            6 -> "障碍物（自动）"
            7 -> "测距保护"
            8 -> "被困"
            9 -> "自动结束"
            10 -> "巡线停车（图案/采样/搜索）"
            else -> "未知($stopReasonCode)"
        }

    val batteryVolts: Float?
        get() = if (batteryMv > 0) batteryMv / 1000.0f else null

    val autoStateZh: String
        get() = when (autoStateCode) {
            0 -> "关闭"
            1 -> "就绪"
            2 -> "前进"
            3 -> "预转"
            4 -> "转向"
            5 -> "稳定"
            6 -> "复查"
            7 -> "故障"
            else -> "未知($autoStateCode)"
        }
}

/**
 * 巡线状态回传帧 `L,1,<seq>,<session>,<state>,<reason>,<mask>`
 */
data class LineFollowTelemetry(
    val sequence: Int,
    val sessionId: Int,   // 0..255，未运行时为 -1
    val stateCode: Int,   // 0=已关闭, 1=待启动, 2=跟线运行, 3=丢线搜索, 4=故障锁停
    val reasonCode: Int,  // 0..13
    val sensorMask: Int,  // -1 表示预热中，0..31 为 5 位二进制（bit0=最左 L0，bit4=最右 L4，1=黑线）
    val receivedAtMs: Long = System.currentTimeMillis()
) {
    val stateNameZh: String
        get() = when (stateCode) {
            0 -> "已关闭"
            1 -> "待启动"
            2 -> "跟线运行"
            3 -> "丢线搜索"
            4 -> "故障锁停"
            else -> "未知($stateCode)"
        }

    val reasonZh: String
        get() = when (reasonCode) {
            0 -> "正常运行"
            1 -> "车端报告停止"
            2 -> "已切换模式"
            3 -> "车上 F1 键停车"
            4 -> "续期超时（旧版巡线原因）"
            5 -> "接收溢出"
            6 -> "采样间隔过大（旧版巡线原因）"
            7 -> "传感器全黑（旧版巡线原因）"
            8 -> "黑线不连续（旧版巡线原因）"
            9 -> "丢线且没有方向历史（旧版巡线原因）"
            10 -> "丢线搜索超时（旧版巡线原因）"
            11 -> "前方障碍太近（旧版巡线原因）"
            12 -> "测距无效（旧版巡线原因）"
            13 -> "速度为 0"
            else -> "未知原因($reasonCode)"
        }

    val isRunningState: Boolean
        get() = stateCode == 2 || stateCode == 3

    val isStoppedState: Boolean
        get() = stateCode == 0 || stateCode == 1 || stateCode == 4

    val isFaultOrAbnormalReason: Boolean
        get() = stateCode == 4 || reasonCode in 3..13

    val isSensorWarmingUp: Boolean
        get() = sensorMask == -1

    /**
     * index: 0..4（从左到右依次为 L0..L4）
     */
    fun isSensorBitLit(index: Int): Boolean {
        if (sensorMask !in 0..31 || index !in 0..4) return false
        return ((sensorMask shr index) and 1) == 1
    }
}

/**
 * 管理帧应答 `A,<SEQ>,<OP>,<结果>\r\n`
 */
data class ManagementAck(
    val seq: Int,
    val op: Int,
    val result: Int,
    val rawLine: String,
    val receivedAtMs: Long = System.currentTimeMillis()
)

/**
 * 8 字节管理帧构造器：`DD 78 OP SEQ ARG 00 00 CRC`
 * CRC-8：多项式 0x07、初值 0x00、不反射、不异或，对前 7 个字节计算，结果放在第 8 字节。
 */
object ManagementFrameBuilder {
    const val OP_HANDSHAKE = 1
    const val OP_SWITCH_MODE = 2
    const val OP_START = 3
    const val OP_STOP = 4
    const val OP_LINE_FOLLOW_RENEW = 5

    const val MODE_ARG_MANUAL_SPEED = 6
    const val MODE_ARG_AUTO = 7
    const val MODE_ARG_LINE_FOLLOW = 8

    fun computeCrc8(bytes: ByteArray, length: Int = 7): Int {
        var crc = 0x00
        val count = length.coerceAtMost(bytes.size)
        for (i in 0 until count) {
            crc = (crc xor (bytes[i].toInt() and 0xFF)) and 0xFF
            for (bit in 0 until 8) {
                crc = if ((crc and 0x80) != 0) {
                    ((crc shl 1) xor 0x07) and 0xFF
                } else {
                    (crc shl 1) and 0xFF
                }
            }
        }
        return crc and 0xFF
    }

    fun buildFrame(op: Int, seq: Int, arg: Int): ByteArray {
        val frame = ByteArray(8)
        frame[0] = 0xDD.toByte()
        frame[1] = 0x78.toByte()
        frame[2] = (op and 0xFF).toByte()
        frame[3] = (seq and 0xFF).toByte()
        frame[4] = (arg and 0xFF).toByte()
        frame[5] = 0x00.toByte()
        frame[6] = 0x00.toByte()
        frame[7] = computeCrc8(frame, 7).toByte()
        return frame
    }
}

