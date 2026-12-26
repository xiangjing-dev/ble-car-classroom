package com.example.debug

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.AppMode
import com.example.DriveTab
import com.example.MainViewModel
import com.example.ui.components.AppTextActionButton
import com.example.ui.icons.AppIcons
import com.example.ui.theme.Theme
import kotlinx.coroutines.launch

/**
 * 调试模式主容器（含 串口 / 记录 / 帮助 3 个底部标签）
 * 底部导航栏遵循第 4 节规范：card 背景，顶部 1dp ln 线，22dp 图标 + 12sp 文字，选中 ac 色，未选中 sub 色，无胶囊背景与指示线
 */
@Composable
fun DebugScreen(
    viewModel: MainViewModel
) {
    val bleState by viewModel.bleState.collectAsStateWithLifecycle()
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val activeProtocol by viewModel.activeProtocol.collectAsStateWithLifecycle()
    val currentTab by viewModel.currentDebugTab.collectAsStateWithLifecycle()
    val debugSession by viewModel.debugSession.collectAsStateWithLifecycle()
    val toastBanner by viewModel.uiToastBanner.collectAsStateWithLifecycle()

    BackHandler {
        viewModel.returnToModeSelection()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Theme.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            if (!toastBanner.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("debug_toast_banner"),
                    shape = RoundedCornerShape(16.dp),
                    color = Theme.card
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = toastBanner.orEmpty(),
                            color = Theme.tx,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        )
                        AppTextActionButton(
                            text = "知道了",
                            onClick = { viewModel.clearToastBanner() }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (currentTab) {
                    DebugTab.SERIAL -> {
                        DebugSerialTab(
                            bleState = bleState,
                            settings = settings,
                            activeProtocol = activeProtocol,
                            debugSession = debugSession,
                            onBackToModeSelection = { viewModel.returnToModeSelection() },
                            onConnectDevice = { mac -> viewModel.connectToDevice(mac) },
                            onDisconnect = { viewModel.disconnectBle() },
                            onJumpToBleScanner = {
                                viewModel.selectMode(AppMode.DRIVE)
                                viewModel.selectDriveTab(DriveTab.BLE)
                            },
                            onSelectWriteCharacteristic = { ch ->
                                viewModel.confirmWriteCharacteristic(ch)
                            },
                            onToggleRxHexMode = { hex -> viewModel.setDebugRxHexMode(hex) },
                            onToggleRxPause = { paused -> viewModel.setDebugRxPaused(paused) },
                            onClearRxArea = { viewModel.clearDebugRxArea() },
                            onToggleParseTelemetryCard = { enabled ->
                                viewModel.setDebugParseTelemetryCardEnabled(enabled)
                            },
                            onSaveSplitRatio = { ratio ->
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.setDebugSplitRatio(ratio)
                                }
                            },
                            onManualSend = { input, isHex ->
                                viewModel.sendDebugManualInput(input, isHex)
                            },
                            onKeypadHoldChanged = { btn, pressed ->
                                viewModel.onDebugKeypadHoldChanged(btn, pressed)
                            },
                            onKeypadLatchClicked = { btn ->
                                viewModel.onDebugKeypadLatchClicked(btn)
                            },
                            onSaveKeypadColumns = { cols ->
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.setDebugKeypadColumns(cols)
                                }
                            },
                            onSaveKeypadStretchFill = { stretch ->
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.setDebugKeypadStretchFill(stretch)
                                }
                            },
                            onSaveKeypadButtons = { btns ->
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.saveDebugKeypadButtons(btns)
                                }
                            },
                            onSaveDebugCharset = { charset ->
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.setDebugCharset(charset)
                                }
                            },
                            onSaveDebugNewline = { nl ->
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.setDebugNewline(nl)
                                }
                            },
                            onSaveDebugRxBufferLimit = { limit ->
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.setDebugRxBufferLimit(limit)
                                }
                            },
                            onSaveDebugTxIntervalMs = { ms ->
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.setDebugTxIntervalMs(ms)
                                }
                            },
                            onSaveDebugEchoDetection = { enabled ->
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.setDebugEchoDetection(enabled)
                                }
                            },
                            onResetDebugSettings = {
                                viewModel.viewModelScope.launch {
                                    viewModel.repository.resetDebugSettingsToDefault()
                                    viewModel.showToastBanner("已恢复调试模式默认配置")
                                }
                            }
                        )
                    }

                    DebugTab.RECORD -> {
                        DebugRecordTab(
                            packetLogs = bleState.packetLogs,
                            macToNickname = settings.macToNickname,
                            isLoggingPaused = bleState.isRecordLoggingPaused,
                            filterMode = debugSession.recordFilter,
                            activeProtocol = activeProtocol,
                            onChangeFilterMode = { mode -> viewModel.setRecordFilterMode(mode) },
                            onTogglePause = { paused ->
                                viewModel.bleManager.setRecordLoggingPaused(paused)
                            },
                            onClearLogs = {
                                viewModel.bleManager.clearPacketLogs()
                            },
                            onShowMessage = { msg -> viewModel.showToastBanner(msg) }
                        )
                    }

                    DebugTab.HELP -> {
                        DebugHelpTab()
                    }
                }
            }

            DebugCompactBottomNavBar(
                currentTab = currentTab,
                onSelectTab = { tab -> viewModel.selectDebugTab(tab) }
            )
        }
    }
}

@Composable
private fun DebugCompactBottomNavBar(
    currentTab: DebugTab,
    onSelectTab: (DebugTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Theme.card)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        HorizontalDivider(color = Theme.ln, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DebugTab.entries.forEach { tab ->
                val selected = tab == currentTab
                val icon: ImageVector = when (tab) {
                    DebugTab.SERIAL -> AppIcons.Terminal
                    DebugTab.RECORD -> AppIcons.RecordTimeline
                    DebugTab.HELP -> AppIcons.HelpCircle
                }
                val itemColor = if (selected) Theme.ac else Theme.sub

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("debug_bottom_nav_${tab.name.lowercase()}")
                        .clickable { onSelectTab(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.labelZh,
                        tint = itemColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.labelZh,
                        color = itemColor,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}
