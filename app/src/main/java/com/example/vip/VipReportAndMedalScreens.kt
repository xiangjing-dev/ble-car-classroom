package com.example.vip

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.AppSettingsState
import com.example.ui.components.AppDivider
import com.example.ui.components.AppPrimaryButton
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppSectionHeader
import com.example.ui.components.AppSmallBadge
import com.example.ui.components.AppTextActionButton
import com.example.ui.theme.AppThemeColors
import com.example.ui.theme.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

/**
 * 第 5 节：驾驶报告列表与详情页（顶部「累计」统计卡，绝不显示里程；下方为单次报告列表，点击查看详情卡并支持保存图片与分享）
 */
@Composable
fun VipDrivingReportScreen(
    settings: AppSettingsState,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    var selectedReport by remember { mutableStateOf<DrivingReportRecord?>(null) }

    BackHandler {
        if (selectedReport != null) {
            selectedReport = null
        } else {
            onBack()
        }
    }

    if (selectedReport != null) {
        DrivingReportDetailScreen(
            report = selectedReport!!,
            onBack = { selectedReport = null },
            onShowMessage = onShowMessage
        )
        return
    }

    val stats = settings.vipStats
    val reports = settings.vipDrivingReports

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("vip_driving_report_screen"),
        color = Theme.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("btn_driving_report_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Text(
                    text = "驾驶报告",
                    color = Theme.tx,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                // 1. 顶部一张「累计」卡（严格不显示里程）
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppSectionHeader(title = "累计")
                        AppSectionCard(
                            modifier = Modifier.testTag("driving_report_cumulative_card")
                        ) {
                            CumulativeStatRow("累计驾驶时长", VipTitleEvaluator.formatDurationZh(stats.totalDrivingSeconds))
                            AppDivider()
                            CumulativeStatRow("最长连续驾驶", VipTitleEvaluator.formatDurationZh(stats.longestContinuousSeconds))
                            AppDivider()
                            CumulativeStatRow("连接次数", "${stats.connectionCount} 次")
                            AppDivider()
                            CumulativeStatRow("喇叭次数", "${stats.hornCount} 次")
                            AppDivider()
                            CumulativeStatRow("方向切换次数", "${stats.directionSwitchCount} 次")
                        }
                    }
                }

                // 2. 每次报告列表（满 20 秒非空档驾驶自动生成，最多保存最近 30 条）
                item {
                    AppSectionHeader(title = "历史驾驶报告（最近 ${reports.size} 条）")
                }

                if (reports.isEmpty()) {
                    item {
                        AppSectionCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "暂无单次驾驶报告",
                                    color = Theme.tx,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "单次驾驶累计发送非空档指令满 20 秒后，离开摇杆页或断开连接时自动生成报告。",
                                    color = Theme.sub,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    item {
                        AppSectionCard {
                            reports.forEachIndexed { index, record ->
                                if (index > 0) AppDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 60.dp)
                                        .testTag("driving_report_item_${record.id}")
                                        .clickable { selectedReport = record }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = record.formattedDate(),
                                            color = Theme.tx,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${record.protocolName} · 方向切换 ${record.directionSwitchCount} 次",
                                            color = Theme.sub,
                                            fontSize = 12.sp
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = VipTitleEvaluator.formatDurationZh(record.totalDurationSec.toLong()),
                                            color = Theme.ac,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Text(
                                            text = "›",
                                            color = Theme.sub,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CumulativeStatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = Theme.tx, fontSize = 15.sp)
        Text(
            text = value,
            color = Theme.sub,
            fontSize = 15.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

/**
 * 驾驶报告详情卡页面（含 4 个大字数字 + 方向分布图 + 本次解锁勋章 + 保存为图片 & 分享）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrivingReportDetailScreen(
    report: DrivingReportRecord,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themeColors = Theme.colors

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("driving_report_detail_screen"),
        color = Theme.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("btn_report_detail_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Text(
                    text = "报告详情",
                    color = Theme.tx,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item {
                    AppSectionCard(
                        modifier = Modifier.testTag("driving_report_detail_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            // 标题「驾驶报告」+ 日期
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "驾驶报告",
                                    color = Theme.tx,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${report.formattedDate()} · ${report.protocolName}",
                                    color = Theme.sub,
                                    fontSize = 13.sp
                                )
                            }

                            AppDivider()

                            // 4 个大字数字：总时长、方向切换次数、最长不停车、喇叭次数
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                ReportBigStatItem(
                                    label = "总时长",
                                    value = "${report.totalDurationSec}s",
                                    modifier = Modifier.weight(1f)
                                )
                                ReportBigStatItem(
                                    label = "方向切换次数",
                                    value = "${report.directionSwitchCount}",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                ReportBigStatItem(
                                    label = "最长不停车",
                                    value = "${report.longestContinuousDriveSec}s",
                                    modifier = Modifier.weight(1f)
                                )
                                ReportBigStatItem(
                                    label = "喇叭次数",
                                    value = "${report.hornCount}",
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            AppDivider()

                            // 方向分布图（圆心向外 8 条短柱，旋转用中心圆环表示）
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "方向分布图",
                                    color = Theme.tx,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                DirectionDistributionChart(
                                    dirDurationsSec = report.dirDurationsSec,
                                    modifier = Modifier
                                        .size(190.dp)
                                        .testTag("direction_distribution_chart")
                                )
                                Text(
                                    text = "8 向辐射柱表示各方向时长占比 · 中心圆环表示原地旋转占比",
                                    color = Theme.sub,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }

                            // 本次解锁的勋章（如有）
                            if (report.unlockedMedalIds.isNotEmpty()) {
                                AppDivider()
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "本次解锁勋章",
                                        color = Theme.tx,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        report.unlockedMedalIds.forEach { medalId ->
                                            AppSmallBadge(text = VipMedalEvaluator.titleById(medalId))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 底部两个按钮：保存为图片、分享
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppTextActionButton(
                    text = "分享",
                    onClick = {
                        scope.launch {
                            shareDrivingReport(context, report, themeColors, onShowMessage)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_share_driving_report")
                )
                AppPrimaryButton(
                    text = "保存为图片",
                    onClick = {
                        scope.launch {
                            val uri = saveDrivingReportToGallery(context, report, themeColors)
                            if (uri != null) {
                                onShowMessage("已保存驾驶报告图片到相册")
                            } else {
                                onShowMessage("保存图片失败，请重试")
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("btn_save_driving_report_image")
                )
            }
        }
    }
}

@Composable
private fun ReportBigStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = value,
            color = Theme.ac,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = label,
            color = Theme.sub,
            fontSize = 12.sp
        )
    }
}

/**
 * 方向分布图：圆心向外 8 条短柱，长度按 8 个方向的使用时长比例；旋转用中心圆环表示
 */
@Composable
fun DirectionDistributionChart(
    dirDurationsSec: Map<String, Float>,
    modifier: Modifier = Modifier
) {
    val lnColor = Theme.ln
    val acColor = Theme.ac
    val acsColor = Theme.acs
    val okColor = Theme.ok
    val subColor = Theme.sub

    val directionalKeys = remember {
        ReportDirectionKey.entries.filter { it.angleDeg != null }
    }
    val maxDirSec = remember(dirDurationsSec) {
        directionalKeys.maxOfOrNull { dirDurationsSec[it.key] ?: 0f }?.coerceAtLeast(0.5f) ?: 1f
    }
    val totalActiveSec = remember(dirDurationsSec) {
        dirDurationsSec.values.sum().coerceAtLeast(0.5f)
    }
    val rotateRatio = remember(dirDurationsSec, totalActiveSec) {
        ((dirDurationsSec[ReportDirectionKey.ROTATE.key] ?: 0f) / totalActiveSec).coerceIn(0f, 1f)
    }

    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val maxR = size.minDimension * 0.44f
        val innerR = maxR * 0.28f

        // 外参考圆与内参考圆
        drawCircle(color = lnColor, radius = maxR, center = c, style = Stroke(width = 1.dp.toPx()))
        drawCircle(color = lnColor, radius = (maxR + innerR) / 2f, center = c, style = Stroke(width = 1.dp.toPx()))
        drawCircle(color = acsColor, radius = innerR, center = c)

        // 8 个方向的辐射柱
        directionalKeys.forEach { dirKey ->
            val deg = dirKey.angleDeg ?: return@forEach
            val rad = Math.toRadians(deg.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()

            val sec = dirDurationsSec[dirKey.key] ?: 0f
            val ratio = (sec / maxDirSec).coerceIn(0.08f, 1f)
            val barEndR = innerR + (maxR - innerR) * ratio

            // 底衬线
            drawLine(
                color = lnColor,
                start = Offset(c.x + cosA * innerR, c.y + sinA * innerR),
                end = Offset(c.x + cosA * maxR, c.y + sinA * maxR),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            // 实际时长比例柱
            drawLine(
                color = if (sec > 0.05f) acColor else subColor.copy(alpha = 0.35f),
                start = Offset(c.x + cosA * innerR, c.y + sinA * innerR),
                end = Offset(c.x + cosA * barEndR, c.y + sinA * barEndR),
                strokeWidth = 8.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // 中心旋转圆环
        drawArc(
            color = okColor,
            startAngle = -90f,
            sweepAngle = (rotateRatio * 360f).coerceAtLeast(if (rotateRatio > 0f) 18f else 0f),
            useCenter = false,
            topLeft = Offset(c.x - innerR * 0.72f, c.y - innerR * 0.72f),
            size = androidx.compose.ui.geometry.Size(innerR * 1.44f, innerR * 1.44f),
            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

/**
 * 将驾驶报告详情卡绘制为 Bitmap 并保存到相册
 */
private suspend fun saveDrivingReportToGallery(
    context: Context,
    report: DrivingReportRecord,
    palette: AppThemeColors
): Uri? = withContext(Dispatchers.IO) {
    runCatching {
        val bitmap = renderReportCardBitmap(report, palette)
        val fileName = "ble_car_report_${report.startTimeMs}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/BleCarClassroom")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        uri
    }.getOrNull()
}

private suspend fun shareDrivingReport(
    context: Context,
    report: DrivingReportRecord,
    palette: AppThemeColors,
    onShowMessage: (String) -> Unit
) {
    val uri = saveDrivingReportToGallery(context, report, palette)
    val summaryText = buildString {
        append("【蓝牙小车课堂 · 驾驶报告】\n")
        append("时间：${report.formattedDate()}\n")
        append("总时长：${report.totalDurationSec}s · 最长不停车：${report.longestContinuousDriveSec}s\n")
        append("方向切换：${report.directionSwitchCount} 次 · 喇叭：${report.hornCount} 次")
    }
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            if (uri != null) {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, summaryText)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, summaryText)
            }
        }
        val chooser = Intent.createChooser(intent, "分享驾驶报告").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }.onFailure {
        onShowMessage("无法调起系统分享")
    }
}

/**
 * 纯代码将驾驶报告卡片绘制为高清 Bitmap
 */
fun renderReportCardBitmap(
    report: DrivingReportRecord,
    palette: AppThemeColors
): Bitmap {
    val width = 800
    val height = 1020
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)

    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.bg.toArgb() }
    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.card.toArgb() }
    val txPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.tx.toArgb()
        textSize = 42f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.sub.toArgb()
        textSize = 24f
    }
    val acBigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.ac.toArgb()
        textSize = 48f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.ln.toArgb()
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }

    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
    val cardRect = RectF(36f, 36f, width - 36f, height - 36f)
    canvas.drawRoundRect(cardRect, 32f, 32f, cardPaint)

    // 标题与日期
    canvas.drawText("驾驶报告", 80f, 118f, txPaint)
    canvas.drawText("${report.formattedDate()} · ${report.protocolName}", 80f, 162f, subPaint)
    canvas.drawLine(80f, 195f, width - 80f, 195f, linePaint)

    // 4 个大数字
    val labelPaint = Paint(subPaint).apply { textAlign = Paint.Align.CENTER }
    canvas.drawText("${report.totalDurationSec}s", 240f, 275f, acBigPaint)
    canvas.drawText("总时长", 240f, 315f, labelPaint)

    canvas.drawText("${report.directionSwitchCount}", 560f, 275f, acBigPaint)
    canvas.drawText("方向切换次数", 560f, 315f, labelPaint)

    canvas.drawText("${report.longestContinuousDriveSec}s", 240f, 405f, acBigPaint)
    canvas.drawText("最长不停车", 240f, 445f, labelPaint)

    canvas.drawText("${report.hornCount}", 560f, 405f, acBigPaint)
    canvas.drawText("喇叭次数", 560f, 445f, labelPaint)

    canvas.drawLine(80f, 485f, width - 80f, 485f, linePaint)

    // 方向分布图圆心 (400, 710)
    val cx = 400f
    val cy = 710f
    val maxR = 165f
    val innerR = 46f
    canvas.drawCircle(cx, cy, maxR, linePaint)
    canvas.drawCircle(cx, cy, (maxR + innerR) / 2f, linePaint)

    val directionalKeys = ReportDirectionKey.entries.filter { it.angleDeg != null }
    val maxDirSec = directionalKeys.maxOfOrNull { report.dirDurationsSec[it.key] ?: 0f }?.coerceAtLeast(0.5f) ?: 1f
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.ac.toArgb()
        strokeWidth = 16f
        strokeCap = Paint.Cap.ROUND
    }
    directionalKeys.forEach { dirKey ->
        val deg = dirKey.angleDeg ?: return@forEach
        val rad = Math.toRadians(deg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val sec = report.dirDurationsSec[dirKey.key] ?: 0f
        val ratio = (sec / maxDirSec).coerceIn(0.10f, 1f)
        val endR = innerR + (maxR - innerR) * ratio
        canvas.drawLine(
            cx + cosA * innerR,
            cy + sinA * innerR,
            cx + cosA * endR,
            cy + sinA * endR,
            barPaint
        )
    }

    canvas.drawText("蓝牙小车课堂 · 方向分布图", 245f, 935f, subPaint)
    return bmp
}

/**
 * 第 6 节：勋章墙（14 枚，两列网格，矢量图形 + 勋章名 + 13sp 条件说明；未获得灰色+进度条，已获得彩色+日期；点击弹详情小卡）
 */
@Composable
fun VipMedalWallScreen(
    settings: AppSettingsState,
    onBack: () -> Unit,
    onJumpToLabMode: () -> Unit
) {
    BackHandler(onBack = onBack)

    val medals = remember(
        settings.vipStats,
        settings.completedLabIds,
        settings.vipMedalUnlockDates
    ) {
        VipMedalEvaluator.evaluateAll(
            stats = settings.vipStats,
            completedLabCount = settings.completedLabIds.size,
            unlockDates = settings.vipMedalUnlockDates
        )
    }
    val unlockedCount = remember(medals) { medals.count { it.unlocked } }
    var selectedMedal by remember { mutableStateOf<VipMedalStatus?>(null) }

    val medalRows = remember(medals) { medals.chunked(2) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("vip_medal_wall_screen"),
        color = Theme.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("btn_medal_wall_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = Theme.tx
                        )
                    }
                    Text(
                        text = "勋章墙",
                        color = Theme.tx,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "已获得 $unlockedCount / ${VipMedalEvaluator.TOTAL_MEDAL_COUNT}",
                    color = Theme.sub,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(medalRows) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { medal ->
                            MedalGridCard(
                                medal = medal,
                                onClick = { selectedMedal = medal },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    // 点击任一勋章弹出详情小卡
    selectedMedal?.let { medal ->
        Dialog(onDismissRequest = { selectedMedal = null }) {
            AppSectionCard(
                modifier = Modifier.testTag("medal_detail_dialog_${medal.id}")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val acColor = Theme.ac
                    val acsColor = Theme.acs
                    val okColor = Theme.ok
                    val subColor = Theme.sub
                    val cardColor = Theme.card

                    Canvas(modifier = Modifier.size(72.dp)) {
                        drawMedalVectorIcon(
                            medalId = medal.id,
                            unlocked = medal.unlocked,
                            acColor = acColor,
                            acsColor = acsColor,
                            okColor = okColor,
                            subColor = subColor,
                            cardColor = cardColor
                        )
                    }

                    Text(
                        text = medal.titleZh,
                        color = Theme.tx,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = medal.conditionZh,
                        color = Theme.sub,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )

                    if (medal.unlocked) {
                        Text(
                            text = "已获得 · ${medal.unlockedDate ?: VipMedalEvaluator.todayDateString()}",
                            color = Theme.ok,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LinearProgressIndicator(
                                progress = { medal.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                                color = Theme.ac,
                                trackColor = Theme.ln
                            )
                            Text(
                                text = "当前进度：${medal.progressText}",
                                color = Theme.sub,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (medal.id.startsWith("lab_") && !medal.unlocked) {
                            AppTextActionButton(
                                text = "去做实验",
                                onClick = {
                                    selectedMedal = null
                                    onJumpToLabMode()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        AppPrimaryButton(
                            text = "关闭",
                            onClick = { selectedMedal = null },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MedalGridCard(
    medal: VipMedalStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val acColor = Theme.ac
    val acsColor = Theme.acs
    val okColor = Theme.ok
    val subColor = Theme.sub
    val cardColor = Theme.card

    AppSectionCard(
        modifier = modifier
            .testTag("medal_card_${medal.id}")
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Canvas(modifier = Modifier.size(52.dp)) {
                drawMedalVectorIcon(
                    medalId = medal.id,
                    unlocked = medal.unlocked,
                    acColor = acColor,
                    acsColor = acsColor,
                    okColor = okColor,
                    subColor = subColor,
                    cardColor = cardColor
                )
            }

            Text(
                text = medal.titleZh,
                color = if (medal.unlocked) Theme.tx else Theme.sub.copy(alpha = 0.65f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Text(
                text = medal.conditionZh,
                color = Theme.sub,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                minLines = 2
            )

            if (medal.unlocked) {
                Text(
                    text = medal.unlockedDate ?: VipMedalEvaluator.todayDateString(),
                    color = Theme.ok,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { medal.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape),
                        color = Theme.ac,
                        trackColor = Theme.ln
                    )
                    Text(
                        text = medal.progressText,
                        color = Theme.sub.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

/**
 * 顶部紧凑新勋章解锁提示条（勋章图形 + 勋章名，2 秒自动收起，不遮挡急停按钮、不打断摇杆手势）
 */
@Composable
fun MedalUnlockTopToast(
    medal: VipMedalStatus?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = medal != null,
        enter = slideInVertically(initialOffsetY = { -it }) +
            fadeIn() +
            scaleIn(
                initialScale = 0.92f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
            ),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier
    ) {
        val current = medal ?: return@AnimatedVisibility
        val acColor = Theme.ac
        val acsColor = Theme.acs
        val okColor = Theme.ok
        val subColor = Theme.sub
        val cardColor = Theme.card

        Surface(
            modifier = Modifier
                .padding(top = 8.dp)
                .testTag("medal_unlock_top_toast"),
            shape = RoundedCornerShape(24.dp),
            color = Theme.card,
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Canvas(modifier = Modifier.size(28.dp)) {
                    drawMedalVectorIcon(
                        medalId = current.id,
                        unlocked = true,
                        acColor = acColor,
                        acsColor = acsColor,
                        okColor = okColor,
                        subColor = subColor,
                        cardColor = cardColor
                    )
                }
                Column {
                    Text(
                        text = "解锁新勋章",
                        color = Theme.ok,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = current.titleZh,
                        color = Theme.tx,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
