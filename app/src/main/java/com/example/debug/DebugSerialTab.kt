package com.example.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.DebugSessionState
import com.example.ble.BleCharacteristicInfo
import com.example.ble.BleConnectionStatus
import com.example.ble.BleManagerState
import com.example.ble.CarTelemetry
import com.example.ble.VIRTUAL_CAR_MAC
import com.example.ble.VIRTUAL_CAR_NAME
import com.example.data.AppSettingsState
import com.example.drive.SimulatedBadge
import com.example.protocol.FrameDissector
import com.example.protocol.ProtocolPayloadEncoder
import com.example.protocol.SelectedProtocol
import com.example.ui.FrameDissectorDialog
import com.example.ui.theme.AccentSilver
import com.example.ui.theme.AppBackground
import com.example.ui.theme.CardBackground
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardElevated
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarnAmber
import com.example.ui.theme.WarnRed
import java.util.Locale
import java.util.UUID

/**
 * 第 2.1 节：调试模式 -> 串口页（竖屏，不强制横屏）
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DebugSerialTab(
    bleState: BleManagerState,
    settings: AppSettingsState,
    activeProtocol: SelectedProtocol,
    debugSession: DebugSessionState,
    onBackToModeSelection: () -> Unit,
    onConnectDevice: (String) -> Unit,
    onDisconnect: () -> Unit,
    onJumpToBleScanner: () -> Unit,
    onSelectWriteCharacteristic: (BleCharacteristicInfo) -> Unit,
    onToggleRxHexMode: (Boolean) -> Unit,
    onToggleRxPause: (Boolean) -> Unit,
    onClearRxArea: () -> Unit,
    onToggleParseTelemetryCard: (Boolean) -> Unit,
    onSaveSplitRatio: (Float) -> Unit,
    onManualSend: (String, Boolean) -> Boolean,
    onKeypadHoldChanged: (DebugKeypadButton, Boolean) -> Unit,
    onKeypadLatchClicked: (DebugKeypadButton) -> Unit,
    onSaveKeypadColumns: (Int) -> Unit,
    onSaveKeypadStretchFill: (Boolean) -> Unit,
    onSaveKeypadButtons: (List<DebugKeypadButton>) -> Unit,
    onSaveDebugCharset: (String) -> Unit,
    onSaveDebugNewline: (String) -> Unit,
    onSaveDebugRxBufferLimit: (Int) -> Unit,
    onSaveDebugTxIntervalMs: (Int) -> Unit,
    onSaveDebugEchoDetection: (Boolean) -> Unit,
    onResetDebugSettings: () -> Unit
) {
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var showCharacteristicDialog by remember { mutableStateOf(false) }
    var showConnectQuickDialog by remember { mutableStateOf(false) }
    var showDissectDialog by remember { mutableStateOf(false) }

    // 发送区子标签：0 = 发送, 1 = 按键
    var sendAreaSubTab by remember { mutableIntStateOf(0) }
    var manualInputText by remember { mutableStateOf("") }
    var manualSendIsHex by remember { mutableStateOf(false) }

    // 按键编辑状态
    var isKeypadEditMode by remember { mutableStateOf(false) }
    var editingButtonIndex by remember { mutableStateOf<Int?>(null) }

    // 可拖动分隔线比例
    var localSplitRatio by remember(settings.debugSplitRatio) {
        mutableFloatStateOf(settings.debugSplitRatio.coerceIn(0.22f, 0.72f))
    }

    // 渲染接收区内容（同一份 rxSegments 缓存，切换 HEX 或 UTF-8/GBK 重新渲染，不丢数据）
    val renderedRxContent = remember(
        debugSession.rxSegments,
        debugSession.isRxHexMode,
        settings.debugCharset,
        settings.debugRxBufferLimit
    ) {
        renderRxDisplayString(
            segments = debugSession.rxSegments,
            isHexMode = debugSession.isRxHexMode,
            charsetName = settings.debugCharset,
            charLimit = settings.debugRxBufferLimit
        )
    }

    val rxScrollState = rememberScrollState()
    var autoScrollPausedByUser by remember { mutableStateOf(false) }

    // 检测用户是否上滑离开底部：上滑时暂停自动滚动，滑到底部时恢复自动滚动
    LaunchedEffect(rxScrollState.value, rxScrollState.maxValue) {
        if (rxScrollState.maxValue > 0) {
            val nearBottom = (rxScrollState.maxValue - rxScrollState.value) <= 48
            autoScrollPausedByUser = !nearBottom
        } else {
            autoScrollPausedByUser = false
        }
    }

    // 新数据到达时自动滚动到最新一行（当未暂停且用户未上滑时）
    LaunchedEffect(renderedRxContent) {
        if (!debugSession.isRxPaused && !autoScrollPausedByUser && rxScrollState.maxValue > 0) {
            rxScrollState.scrollTo(rxScrollState.maxValue)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("debug_serial_tab_root")
    ) {
        // 1. 顶部连接栏：返回箭头、状态（虚拟小车显示橙色“模拟”）、特征、断开/连接、设置
        DebugConnectionTopBar(
            bleState = bleState,
            settings = settings,
            onBack = onBackToModeSelection,
            onClickCharacteristic = { showCharacteristicDialog = true },
            onClickConnectOrDisconnect = {
                if (bleState.connectionStatus != BleConnectionStatus.DISCONNECTED) {
                    onDisconnect()
                } else {
                    showConnectQuickDialog = true
                }
            },
            onClickSettings = { showSettingsSheet = true }
        )

        Spacer(modifier = Modifier.height(6.dp))

        // 如果开启了“解析小车遥测”，在接收区上方显示中文遥测解析卡片
        if (debugSession.parseTelemetryCardEnabled) {
            DebugParsedTelemetryCard(telemetry = bleState.latestTelemetry)
            Spacer(modifier = Modifier.height(6.dp))
        }

        // 2 & 3 & 4. 接收区 + 可拖动分隔线 + 发送区
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val totalHeightPx = with(LocalDensity.current) { maxHeight.toPx().coerceAtLeast(300f) }

            Column(modifier = Modifier.fillMaxSize()) {
                // ==================== 2. 接收区 ====================
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(localSplitRatio),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = CardBackground),
                    border = BorderStroke(1.dp, CardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                    ) {
                        // 接收区顶部工具栏：HEX、暂停、清空 + 解析小车遥测开关
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CompactToolChip(
                                    label = "HEX",
                                    selected = debugSession.isRxHexMode,
                                    testTag = "btn_rx_hex_toggle",
                                    onClick = { onToggleRxHexMode(!debugSession.isRxHexMode) }
                                )
                                CompactToolChip(
                                    label = if (debugSession.isRxPaused) "继续" else "暂停",
                                    selected = debugSession.isRxPaused,
                                    testTag = "btn_rx_pause_toggle",
                                    onClick = { onToggleRxPause(!debugSession.isRxPaused) }
                                )
                                CompactToolChip(
                                    label = "清空",
                                    selected = false,
                                    testTag = "btn_rx_clear",
                                    onClick = onClearRxArea
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clickable {
                                        onToggleParseTelemetryCard(!debugSession.parseTelemetryCardEnabled)
                                    }
                                    .padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = "解析小车遥测",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Switch(
                                    checked = debugSession.parseTelemetryCardEnabled,
                                    onCheckedChange = onToggleParseTelemetryCard,
                                    modifier = Modifier.testTag("switch_parse_car_telemetry")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // 接收文本显示区
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(AppBackground, RoundedCornerShape(10.dp))
                                .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rxScrollState)
                            ) {
                                if (renderedRxContent.isEmpty()) {
                                    Text(
                                        text = "等待接收串口数据…（当前编码：${settings.debugCharset}）",
                                        color = TextMuted,
                                        fontSize = 12.sp
                                    )
                                } else {
                                    Text(
                                        text = renderedRxContent,
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 17.sp,
                                        modifier = Modifier.testTag("debug_rx_content_text")
                                    )
                                }
                            }

                            // 右下角累计接收字节数
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .testTag("debug_rx_byte_counter"),
                                shape = RoundedCornerShape(6.dp),
                                color = CardElevated.copy(alpha = 0.9f),
                                border = BorderStroke(1.dp, CardBorder)
                            ) {
                                Text(
                                    text = "累计接收：${debugSession.rxTotalBytes} 字节",
                                    color = TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                // ==================== 3. 可拖动分隔线 ====================
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .testTag("debug_draggable_divider")
                        .pointerInput(totalHeightPx) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    onSaveSplitRatio(localSplitRatio)
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    val deltaRatio = dragAmount / totalHeightPx
                                    localSplitRatio = (localSplitRatio + deltaRatio).coerceIn(0.22f, 0.72f)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier
                            .width(48.dp)
                            .height(4.dp),
                        shape = CircleShape,
                        color = CardBorder
                    ) {}
                }

                // ==================== 4. 发送区（发送 | 按键） ====================
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f - localSplitRatio),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = CardBackground),
                    border = BorderStroke(1.dp, CardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 顶部：发送信息展示区 + 回显检测状态 + “分解”按钮
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AppBackground, RoundedCornerShape(10.dp))
                                .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "最近发送",
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                    if (settings.debugEchoDetection) {
                                        when (debugSession.echoStatus) {
                                            EchoCheckStatus.ECHOED -> {
                                                Text(
                                                    text = "✓ 小车已回显",
                                                    color = SuccessGreen,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.testTag("echo_status_badge")
                                                )
                                            }
                                            EchoCheckStatus.NOT_ECHOED -> {
                                                Text(
                                                    text = "未回显",
                                                    color = TextMuted,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.testTag("echo_status_badge")
                                                )
                                            }
                                            EchoCheckStatus.WAITING -> {
                                                Text(
                                                    text = "检测回显中…",
                                                    color = AccentSilver,
                                                    fontSize = 11.sp
                                                )
                                            }
                                            EchoCheckStatus.IDLE -> {}
                                        }
                                    }
                                }
                                Text(
                                    text = debugSession.lastSentDisplaySummary,
                                    color = AccentSilver,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = { showDissectDialog = true },
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("btn_serial_dissect"),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, AccentSilver),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                            ) {
                                Text("分解", color = AccentSilver, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        // 子标签切换：发送 | 按键 + 右侧工具按钮
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CompactToolChip(
                                    label = "发送",
                                    selected = sendAreaSubTab == 0,
                                    testTag = "subtab_serial_send",
                                    onClick = { sendAreaSubTab = 0 }
                                )
                                CompactToolChip(
                                    label = "按键",
                                    selected = sendAreaSubTab == 1,
                                    testTag = "subtab_serial_keypad",
                                    onClick = { sendAreaSubTab = 1 }
                                )
                            }

                            if (sendAreaSubTab == 0) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CompactToolChip(
                                        label = "HEX",
                                        selected = manualSendIsHex,
                                        testTag = "btn_tx_hex_toggle",
                                        onClick = { manualSendIsHex = !manualSendIsHex }
                                    )
                                    CompactToolChip(
                                        label = "清空",
                                        selected = false,
                                        testTag = "btn_tx_clear_input",
                                        onClick = { manualInputText = "" }
                                    )
                                }
                            } else {
                                // 按键页工具按钮：铺满、编辑（两个按钮都必须完整显示，不能被截断）
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CompactToolChip(
                                        label = "铺满",
                                        selected = settings.debugKeypadStretchFill,
                                        testTag = "btn_keypad_stretch_fill",
                                        onClick = {
                                            onSaveKeypadStretchFill(!settings.debugKeypadStretchFill)
                                        }
                                    )
                                    CompactToolChip(
                                        label = if (isKeypadEditMode) "完成" else "编辑",
                                        selected = isKeypadEditMode,
                                        testTag = "btn_keypad_edit_toggle",
                                        onClick = { isKeypadEditMode = !isKeypadEditMode }
                                    )
                                }
                            }
                        }

                        // 子内容区
                        if (sendAreaSubTab == 0) {
                            // “发送”子标签：多行输入框 + 发送按钮
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = manualInputText,
                                    onValueChange = { manualInputText = it },
                                    placeholder = {
                                        Text(
                                            text = if (manualSendIsHex) {
                                                "输入十六进制，如 DD 77 00 00 00 00 01 00"
                                            } else {
                                                "输入发送文本（末尾自动追加换行 ${escapeNewlineLabel(settings.debugNewline)}）"
                                            },
                                            fontSize = 12.sp
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("input_debug_manual_send")
                                )

                                Button(
                                    onClick = {
                                        onManualSend(manualInputText, manualSendIsHex)
                                    },
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("btn_debug_manual_send"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AccentSilver,
                                        contentColor = AppBackground
                                    )
                                ) {
                                    Text("发送", fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            // “按键”子标签：自定义键盘网格 + 编辑栏
                            DebugCustomKeypadArea(
                                buttons = settings.debugKeypadButtons,
                                columns = settings.debugKeypadColumns,
                                stretchFill = settings.debugKeypadStretchFill,
                                isEditMode = isKeypadEditMode,
                                latchedIds = debugSession.latchedButtonIds,
                                onAddButton = {
                                    val updated = settings.debugKeypadButtons.toMutableList()
                                    val nextNum = updated.size + 1
                                    updated.add(
                                        DebugKeypadButton(
                                            id = UUID.randomUUID().toString(),
                                            label = "按键$nextNum",
                                            pressPayload = "$nextNum"
                                        )
                                    )
                                    onSaveKeypadButtons(updated)
                                },
                                onRemoveLastButton = {
                                    if (settings.debugKeypadButtons.isNotEmpty()) {
                                        onSaveKeypadButtons(settings.debugKeypadButtons.dropLast(1))
                                    }
                                },
                                onAddColumn = {
                                    onSaveKeypadColumns((settings.debugKeypadColumns + 1).coerceIn(1, 6))
                                },
                                onRemoveColumn = {
                                    onSaveKeypadColumns((settings.debugKeypadColumns - 1).coerceIn(1, 6))
                                },
                                onClickEditButton = { idx ->
                                    editingButtonIndex = idx
                                },
                                onHoldChanged = onKeypadHoldChanged,
                                onLatchClicked = onKeypadLatchClicked,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    // ==================== 弹窗 1：按键编辑配置窗口 ====================
    val editIdx = editingButtonIndex
    if (editIdx != null && editIdx in settings.debugKeypadButtons.indices) {
        val targetBtn = settings.debugKeypadButtons[editIdx]
        KeypadButtonConfigDialog(
            button = targetBtn,
            canMovePrev = editIdx > 0,
            canMoveNext = editIdx < settings.debugKeypadButtons.lastIndex,
            onDismiss = { editingButtonIndex = null },
            onSave = { updatedBtn ->
                val list = settings.debugKeypadButtons.toMutableList()
                list[editIdx] = updatedBtn
                onSaveKeypadButtons(list)
                editingButtonIndex = null
            },
            onMovePrev = {
                if (editIdx > 0) {
                    val list = settings.debugKeypadButtons.toMutableList()
                    val tmp = list[editIdx - 1]
                    list[editIdx - 1] = list[editIdx]
                    list[editIdx] = tmp
                    onSaveKeypadButtons(list)
                    editingButtonIndex = editIdx - 1
                }
            },
            onMoveNext = {
                if (editIdx < settings.debugKeypadButtons.lastIndex) {
                    val list = settings.debugKeypadButtons.toMutableList()
                    val tmp = list[editIdx + 1]
                    list[editIdx + 1] = list[editIdx]
                    list[editIdx] = tmp
                    onSaveKeypadButtons(list)
                    editingButtonIndex = editIdx + 1
                }
            },
            onDelete = {
                val list = settings.debugKeypadButtons.toMutableList()
                list.removeAt(editIdx)
                onSaveKeypadButtons(list)
                editingButtonIndex = null
            }
        )
    }

    // ==================== 弹窗 2：数据分解（最近一次发送 & 最近一次接收） ====================
    if (showDissectDialog) {
        val txDissection = FrameDissector.dissect(
            bytes = debugSession.lastSentRawBytes,
            activeProtocol = activeProtocol,
            directionLabel = "最近一次发送 (TX)"
        )
        val rxDissection = FrameDissector.dissect(
            bytes = debugSession.lastReceivedRawBytes,
            activeProtocol = activeProtocol,
            directionLabel = "最近一次接收 (RX)"
        )
        FrameDissectorDialog(
            title = "数据分解（最近发送与接收）",
            primaryResult = txDissection,
            secondaryResult = rxDissection,
            onDismiss = { showDissectDialog = false }
        )
    }

    // ==================== 弹窗 3：特征选择弹窗 ====================
    if (showCharacteristicDialog) {
        AlertDialog(
            onDismissRequest = { showCharacteristicDialog = false },
            containerColor = CardBackground,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("当前蓝牙写入特征") },
            text = {
                val chars = bleState.availableCharacteristics
                if (bleState.connectionStatus != BleConnectionStatus.CONNECTED) {
                    Text("当前尚未连接设备，请先连接小车或虚拟小车。")
                } else if (chars.isEmpty()) {
                    Text("未读取到可用特征。")
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        chars.forEach { ch ->
                            val isSelected = bleState.activeWriteCharacteristic?.serviceUuid == ch.serviceUuid &&
                                bleState.activeWriteCharacteristic.characteristicUuid == ch.characteristicUuid
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = ch.isWritable) {
                                        onSelectWriteCharacteristic(ch)
                                        showCharacteristicDialog = false
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) CardElevated else AppBackground,
                                border = BorderStroke(1.dp, if (isSelected) SuccessGreen else CardBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${ch.shortServiceUuid} / ${ch.shortCharUuid}",
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Text(
                                            text = ch.propertiesSummaryZh,
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Text(
                                        text = if (isSelected) "已选" else if (ch.isWritable) "选择" else "只读",
                                        color = if (isSelected) SuccessGreen else AccentSilver,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCharacteristicDialog = false }) {
                    Text("关闭", color = AccentSilver)
                }
            }
        )
    }

    // ==================== 弹窗 4：快速连接弹窗 ====================
    if (showConnectQuickDialog) {
        AlertDialog(
            onDismissRequest = { showConnectQuickDialog = false },
            containerColor = CardBackground,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("连接设备") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            showConnectQuickDialog = false
                            onConnectDevice(VIRTUAL_CAR_MAC)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("btn_debug_connect_virtual_car"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WarnAmber,
                            contentColor = AppBackground
                        )
                    ) {
                        Text("连接：${VIRTUAL_CAR_NAME}", fontWeight = FontWeight.Bold)
                    }

                    if (settings.lastConnectedMac.isNotBlank() && settings.lastConnectedMac != VIRTUAL_CAR_MAC) {
                        OutlinedButton(
                            onClick = {
                                showConnectQuickDialog = false
                                onConnectDevice(settings.lastConnectedMac)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AccentSilver)
                        ) {
                            Text("重连上次设备 (${settings.lastConnectedMac})", color = AccentSilver)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            showConnectQuickDialog = false
                            onJumpToBleScanner()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CardBorder)
                    ) {
                        Text("去蓝牙列表扫描连接真车", color = TextPrimary)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showConnectQuickDialog = false }) {
                    Text("取消", color = TextSecondary)
                }
            }
        )
    }

    // ==================== 5. 调试模式设置底部面板 ====================
    if (showSettingsSheet) {
        var rxLimitInput by remember(settings.debugRxBufferLimit) {
            mutableStateOf(settings.debugRxBufferLimit.toString())
        }
        var txIntervalInput by remember(settings.debugTxIntervalMs) {
            mutableStateOf(settings.debugTxIntervalMs.toString())
        }

        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            containerColor = CardBackground,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "调试模式设置",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                // 文本编码：UTF-8 / GBK
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("文本编码（默认 UTF-8）", color = TextPrimary, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("UTF-8", "GBK").forEach { enc ->
                            FilterChip(
                                selected = settings.debugCharset.equals(enc, ignoreCase = true),
                                onClick = { onSaveDebugCharset(enc) },
                                label = { Text(enc) }
                            )
                        }
                    }
                }

                // 换行格式：\r\n / \n / \r
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("文本发送末尾追加换行格式（默认 \\r\\n）", color = TextPrimary, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val options = listOf(
                            "\r\n" to "\\r\\n (CRLF)",
                            "\n" to "\\n (LF)",
                            "\r" to "\\r (CR)"
                        )
                        options.forEach { (rawNl, label) ->
                            FilterChip(
                                selected = settings.debugNewline == rawNl,
                                onClick = { onSaveDebugNewline(rawNl) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                // 接收区缓存大小（字符数，0 不限制，默认 2000）
                OutlinedTextField(
                    value = rxLimitInput,
                    onValueChange = { v ->
                        rxLimitInput = v
                        v.toIntOrNull()?.let { onSaveDebugRxBufferLimit(it.coerceAtLeast(0)) }
                    },
                    label = { Text("接收区缓存大小（字符数，0 表示不限制，默认 2000）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // 发送间隔（ms，0 不限制，默认 20）
                OutlinedTextField(
                    value = txIntervalInput,
                    onValueChange = { v ->
                        txIntervalInput = v
                        v.toIntOrNull()?.let { onSaveDebugTxIntervalMs(it.coerceAtLeast(0)) }
                    },
                    label = { Text("分包发送间隔（ms，0 表示不限制，默认 20）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // 回显检测开关（默认开）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSaveDebugEchoDetection(!settings.debugEchoDetection) },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("回显检测（默认开）", color = TextPrimary, fontSize = 14.sp)
                        Text(
                            text = "发送后 500ms 内若收到相同字节，显示绿色“✓ 小车已回显”",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = settings.debugEchoDetection,
                        onCheckedChange = onSaveDebugEchoDetection
                    )
                }

                HorizontalDivider(color = CardBorder)

                // 恢复默认配置（需二次确认）
                OutlinedButton(
                    onClick = { showResetConfirmDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("btn_reset_debug_settings"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, WarnRed)
                ) {
                    Text("恢复默认配置（含自定义按键布局）", color = WarnRed, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // 恢复默认配置二次确认弹窗
    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            containerColor = CardBackground,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("确认恢复默认配置？") },
            text = { Text("将恢复调试模式的所有设置项（UTF-8、\\r\\n、2000 字符缓存、20ms 间隔、开启回显检测）以及默认 3×4 按键布局。") },
            confirmButton = {
                Button(
                    onClick = {
                        onResetDebugSettings()
                        showResetConfirmDialog = false
                        showSettingsSheet = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WarnRed,
                        contentColor = TextPrimary
                    )
                ) {
                    Text("确认恢复")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text("取消", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun DebugConnectionTopBar(
    bleState: BleManagerState,
    settings: AppSettingsState,
    onBack: () -> Unit,
    onClickCharacteristic: () -> Unit,
    onClickConnectOrDisconnect: () -> Unit,
    onClickSettings: () -> Unit
) {
    val mac = bleState.connectedDeviceMac
    val displayTitle = when (bleState.connectionStatus) {
        BleConnectionStatus.CONNECTED -> {
            val nick = if (!mac.isNullOrBlank()) settings.macToNickname[mac] else null
            "已连接：${nick?.takeIf { it.isNotBlank() } ?: bleState.connectedDeviceName ?: mac}"
        }
        BleConnectionStatus.CONNECTING -> "连接中…"
        BleConnectionStatus.DISCONNECTED -> "未连接"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("debug_connection_bar"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        border = BorderStroke(1.dp, CardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("btn_debug_back_mode_select")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回模式选择",
                    tint = TextPrimary
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val dotColor = when (bleState.connectionStatus) {
                    BleConnectionStatus.CONNECTED -> SuccessGreen
                    BleConnectionStatus.CONNECTING -> WarnAmber
                    BleConnectionStatus.DISCONNECTED -> TextMuted
                }
                Surface(
                    modifier = Modifier.size(8.dp),
                    shape = CircleShape,
                    color = dotColor
                ) {}

                Text(
                    text = displayTitle,
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                // 连接了虚拟小车时必须显示橙色的“模拟”标签
                if (bleState.connectionStatus == BleConnectionStatus.CONNECTED && bleState.isVirtualDevice) {
                    SimulatedBadge()
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactBarActionButton(
                    label = "特征",
                    testTag = "btn_debug_bar_char",
                    onClick = onClickCharacteristic
                )
                CompactBarActionButton(
                    label = if (bleState.connectionStatus == BleConnectionStatus.CONNECTED) "断开" else "连接",
                    testTag = "btn_debug_bar_connect_toggle",
                    isHighlight = bleState.connectionStatus != BleConnectionStatus.CONNECTED,
                    onClick = onClickConnectOrDisconnect
                )
                CompactBarActionButton(
                    label = "设置",
                    testTag = "btn_debug_bar_settings",
                    onClick = onClickSettings
                )
            }
        }
    }
}

@Composable
private fun CompactBarActionButton(
    label: String,
    testTag: String,
    isHighlight: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(34.dp)
            .testTag(testTag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (isHighlight) AccentSilver else CardElevated,
        border = BorderStroke(1.dp, if (isHighlight) AccentSilver else CardBorder)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (isHighlight) AppBackground else TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CompactToolChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(32.dp)
            .testTag(testTag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) AccentSilver else CardElevated,
        border = BorderStroke(1.dp, if (selected) AccentSilver else CardBorder)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) AppBackground else TextPrimary,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

/**
 * 开启“解析小车遥测”后，在接收区上方显示的中文解析卡片
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DebugParsedTelemetryCard(telemetry: CarTelemetry?) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("debug_parsed_telemetry_card"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        border = BorderStroke(1.dp, AccentSilver.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "小车遥测实时解析（最近一行 T,1,...）",
                color = AccentSilver,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            if (telemetry == null) {
                Text("暂未收到 T,1,... 遥测行", color = TextMuted, fontSize = 11.sp)
            } else {
                val (arrow, motionZh) = telemetry.motionArrowAndNameZh
                val distText = telemetry.distanceValidCm?.let {
                    String.format(Locale.US, "%.1f cm (%d mm)", it, telemetry.distanceMm)
                } ?: "无效 (${telemetry.distanceMm})"
                val voltText = telemetry.batteryVolts?.let {
                    String.format(Locale.US, "%.2f V (%d mV)", it, telemetry.batteryMv)
                } ?: "—"

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text("模式：${telemetry.modeNameZh}", color = TextPrimary, fontSize = 11.sp)
                    Text("方向：$arrow $motionZh", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text("占空比：${telemetry.dutyCyclePercent}%", color = AccentSilver, fontSize = 11.sp)
                    Text("距离：$distText", color = TextPrimary, fontSize = 11.sp)
                    Text("测距状态：${telemetry.distanceStatusZh}", color = TextSecondary, fontSize = 11.sp)
                    Text("停车原因：${telemetry.stopReasonZh}", color = if (telemetry.stopReasonCode != 0) WarnRed else TextSecondary, fontSize = 11.sp)
                    Text("电池电压：$voltText", color = TextPrimary, fontSize = 11.sp)
                }
            }
        }
    }
}

/**
 * 自定义按键键盘区（支持 3×4 默认键盘、铺满、编辑模式增删项/增删列、点击配置弹窗）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DebugCustomKeypadArea(
    buttons: List<DebugKeypadButton>,
    columns: Int,
    stretchFill: Boolean,
    isEditMode: Boolean,
    latchedIds: Set<String>,
    onAddButton: () -> Unit,
    onRemoveLastButton: () -> Unit,
    onAddColumn: () -> Unit,
    onRemoveColumn: () -> Unit,
    onClickEditButton: (Int) -> Unit,
    onHoldChanged: (DebugKeypadButton, Boolean) -> Unit,
    onLatchClicked: (DebugKeypadButton) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeCols = columns.coerceIn(1, 6)
    val rows = if (buttons.isEmpty()) emptyList() else buttons.chunked(safeCols)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isEditMode) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CompactToolChip("增加一项", false, "btn_keypad_add_item", onAddButton)
                CompactToolChip("减少一项", false, "btn_keypad_remove_item", onRemoveLastButton)
                CompactToolChip("增加列数", false, "btn_keypad_add_col", onAddColumn)
                CompactToolChip("减少列数", false, "btn_keypad_remove_col", onRemoveColumn)
            }
        }

        if (buttons.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无按键，可在编辑模式下点击“增加一项”", color = TextMuted, fontSize = 12.sp)
            }
        } else if (stretchFill && !isEditMode) {
            // 铺满模式：所有行和列均匀铺满整个可用高度与宽度
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rows.forEachIndexed { rowIdx, rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (colIdx in 0 until safeCols) {
                            val itemIdx = rowIdx * safeCols + colIdx
                            val btn = rowItems.getOrNull(colIdx)
                            if (btn != null) {
                                KeypadButtonCell(
                                    button = btn,
                                    isEditMode = false,
                                    isLatched = latchedIds.contains(btn.id),
                                    onClickEdit = { onClickEditButton(itemIdx) },
                                    onHoldChanged = { pressed -> onHoldChanged(btn, pressed) },
                                    onLatchClicked = { onLatchClicked(btn) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        } else {
            // 常规滚动模式
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rows.forEachIndexed { rowIdx, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (colIdx in 0 until safeCols) {
                            val itemIdx = rowIdx * safeCols + colIdx
                            val btn = rowItems.getOrNull(colIdx)
                            if (btn != null) {
                                KeypadButtonCell(
                                    button = btn,
                                    isEditMode = isEditMode,
                                    isLatched = latchedIds.contains(btn.id),
                                    onClickEdit = { onClickEditButton(itemIdx) },
                                    onHoldChanged = { pressed -> onHoldChanged(btn, pressed) },
                                    onLatchClicked = { onLatchClicked(btn) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadButtonCell(
    button: DebugKeypadButton,
    isEditMode: Boolean,
    isLatched: Boolean,
    onClickEdit: () -> Unit,
    onHoldChanged: (Boolean) -> Unit,
    onLatchClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isHolding by remember { mutableStateOf(false) }
    val activeHighlight = (button.isLatching && isLatched) || (!button.isLatching && isHolding)

    val bgColor = when {
        isEditMode -> CardElevated
        activeHighlight -> AccentSilver
        else -> AppBackground
    }
    val fgColor = when {
        isEditMode -> TextPrimary
        activeHighlight -> AppBackground
        else -> TextPrimary
    }

    Box(
        modifier = modifier
            .testTag("debug_keypad_cell_${button.label}")
            .background(bgColor, RoundedCornerShape(10.dp))
            .border(
                width = 1.dp,
                color = if (isEditMode) WarnAmber else if (activeHighlight) AccentSilver else CardBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .pointerInput(isEditMode, button.id, button.isLatching) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val id = down.id
                    if (isEditMode) {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.find { it.id == id } ?: break
                            if (!ch.pressed) {
                                ch.consume()
                                onClickEdit()
                                break
                            }
                            ch.consume()
                        }
                    } else if (button.isLatching) {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.find { it.id == id } ?: break
                            if (!ch.pressed) {
                                ch.consume()
                                onLatchClicked()
                                break
                            }
                            ch.consume()
                        }
                    } else {
                        isHolding = true
                        onHoldChanged(true)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.find { it.id == id } ?: break
                            if (!ch.pressed) {
                                ch.consume()
                                break
                            }
                            ch.consume()
                        }
                        isHolding = false
                        onHoldChanged(false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = button.label,
                color = fgColor,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (isEditMode) {
                Text(
                    text = "点击编辑",
                    color = WarnAmber,
                    fontSize = 9.sp
                )
            } else if (button.isLatching) {
                Text(
                    text = if (isLatched) "自锁:开" else "自锁",
                    color = fgColor.copy(alpha = 0.75f),
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun KeypadButtonConfigDialog(
    button: DebugKeypadButton,
    canMovePrev: Boolean,
    canMoveNext: Boolean,
    onDismiss: () -> Unit,
    onSave: (DebugKeypadButton) -> Unit,
    onMovePrev: () -> Unit,
    onMoveNext: () -> Unit,
    onDelete: () -> Unit
) {
    var label by remember(button) { mutableStateOf(button.label) }
    var isLatching by remember(button) { mutableStateOf(button.isLatching) }
    var pressPayload by remember(button) { mutableStateOf(button.pressPayload) }
    var pressIsHex by remember(button) { mutableStateOf(button.pressIsHex) }
    var releasePayload by remember(button) { mutableStateOf(button.releasePayload) }
    var releaseIsHex by remember(button) { mutableStateOf(button.releaseIsHex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardBackground,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = { Text("配置按键：${button.label}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("按键名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isLatching = !isLatching },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("自锁模式", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = "不自锁：按下发“按下发送”、松开发“松开发送”；自锁：点一次发“按下发送”，再点一次发“松开发送”",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(checked = isLatching, onCheckedChange = { isLatching = it })
                }

                HorizontalDivider(color = CardBorder)

                // 按下发送
                Text("按下发送（留空表示不发送）", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = pressPayload,
                    onValueChange = { pressPayload = it },
                    label = { Text("按下发送内容") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = !pressIsHex, onClick = { pressIsHex = false })
                    Text("文本", color = TextPrimary, fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(16.dp))
                    RadioButton(selected = pressIsHex, onClick = { pressIsHex = true })
                    Text("HEX", color = TextPrimary, fontSize = 12.sp)
                }

                HorizontalDivider(color = CardBorder)

                // 松开发送
                Text("松开发送（留空表示不发送）", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = releasePayload,
                    onValueChange = { releasePayload = it },
                    label = { Text("松开发送内容") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = !releaseIsHex, onClick = { releaseIsHex = false })
                    Text("文本", color = TextPrimary, fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(16.dp))
                    RadioButton(selected = releaseIsHex, onClick = { releaseIsHex = true })
                    Text("HEX", color = TextPrimary, fontSize = 12.sp)
                }

                HorizontalDivider(color = CardBorder)

                // 位置前移 / 后移 / 删除此项
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onMovePrev,
                        enabled = canMovePrev,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("位置前移", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onMoveNext,
                        enabled = canMoveNext,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("位置后移", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, WarnRed),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("删除此项", color = WarnRed, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        button.copy(
                            label = label.ifBlank { "按钮" },
                            isLatching = isLatching,
                            pressPayload = pressPayload,
                            pressIsHex = pressIsHex,
                            releasePayload = releasePayload,
                            releaseIsHex = releaseIsHex
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentSilver,
                    contentColor = AppBackground
                )
            ) {
                Text("保存", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = TextSecondary)
            }
        }
    )
}

private fun escapeNewlineLabel(nl: String): String {
    return when (nl) {
        "\r\n" -> "\\r\\n"
        "\n" -> "\\n"
        "\r" -> "\\r"
        else -> nl
    }
}

/**
 * 渲染接收区文本或 HEX：
 * - 同一份底层 `segments` 缓存，切换 HEX 或文本编码时重新渲染，不丢数据。
 * - 来自模拟器的数据前必须加 `[模拟]`；连接真实设备的数据绝不出现 `[模拟]`。
 */
private fun renderRxDisplayString(
    segments: List<DebugSerialChunk>,
    isHexMode: Boolean,
    charsetName: String,
    charLimit: Int
): String {
    if (segments.isEmpty()) return ""
    val sb = StringBuilder()

    for (seg in segments) {
        if (seg.bytes.isEmpty()) continue
        if (isHexMode) {
            val hex = ProtocolPayloadEncoder.toHexString(seg.bytes)
            if (seg.isSimulated) {
                sb.append("[模拟] ").append(hex).append('\n')
            } else {
                sb.append(hex).append(' ')
            }
        } else {
            val decoded = DebugHexCodec.decodeBytesWithCharset(seg.bytes, charsetName)
                .replace("\r\n", "\n")
                .replace('\r', '\n')
            if (seg.isSimulated) {
                val lines = decoded.split('\n')
                for (i in lines.indices) {
                    val line = lines[i]
                    if (i == lines.lastIndex && line.isEmpty()) continue
                    sb.append("[模拟] ").append(line).append('\n')
                }
            } else {
                sb.append(decoded)
            }
        }
    }

    val full = sb.toString()
    return if (charLimit > 0 && full.length > charLimit) {
        full.substring(full.length - charLimit)
    } else {
        full
    }
}
