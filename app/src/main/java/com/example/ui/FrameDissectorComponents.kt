package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.protocol.FrameDissectionResult
import com.example.ui.components.AppDivider
import com.example.ui.components.AppTextActionButton
import com.example.ui.theme.Theme

/**
 * 数据分解（帧解剖器）复用表格组件与弹窗（无边框 16dp 圆角卡片 + 1dp ln 分隔线）
 */
@Composable
fun FrameDissectorTableCard(
    result: FrameDissectionResult,
    modifier: Modifier = Modifier,
    directionLabel: String? = null,
    compact: Boolean = false
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("frame_dissector_card"),
        shape = RoundedCornerShape(16.dp),
        color = Theme.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = if (compact) 10.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val headerTitle = if (!directionLabel.isNullOrBlank()) {
                "$directionLabel · ${result.titleZh}"
            } else {
                result.titleZh
            }
            Text(
                text = headerTitle,
                color = Theme.ac,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            if (result.rows.isEmpty()) {
                Text(
                    text = "暂无数据可分解",
                    color = Theme.sub,
                    fontSize = 13.sp
                )
            } else {
                // 表头：序号 | 十六进制 | 十进制 | 字符 | 含义
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Theme.bg)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("序号", color = Theme.sub, fontSize = 12.sp, modifier = Modifier.weight(0.55f))
                    Text("十六进制", color = Theme.sub, fontSize = 12.sp, modifier = Modifier.weight(0.85f))
                    Text("十进制", color = Theme.sub, fontSize = 12.sp, modifier = Modifier.weight(0.75f))
                    Text("字符", color = Theme.sub, fontSize = 12.sp, modifier = Modifier.weight(0.65f))
                    Text("含义", color = Theme.sub, fontSize = 12.sp, modifier = Modifier.weight(2.2f))
                }

                result.rows.forEachIndexed { index, row ->
                    if (index > 0) {
                        AppDivider()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "#${row.indexOneBased}",
                            color = Theme.sub,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(0.55f)
                        )
                        Text(
                            text = row.hex,
                            color = Theme.ac,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(0.85f)
                        )
                        Text(
                            text = row.unsignedDec.toString(),
                            color = Theme.tx,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(0.75f)
                        )
                        Text(
                            text = row.charRepr,
                            color = Theme.sub,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(0.65f)
                        )
                        Text(
                            text = row.meaningZh,
                            color = if (row.meaningZh.isNotBlank()) Theme.tx else Theme.sub,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(2.2f)
                        )
                    }
                }

                if (!result.summaryExplanationZh.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Theme.acs)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "解读：${result.summaryExplanationZh}",
                            color = Theme.ac,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Start
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FrameDissectorDialog(
    title: String,
    primaryResult: FrameDissectionResult,
    secondaryResult: FrameDissectionResult? = null,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Theme.card,
        titleContentColor = Theme.tx,
        textContentColor = Theme.tx,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(text = title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Theme.tx)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FrameDissectorTableCard(result = primaryResult)
                if (secondaryResult != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    FrameDissectorTableCard(result = secondaryResult)
                }
            }
        },
        confirmButton = {
            AppTextActionButton(
                text = "关闭",
                onClick = onDismiss
            )
        }
    )
}
