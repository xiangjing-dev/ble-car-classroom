package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppMode
import com.example.ble.BleConnectionStatus
import com.example.ble.BleManagerState
import com.example.data.AppSettingsState
import com.example.drive.SimulatedBadge
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppSwitch
import com.example.ui.icons.AppIcons
import com.example.ui.theme.Theme

/**
 * 模式选择页（第 3.4 节简化规范）：
 * - 标题 24sp 粗体“蓝牙小车课堂”
 * - 顶部状态卡片（无边框 16dp 圆角）
 * - 三张模式卡片保持，去掉多余说明与“当前可用”徽章，每张卡片只留一个图标、名称和一句 13sp 说明
 * - 底部“下次启动直接进入上次的模式”单行开关（无副标题长句）
 */
@Composable
fun ModeSelectionScreen(
    bleState: BleManagerState,
    settings: AppSettingsState,
    onSelectMode: (AppMode) -> Unit,
    onToggleEnterLastMode: (Boolean) -> Unit
) {
    val connectedMac = bleState.connectedDeviceMac
    val displayDeviceName = if (!connectedMac.isNullOrBlank()) {
        settings.macToNickname[connectedMac]?.takeIf { it.isNotBlank() }
            ?: bleState.connectedDeviceName
            ?: connectedMac
    } else null

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Theme.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 顶部：标题 + 蓝牙连接状态卡片
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
            ) {
                Text(
                    text = "蓝牙小车课堂",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Theme.tx
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 顶部蓝牙状态卡片（无边框 16dp 圆角）
                AppSectionCard(
                    modifier = Modifier.testTag("mode_select_ble_status_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val dotColor = when (bleState.connectionStatus) {
                            BleConnectionStatus.CONNECTED -> Theme.ok
                            BleConnectionStatus.CONNECTING -> Theme.ac
                            BleConnectionStatus.DISCONNECTED -> Theme.sub
                        }
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        val statusText = when (bleState.connectionStatus) {
                            BleConnectionStatus.CONNECTED ->
                                "已连接 · ${displayDeviceName ?: "未知设备"}"
                            BleConnectionStatus.CONNECTING ->
                                "正在连接 · ${displayDeviceName ?: ""}…"
                            BleConnectionStatus.DISCONNECTED ->
                                "未连接"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = statusText,
                                color = Theme.tx,
                                fontSize = 15.sp,
                                fontWeight = if (bleState.connectionStatus == BleConnectionStatus.CONNECTED) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                }
                            )
                            if (bleState.connectionStatus == BleConnectionStatus.CONNECTED && bleState.isVirtualDevice) {
                                SimulatedBadge()
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 中间：三张模式卡片（无边框、16dp 圆角，只留图标、名称和一句 13sp 说明）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ModeEntryCard(
                    title = "驾驶模式",
                    subtitle = "遥控小车，摇杆驾驶",
                    icon = AppIcons.Joystick,
                    testTag = "mode_card_drive",
                    onClick = { onSelectMode(AppMode.DRIVE) }
                )

                ModeEntryCard(
                    title = "调试模式",
                    subtitle = "看原始数据，手动发送",
                    icon = AppIcons.Terminal,
                    testTag = "mode_card_debug",
                    onClick = { onSelectMode(AppMode.DEBUG) }
                )

                ModeEntryCard(
                    title = "课堂实验",
                    subtitle = "一步步做实验（已完成 ${settings.completedLabIds.size}/7）",
                    icon = AppIcons.ScienceLab,
                    testTag = "mode_card_lab",
                    onClick = { onSelectMode(AppMode.LAB) }
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 底部：下次启动直接进入上次的模式（单行 56dp，只留名称与开关）
            AppSectionCard(
                modifier = Modifier.widthIn(max = 600.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { onToggleEnterLastMode(!settings.enterLastModeOnStartup) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "下次启动直接进入上次的模式",
                        color = Theme.tx,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    )
                    AppSwitch(
                        checked = settings.enterLastModeOnStartup,
                        onCheckedChange = onToggleEnterLastMode,
                        modifier = Modifier.testTag("switch_enter_last_mode")
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeEntryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = Theme.card
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Theme.acs),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = Theme.ac,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Theme.tx
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = Theme.sub
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "进入$title",
                tint = Theme.sub
            )
        }
    }
}
