package com.example

import com.example.ble.BleLineAccumulator
import com.example.ble.ParsedCarLine
import com.example.ble.TelemetryParser
import com.example.drive.ActionSectorDiscretizer
import com.example.drive.GamepadFrameEngine
import com.example.protocol.ActionKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

class ExampleUnitTest {

    @Test
    fun gamepadFrameEngine_neutralAndDiagonalMaxNormAndMinimumDuty() {
        val engine = GamepadFrameEngine()

        // 1. 中心死区内 -> 空档帧 DD 77 00 00 00 00 00 00
        val neutral = engine.computeNextFrame(
            normX = 0.05f,
            normY = 0.05f,
            deadzone = 0.10f,
            speedCurve = "exponential",
            limitL = 40,
            dutyMin = 25,
            horizontalBehavior = "strafe",
            rotateCcwPressed = false,
            rotateCwPressed = false,
            hornPressed = false,
            lightPulseActive = false,
            emergencyStopped = false
        )
        assertArrayEquals(GamepadFrameEngine.NEUTRAL_FRAME_BYTES, neutral.bytes)

        // 2. 正向推满与斜向推满的 max(|X|, |Y|) 相同 (均为 100)
        val forwardEngine = GamepadFrameEngine()
        var forwardOut = forwardEngine.computeNextFrame(
            normX = 0f, normY = 1f, deadzone = 0.10f, speedCurve = "linear",
            limitL = 40, dutyMin = 25, horizontalBehavior = "strafe",
            rotateCcwPressed = false, rotateCwPressed = false, hornPressed = false,
            lightPulseActive = false, emergencyStopped = false
        )
        repeat(5) {
            forwardOut = forwardEngine.computeNextFrame(
                normX = 0f, normY = 1f, deadzone = 0.10f, speedCurve = "linear",
                limitL = 40, dutyMin = 25, horizontalBehavior = "strafe",
                rotateCcwPressed = false, rotateCwPressed = false, hornPressed = false,
                lightPulseActive = false, emergencyStopped = false
            )
        }
        assertEquals("DD 77 00 64 00 00 00 00", forwardOut.hexString)

        val diagEngine = GamepadFrameEngine()
        var diagOut = diagEngine.computeNextFrame(
            normX = 0.7071f, normY = 0.7071f, deadzone = 0.10f, speedCurve = "linear",
            limitL = 40, dutyMin = 25, horizontalBehavior = "strafe",
            rotateCcwPressed = false, rotateCwPressed = false, hornPressed = false,
            lightPulseActive = false, emergencyStopped = false
        )
        repeat(5) {
            diagOut = diagEngine.computeNextFrame(
                normX = 0.7071f, normY = 0.7071f, deadzone = 0.10f, speedCurve = "linear",
                limitL = 40, dutyMin = 25, horizontalBehavior = "strafe",
                rotateCcwPressed = false, rotateCwPressed = false, hornPressed = false,
                lightPulseActive = false, emergencyStopped = false
            )
        }
        assertEquals(100, max(abs(diagOut.x), abs(diagOut.y)))
        assertEquals(max(abs(forwardOut.x), abs(forwardOut.y)), max(abs(diagOut.x), abs(diagOut.y)))

        // 3. 推轻时占空比不低于最小起步占空比 dutyMin=25
        val lightEngine = GamepadFrameEngine()
        val lightOut = lightEngine.computeNextFrame(
            normX = 0f, normY = 0.12f, deadzone = 0.10f, speedCurve = "exponential",
            limitL = 40, dutyMin = 25, horizontalBehavior = "strafe",
            rotateCcwPressed = false, rotateCwPressed = false, hornPressed = false,
            lightPulseActive = false, emergencyStopped = false
        )
        assertTrue(lightOut.targetDuty >= 25f)
    }

    @Test
    fun actionSectorDiscretizer_eightSectorsWithHysteresis() {
        val discretizer = ActionSectorDiscretizer()
        assertNull(discretizer.evaluateDirection(0.05f, 0.05f))
        assertEquals(ActionKey.FORWARD, discretizer.evaluateDirection(0f, 0.8f))
        // 在 90° - 25° = 65°（刚越过 67.5° 边界 2.5°，但在 ±8° 滞回区内）应保持 FORWARD 不抖动
        val rad65 = Math.toRadians(65.0)
        assertEquals(
            ActionKey.FORWARD,
            discretizer.evaluateDirection(
                (0.8 * kotlin.math.cos(rad65)).toFloat(),
                (0.8 * kotlin.math.sin(rad65)).toFloat()
            )
        )
    }

    @Test
    fun bleLineAccumulatorAndTelemetryParser_splitsPacketsAndParsesTelemetry() {
        val acc = BleLineAccumulator()
        val part1 = "STC8C,1,".toByteArray()
        val part2 = "15\r\nT,1,57,6,1,32,415,1,0,7420,0\r\n".toByteArray()

        assertTrue(acc.appendBytes(part1).isEmpty())
        val lines = acc.appendBytes(part2)
        assertEquals(2, lines.size)

        val cap = TelemetryParser.parseLine(lines[0])
        assertTrue(cap is ParsedCarLine.StandardCarCapabilityV1)

        val tel = TelemetryParser.parseLine(lines[1]) as ParsedCarLine.Telemetry
        assertEquals(57, tel.data.sequence)
        assertEquals(32, tel.data.dutyCyclePercent)
        assertEquals(41.5f, tel.data.distanceValidCm!!, 0.01f)
        assertEquals(7.42f, tel.data.batteryVolts!!, 0.01f)
    }

    @Test
    fun frameDissector_dissectsDd77ControlAndDd78ManagementFrames() {
        // 1. DD 77 00 64 00 00 00 00 -> 正前前进 100%, 速度上限 L=40 -> 占空比 40%
        val dd77 = byteArrayOf(
            0xDD.toByte(), 0x77.toByte(), 0x00, 0x64, 0x00, 0x00, 0x00, 0x00
        )
        val res77 = com.example.protocol.FrameDissector.dissect(
            bytes = dd77,
            activeProtocol = com.example.protocol.SelectedProtocol.BuiltinGamepad,
            carSpeedLimitL = 40
        )
        assertEquals(8, res77.rows.size)
        assertTrue(res77.rows[0].meaningZh.contains("帧头 1"))
        assertTrue(res77.rows[3].meaningZh.contains("+100"))
        assertTrue(res77.summaryExplanationZh!!.contains("前进"))
        assertTrue(res77.summaryExplanationZh!!.contains("40%"))

        // 2. DD 78 管理帧 + CRC8 (0x07) 校验通过
        val first7 = byteArrayOf(
            0xDD.toByte(), 0x78.toByte(), 0x01, 0x01, 0x00, 0x00, 0x00
        )
        val crc = com.example.protocol.FrameDissector.computeCrc8(first7, 7)
        val dd78 = first7 + byteArrayOf(crc.toByte())
        val res78 = com.example.protocol.FrameDissector.dissect(
            bytes = dd78,
            activeProtocol = com.example.protocol.SelectedProtocol.BuiltinGamepad
        )
        assertEquals(8, res78.rows.size)
        assertTrue(res78.rows[7].meaningZh.contains("校验正确"))
        assertTrue(res78.summaryExplanationZh!!.contains("握手"))
    }

    @Test
    fun debugHexCodec_parsesFlexibleHexFormats() {
        val parsed1 = com.example.debug.DebugHexCodec.parseFlexibleHex("DD 77 00 64 00 00 00 00")
        val parsed2 = com.example.debug.DebugHexCodec.parseFlexibleHex("dd77006400000000")
        val parsed3 = com.example.debug.DebugHexCodec.parseFlexibleHex("DD-77-00-64-00-00-00-00")
        assertArrayEquals(parsed1, parsed2)
        assertArrayEquals(parsed1, parsed3)

        // 奇数个半字节应返回 null
        val oddResult = com.example.debug.DebugHexCodec.parseFlexibleHex("DD 7")
        assertNull(oddResult)
    }

    @Test
    fun virtualCarSimulator_handlesGamepadFrameAndActionProtocol() {
        val emitted = mutableListOf<ByteArray>()
        val sim = com.example.ble.VirtualCarSimulator { bytes ->
            emitted.add(bytes)
        }
        sim.start()

        // 1. 内置手柄帧：发送前进 DD 77 00 64 00 00 00 00
        val forwardFrame = byteArrayOf(
            0xDD.toByte(), 0x77.toByte(), 0x00, 0x64, 0x00, 0x00, 0x00, 0x00
        )
        sim.onReceiveBytesFromApp(forwardFrame)
        assertEquals(1, sim.state.value.motionCode) // 1 = 前进
        assertEquals(40, sim.state.value.dutyCyclePercent) // L=40 * 100 / 100 = 40

        // 2. 车上 F1 按下急停上锁 -> 需发全零空档帧解锁
        sim.setSimulatedF1Pressed(true)
        assertTrue(sim.state.value.isLocked)
        assertEquals(0, sim.state.value.motionCode)
        sim.setSimulatedF1Pressed(false)
        // 仍处于锁定，直接发前进帧不会运动
        sim.onReceiveBytesFromApp(forwardFrame)
        assertEquals(0, sim.state.value.motionCode)
        // 发送空档帧解锁
        val neutralFrame = byteArrayOf(
            0xDD.toByte(), 0x77.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
        )
        sim.onReceiveBytesFromApp(neutralFrame)
        org.junit.Assert.assertFalse(sim.state.value.isLocked)
        sim.onReceiveBytesFromApp(forwardFrame)
        assertEquals(1, sim.state.value.motionCode)

        // 3. 切换到动作型档案，测试指令识别与协议自测计数
        val profile = com.example.protocol.ActionProtocolProfile(
            name = "测试动作档案",
            format = "ascii",
            terminator = "none",
            actions = mapOf(
                "forward" to "F",
                "stop" to "S",
                "hornOn" to "V",
                "hornOff" to "v"
            )
        )
        sim.currentProtocolProvider = { com.example.protocol.SelectedProtocol.CustomAction(profile) }
        sim.onReceiveBytesFromApp("F".toByteArray())
        assertEquals(1, sim.state.value.motionCode)
        assertEquals(1, sim.state.value.recognizedActionCounts["forward"])

        sim.onReceiveBytesFromApp("S".toByteArray())
        assertEquals(0, sim.state.value.motionCode)
        assertEquals(1, sim.state.value.recognizedActionCounts["stop"])

        sim.stop()
    }

    @Test
    fun crc8StandardTestVectors_andStepByStepCalculation() {
        // 实验 6 要求内置 5 组标准测试向量验证 CRC-8 (多项式 0x07, 初值 0x00, 不反转, 不异或)
        val vectors = com.example.protocol.FrameDissector.STANDARD_CRC8_TEST_VECTORS
        assertEquals(5, vectors.size)
        for (vec in vectors) {
            val bytes = com.example.debug.DebugHexCodec.parseFlexibleHex(vec.input7BytesHex)!!
            assertEquals(7, bytes.size)
            assertArrayEquals(vec.bytes, bytes)
            val actualCrc = com.example.protocol.FrameDissector.computeCrc8(bytes, 7)
            val actualHex = String.format("%02X", actualCrc)
            assertEquals("Test vector failed for ${vec.input7BytesHex}", vec.expectedCrcHex, actualHex)

            val (crcFromSteps, steps) = com.example.protocol.FrameDissector.computeCrc8WithSteps(bytes, 7)
            assertEquals(actualCrc, crcFromSteps)
            assertEquals(7, steps.size)
        }
    }

    @Test
    fun labExperiments_signedByteNegative100Is9C_andIllegalFramesAreIgnored() {
        // 实验 3：把 X 拖到 -100，第 3 字节应显示 9C（二补数有符号字节）
        val xMinus100Byte = (-100).toByte()
        assertEquals("9C", String.format("%02X", xMinus100Byte.toInt() and 0xFF))

        // 实验 5：虚拟小车收到非法帧（A=2、X=120、错误帧头 AA BB）全部忽略，状态与占空比不变
        val sim = com.example.ble.VirtualCarSimulator { }
        sim.start()
        val illegalA2 = byteArrayOf(0xDD.toByte(), 0x77.toByte(), 0x00, 0x00, 0x02, 0x00, 0x00, 0x00)
        val illegalX120 = byteArrayOf(0xDD.toByte(), 0x77.toByte(), 0x78, 0x00, 0x00, 0x00, 0x00, 0x00)
        val wrongHeader = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0x00, 0x50, 0x00, 0x00, 0x00, 0x00)

        sim.onReceiveBytesFromApp(illegalA2)
        assertEquals(0, sim.state.value.motionCode)
        assertEquals(0, sim.state.value.dutyCyclePercent)

        sim.onReceiveBytesFromApp(illegalX120)
        assertEquals(0, sim.state.value.motionCode)
        assertEquals(0, sim.state.value.dutyCyclePercent)

        sim.onReceiveBytesFromApp(wrongHeader)
        assertEquals(0, sim.state.value.motionCode)
        assertEquals(0, sim.state.value.dutyCyclePercent)
        sim.stop()
    }

    @Test
    fun vipTitleEvaluator_unlocksDrivingAndLabTitlesCorrectly() {
        val initial = com.example.vip.VipTitleEvaluator.evaluateAll(
            stats = com.example.vip.VipLocalStats(),
            completedLabCount = 0
        )
        assertTrue(initial.none { it.unlocked })

        val unlockedAll = com.example.vip.VipTitleEvaluator.evaluateAll(
            stats = com.example.vip.VipLocalStats(
                totalDrivingSeconds = 3605L,
                longestContinuousSeconds = 310L,
                connectionCount = 2,
                hornCount = 55,
                directionSwitchCount = 20
            ),
            completedLabCount = 7
        )
        assertEquals(6, unlockedAll.count { it.unlocked })
    }

    @Test
    fun appPalettes_defaultIsMorningBlueAndAllSixPalettesMeetWcagContrast() {
        assertEquals("morning_blue", com.example.ui.theme.AppPalettes.DEFAULT_THEME_ID)
        assertTrue(com.example.ui.theme.AppPalettes.MorningBlue.isLight)

        val options = com.example.vip.VipThemeOption.ALL
        assertEquals(6, options.size)
        assertEquals("morning_blue", options.first().id)

        fun relativeLuminance(c: androidx.compose.ui.graphics.Color): Double {
            fun channel(v: Float): Double {
                val d = v.toDouble()
                return if (d <= 0.03928) d / 12.92 else Math.pow((d + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
        }

        fun contrastRatio(c1: androidx.compose.ui.graphics.Color, c2: androidx.compose.ui.graphics.Color): Double {
            val l1 = relativeLuminance(c1)
            val l2 = relativeLuminance(c2)
            val lighter = kotlin.math.max(l1, l2)
            val darker = kotlin.math.min(l1, l2)
            return (lighter + 0.05) / (darker + 0.05)
        }

        for (p in com.example.ui.theme.AppPalettes.ALL) {
            val txOnCard = contrastRatio(p.tx, p.card)
            val txOnBg = contrastRatio(p.tx, p.bg)
            val subOnCard = contrastRatio(p.sub, p.card)
            val subOnBg = contrastRatio(p.sub, p.bg)
            assertTrue("${p.id} txOnCard=$txOnCard < 4.5", txOnCard >= 4.5)
            assertTrue("${p.id} txOnBg=$txOnBg < 4.5", txOnBg >= 4.5)
            assertTrue("${p.id} subOnCard=$subOnCard < 4.5", subOnCard >= 4.5)
            assertTrue("${p.id} subOnBg=$subOnBg < 4.5", subOnBg >= 4.5)
        }
    }

    @Test
    fun vipTenMedalsEvaluation_andFirstConnectRealCarCondition() {
        assertEquals(10, com.example.vip.VipMedalEvaluator.TOTAL_MEDAL_COUNT)

        val initialMedals = com.example.vip.VipMedalEvaluator.evaluateAll(
            stats = com.example.vip.VipLocalStats(),
            completedLabCount = 0,
            unlockDates = emptyMap()
        )
        assertEquals(10, initialMedals.size)
        assertTrue(initialMedals.none { it.unlocked })
        assertEquals("第一次连接真车", initialMedals.first { it.id == "first_connect" }.conditionZh)

        val allMedals = com.example.vip.VipMedalEvaluator.evaluateAll(
            stats = com.example.vip.VipLocalStats(
                totalDrivingSeconds = 3600L,
                longestContinuousSeconds = 300L,
                longestConnectedSeconds = 600L,
                connectionCount = 1,
                hornCount = 50,
                directionSwitchCount = 100,
                maxSwitchesIn60s = 30,
                debugHexSentCount = 100,
                protocolEngineerUnlocked = true
            ),
            completedLabCount = 7,
            unlockDates = mapOf("first_connect" to "2026-11-07")
        )
        assertEquals(10, allMedals.count { it.unlocked })
        assertEquals("2026-11-07", allMedals.first { it.id == "first_connect" }.unlockedDate)
    }

    @Test
    fun lineFollowingManagementFrames_sixMandatoryCrcVectorsAndTelemetryParsing() {
        // 第 3 节要求的 6 组必过测试向量：
        // 1. 切换到巡线（SEQ=1）：DD 78 02 01 08 00 00 43
        val switchLineFollow = com.example.ble.ManagementFrameBuilder.buildFrame(op = 2, seq = 1, arg = 8)
        assertEquals("DD 78 02 01 08 00 00 43", com.example.protocol.ProtocolPayloadEncoder.toHexString(switchLineFollow))

        // 2. 启动巡线（SEQ=2）：DD 78 03 02 00 00 00 4A
        val startLineFollow = com.example.ble.ManagementFrameBuilder.buildFrame(op = 3, seq = 2, arg = 0)
        assertEquals("DD 78 03 02 00 00 00 4A", com.example.protocol.ProtocolPayloadEncoder.toHexString(startLineFollow))

        // 3. 续期（SEQ=3, ARG=2）：DD 78 05 03 02 00 00 C1
        val renewSeq3 = com.example.ble.ManagementFrameBuilder.buildFrame(op = 5, seq = 3, arg = 2)
        assertEquals("DD 78 05 03 02 00 00 C1", com.example.protocol.ProtocolPayloadEncoder.toHexString(renewSeq3))

        // 4. 续期（SEQ=4, ARG=2）：DD 78 05 04 02 00 00 A3
        val renewSeq4 = com.example.ble.ManagementFrameBuilder.buildFrame(op = 5, seq = 4, arg = 2)
        assertEquals("DD 78 05 04 02 00 00 A3", com.example.protocol.ProtocolPayloadEncoder.toHexString(renewSeq4))

        // 5. 停止（SEQ=9）：DD 78 04 09 00 00 00 E9
        val stopFrame = com.example.ble.ManagementFrameBuilder.buildFrame(op = 4, seq = 9, arg = 0)
        assertEquals("DD 78 04 09 00 00 00 E9", com.example.protocol.ProtocolPayloadEncoder.toHexString(stopFrame))

        // 6. 回到手动（SEQ=10）：DD 78 02 0A 06 00 00 E5
        val backToManual = com.example.ble.ManagementFrameBuilder.buildFrame(op = 2, seq = 10, arg = 6)
        assertEquals("DD 78 02 0A 06 00 00 E5", com.example.protocol.ProtocolPayloadEncoder.toHexString(backToManual))

        // 解析 STC8L,1、L,1,<seq>,<session>,<state>,<reason>,<mask> 与 A,<SEQ>,<OP>,<结果>
        assertTrue(TelemetryParser.parseLine("STC8L,1") is ParsedCarLine.LineFollowCapabilityV1)

        val parsedLf = TelemetryParser.parseLine("L,1,12,2,2,0,6") as ParsedCarLine.LineFollowState
        assertEquals(12, parsedLf.data.sequence)
        assertEquals(2, parsedLf.data.sessionId)
        assertEquals("跟线运行", parsedLf.data.stateNameZh)
        assertEquals("正常运行", parsedLf.data.reasonZh)
        // mask = 6 (00110b) -> L1=1, L2=1, 其余 0
        org.junit.Assert.assertFalse(parsedLf.data.isSensorBitLit(0))
        assertTrue(parsedLf.data.isSensorBitLit(1))
        assertTrue(parsedLf.data.isSensorBitLit(2))
        org.junit.Assert.assertFalse(parsedLf.data.isSensorBitLit(3))
        org.junit.Assert.assertFalse(parsedLf.data.isSensorBitLit(4))

        val parsedWarmup = TelemetryParser.parseLine("L,1,1,-1,1,1,-1") as ParsedCarLine.LineFollowState
        assertTrue(parsedWarmup.data.isSensorWarmingUp)
        assertEquals("待启动", parsedWarmup.data.stateNameZh)

        val parsedAck = TelemetryParser.parseLine("A,2,3,0") as ParsedCarLine.Ack
        assertEquals(2, parsedAck.data.seq)
        assertEquals(3, parsedAck.data.op)
        assertEquals(0, parsedAck.data.result)

        // 数据分解面板验证 OP=2 ARG=8 与 OP=5 会话号
        val dissectSwitch = com.example.protocol.FrameDissector.dissect(
            bytes = switchLineFollow,
            activeProtocol = com.example.protocol.SelectedProtocol.BuiltinGamepad
        )
        assertTrue(dissectSwitch.rows[2].meaningZh.contains("切换模式"))
        assertTrue(dissectSwitch.rows[4].meaningZh.contains("8 = 巡线"))

        val dissectRenew = com.example.protocol.FrameDissector.dissect(
            bytes = renewSeq3,
            activeProtocol = com.example.protocol.SelectedProtocol.BuiltinGamepad
        )
        assertTrue(dissectRenew.rows[2].meaningZh.contains("巡线续期"))
        assertTrue(dissectRenew.rows[4].meaningZh.contains("会话号 = 2"))
    }

    @Test
    fun actionProtocolLineFollowing_validationAndVirtualCarRecognition() {
        val parsedWithLf = com.example.protocol.ActionProtocolProfile(
            name = "支持巡线的动作协议",
            format = "ascii",
            terminator = "none",
            actions = mapOf(
                "forward" to "F",
                "stop" to "S",
                "lineOn" to "T",
                "lineOff" to "t"
            )
        )
        assertEquals("T", parsedWithLf.getAction(ActionKey.LINE_ON))
        assertEquals("t", parsedWithLf.getAction(ActionKey.LINE_OFF))
        assertTrue(parsedWithLf.hasValidLineFollowActions)
        org.junit.Assert.assertFalse(parsedWithLf.hasIncompleteLineFollowError)

        val parsedLegacy = com.example.protocol.ActionProtocolProfile(
            name = "旧版协议",
            format = "ascii",
            terminator = "none",
            actions = mapOf(
                "forward" to "F",
                "stop" to "S"
            )
        )
        assertNull(parsedLegacy.getAction(ActionKey.LINE_ON))
        assertNull(parsedLegacy.getAction(ActionKey.LINE_OFF))
        org.junit.Assert.assertFalse(parsedLegacy.hasValidLineFollowActions)
        org.junit.Assert.assertFalse(parsedLegacy.hasIncompleteLineFollowError)

        // 3. 只配置了 lineOn、没配置 lineOff 时，提示"配置了开始巡线，必须同时配置停止巡线"，且不显示巡线入口
        val onlyLineOnProfile = parsedLegacy.copy(
            actions = parsedLegacy.actions.toMutableMap().apply {
                put("lineOn", "T")
                put("lineOff", null)
            }
        )
        assertTrue(onlyLineOnProfile.hasIncompleteLineFollowError)
        org.junit.Assert.assertFalse(onlyLineOnProfile.hasValidLineFollowActions)
        val validationOnlyLineOn = com.example.protocol.ProtocolValidator.validate(onlyLineOnProfile)
        assertTrue(validationOnlyLineOn.incompleteLineFollowWarning)
        assertTrue(validationOnlyLineOn.warnings.contains("配置了开始巡线，必须同时配置停止巡线"))

        // 4. 重复内容与前缀冲突检查同样对 lineOn、lineOff 生效
        val conflictProfile = parsedWithLf.copy(
            actions = parsedWithLf.actions.toMutableMap().apply {
                put("forward", "LINE")
                put("lineOn", "LINE")
                put("lineOff", "LINE_STOP")
            }
        )
        val conflictValidation = com.example.protocol.ProtocolValidator.validate(conflictProfile)
        assertTrue(conflictValidation.warnings.any { it.contains("多个动作的内容完全相同") && it.contains("开始巡线") })
        assertTrue(conflictValidation.warnings.any { it.contains("是「停止巡线」(LINE_STOP) 的前缀") })

        // 5. 提取提示词包含 lineOn / lineOff 及第 8、9 条规则
        assertTrue(com.example.protocol.EXTRACTION_PROMPT_TEXT.contains("\"lineOn\": null, \"lineOff\": null,"))
        assertTrue(com.example.protocol.EXTRACTION_PROMPT_TEXT.contains("8. 如果代码里有\"开始巡线\"和\"停止巡线\""))
        assertTrue(com.example.protocol.EXTRACTION_PROMPT_TEXT.contains("9. 只输出 JSON。"))

        // 6. 虚拟小车收到 lineOn / lineOff 时记录识别结果且不产生走线运动
        val sim = com.example.ble.VirtualCarSimulator { }
        sim.start()
        sim.currentProtocolProvider = { com.example.protocol.SelectedProtocol.CustomAction(parsedWithLf) }
        sim.onReceiveBytesFromApp("T".toByteArray())
        assertEquals("识别到：开始巡线", sim.state.value.lastReceivedCommandSummary)
        assertEquals(0, sim.state.value.motionCode)
        assertEquals(0, sim.state.value.dutyCyclePercent)
        assertEquals(1, sim.state.value.recognizedActionCounts["lineOn"])

        sim.onReceiveBytesFromApp("t".toByteArray())
        assertEquals("识别到：停止巡线", sim.state.value.lastReceivedCommandSummary)
        assertEquals(0, sim.state.value.motionCode)
        assertEquals(1, sim.state.value.recognizedActionCounts["lineOff"])
        sim.stop()
    }
}
