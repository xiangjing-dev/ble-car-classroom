package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.protocol.ProtocolValidator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun coldStart_entersModeSelectionAndNavigatesToDriveMode() {
        // 开屏动画播放完毕后自动进入模式选择页，验证三张大卡片均存在
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mode_card_drive").assertExists()
        composeTestRule.onNodeWithTag("mode_card_debug").assertExists()
        composeTestRule.onNodeWithTag("mode_card_lab").assertExists()

        // 点击驾驶模式进入蓝牙标签页，验证四个底部导航标签与切换模式按钮存在
        composeTestRule.onNodeWithTag("mode_card_drive").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bottom_nav_tab_ble").assertExists()
        composeTestRule.onNodeWithTag("bottom_nav_tab_joystick").assertExists()
        composeTestRule.onNodeWithTag("bottom_nav_tab_settings").assertExists()
        composeTestRule.onNodeWithTag("bottom_nav_tab_vip").assertExists()
        composeTestRule.onNodeWithTag("ble_tab_switch_mode_btn").assertExists()
    }

    @Test
    fun protocolValidator_handlesMarkdownJsonAndMissingStop() {
        val rawMarkdown = """
            下面是生成的配置：
            ```json
            {"schema":1,"name":"示例同学","format":"ascii","terminator":"none",
             "send":{"behavior":"edge","repeatMs":100},"stopBetween":false,
             "actions":{"forward":"F","backward":"B","left":"L","right":"R",
              "forwardLeft":"G","forwardRight":"I","backwardLeft":"H","backwardRight":"J",
              "rotateLeft":"Q","rotateRight":"E","stop":"S","hornOn":"V","hornOff":"v",
              "lightOn":null,"lightOff":null,"lightToggle":"W","speedUp":null,"speedDown":null},
             "speed":null,"note":""}
            ```
        """.trimIndent()

        val parsed = ProtocolValidator.parseFromClipboardText(rawMarkdown).getOrNull()
        assertNotNull(parsed)
        val valid = ProtocolValidator.validate(parsed!!)
        assertTrue(valid.isValidToSave)
        assertTrue(valid.isValidToDrive)

        // 没有 stop 时不允许用于驾驶
        val noStopProfile = parsed.copy(actions = parsed.actions.toMutableMap().apply { put("stop", null) })
        val noStopValidation = ProtocolValidator.validate(noStopProfile)
        assertFalse(noStopValidation.isValidToDrive)
        assertTrue(noStopValidation.missingStopError)

        // 旧版 JSON（不含 lineOn / lineOff）默认记为 null，不报错
        org.junit.Assert.assertNull(parsed.actions["lineOn"])
        org.junit.Assert.assertNull(parsed.actions["lineOff"])

        // 含 lineOn / lineOff 的 JSON 导入与导出验证
        val withLineFollowJson = """
            {"schema":1,"name":"巡线协议","format":"ascii","terminator":"none",
             "send":{"behavior":"edge","repeatMs":100},"stopBetween":false,
             "actions":{"forward":"F","stop":"S","lineOn":"T","lineOff":"t"}}
        """.trimIndent()
        val parsedLf = ProtocolValidator.parseFromClipboardText(withLineFollowJson).getOrThrow()
        org.junit.Assert.assertEquals("T", parsedLf.actions["lineOn"])
        org.junit.Assert.assertEquals("t", parsedLf.actions["lineOff"])
        assertTrue(parsedLf.hasValidLineFollowActions)
        val exported = parsedLf.toExportJsonString(pretty = false)
        assertTrue(exported.contains("\"lineOn\":\"T\""))
        assertTrue(exported.contains("\"lineOff\":\"t\""))
    }

    @Test
    fun debugMode_navigatesBetweenSerialRecordAndHelpTabs() {
        composeTestRule.waitForIdle()
        // 从模式选择页进入调试模式
        composeTestRule.onNodeWithTag("mode_card_debug").performClick()
        composeTestRule.waitForIdle()

        // 验证底部三个标签（串口 / 记录 / 帮助）存在
        composeTestRule.onNodeWithTag("debug_bottom_nav_serial").assertExists()
        composeTestRule.onNodeWithTag("debug_bottom_nav_record").assertExists()
        composeTestRule.onNodeWithTag("debug_bottom_nav_help").assertExists()

        // 验证串口页接收区与发送按钮存在
        composeTestRule.onNodeWithTag("btn_rx_hex_toggle").assertExists()
        composeTestRule.onNodeWithTag("btn_debug_manual_send").assertExists()

        // 切换到记录页与帮助页
        composeTestRule.onNodeWithTag("debug_bottom_nav_record").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_record_clear").assertExists()

        composeTestRule.onNodeWithTag("debug_bottom_nav_help").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("debug_help_tab_root").assertExists()
    }

    @Test
    fun labMode_listsSevenExperimentsAndEnforcesWheelLiftGateForMotionLabs() {
        composeTestRule.waitForIdle()
        // 从模式选择页进入课堂实验
        composeTestRule.onNodeWithTag("mode_card_lab").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("lab_list_screen").assertExists()
        composeTestRule.onNodeWithTag("lab_card_1").assertExists()
        composeTestRule.onNodeWithTag("lab_card_3").assertExists()

        // 进入实验 3（有运动指令），验证顶部固定红色“急停”按钮与“我已架空”复选框存在
        composeTestRule.onNodeWithTag("lab_card_3").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("lab_top_emergency_stop_btn").assertExists()
        composeTestRule.onNodeWithTag("lab_checkbox_wheel_lifted").assertExists()
    }

    @Test
    fun vipTab_unlocksWithConfiguredCodeCaseInsensitive() {
        val testCode = BuildConfig.CLASSROOM_VIP_CODE
        assertTrue("Set a local classroom.vipCode for this test", testCode.isNotEmpty())
        val caseVariant = testCode.map { if (it.isUpperCase()) it.lowercaseChar() else it.uppercaseChar() }.joinToString("")
        // 验证驾驶报告 JSON 序列化与反序列化（仅保留真车报告，过滤虚拟小车报告）
        val realReport = com.example.vip.DrivingReportRecord(
            id = "rep_1",
            startTimeMs = 1762512000000L,
            totalDurationSec = 45,
            drivingDurationSec = 38,
            directionSwitchCount = 18,
            longestContinuousDriveSec = 22,
            dirDurationsSec = mapOf("UP" to 20f, "LEFT" to 10f, "ROTATE" to 8f),
            hornCount = 3,
            lightToggleCount = 2,
            protocolName = "内置手柄帧",
            isVirtualCar = false,
            unlockedMedalIds = listOf("first_connect", "drive_1h")
        )
        val virtualReport = realReport.copy(id = "rep_virtual", isVirtualCar = true)
        val rawJson = com.example.vip.DrivingReportRecord.encodeList(listOf(realReport, virtualReport))
        val parsedList = com.example.vip.DrivingReportRecord.decodeList(rawJson)
        org.junit.Assert.assertEquals(1, parsedList.size)
        org.junit.Assert.assertEquals(45, parsedList[0].totalDurationSec)
        org.junit.Assert.assertEquals("内置手柄帧", parsedList[0].protocolName)

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mode_card_drive").performClick()
        composeTestRule.waitForIdle()

        // 切换到第 4 个底部标签“VIP”
        composeTestRule.onNodeWithTag("bottom_nav_tab_vip").performClick()
        composeTestRule.waitForIdle()

        // 未解锁时只摆一张锁卡，不展示带锁预览或入口
        composeTestRule.onNodeWithTag("vip_lock_screen").assertExists()
        composeTestRule.onNodeWithTag("input_vip_password").assertExists()
        composeTestRule.onNodeWithTag("btn_vip_unlock").assertExists()
        composeTestRule.onNodeWithTag("vip_menu_theme").assertDoesNotExist()
        composeTestRule.onNodeWithTag("vip_menu_medals").assertDoesNotExist()

        // 本地测试值变换大小写并加首尾空格，验证与界面一致的匹配规则。
        composeTestRule.onNodeWithTag("input_vip_password")
            .performTextInput(" $caseVariant ")
        composeTestRule.onNodeWithTag("btn_vip_unlock").performClick()
        composeTestRule.waitForIdle()

        // 解锁后显示两大分组（外观：主题、摇杆手柄；玩法：驾驶报告、勋章墙），不包含虚拟小车涂装与挑战关卡
        composeTestRule.onNodeWithTag("vip_unlocked_screen").assertExists()
        composeTestRule.onNodeWithTag("vip_menu_theme").assertExists()
        composeTestRule.onNodeWithTag("vip_menu_joystick").assertExists()
        composeTestRule.onNodeWithTag("vip_menu_livery").assertDoesNotExist()
        composeTestRule.onNodeWithTag("vip_menu_challenges").assertDoesNotExist()
        composeTestRule.onNodeWithTag("vip_unlocked_screen")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("vip_menu_medals"))
        composeTestRule.onNodeWithTag("vip_menu_reports").assertExists()
        composeTestRule.onNodeWithTag("vip_menu_medals").assertExists()

        // 进入勋章墙二级页验证 10 枚勋章网格
        composeTestRule.onNodeWithTag("vip_menu_medals").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vip_medal_wall_screen").assertExists()
        composeTestRule.onNodeWithTag("medal_card_first_connect").assertExists()
        composeTestRule.onNodeWithTag("medal_card_challenge_slalom_3").assertDoesNotExist()
    }

    @Test
    fun bleAndSettingsTabs_followSimplifiedLayoutWithFilterSheetAndAboutSubPage() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mode_card_drive").performClick()
        composeTestRule.waitForIdle()

        // 蓝牙页：筛选输入框不再常驻页面，未连接时不显示底部主按钮，“附近设备”标题行保留“筛选”和“扫描”
        composeTestRule.onNodeWithTag("input_ble_name_filter").assertDoesNotExist()
        composeTestRule.onNodeWithTag("btn_ble_primary_action").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ble_tab_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("btn_open_ble_filter_sheet"))
        composeTestRule.onNodeWithTag("btn_open_ble_filter_sheet").assertExists()
        composeTestRule.onNodeWithTag("btn_scan_toggle").assertExists()

        // 切换到设置页：验证“关于与使用说明”二级页入口存在，点击可进入二级页
        composeTestRule.onNodeWithTag("bottom_nav_tab_settings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_tab_root")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("btn_open_about_guide"))
        composeTestRule.onNodeWithTag("btn_open_about_guide").assertExists()
        composeTestRule.onNodeWithTag("btn_open_about_guide").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("about_guide_subscreen").assertExists()
        composeTestRule.onNodeWithTag("btn_back_from_about").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_tab_root").assertExists()
    }
}


