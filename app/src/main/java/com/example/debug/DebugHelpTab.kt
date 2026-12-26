package com.example.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentSilver
import com.example.ui.theme.CardBackground
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardElevated
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarnAmber

/**
 * 第 2.4 节：调试模式 -> 帮助页
 * 分三小节：
 * 1. 怎么看数据：文本和 HEX 的区别；换行符的作用。
 * 2. 常见问题排查清单（学生最容易遇到）
 * 3. 标准小车的帧格式速查：DD 77 X Y A B C D 的字段表
 */
@Composable
fun DebugHelpTab() {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("debug_help_tab_root"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp)
    ) {
        item {
            Text(
                text = "串口调试与排错指南",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "遇到小车没反应或乱码时，先对照下面三节快速定位问题",
                color = TextSecondary,
                fontSize = 13.sp
            )
        }

        // 1. 怎么看数据
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = CardBackground),
                border = BorderStroke(1.dp, CardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "1. 怎么看数据（文本与 HEX、换行符）",
                        style = MaterialTheme.typography.titleMedium,
                        color = AccentSilver,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "• 文本模式 vs HEX（十六进制）模式：\n" +
                            "单片机蓝牙串口传输的底层全部都是字节（0x00–0xFF）。\n" +
                            "当发送字母 'F' 时，文本模式显示字符 F，而 HEX 模式显示它的 ASCII 编码 46；" +
                            "当发送像「黑马赛车杯·手柄帧」这样的二进制协议（如 DD 77 00 64 ...）时，字节本身不是可打印字符，必须开启 HEX 才能看清每一个字节。",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    HorizontalDivider(color = CardBorder)
                    Text(
                        text = "• 换行符（\\r\\n 或 \\n）的作用：\n" +
                            "很多同学在 STC8 单片机里用串口中断接收一行字符串，代码往往在收到 '\\n'（0x0A）或 \"\\r\\n\"（0x0D 0x0A）时才认为“一条指令结束”并开始解析。\n" +
                            "在调试模式「文本发送」下，App 会自动在末尾追加设置里的换行符（默认 \\r\\n）；而在「HEX 发送」下不会自动追加任何字节，发什么就是什么。",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        }

        // 2. 常见问题排查清单
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = CardBackground),
                border = BorderStroke(1.dp, CardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "2. 常见问题排查清单（学生最容易遇到）",
                        style = MaterialTheme.typography.titleMedium,
                        color = WarnAmber,
                        fontWeight = FontWeight.Bold
                    )

                    TroubleshootingItem(
                        symptom = "① 连上了但车完全没反应",
                        solution = "检查蓝牙模块和单片机串口的波特率是否一致（例如蓝牙模块默认 9600 或 115200，单片机定时器配置的波特率必须相同）。"
                    )
                    TroubleshootingItem(
                        symptom = "② 指令发出去了车不动",
                        solution = "检查单片机代码是不是在等换行符（\\n 或 \\r\\n），确认 App 右上角「设置」里的“换行格式”配置是否正确。"
                    )
                    TroubleshootingItem(
                        symptom = "③ 字母发错了",
                        solution = "大小写不同是完全不同的指令（ASCII 码相差 32），'F'（0x46）和 'f'（0x66）不一样，请核对单片机 switch/if 判断。"
                    )
                    TroubleshootingItem(
                        symptom = "④ 车一直转不停",
                        solution = "代码里没有处理“停止”分支，或松手时没有发送停止指令。切记先将小车架空（轮子离地）测试停止指令！"
                    )
                    TroubleshootingItem(
                        symptom = "⑤ 数据没到达电脑串口",
                        solution = "小车标准固件默认不向电脑 USB 串口转发蓝牙数据，需要切换到桥接模式（请询问任课老师）。"
                    )
                }
            }
        }

        // 3. 标准小车的帧格式速查
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = CardBackground),
                border = BorderStroke(1.dp, CardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "3. 标准小车的帧格式速查（DD 77 X Y A B C D）",
                        style = MaterialTheme.typography.titleMedium,
                        color = SuccessGreen,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "固定 8 字节二进制控制帧，手动模式建议每 50ms（20Hz）发一帧。对应固件的手动控制失联保护阈值为 500ms；不适用于 LINE 巡线和 AUTO 自主模式，不保证断连后停车：",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )

                    val rows = listOf(
                        Triple("字节 1–2", "DD 77", "固定帧头"),
                        Triple("字节 3 (X)", "-100..+100", "左右方向（有符号字节，右为正，如 9C = -100）"),
                        Triple("字节 4 (Y)", "-100..+100", "前后方向（有符号字节，前为正，如 64 = +100）"),
                        Triple("字节 5 (A)", "00 或 01", "按住逆时针原地旋转（01 按下，00 松开）"),
                        Triple("字节 6 (B)", "00 或 01", "按住顺时针原地旋转（A、B 同时为 01 时停止）"),
                        Triple("字节 7 (C)", "00 或 01", "喇叭（01 鸣响，00 静音）"),
                        Triple("字节 8 (D)", "00 或 01", "车灯切换（由 00 变为 01 的边沿切换一次开关）")
                    )

                    rows.forEach { (col1, col2, col3) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CardElevated, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = col1,
                                color = AccentSilver,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(0.85f)
                            )
                            Text(
                                text = col2,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(0.95f)
                            )
                            Text(
                                text = col3,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1.8f)
                            )
                        }
                    }

                    Text(
                        text = "示例：\n" +
                            "• 空档帧（静止/解锁）：DD 77 00 00 00 00 00 00\n" +
                            "• 全力前进：DD 77 00 64 00 00 00 00\n" +
                            "• 原地鸣笛：DD 77 00 00 00 00 01 00",
                        color = AccentSilver,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun TroubleshootingItem(
    symptom: String,
    solution: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardElevated, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = symptom,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
        Text(
            text = solution,
            color = TextSecondary,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
    }
}
