package com.example.drive

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppSettingsState
import com.example.protocol.SelectedProtocol
import com.example.ui.components.AppDivider
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppSectionHeader
import com.example.ui.components.AppSegmentedControl
import com.example.ui.components.AppSwitch
import com.example.ui.components.AppTextActionButton
import com.example.ui.theme.Theme
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsSubPage {
    MAIN,
    ADVANCED_JOYSTICK,
    LOW_VOLTAGE,
    ABOUT
}

/**
 * 3.3 设置页（按分组用卡片收纳，每组一张 card 卡片 + 组前 12sp sub 标题，卡片内每行 56dp 高，中间 1dp ln 分割线，不写冗余说明）
 */
@Composable
fun SettingsTabScreen(
    settings: AppSettingsState,
    activeProtocol: SelectedProtocol,
    onOpenProtocolManagement: () -> Unit,
    onSetDeadzonePercent: (Int) -> Unit,
    onSetSpeedCurve: (String) -> Unit,
    onSetCarSpeedLimitL: (Int) -> Unit,
    onSetMinStartDuty: (Int) -> Unit,
    onSetSendFrequencyHz: (Int) -> Unit,
    onSetHapticFeedback: (Boolean) -> Unit,
    onSetJoystickOnLeft: (Boolean) -> Unit,
    onSetHorizontalBehavior: (String) -> Unit,
    onSetControlStyle: (String) -> Unit,
    onSetPhoneHornEnabled: (Boolean) -> Unit,
    onSetPhoneHornTone: (String) -> Unit,
    onSetLowVoltageAlert: (Boolean, Float) -> Unit,
    onSetTeachingDissectExpanded: (Boolean) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit = {},
    onReselectCharacteristic: () -> Unit,
    onSwitchMode: () -> Unit
) {
    var subPage by remember { mutableStateOf(SettingsSubPage.MAIN) }
    val isGamepadProtocol = activeProtocol is SelectedProtocol.BuiltinGamepad

    if (subPage != SettingsSubPage.MAIN) {
        BackHandler {
            subPage = SettingsSubPage.MAIN
        }
    }

    when (subPage) {
        SettingsSubPage.ADVANCED_JOYSTICK -> {
            AdvancedJoystickSettingsSubScreen(
                settings = settings,
                onBack = { subPage = SettingsSubPage.MAIN },
                onSetCarSpeedLimitL = onSetCarSpeedLimitL,
                onSetMinStartDuty = onSetMinStartDuty,
                onSetSpeedCurve = onSetSpeedCurve,
                onSetSendFrequencyHz = onSetSendFrequencyHz,
                onSetHorizontalBehavior = onSetHorizontalBehavior,
                onSetDeadzonePercent = onSetDeadzonePercent
            )
            return
        }

        SettingsSubPage.LOW_VOLTAGE -> {
            LowVoltageSettingsSubScreen(
                settings = settings,
                onBack = { subPage = SettingsSubPage.MAIN },
                onSetLowVoltageAlert = onSetLowVoltageAlert
            )
            return
        }

        SettingsSubPage.ABOUT -> {
            AboutAndGuideSubScreen(
                onBack = { subPage = SettingsSubPage.MAIN }
            )
            return
        }

        SettingsSubPage.MAIN -> Unit
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .padding(horizontal = 16.dp)
            .testTag("settings_tab_root"),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp)
    ) {
        item {
            Text(
                text = "设置",
                color = Theme.tx,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // 1. 协议
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSectionHeader(title = "协议")
                AppSectionCard {
                    SettingsNavRow(
                        title = "当前协议",
                        valueText = "${activeProtocol.displayName} ›",
                        onClick = onOpenProtocolManagement,
                        testTag = "settings_manage_protocol_btn"
                    )
                }
            }
        }

        // 2. 驾驶
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSectionHeader(title = "驾驶")
                AppSectionCard {
                    // 摇杆位置 〔左 | 右〕
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("摇杆位置", color = Theme.tx, fontSize = 15.sp)
                        AppSegmentedControl(
                            options = listOf(true to "左", false to "右"),
                            selected = settings.joystickOnLeft,
                            onSelect = onSetJoystickOnLeft,
                            tagPrefix = "seg_joystick_pos"
                        )
                    }

                    AppDivider()

                    // 控制方式 〔摇杆 | 十字键〕
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("控制方式", color = Theme.tx, fontSize = 15.sp)
                        AppSegmentedControl(
                            options = listOf("joystick" to "摇杆", "dpad" to "十字键"),
                            selected = settings.controlStyle,
                            onSelect = onSetControlStyle,
                            tagPrefix = "seg_control_style"
                        )
                    }

                    AppDivider()

                    // 触觉反馈（开关）
                    SettingsSwitchRow(
                        title = "触觉反馈",
                        checked = settings.hapticFeedbackEnabled,
                        onCheckedChange = onSetHapticFeedback,
                        testTag = "switch_haptic_feedback"
                    )

                    // 高级摇杆参数 ›（使用动作协议时隐藏该项）
                    if (isGamepadProtocol) {
                        AppDivider()
                        SettingsNavRow(
                            title = "高级摇杆参数",
                            valueText = "限速 ${settings.carSpeedLimitL}% ›",
                            onClick = { subPage = SettingsSubPage.ADVANCED_JOYSTICK },
                            testTag = "btn_open_advanced_joystick"
                        )
                    }
                }
            }
        }

        // 3. 显示与声音
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSectionHeader(title = "显示与声音")
                AppSectionCard {
                    SettingsSwitchRow(
                        title = "数据分解",
                        checked = settings.teachingDissectDefaultExpanded,
                        onCheckedChange = onSetTeachingDissectExpanded,
                        testTag = "switch_teaching_dissect_default"
                    )

                    AppDivider()

                    SettingsSwitchRow(
                        title = "喇叭手机音效",
                        checked = settings.phoneHornSoundEnabled,
                        onCheckedChange = onSetPhoneHornEnabled,
                        testTag = "switch_phone_horn_sound"
                    )

                    if (settings.phoneHornSoundEnabled) {
                        AppDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("喇叭音色", color = Theme.tx, fontSize = 15.sp)
                            AppSegmentedControl(
                                options = listOf(
                                    "dual" to "双音",
                                    "single" to "单音",
                                    "short" to "短促"
                                ),
                                selected = settings.phoneHornTone,
                                onSelect = onSetPhoneHornTone,
                                tagPrefix = "seg_horn_tone"
                            )
                        }
                    }
                }
            }
        }

        // 4. 更多
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSectionHeader(title = "更多")
                AppSectionCard {
                    SettingsSwitchRow(
                        title = "自动重连上次设备",
                        checked = settings.autoReconnectLastDevice,
                        onCheckedChange = onSetAutoReconnect,
                        testTag = "switch_auto_reconnect"
                    )

                    AppDivider()

                    SettingsNavRow(
                        title = "重新选择写入特征",
                        valueText = "›",
                        onClick = onReselectCharacteristic,
                        testTag = "btn_reselect_characteristic"
                    )

                    AppDivider()

                    val lowVoltText = if (settings.lowVoltageAlertEnabled) {
                        String.format(Locale.US, "%.1f V ›", settings.lowVoltageThresholdV)
                    } else {
                        "关 ›"
                    }
                    SettingsNavRow(
                        title = "低电压提示",
                        valueText = lowVoltText,
                        onClick = { subPage = SettingsSubPage.LOW_VOLTAGE },
                        testTag = "row_low_voltage_alert"
                    )

                    AppDivider()

                    SettingsNavRow(
                        title = "切换模式",
                        valueText = "›",
                        onClick = onSwitchMode,
                        testTag = "btn_settings_switch_mode"
                    )

                    AppDivider()

                    SettingsNavRow(
                        title = "关于与使用说明",
                        valueText = "v1.0 ›",
                        onClick = { subPage = SettingsSubPage.ABOUT },
                        testTag = "btn_open_about_guide"
                    )
                }
            }
        }
    }
}

/**
 * 二级页：低电压提示（开关默认开启 + 低电压阈值 5.0–8.4 V，步长 0.1，默认 6.8 V）
 */
@Composable
private fun LowVoltageSettingsSubScreen(
    settings: AppSettingsState,
    onBack: () -> Unit,
    onSetLowVoltageAlert: (Boolean, Float) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .padding(horizontal = 16.dp)
            .testTag("low_voltage_subscreen"),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("btn_back_from_low_voltage")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Text(
                    text = "低电压提示",
                    color = Theme.tx,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        item {
            AppSectionCard {
                SettingsSwitchRow(
                    title = "低电压提示",
                    checked = settings.lowVoltageAlertEnabled,
                    onCheckedChange = { enabled ->
                        onSetLowVoltageAlert(enabled, settings.lowVoltageThresholdV)
                    },
                    testTag = "switch_low_voltage_alert"
                )

                AppDivider()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "低电压阈值",
                            color = if (settings.lowVoltageAlertEnabled) Theme.tx else Theme.sub,
                            fontSize = 15.sp
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f V", settings.lowVoltageThresholdV),
                            color = if (settings.lowVoltageAlertEnabled) Theme.ac else Theme.sub,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.lowVoltageThresholdV.coerceIn(5.0f, 8.4f),
                        onValueChange = { v ->
                            val rounded = ((v * 10f).roundToInt() / 10f).coerceIn(5.0f, 8.4f)
                            onSetLowVoltageAlert(settings.lowVoltageAlertEnabled, rounded)
                        },
                        enabled = settings.lowVoltageAlertEnabled,
                        valueRange = 5.0f..8.4f,
                        steps = 33,
                        modifier = Modifier.testTag("slider_low_voltage_threshold"),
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

@Composable
private fun SettingsNavRow(
    title: String,
    valueText: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .testTag(testTag)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = Theme.tx,
            fontSize = 15.sp
        )
        Text(
            text = valueText,
            color = Theme.sub,
            fontSize = 15.sp
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = Theme.tx,
            fontSize = 15.sp
        )
        AppSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

/**
 * 二级页：高级摇杆参数（车端限速、最小起步占空比、速度曲线、发送频率、水平方向行为、App 死区）
 */
@Composable
private fun AdvancedJoystickSettingsSubScreen(
    settings: AppSettingsState,
    onBack: () -> Unit,
    onSetCarSpeedLimitL: (Int) -> Unit,
    onSetMinStartDuty: (Int) -> Unit,
    onSetSpeedCurve: (String) -> Unit,
    onSetSendFrequencyHz: (Int) -> Unit,
    onSetHorizontalBehavior: (String) -> Unit,
    onSetDeadzonePercent: (Int) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .padding(horizontal = 16.dp)
            .testTag("advanced_joystick_subscreen"),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("btn_back_from_advanced")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Text(
                    text = "高级摇杆参数",
                    color = Theme.tx,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        item {
            AppSectionCard {
                // 1. 车端限速 L
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("车端限速 L", color = Theme.tx, fontSize = 15.sp)
                        Text(
                            text = "${settings.carSpeedLimitL}%",
                            color = Theme.ac,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.carSpeedLimitL.toFloat(),
                        onValueChange = { onSetCarSpeedLimitL((it / 5f).roundToInt() * 5) },
                        valueRange = 10f..100f,
                        steps = 17,
                        colors = SliderDefaults.colors(
                            thumbColor = Theme.ac,
                            activeTrackColor = Theme.ac
                        )
                    )
                }

                AppDivider()

                // 2. 最小起步占空比
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    val maxDutyLimit = settings.carSpeedLimitL.coerceAtLeast(10)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("最小起步占空比", color = Theme.tx, fontSize = 15.sp)
                        Text(
                            text = "${settings.minStartDuty}%",
                            color = Theme.ac,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.minStartDuty.coerceIn(0, maxDutyLimit).toFloat(),
                        onValueChange = { onSetMinStartDuty(it.roundToInt()) },
                        valueRange = 0f..maxDutyLimit.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Theme.ac,
                            activeTrackColor = Theme.ac
                        )
                    )
                }

                AppDivider()

                // 3. 速度曲线
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("速度曲线", color = Theme.tx, fontSize = 15.sp)
                    AppSegmentedControl(
                        options = listOf("exponential" to "指数", "linear" to "线性"),
                        selected = settings.speedCurve,
                        onSelect = onSetSpeedCurve
                    )
                }

                AppDivider()

                // 4. 发送频率
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("发送频率", color = Theme.tx, fontSize = 15.sp)
                        Text(
                            text = "${settings.sendFrequencyHz} Hz",
                            color = Theme.ac,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.sendFrequencyHz.toFloat(),
                        onValueChange = { onSetSendFrequencyHz(it.roundToInt().coerceIn(10, 30)) },
                        valueRange = 10f..30f,
                        steps = 19,
                        colors = SliderDefaults.colors(
                            thumbColor = Theme.ac,
                            activeTrackColor = Theme.ac
                        )
                    )
                }

                AppDivider()

                // 5. 水平方向行为
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("水平方向行为", color = Theme.tx, fontSize = 15.sp)
                    AppSegmentedControl(
                        options = listOf("strafe" to "平移", "rotate" to "旋转"),
                        selected = settings.horizontalBehavior,
                        onSelect = onSetHorizontalBehavior
                    )
                }

                AppDivider()

                // 6. App 死区
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("App 死区", color = Theme.tx, fontSize = 15.sp)
                        Text(
                            text = "${settings.appDeadzonePercent}%",
                            color = Theme.ac,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.appDeadzonePercent.toFloat(),
                        onValueChange = { onSetDeadzonePercent(it.roundToInt()) },
                        valueRange = 5f..25f,
                        steps = 19,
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

/**
 * 二级页：关于与使用说明（简短步骤 + “完全离线运行，不收集个人数据”）
 */
@Composable
private fun AboutAndGuideSubScreen(
    onBack: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .padding(horizontal = 16.dp)
            .testTag("about_guide_subscreen"),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("btn_back_from_about")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Text(
                    text = "关于与使用说明",
                    color = Theme.tx,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSectionHeader(title = "使用步骤")
                AppSectionCard {
                    GuideStepRow("1. 连接小车", "在蓝牙页扫描并点击你的小车（或选择虚拟小车练习）。")
                    AppDivider()
                    GuideStepRow("2. 匹配协议", "老师标准固件自动使用手柄帧；自编程序可在协议页导入 JSON 或运行向导。")
                    AppDivider()
                    GuideStepRow("3. 安全驾驶", "点击进入驾驶操控小车；遇到突发情况立刻点击红色急停。")
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSectionHeader(title = "版本与隐私")
                AppSectionCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("版本", color = Theme.tx, fontSize = 15.sp)
                        Text("v1.0", color = Theme.sub, fontSize = 15.sp)
                    }
                    AppDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "完全离线运行，不收集个人数据",
                            color = Theme.sub,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideStepRow(title: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = title, color = Theme.tx, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(text = detail, color = Theme.sub, fontSize = 13.sp)
    }
}
