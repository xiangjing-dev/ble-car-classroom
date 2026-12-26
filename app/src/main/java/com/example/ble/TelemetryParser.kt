package com.example.ble

import java.io.ByteArrayOutputStream

sealed class ParsedCarLine {
    data object StandardCarCapabilityV1 : ParsedCarLine() // STC8C,1,15
    data object LineFollowCapabilityV1 : ParsedCarLine()  // STC8L,1
    data class Telemetry(val data: CarTelemetry) : ParsedCarLine()
    data class LineFollowState(val data: LineFollowTelemetry) : ParsedCarLine()
    data class Ack(val data: ManagementAck) : ParsedCarLine()
    data class RawOther(val line: String) : ParsedCarLine()
}

/**
 * 处理 BLE 分包粘包的字节流累积器与行解析器：
 * - 接收到的字节先累积，再按 `\r\n` 切成完整的行
 * - 缓冲区超过 256 字节还没有换行就清空
 */
class BleLineAccumulator {

    private val buffer = ByteArrayOutputStream(256)

    @Synchronized
    fun appendBytes(incoming: ByteArray): List<String> {
        if (incoming.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()

        for (b in incoming) {
            buffer.write(b.toInt())
            val currentBytes = buffer.toByteArray()
            val len = currentBytes.size

            // 检查是否以 \r\n 结尾
            if (len >= 2 &&
                currentBytes[len - 2] == 0x0D.toByte() &&
                currentBytes[len - 1] == 0x0A.toByte()
            ) {
                val lineText = String(currentBytes, 0, len - 2, Charsets.UTF_8).trim()
                buffer.reset()
                if (lineText.isNotEmpty()) {
                    lines.add(lineText)
                }
            } else if (len > 256) {
                // 缓冲区超过 256 字节还没有 \r\n 就清空
                buffer.reset()
            }
        }
        return lines
    }

    @Synchronized
    fun reset() {
        buffer.reset()
    }
}

object TelemetryParser {

    fun parseLine(line: String): ParsedCarLine {
        val trimmed = line.trim()
        if (trimmed == "STC8C,1,15" || trimmed.startsWith("STC8C,1,")) {
            return ParsedCarLine.StandardCarCapabilityV1
        }
        if (trimmed == "STC8L,1" || trimmed.startsWith("STC8L,1,")) {
            return ParsedCarLine.LineFollowCapabilityV1
        }
        if (trimmed.startsWith("T,1,")) {
            val parts = trimmed.split(",")
            if (parts.size >= 11) {
                val seq = parts[2].toIntOrNull()
                val mode = parts[3].toIntOrNull()
                val motion = parts[4].toIntOrNull()
                val duty = parts[5].toIntOrNull()
                val distMm = parts[6].toIntOrNull()
                val distStatus = parts[7].toIntOrNull()
                val stopReason = parts[8].toIntOrNull()
                val battMv = parts[9].toIntOrNull()
                val autoState = parts[10].toIntOrNull()

                if (seq != null && mode != null && motion != null &&
                    duty != null && distMm != null && distStatus != null &&
                    stopReason != null && battMv != null && autoState != null
                ) {
                    return ParsedCarLine.Telemetry(
                        CarTelemetry(
                            sequence = seq,
                            modeCode = mode,
                            motionCode = motion,
                            dutyCyclePercent = duty.coerceIn(0, 100),
                            distanceMm = distMm,
                            distanceStatus = distStatus,
                            stopReasonCode = stopReason,
                            batteryMv = battMv,
                            autoStateCode = autoState
                        )
                    )
                }
            }
        }
        if (trimmed.startsWith("L,1,")) {
            val parts = trimmed.split(",")
            if (parts.size >= 7) {
                val seq = parts[2].toIntOrNull()
                val session = parts[3].toIntOrNull()
                val stateCode = parts[4].toIntOrNull()
                val reasonCode = parts[5].toIntOrNull()
                val mask = parts[6].toIntOrNull()
                if (seq != null && session != null && stateCode != null && reasonCode != null && mask != null) {
                    return ParsedCarLine.LineFollowState(
                        LineFollowTelemetry(
                            sequence = seq,
                            sessionId = session,
                            stateCode = stateCode,
                            reasonCode = reasonCode,
                            sensorMask = mask
                        )
                    )
                }
            }
        }
        if (trimmed.startsWith("A,")) {
            val parts = trimmed.split(",")
            if (parts.size >= 4) {
                val seq = parts[1].toIntOrNull()
                val op = parts[2].toIntOrNull()
                val res = parts[3].toIntOrNull()
                if (seq != null && op != null && res != null) {
                    return ParsedCarLine.Ack(
                        ManagementAck(
                            seq = seq and 0xFF,
                            op = op and 0xFF,
                            result = res,
                            rawLine = trimmed
                        )
                    )
                }
            }
        }
        return ParsedCarLine.RawOther(trimmed)
    }
}
