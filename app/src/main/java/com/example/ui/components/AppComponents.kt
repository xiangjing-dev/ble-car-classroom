package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ble.BleConnectionStatus
import com.example.ui.theme.BatteryWarningYellow
import com.example.ui.theme.SimulatedBadgeOrange
import com.example.ui.theme.SimulatedBadgeTextOnOrange
import com.example.ui.theme.SwitchThumbWhite
import com.example.ui.theme.Theme
import com.example.ui.theme.TransparentColor
import com.example.vip.isSystemReduceMotionEnabled
import java.util.Locale

/**
 * 第 4 节统一组件规范：
 * - 卡片：card 背景，圆角 16dp，不加边框、不加阴影，靠 card 与 bg 色差区分；内部用 1dp 的 ln 细线分隔
 * - 主按钮：ac 实心底 + onAc 文字，高度 52dp，圆角 14dp，占满宽度
 * - 次要按钮：ac 文字按钮（最小触摸高度 44dp）
 * - 危险操作（如“断开”）：用 dg 文字；实心红只留给“急停”
 * - 开关（Switch）：48×28dp 胶囊，开启为 ac 底 + 白色圆点，关闭为 sub 的 30% 透明度底 + 白色圆点
 * - 分段选择：外框 bg 底、圆角 10dp、内边距 2dp；选中项 ac 实心底 + onAc 文字、圆角 8dp；未选中项 sub 文字，字号 14sp
 * - 小标签：11sp 文字，sub 色，bg 底，圆角 6dp，内边距 2×6dp
 * - 信号条：4 根竖条，高度 5 / 8 / 11 / 14dp，宽度 3dp，间距 2dp；点亮用 ac，未点亮用 ln
 */
@Composable
fun AppSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Theme.card
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

@Composable
fun AppSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = Theme.sub,
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal
        )
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun AppDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 1.dp,
        color = Theme.ln
    )
}

@Composable
fun AppPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDangerSolid: Boolean = false
) {
    val bg = if (isDangerSolid) Theme.dg else Theme.ac
    val fg = if (isDangerSolid) com.example.ui.theme.EmergencyStopWhite else Theme.onAc
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = bg,
            contentColor = fg,
            disabledContainerColor = Theme.ln,
            disabledContentColor = Theme.sub
        )
    ) {
        Text(
            text = text,
            color = if (enabled) fg else Theme.sub,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun AppTextActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDanger: Boolean = false
) {
    val textColor = when {
        !enabled -> Theme.sub.copy(alpha = 0.45f)
        isDanger -> Theme.dg
        else -> Theme.ac
    }
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minWidth = 48.dp, minHeight = 44.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = tween(durationMillis = 150),
        label = "switch_thumb"
    )
    val trackColor = if (checked) Theme.ac else Theme.sub.copy(alpha = 0.30f)
    val thumbColor = SwitchThumbWhite

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (enabled) trackColor else trackColor.copy(alpha = 0.5f)),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}

@Composable
fun <T> AppSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String? = null
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Theme.bg)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) Theme.ac else TransparentColor)
                    .clickable { onSelect(value) }
                    .let { m ->
                        if (tagPrefix != null) m.testTag("${tagPrefix}_$value") else m
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (isSelected) Theme.onAc else Theme.sub,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
fun AppSmallBadge(
    text: String,
    modifier: Modifier = Modifier,
    isSimulatedOrange: Boolean = false
) {
    val bgColor = if (isSimulatedOrange) SimulatedBadgeOrange else Theme.bg
    val textColor = if (isSimulatedOrange) SimulatedBadgeTextOnOrange else Theme.sub
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun AppSignalBars(
    rssi: Int,
    modifier: Modifier = Modifier
) {
    val activeBars = when {
        rssi >= -60 -> 4
        rssi >= -72 -> 3
        rssi >= -84 -> 2
        else -> 1
    }
    val heights = listOf(5.dp, 8.dp, 11.dp, 14.dp)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        heights.forEachIndexed { index, barHeight ->
            val lit = index < activeBars
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(barHeight)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(if (lit) Theme.ac else Theme.ln)
            )
        }
    }
}

/**
 * 蓝牙连接状态点的呼吸效果：
 * - 已连接时，小圆点做缓慢的明暗变化：不透明度在 0.45 到 1.0 之间，周期约 1.5 秒（单程 750ms 往返）
 * - 只有这个小圆点动，整张卡片不动；未连接时不动；系统开启“减少动态效果”时关闭
 */
@Composable
fun AppConnectionStatusDot(
    status: BleConnectionStatus,
    modifier: Modifier = Modifier,
    coreSize: Dp = 8.dp
) {
    val context = LocalContext.current
    val reduceMotion = remember { isSystemReduceMotionEnabled(context) }
    val isConnected = status == BleConnectionStatus.CONNECTED

    val dotAlpha = if (isConnected && !reduceMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "ble_dot_opacity_breathing")
        val alpha by infiniteTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 0.45f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bleDotBreathingAlpha"
        )
        alpha
    } else {
        1.0f
    }

    val dotColor = when (status) {
        BleConnectionStatus.CONNECTED -> Theme.ok
        BleConnectionStatus.CONNECTING -> Theme.ac
        BleConnectionStatus.DISCONNECTED -> Theme.sub
    }

    Box(
        modifier = modifier
            .size(coreSize)
            .alpha(dotAlpha)
            .clip(CircleShape)
            .background(dotColor)
            .testTag("ble_breathing_status_dot")
    )
}

/**
 * 小车电池电压显示（仅在收到遥测里的电池电压且 > 0 时显示，没有回传或值为 -1 时完全不显示）：
 * - 自绘电池图标（用 Path 画，分 3 格）+ 13sp 电压文字（如 "7.66 V"），不显示百分比
 * - 三档颜色与格数：
 *   1) 高于“低电压阈值 + 0.4 V”：3 格，ok 令牌（若已触发低电压保持红色则用 dg）
 *   2) 介于阈值和“阈值 + 0.4 V”之间：2 格，固定警告黄 #D99A00（若已触发低电压保持红色则用 dg）
 *   3) 低于阈值：1 格，dg 令牌
 */
@Composable
fun AppCarBatteryVoltageIndicator(
    smoothedVolts: Float?,
    thresholdV: Float,
    forceDangerColor: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (smoothedVolts == null || smoothedVolts <= 0f) return

    val bars = when {
        smoothedVolts > thresholdV + 0.4f -> 3
        smoothedVolts >= thresholdV -> 2
        else -> 1
    }
    val indicatorColor = when {
        forceDangerColor || smoothedVolts < thresholdV -> Theme.dg
        smoothedVolts <= thresholdV + 0.4f -> BatteryWarningYellow
        else -> Theme.ok
    }
    val formattedVolts = String.format(Locale.US, "%.2f V", smoothedVolts)

    Row(
        modifier = modifier
            .testTag("ble_car_battery_voltage")
            .semantics { contentDescription = "小车电池电压 $formattedVolts" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Canvas(
            modifier = Modifier.size(width = 20.dp, height = 11.dp)
        ) {
            val strokePx = 1.25.dp.toPx()
            val capWidth = 2.dp.toPx()
            val capHeight = size.height * 0.46f
            val bodyWidth = (size.width - capWidth - 1.dp.toPx()).coerceAtLeast(8f)
            val bodyHeight = size.height

            // 电池外框 Path
            val bodyPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = strokePx / 2f,
                        top = strokePx / 2f,
                        right = bodyWidth - strokePx / 2f,
                        bottom = bodyHeight - strokePx / 2f,
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                )
            }
            drawPath(
                path = bodyPath,
                color = indicatorColor,
                style = Stroke(width = strokePx)
            )

            // 右侧正极触点 Path
            val capTop = (bodyHeight - capHeight) / 2f
            val capPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = bodyWidth + 0.5.dp.toPx(),
                        top = capTop,
                        right = bodyWidth + 0.5.dp.toPx() + capWidth,
                        bottom = capTop + capHeight,
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                    )
                )
            }
            drawPath(
                path = capPath,
                color = indicatorColor
            )

            // 内部 3 格电量 Path
            val innerPad = 2.2.dp.toPx()
            val gap = 1.2.dp.toPx()
            val totalInnerWidth = (bodyWidth - innerPad * 2f - gap * 2f).coerceAtLeast(3f)
            val cellWidth = totalInnerWidth / 3f
            val cellTop = innerPad
            val cellBottom = (bodyHeight - innerPad).coerceAtLeast(cellTop + 1f)

            for (idx in 0 until bars) {
                val cellLeft = innerPad + idx * (cellWidth + gap)
                val cellPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = cellLeft,
                            top = cellTop,
                            right = cellLeft + cellWidth,
                            bottom = cellBottom,
                            cornerRadius = CornerRadius(0.8.dp.toPx(), 0.8.dp.toPx())
                        )
                    )
                }
                drawPath(
                    path = cellPath,
                    color = indicatorColor
                )
            }
        }

        Text(
            text = formattedVolts,
            color = indicatorColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}


