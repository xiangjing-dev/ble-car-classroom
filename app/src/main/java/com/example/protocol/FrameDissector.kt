package com.example.protocol

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.max

data class DissectedByteRow(
    val indexOneBased: Int,
    val hex: String,
    val unsignedDec: Int,
    val charRepr: String,
    val meaningZh: String
)

data class FrameDissectionResult(
    val titleZh: String,
    val rows: List<DissectedByteRow>,
    val summaryExplanationZh: String?
)

/**
 * 第 3 节：数据分解（帧解剖器）——教学重点功能
 * 将任意字节数组逐字节拆解为：序号 | 十六进制 | 十进制 | 字符 | 含义，并生成下方中文解释。
 */
object FrameDissector {

    fun dissect(
        bytes: ByteArray,
        activeProtocol: SelectedProtocol,
        carSpeedLimitL: Int = 40,
        directionLabel: String? = null
    ): FrameDissectionResult {
        val rawResult = dissectInternal(bytes, activeProtocol, carSpeedLimitL)
        return if (!directionLabel.isNullOrBlank()) {
            rawResult.copy(titleZh = "$directionLabel · ${rawResult.titleZh}")
        } else {
            rawResult
        }
    }

    private fun dissectInternal(
        bytes: ByteArray,
        activeProtocol: SelectedProtocol,
        carSpeedLimitL: Int
    ): FrameDissectionResult {
        if (bytes.isEmpty()) {
            return FrameDissectionResult(
                titleZh = "空数据",
                rows = emptyList(),
                summaryExplanationZh = null
            )
        }

        // 1. 检查是否为内置档案控制帧：8 字节且以 DD 77 开头
        if (bytes.size == 8 &&
            (bytes[0].toInt() and 0xFF) == 0xDD &&
            (bytes[1].toInt() and 0xFF) == 0x77
        ) {
            return dissectGamepadControlFrame(bytes, carSpeedLimitL)
        }

        // 2. 检查是否为管理帧：8 字节且以 DD 78 开头
        if (bytes.size == 8 &&
            (bytes[0].toInt() and 0xFF) == 0xDD &&
            (bytes[1].toInt() and 0xFF) == 0x78
        ) {
            return dissectManagementFrame(bytes)
        }

        // 3. 检查是否匹配当前动作型档案发出的内容
        if (activeProtocol is SelectedProtocol.CustomAction) {
            val matchedMeaning = matchActionMeaning(bytes, activeProtocol.profile)
            if (matchedMeaning != null) {
                val rows = bytes.mapIndexed { idx, b ->
                    val u = b.toInt() and 0xFF
                    DissectedByteRow(
                        indexOneBased = idx + 1,
                        hex = String.format("%02X", u),
                        unsignedDec = u,
                        charRepr = formatSingleByteChar(u),
                        meaningZh = matchedMeaning
                    )
                }
                return FrameDissectionResult(
                    titleZh = "动作协议指令（${activeProtocol.profile.name}）",
                    rows = rows,
                    summaryExplanationZh = matchedMeaning
                )
            }
        }

        // 4. 其他数据：只显示前四列，含义列留空
        val rows = bytes.mapIndexed { idx, b ->
            val u = b.toInt() and 0xFF
            DissectedByteRow(
                indexOneBased = idx + 1,
                hex = String.format("%02X", u),
                unsignedDec = u,
                charRepr = formatSingleByteChar(u),
                meaningZh = ""
            )
        }
        return FrameDissectionResult(
            titleZh = "原始字节数据（共 ${bytes.size} 字节）",
            rows = rows,
            summaryExplanationZh = null
        )
    }

    private fun dissectGamepadControlFrame(
        bytes: ByteArray,
        limitL: Int
    ): FrameDissectionResult {
        val xSigned = bytes[2].toInt() // 有符号 -128..127
        val ySigned = bytes[3].toInt()
        val aVal = bytes[4].toInt() and 0xFF
        val bVal = bytes[5].toInt() and 0xFF
        val cVal = bytes[6].toInt() and 0xFF
        val dVal = bytes[7].toInt() and 0xFF

        val xHex = String.format("%02X", bytes[2].toInt() and 0xFF)
        val yHex = String.format("%02X", bytes[3].toInt() and 0xFF)
        val xSignedStr = if (xSigned > 0) "+$xSigned" else "$xSigned"
        val ySignedStr = if (ySigned > 0) "+$ySigned" else "$ySigned"

        val meanings = listOf(
            "帧头 1 (固定 DD)",
            "帧头 2 (固定 77)",
            "X（右为正，有符号，$xHex = $xSignedStr）",
            "Y（前为正，有符号，$yHex = $ySignedStr）",
            "A 逆时针（${if (aVal == 1) "01 = 旋转" else if (aVal == 0) "00 = 不转" else "非法值"}）",
            "B 顺时针（${if (bVal == 1) "01 = 旋转" else if (bVal == 0) "00 = 不转" else "非法值"}）",
            "C 喇叭（${if (cVal == 1) "01 = 喇叭响" else if (cVal == 0) "00 = 静音" else "非法值"}）",
            "D 车灯切换（${if (dVal == 1) "01 = 触发切换" else if (dVal == 0) "00 = 保持" else "非法值"}）"
        )

        val rows = bytes.mapIndexed { idx, b ->
            val u = b.toInt() and 0xFF
            DissectedByteRow(
                indexOneBased = idx + 1,
                hex = String.format("%02X", u),
                unsignedDec = u,
                charRepr = formatSingleByteChar(u),
                meaningZh = meanings[idx]
            )
        }

        val summary = buildControlFrameSummary(xSigned, ySigned, aVal, bVal, cVal, dVal, limitL)
        return FrameDissectionResult(
            titleZh = "内置档案控制帧（8 字节 DD 77）",
            rows = rows,
            summaryExplanationZh = summary
        )
    }

    private fun buildControlFrameSummary(
        x: Int,
        y: Int,
        a: Int,
        b: Int,
        c: Int,
        d: Int,
        limitL: Int
    ): String {
        if (x !in -100..100 || y !in -100..100 || a !in 0..1 || b !in 0..1 || c !in 0..1 || d !in 0..1) {
            return "帧参数超出合法范围，车端将整帧丢弃"
        }
        val safeL = limitL.coerceIn(0, 100)
        val motionDesc = when {
            a == 1 && b == 1 -> "停止（A 和 B 同时为 1）"
            a == 1 -> "原地逆时针旋转，占空比约 $safeL%"
            b == 1 -> "原地顺时针旋转，占空比约 $safeL%"
            abs(x) <= 20 && abs(y) <= 20 -> "空档停止，占空比 0%"
            else -> {
                val dirName = sectorMotionName(x, y)
                val maxNorm = max(abs(x), abs(y))
                val duty = floor(safeL * (maxNorm - 20) / 80.0).toInt().coerceIn(0, 100)
                "${dirName}，占空比约 $duty%"
            }
        }
        val extras = mutableListOf<String>()
        if (c == 1) extras.add("喇叭响")
        if (d == 1) extras.add("触发车灯切换")
        return if (extras.isEmpty()) {
            motionDesc
        } else {
            "$motionDesc（同时：${extras.joinToString("、")}）"
        }
    }

    fun sectorMotionName(x: Int, y: Int): String {
        val deg = ((Math.toDegrees(atan2(y.toDouble(), x.toDouble())) + 360.0) % 360.0)
        val sector = (((deg + 22.5) % 360.0) / 45.0).toInt().coerceIn(0, 7)
        return when (sector) {
            0 -> "向右平移"
            1 -> "右前平移"
            2 -> "前进"
            3 -> "左前平移"
            4 -> "向左平移"
            5 -> "左后平移"
            6 -> "后退"
            else -> "右后平移"
        }
    }

    private fun dissectManagementFrame(bytes: ByteArray): FrameDissectionResult {
        val op = bytes[2].toInt() and 0xFF
        val seq = bytes[3].toInt() and 0xFF
        val arg = bytes[4].toInt() and 0xFF
        val crcActual = bytes[7].toInt() and 0xFF
        val crcExpected = computeCrc8(bytes, 7)
        val crcOk = crcActual == crcExpected

        val opName = when (op) {
            1 -> "握手"
            2 -> "切换模式"
            3 -> "启动"
            4 -> "停止"
            5 -> "巡线续期"
            else -> "$op"
        }

        val argMeaning = when (op) {
            2 -> when (arg) {
                8 -> "参数 (ARG = 8 = 巡线)"
                6 -> "参数 (ARG = 6 = 速度（手动）)"
                7 -> "参数 (ARG = 7 = 自动)"
                else -> "参数 (ARG = $arg)"
            }
            5 -> "参数 (会话号 = $arg)"
            else -> "参数 (ARG = $arg)"
        }

        val meanings = listOf(
            "帧头 1 (固定 DD)",
            "帧头 2 (固定 78)",
            "操作码 (OP = $op · $opName)",
            "序号 (SEQ = $seq)",
            argMeaning,
            "保留",
            "保留",
            "CRC（${if (crcOk) "校验正确" else "校验错误，应为 " + String.format("%02X", crcExpected)}）"
        )

        val rows = bytes.mapIndexed { idx, b ->
            val u = b.toInt() and 0xFF
            DissectedByteRow(
                indexOneBased = idx + 1,
                hex = String.format("%02X", u),
                unsignedDec = u,
                charRepr = formatSingleByteChar(u),
                meaningZh = meanings[idx]
            )
        }

        val argSummary = when (op) {
            2 -> when (arg) {
                8 -> "8 = 巡线"
                6 -> "6 = 速度（手动）"
                7 -> "7 = 自动"
                else -> "$arg"
            }
            5 -> "会话号 = $arg"
            else -> "$arg"
        }

        val summary = "管理帧：$opName（OP=$op），序号 $seq，参数 $argSummary，CRC-8 ${if (crcOk) "校验通过" else "校验失败（车端将忽略）"}"
        return FrameDissectionResult(
            titleZh = "管理帧（8 字节 DD 78）",
            rows = rows,
            summaryExplanationZh = summary
        )
    }

    private fun matchActionMeaning(bytes: ByteArray, profile: ActionProtocolProfile): String? {
        for (key in ActionKey.entries) {
            val raw = profile.getAction(key) ?: continue
            val encoded = ProtocolPayloadEncoder.encodeAction(profile, raw) ?: continue
            if (encoded.contentEquals(bytes)) {
                val cleanName = key.labelZh.replace("（必填）", "")
                return "动作：$cleanName（来自当前协议）"
            }
        }
        val speedCfg = profile.speed
        if (speedCfg != null) {
            for (level in speedCfg.min..speedCfg.max) {
                val encoded = ProtocolPayloadEncoder.encodeSpeed(profile, level) ?: continue
                if (encoded.contentEquals(bytes)) {
                    return "动作：调速档位 $level（来自当前协议）"
                }
            }
        }
        return null
    }

    fun formatSingleByteChar(u: Int): String = when (u) {
        0x0D -> "\\r"
        0x0A -> "\\n"
        0x09 -> "\\t"
        0x20 -> "空格"
        in 0x21..0x7E -> u.toChar().toString()
        else -> "·"
    }

    /**
     * CRC-8（多项式 0x07，初值 0，不反射，不异或输出，对前 length 字节计算）
     */
    fun computeCrc8(data: ByteArray, length: Int = data.size): Int {
        var crc = 0
        val count = length.coerceAtMost(data.size)
        for (i in 0 until count) {
            crc = crc xor (data[i].toInt() and 0xFF)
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

    data class CrcByteStep(
        val byteIndexOneBased: Int,
        val inputByteHex: String,
        val crcBeforeHex: String,
        val xorValueHex: String,
        val crcAfter8ShiftsHex: String
    )

    fun computeCrc8WithSteps(data: ByteArray, length: Int = data.size): Pair<Int, List<CrcByteStep>> {
        var crc = 0
        val count = length.coerceAtMost(data.size)
        val steps = ArrayList<CrcByteStep>(count)
        for (i in 0 until count) {
            val b = data[i].toInt() and 0xFF
            val before = crc
            val xored = before xor b
            var cur = xored
            for (bit in 0 until 8) {
                cur = if ((cur and 0x80) != 0) {
                    ((cur shl 1) xor 0x07) and 0xFF
                } else {
                    (cur shl 1) and 0xFF
                }
            }
            crc = cur
            steps.add(
                CrcByteStep(
                    byteIndexOneBased = i + 1,
                    inputByteHex = String.format("%02X", b),
                    crcBeforeHex = String.format("%02X", before),
                    xorValueHex = String.format("%02X", xored),
                    crcAfter8ShiftsHex = String.format("%02X", crc)
                )
            )
        }
        return (crc and 0xFF) to steps
    }

    data class CrcTestVector(
        val input7BytesHex: String,
        val bytes: ByteArray,
        val expectedCrcHex: String
    )

    val STANDARD_CRC8_TEST_VECTORS: List<CrcTestVector> = listOf(
        CrcTestVector(
            input7BytesHex = "DD 78 01 00 00 00 00",
            bytes = byteArrayOf(0xDD.toByte(), 0x78.toByte(), 0x01, 0x00, 0x00, 0x00, 0x00),
            expectedCrcHex = "A2"
        ),
        CrcTestVector(
            input7BytesHex = "DD 78 02 01 07 00 00",
            bytes = byteArrayOf(0xDD.toByte(), 0x78.toByte(), 0x02, 0x01, 0x07, 0x00, 0x00),
            expectedCrcHex = "04"
        ),
        CrcTestVector(
            input7BytesHex = "DD 78 03 02 00 00 00",
            bytes = byteArrayOf(0xDD.toByte(), 0x78.toByte(), 0x03, 0x02, 0x00, 0x00, 0x00),
            expectedCrcHex = "4A"
        ),
        CrcTestVector(
            input7BytesHex = "DD 78 04 03 00 00 00",
            bytes = byteArrayOf(0xDD.toByte(), 0x78.toByte(), 0x04, 0x03, 0x00, 0x00, 0x00),
            expectedCrcHex = "75"
        ),
        CrcTestVector(
            input7BytesHex = "DD 78 02 04 06 00 00",
            bytes = byteArrayOf(0xDD.toByte(), 0x78.toByte(), 0x02, 0x04, 0x06, 0x00, 0x00),
            expectedCrcHex = "21"
        )
    )
}

