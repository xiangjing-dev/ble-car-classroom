package com.example.drive

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ble.VirtualCarState
import com.example.protocol.ActionKey
import com.example.protocol.SelectedProtocol
import com.example.ui.components.AppDivider
import com.example.ui.components.AppPrimaryButton
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppSectionHeader
import com.example.ui.components.AppTextActionButton
import com.example.ui.theme.SimulatedBadgeOrange
import com.example.ui.theme.SimulatedBadgeTextOnOrange
import com.example.ui.theme.Theme
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 橙色“模拟”标签组件（唯一允许的固定橙色，亮色和深色主题下都清晰可见）
 */
@Composable
fun SimulatedBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.testTag("simulated_orange_badge"),
        shape = RoundedCornerShape(6.dp),
        color = SimulatedBadgeOrange
    ) {
        Text(
            text = "模拟",
            color = SimulatedBadgeTextOnOrange,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/**
 * 虚拟小车俯视图画布（场地用 bg 和 ln 的网格，小车车身用 ac，轮子用 tx）
 */
@Composable
fun VirtualCarArenaCanvas(
    carState: VirtualCarState,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    isCompactMiniView: Boolean = compact
) {
    val mini = compact || isCompactMiniView
    var hornBlinkPhase by remember { mutableStateOf(false) }

    LaunchedEffect(carState.hornOn) {
        while (carState.hornOn) {
            hornBlinkPhase = !hornBlinkPhase
            delay(180L)
        }
        hornBlinkPhase = false
    }

    val arenaBg = Theme.bg
    val gridLineColor = Theme.ln
    val carBodyColor = Theme.ac
    val carWheelColor = Theme.tx
    val onAcColor = Theme.onAc
    val acSoftColor = Theme.acs
    val dangerColor = Theme.dg
    val okColor = Theme.ok

    Canvas(
        modifier = modifier
            .testTag(if (mini) "virtual_car_mini_canvas" else "virtual_car_full_canvas")
    ) {
        val w = size.width
        val h = size.height

        // 1. 场地背景与网格（使用 bg 与 ln）
        drawRoundRect(
            color = arenaBg,
            size = size,
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
        )

        val gridCols = if (mini) 6 else 10
        val gridRows = if (mini) 4 else 8
        val stepX = w / gridCols
        val stepY = h / gridRows

        for (i in 1 until gridCols) {
            drawLine(
                color = gridLineColor,
                start = Offset(i * stepX, 0f),
                end = Offset(i * stepX, h),
                strokeWidth = 1f
            )
        }
        for (j in 1 until gridRows) {
            drawLine(
                color = gridLineColor,
                start = Offset(0f, j * stepY),
                end = Offset(w, j * stepY),
                strokeWidth = 1f
            )
        }

        // 中心十字线
        drawLine(
            color = gridLineColor,
            start = Offset(w / 2f, 0f),
            end = Offset(w / 2f, h),
            strokeWidth = 1.5f
        )
        drawLine(
            color = gridLineColor,
            start = Offset(0f, h / 2f),
            end = Offset(w, h / 2f),
            strokeWidth = 1.5f
        )

        // 场地外框
        drawRoundRect(
            color = if (carState.isLocked) dangerColor else gridLineColor,
            size = size,
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
            style = Stroke(width = 1.5.dp.toPx())
        )

        // 2. 小车坐标计算
        val carScale = if (mini) 0.55f else 1.0f
        val bodyW = 38.dp.toPx() * carScale
        val bodyH = 52.dp.toPx() * carScale
        val marginX = bodyW * 0.8f
        val marginY = bodyH * 0.8f
        val rangeX = (w / 2f - marginX).coerceAtLeast(10f)
        val rangeY = (h / 2f - marginY).coerceAtLeast(10f)

        val cx = (w / 2f) + carState.posX * rangeX
        val cy = (h / 2f) - carState.posY * rangeY

        withTransform({
            translate(left = cx, top = cy)
            rotate(degrees = carState.headingDeg, pivot = Offset.Zero)
        }) {
            // 车灯开启时的前方锥形光束
            if (carState.lightOn) {
                val beamPath = Path().apply {
                    moveTo(-bodyW * 0.35f, -bodyH / 2f)
                    lineTo(-bodyW * 0.95f, -bodyH * 1.45f)
                    lineTo(bodyW * 0.95f, -bodyH * 1.45f)
                    lineTo(bodyW * 0.35f, -bodyH / 2f)
                    close()
                }
                drawPath(
                    path = beamPath,
                    color = acSoftColor.copy(alpha = 0.75f)
                )
            }

            // 四个轮子（tx 色）
            val wheelW = bodyW * 0.21f
            val wheelH = bodyH * 0.28f
            val wheelOffsets = listOf(
                Offset(-bodyW / 2f - wheelW * 0.85f, -bodyH * 0.36f),
                Offset(bodyW / 2f - wheelW * 0.15f, -bodyH * 0.36f),
                Offset(-bodyW / 2f - wheelW * 0.85f, bodyH * 0.36f - wheelH),
                Offset(bodyW / 2f - wheelW * 0.15f, bodyH * 0.36f - wheelH)
            )
            for (wo in wheelOffsets) {
                drawRoundRect(
                    color = carWheelColor,
                    topLeft = wo,
                    size = Size(wheelW, wheelH),
                    cornerRadius = CornerRadius(3f, 3f)
                )
            }

            // 车身（ac 色，上锁时 dg 色）
            drawRoundRect(
                color = if (carState.isLocked) dangerColor else carBodyColor,
                topLeft = Offset(-bodyW / 2f, -bodyH / 2f),
                size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(bodyW * 0.16f, bodyW * 0.16f)
            )

            // 车头方向指示小箭头
            val arrowPath = Path().apply {
                moveTo(0f, -bodyH * 0.40f)
                lineTo(-bodyW * 0.20f, -bodyH * 0.22f)
                lineTo(bodyW * 0.20f, -bodyH * 0.22f)
                close()
            }
            drawPath(
                path = arrowPath,
                color = onAcColor
            )

            // 前车灯点
            val headLightColor = if (carState.lightOn) okColor else onAcColor.copy(alpha = 0.55f)
            drawCircle(
                color = headLightColor,
                radius = bodyW * 0.08f,
                center = Offset(-bodyW * 0.28f, -bodyH * 0.45f)
            )
            drawCircle(
                color = headLightColor,
                radius = bodyW * 0.08f,
                center = Offset(bodyW * 0.28f, -bodyH * 0.45f)
            )

            // 喇叭鸣响时的声波圆环动画
            if (carState.hornOn) {
                val waveRadius = if (hornBlinkPhase) bodyH * 0.85f else bodyH * 0.62f
                drawCircle(
                    color = carBodyColor.copy(alpha = 0.85f),
                    radius = waveRadius,
                    center = Offset.Zero,
                    style = Stroke(width = 2f * carScale.coerceAtLeast(0.7f))
                )
            }
        }
    }
}

/**
 * 虚拟小车详情页（无边框 16dp 圆角分组卡片 + 1dp ln 分隔线 + 底部单一主按钮）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VirtualCarScreen(
    carState: VirtualCarState,
    activeProtocol: SelectedProtocol,
    onBack: () -> Unit,
    onResetPosition: () -> Unit,
    onObstacleDistanceChange: (Int) -> Unit,
    onBatteryMvChange: (Int) -> Unit,
    onAdjustSpeedLimitL: (Int) -> Unit,
    onSimulatedF1PressChanged: (Boolean) -> Unit,
    onClearActionSelfTest: () -> Unit,
    onJumpToJoystick: () -> Unit
) {
    BackHandler(onBack = onBack)

    var hornFlash by remember { mutableStateOf(false) }
    LaunchedEffect(carState.hornOn) {
        while (carState.hornOn) {
            hornFlash = !hornFlash
            delay(200L)
        }
        hornFlash = false
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Theme.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // 顶部栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("virtual_car_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "虚拟小车",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Theme.tx
                    )
                    SimulatedBadge()
                }
                AppTextActionButton(
                    text = "重置位置",
                    onClick = onResetPosition,
                    modifier = Modifier.testTag("btn_virtual_reset_pos")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                // 1. 场地俯视图
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppSectionHeader(title = "场地俯视图")
                        AppSectionCard {
                            Column(modifier = Modifier.padding(14.dp)) {
                                VirtualCarArenaCanvas(
                                    carState = carState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                )
                            }
                        }
                    }
                }

                // 2. 实时状态
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppSectionHeader(title = "实时状态")
                        AppSectionCard {
                            StatusRow("运动方向", carState.motionNameZh, Theme.ac)
                            AppDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            StatusRow("占空比", "${carState.dutyCyclePercent}%", Theme.tx)
                            AppDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            StatusRow(
                                label = "喇叭 / 车灯",
                                value = "${if (carState.hornOn) (if (hornFlash) "鸣响中" else "鸣响") else "静音"} · ${if (carState.lightOn) "灯亮" else "灯灭"}",
                                valueColor = if (carState.hornOn || carState.lightOn) Theme.ok else Theme.sub
                            )
                            AppDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            StatusRow(
                                label = "上锁状态",
                                value = if (carState.isLocked) "已上锁（需空档帧解锁）" else "未上锁",
                                valueColor = if (carState.isLocked) Theme.dg else Theme.ok
                            )
                            AppDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            StatusRow(
                                label = "停车原因",
                                value = carState.stopReasonZh,
                                valueColor = if (carState.stopReasonCode != 0) Theme.dg else Theme.sub
                            )
                            AppDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            StatusRow(
                                label = "最近指令",
                                value = carState.lastReceivedCommandSummary,
                                valueColor = Theme.ac,
                                isMonospace = true
                            )
                        }
                    }
                }

                // 3. 传感器与车端按键模拟
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppSectionHeader(title = "传感器与按键模拟")
                        AppSectionCard {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("障碍物距离", color = Theme.tx, fontSize = 15.sp)
                                    Text(
                                        text = "${carState.obstacleDistanceMm} mm (${String.format(Locale.US, "%.1f", carState.obstacleDistanceMm / 10f)} cm)",
                                        color = Theme.sub,
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Slider(
                                    value = carState.obstacleDistanceMm.toFloat(),
                                    onValueChange = { onObstacleDistanceChange(it.roundToInt()) },
                                    valueRange = 20f..2000f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = Theme.ac,
                                        activeTrackColor = Theme.ac,
                                        inactiveTrackColor = Theme.acs
                                    )
                                )
                            }

                            AppDivider(modifier = Modifier.padding(horizontal = 16.dp))

                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("电池电压", color = Theme.tx, fontSize = 15.sp)
                                    Text(
                                        text = "${carState.batteryMv} mV (${String.format(Locale.US, "%.2f", carState.batteryMv / 1000f)} V)",
                                        color = Theme.sub,
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Slider(
                                    value = carState.batteryMv.toFloat(),
                                    onValueChange = { onBatteryMvChange(it.roundToInt()) },
                                    valueRange = 6000f..8400f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = Theme.ac,
                                        activeTrackColor = Theme.ac,
                                        inactiveTrackColor = Theme.acs
                                    )
                                )
                            }

                            AppDivider(modifier = Modifier.padding(horizontal = 16.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "车端限速 L：${carState.carSpeedLimitL}%",
                                    color = Theme.tx,
                                    fontSize = 15.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    AppTextActionButton(
                                        text = "F3 (-10)",
                                        onClick = { onAdjustSpeedLimitL(-10) },
                                        modifier = Modifier.testTag("btn_virtual_limit_minus_10")
                                    )
                                    AppTextActionButton(
                                        text = "F4 (+10)",
                                        onClick = { onAdjustSpeedLimitL(10) },
                                        modifier = Modifier.testTag("btn_virtual_limit_plus_10")
                                    )
                                }
                            }

                            AppDivider(modifier = Modifier.padding(horizontal = 16.dp))

                            Box(modifier = Modifier.padding(16.dp)) {
                                SimF1HoldButton(
                                    isPressed = carState.simulatedF1Pressed,
                                    onPressChanged = onSimulatedF1PressChanged
                                )
                            }
                        }
                    }
                }

                // 4. 协议自测结果
                item {
                    Column(
                        modifier = Modifier.testTag("protocol_self_test_card"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppSectionHeader(
                            title = "协议自测结果（${activeProtocol.displayName}）",
                            trailing = {
                                AppTextActionButton(
                                    text = "清零",
                                    onClick = onClearActionSelfTest
                                )
                            }
                        )
                        AppSectionCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ActionKey.entries.forEach { key ->
                                        val count = carState.recognizedActionCounts[key.jsonKey] ?: 0
                                        val isRecognized = count > 0
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isRecognized) Theme.acs else Theme.bg)
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = key.labelZh.replace("（必填）", ""),
                                                    color = if (isRecognized) Theme.tx else Theme.sub,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (isRecognized) FontWeight.Bold else FontWeight.Normal
                                                )
                                                Text(
                                                    text = "${count}次",
                                                    color = if (isRecognized) Theme.ac else Theme.sub,
                                                    fontSize = 12.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }

                                if (carState.actionRecognitionLogs.isNotEmpty()) {
                                    AppDivider()
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        carState.actionRecognitionLogs.take(6).forEach { log ->
                                            val isUnrecognized = log.startsWith("未识别")
                                            Text(
                                                text = "[模拟] $log",
                                                color = if (isUnrecognized) Theme.dg else Theme.ok,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 底部单一主按钮
            AppPrimaryButton(
                text = "去摇杆驾驶",
                onClick = onJumpToJoystick
            )
        }
    }
}

@Composable
private fun StatusRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    isMonospace: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Theme.tx,
            fontSize = 15.sp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default
        )
    }
}

@Composable
private fun SimF1HoldButton(
    isPressed: Boolean,
    onPressChanged: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("btn_virtual_sim_f1")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val id = down.id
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
                    onPressChanged(false)
                }
            },
        shape = RoundedCornerShape(12.dp),
        color = if (isPressed) Theme.dg else Theme.bg
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isPressed) {
                    "正在按住模拟 F1 急停键（已停车并上锁）"
                } else {
                    "按住模拟车上 F1 急停键"
                },
                color = if (isPressed) com.example.ui.theme.EmergencyStopWhite else Theme.dg,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}
