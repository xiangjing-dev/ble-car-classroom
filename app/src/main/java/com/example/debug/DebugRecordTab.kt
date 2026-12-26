package com.example.debug

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ble.BlePacketLog
import com.example.protocol.FrameDissector
import com.example.protocol.SelectedProtocol
import com.example.ui.FrameDissectorDialog
import com.example.ui.components.AppDivider
import com.example.ui.components.AppSectionCard
import com.example.ui.theme.SimulatedBadgeOrange
import com.example.ui.theme.Theme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 调试模式 -> 记录页
 * - 使用 10 令牌主题（TX 用 ac 主色，RX 用 ok 色，无硬编码颜色）
 * - 无边框 16dp 圆角卡片 + 1dp ln 分隔线
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugRecordTab(
    packetLogs: List<BlePacketLog>,
    macToNickname: Map<String, String>,
    isLoggingPaused: Boolean,
    filterMode: RecordFilterMode,
    activeProtocol: SelectedProtocol,
    onChangeFilterMode: (RecordFilterMode) -> Unit,
    onTogglePause: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedRecordForDissect by remember { mutableStateOf<BlePacketLog?>(null) }

    val filteredLogs = remember(packetLogs, filterMode) {
        when (filterMode) {
            RecordFilterMode.ALL -> packetLogs
            RecordFilterMode.TX_ONLY -> packetLogs.filter { it.isTx }
            RecordFilterMode.RX_ONLY -> packetLogs.filter { !it.isTx }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("debug_record_tab_root"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 顶部工具栏卡片
        AppSectionCard {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "通信记录（${filteredLogs.size} 条）",
                        color = Theme.tx,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "点击记录查看分解",
                        color = Theme.sub,
                        fontSize = 12.sp
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 筛选：全部 / 只看 TX / 只看 RX
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RecordFilterMode.entries.forEach { mode ->
                            RecordFilterChip(
                                label = mode.labelZh,
                                selected = filterMode == mode,
                                testTag = "record_filter_${mode.name.lowercase()}",
                                onClick = { onChangeFilterMode(mode) }
                            )
                        }
                    }

                    // 暂停 / 清空 / 导出
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RecordFilterChip(
                            label = if (isLoggingPaused) "继续" else "暂停",
                            selected = isLoggingPaused,
                            testTag = "btn_record_pause",
                            onClick = { onTogglePause(!isLoggingPaused) }
                        )
                        RecordFilterChip(
                            label = "清空",
                            selected = false,
                            testTag = "btn_record_clear",
                            onClick = onClearLogs
                        )
                        RecordFilterChip(
                            label = "导出",
                            selected = false,
                            testTag = "btn_record_export",
                            onClick = {
                                if (filteredLogs.isEmpty()) {
                                    onShowMessage("当前没有可导出的通信记录")
                                } else {
                                    val exportText = formatLogsForExport(filteredLogs, macToNickname)
                                    runCatching {
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "蓝牙小车课堂 - 通信记录导出")
                                            putExtra(Intent.EXTRA_TEXT, exportText)
                                        }
                                        val chooser = Intent.createChooser(sendIntent, "导出通信记录")
                                        context.startActivity(chooser)
                                    }.onFailure {
                                        onShowMessage("无法打开系统分享面板")
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // 记录列表
        if (filteredLogs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂无通信记录",
                    color = Theme.sub,
                    fontSize = 13.sp
                )
            }
        } else {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = Theme.card
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("record_timeline_list"),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    itemsIndexed(filteredLogs, key = { _, it -> it.id }) { index, item ->
                        if (index > 0) {
                            AppDivider(modifier = Modifier.padding(horizontal = 14.dp))
                        }
                        val nick = item.deviceMac?.let { macToNickname[it] }?.takeIf { it.isNotBlank() }
                        val displayDev = nick ?: item.deviceName ?: item.deviceMac
                        RecordRowItem(
                            item = item,
                            displayDeviceLabel = displayDev,
                            onClick = { selectedRecordForDissect = item }
                        )
                    }
                }
            }
        }
    }

    // 点击记录弹出的数据分解弹窗
    val targetLog = selectedRecordForDissect
    if (targetLog != null) {
        val dirTitle = if (targetLog.isTx) "发送记录 (TX)" else "接收记录 (RX)"
        val dissection = FrameDissector.dissect(
            bytes = targetLog.bytes,
            activeProtocol = activeProtocol,
            directionLabel = "$dirTitle · ${formatMillisTime(targetLog.timestampMs)}"
        )
        FrameDissectorDialog(
            title = "记录数据分解",
            primaryResult = dissection,
            onDismiss = { selectedRecordForDissect = null }
        )
    }
}

@Composable
private fun RecordRowItem(
    item: BlePacketLog,
    displayDeviceLabel: String?,
    onClick: () -> Unit
) {
    val dirLabel = if (item.isTx) "TX" else "RX"
    val dirColor = if (item.isTx) Theme.ac else Theme.ok

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("record_item_${item.id}")
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = dirColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = dirLabel,
                        color = dirColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                if (item.isSimulated) {
                    Text(
                        text = "[模拟]",
                        color = SimulatedBadgeOrange,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                if (!displayDeviceLabel.isNullOrBlank()) {
                    Text(
                        text = displayDeviceLabel,
                        color = Theme.tx,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = formatMillisTime(item.timestampMs),
                    color = Theme.sub,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Text(
                text = "${item.bytes.size} 字节",
                color = Theme.sub,
                fontSize = 12.sp
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Theme.bg, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "HEX: ${item.hex}",
                color = Theme.ac,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1.2f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "文本: ${item.text}",
                color = Theme.tx,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(0.8f)
            )
        }
    }
}

@Composable
private fun RecordFilterChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(34.dp)
            .testTag(testTag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) Theme.ac else Theme.bg
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) Theme.onAc else Theme.sub,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

private fun formatMillisTime(timestampMs: Long): String {
    return try {
        val sdf = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        sdf.format(Date(timestampMs))
    } catch (_: Exception) {
        timestampMs.toString()
    }
}

private fun formatLogsForExport(
    logs: List<BlePacketLog>,
    macToNickname: Map<String, String>
): String {
    val sb = StringBuilder()
    sb.appendLine("=== 蓝牙小车课堂 通信记录导出 ===")
    for (item in logs.asReversed()) {
        val time = formatMillisTime(item.timestampMs)
        val dir = if (item.isTx) "TX" else "RX"
        val simPrefix = if (item.isSimulated) "[模拟] " else ""
        val nick = item.deviceMac?.let { macToNickname[it] }?.takeIf { it.isNotBlank() }
        val devPrefix = (nick ?: item.deviceName ?: item.deviceMac)?.let { "[$it] " } ?: ""
        sb.appendLine("$time  $dir  $simPrefix${devPrefix}HEX=[${item.hex}]  TEXT=\"${item.text}\"")
    }
    return sb.toString()
}
