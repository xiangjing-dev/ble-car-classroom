package com.example.vip

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.theme.AppPalettes
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 检查系统是否开启了“移除动画 / 减弱动态效果”
 */
fun isSystemReduceMotionEnabled(context: Context): Boolean {
    return runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale == 0f
    }.getOrDefault(false)
}

/**
 * VIP 主题选项
 */
data class VipThemeOption(
    val id: String,
    val nameZh: String,
    val subtitleZh: String,
    val bgPreview: Color,
    val cardPreview: Color,
    val accentPreview: Color
) {
    companion object {
        val ALL: List<VipThemeOption> = AppPalettes.ALL.map { palette ->
            VipThemeOption(
                id = palette.id,
                nameZh = palette.nameZh,
                subtitleZh = palette.subtitleZh,
                bgPreview = palette.bg,
                cardPreview = palette.card,
                accentPreview = palette.ac
            )
        }
    }
}

/**
 * VIP 摇杆手柄形状选项
 */
data class VipJoystickShapeOption(
    val id: String,
    val nameZh: String,
    val descriptionZh: String
) {
    companion object {
        val ALL = listOf(
            VipJoystickShapeOption("circle", "圆形", "经典球形防滑手柄"),
            VipJoystickShapeOption("square", "方块", "硬朗圆角机甲块"),
            VipJoystickShapeOption("star", "十字星", "四芒星准星手柄"),
            VipJoystickShapeOption("arrow", "箭头", "指向车头竞技箭头"),
            VipJoystickShapeOption("horse", "马头剪影", "黑马奔腾剪影徽标")
        )

        fun fromId(id: String): VipJoystickShapeOption {
            return ALL.firstOrNull { it.id == id } ?: ALL.first()
        }
    }
}

/**
 * 摇杆光尾轨迹点（最多保留最近 20 个点，约 300ms 渐隐）
 */
data class JoystickTrailPoint(
    val normX: Float,
    val normY: Float,
    val timestampMs: Long
)

/**
 * 纯本地真车驾驶与实验统计（注意：绝不显示里程，且只统计连接真车的情况）
 */
data class VipLocalStats(
    val totalDrivingSeconds: Long = 0L,
    val longestContinuousSeconds: Long = 0L,
    val longestConnectedSeconds: Long = 0L,
    val connectionCount: Int = 0,
    val hornCount: Int = 0,
    val directionSwitchCount: Int = 0,
    val maxSwitchesIn60s: Int = 0,
    val debugHexSentCount: Int = 0,
    val protocolEngineerUnlocked: Boolean = false
)

/**
 * 驾驶报告方向键枚举（8 个方向 + 旋转）
 */
enum class ReportDirectionKey(val key: String, val labelZh: String, val angleDeg: Float?) {
    UP("UP", "前", -90f),
    UP_RIGHT("UP_RIGHT", "右前", -45f),
    RIGHT("RIGHT", "右", 0f),
    DOWN_RIGHT("DOWN_RIGHT", "右后", 45f),
    DOWN("DOWN", "后", 90f),
    DOWN_LEFT("DOWN_LEFT", "左后", 135f),
    LEFT("LEFT", "左", 180f),
    UP_LEFT("UP_LEFT", "左前", -135f),
    ROTATE("ROTATE", "旋转", null)
}

/**
 * 单次真车驾驶报告记录（纯本地根据连接真车时 App 发出的指令统计，最多保存最近 30 条）
 */
data class DrivingReportRecord(
    val id: String,
    val startTimeMs: Long,
    val totalDurationSec: Int,
    val drivingDurationSec: Int,
    val directionSwitchCount: Int,
    val longestContinuousDriveSec: Int,
    val dirDurationsSec: Map<String, Float>,
    val hornCount: Int,
    val lightToggleCount: Int,
    val protocolName: String,
    val isVirtualCar: Boolean = false,
    val unlockedMedalIds: List<String> = emptyList()
) {
    fun formattedDate(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return sdf.format(Date(startTimeMs))
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("startTimeMs", startTimeMs)
        put("totalDurationSec", totalDurationSec)
        put("drivingDurationSec", drivingDurationSec)
        put("directionSwitchCount", directionSwitchCount)
        put("longestContinuousDriveSec", longestContinuousDriveSec)
        val dirObj = JSONObject()
        for ((k, v) in dirDurationsSec) {
            dirObj.put(k, v.toDouble())
        }
        put("dirDurationsSec", dirObj)
        put("hornCount", hornCount)
        put("lightToggleCount", lightToggleCount)
        put("protocolName", protocolName)
        put("isVirtualCar", isVirtualCar)
        val medalsArr = JSONArray()
        unlockedMedalIds.forEach { medalsArr.put(it) }
        put("unlockedMedalIds", medalsArr)
    }

    companion object {
        const val MAX_SAVED_REPORTS = 30
        const val MIN_DRIVING_SECONDS_TO_RECORD = 20

        fun fromJson(obj: JSONObject): DrivingReportRecord {
            val dirMap = mutableMapOf<String, Float>()
            val dirObj = obj.optJSONObject("dirDurationsSec")
            if (dirObj != null) {
                val keys = dirObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    dirMap[k] = dirObj.optDouble(k, 0.0).toFloat()
                }
            }
            val medalsList = mutableListOf<String>()
            val arr = obj.optJSONArray("unlockedMedalIds")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val m = arr.optString(i, "")
                    if (m.isNotBlank() && m !in VipMedalEvaluator.REMOVED_MEDAL_IDS) {
                        medalsList.add(m)
                    }
                }
            }
            return DrivingReportRecord(
                id = obj.optString("id", java.util.UUID.randomUUID().toString()),
                startTimeMs = obj.optLong("startTimeMs", System.currentTimeMillis()),
                totalDurationSec = obj.optInt("totalDurationSec", 0).coerceAtLeast(0),
                drivingDurationSec = obj.optInt("drivingDurationSec", 0).coerceAtLeast(0),
                directionSwitchCount = obj.optInt("directionSwitchCount", 0).coerceAtLeast(0),
                longestContinuousDriveSec = obj.optInt("longestContinuousDriveSec", 0).coerceAtLeast(0),
                dirDurationsSec = dirMap,
                hornCount = obj.optInt("hornCount", 0).coerceAtLeast(0),
                lightToggleCount = obj.optInt("lightToggleCount", 0).coerceAtLeast(0),
                protocolName = obj.optString("protocolName", "默认协议"),
                isVirtualCar = obj.optBoolean("isVirtualCar", false),
                unlockedMedalIds = medalsList
            )
        }

        fun encodeList(list: List<DrivingReportRecord>): String {
            val arr = JSONArray()
            list.filterNot { it.isVirtualCar }.take(MAX_SAVED_REPORTS).forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeList(raw: String?): List<DrivingReportRecord> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                val out = ArrayList<DrivingReportRecord>(arr.length())
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val record = fromJson(item)
                    if (!record.isVirtualCar) {
                        out.add(record)
                    }
                }
                out.take(MAX_SAVED_REPORTS)
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

/**
 * 勋章墙 10 枚勋章状态模型
 */
data class VipMedalStatus(
    val id: String,
    val titleZh: String,
    val conditionZh: String,
    val progressFraction: Float, // 0f..1f
    val progressText: String,
    val unlocked: Boolean,
    val unlockedDate: String? = null
)

/**
 * 10 枚勋章评估器（仅统计真车与课堂实验）
 */
object VipMedalEvaluator {

    const val TOTAL_MEDAL_COUNT = 10

    val REMOVED_MEDAL_IDS = setOf(
        "challenge_slalom_3",
        "challenge_scurve_3",
        "challenge_flags_3",
        "challenge_all_3"
    )

    fun todayDateString(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date())
    }

    fun evaluateAll(
        stats: VipLocalStats,
        completedLabCount: Int,
        unlockDates: Map<String, String> = emptyMap()
    ): List<VipMedalStatus> {
        val continuousConnSec = maxOf(stats.longestConnectedSeconds, stats.longestContinuousSeconds)

        fun build(
            id: String,
            titleZh: String,
            conditionZh: String,
            current: Int,
            target: Int
        ): VipMedalStatus {
            val clamped = current.coerceIn(0, target)
            val isUnlocked = current >= target
            return VipMedalStatus(
                id = id,
                titleZh = titleZh,
                conditionZh = conditionZh,
                progressFraction = if (target > 0) (clamped.toFloat() / target.toFloat()).coerceIn(0f, 1f) else 1f,
                progressText = "$clamped / $target",
                unlocked = isUnlocked,
                unlockedDate = if (isUnlocked) (unlockDates[id] ?: todayDateString()) else null
            )
        }

        return listOf(
            // 1. 初出茅庐
            build(
                id = "first_connect",
                titleZh = "初出茅庐",
                conditionZh = "第一次连接真车",
                current = stats.connectionCount,
                target = 1
            ),
            // 2. 鸣笛达人
            build(
                id = "horn_50",
                titleZh = "鸣笛达人",
                conditionZh = "累计按喇叭 50 次",
                current = stats.hornCount,
                target = 50
            ),
            // 3. 老司机
            build(
                id = "drive_1h",
                titleZh = "老司机",
                conditionZh = "累计驾驶 1 小时",
                current = (stats.totalDrivingSeconds / 60L).toInt(),
                target = 60
            ),
            // 4. 稳如泰山
            build(
                id = "steady_5m",
                titleZh = "稳如泰山",
                conditionZh = "连续 5 分钟不断连",
                current = continuousConnSec.toInt(),
                target = 300
            ),
            // 5. 零掉线
            build(
                id = "steady_10m",
                titleZh = "零掉线",
                conditionZh = "连续 10 分钟不断连",
                current = continuousConnSec.toInt(),
                target = 600
            ),
            // 6. 手速王
            build(
                id = "speed_hand_30",
                titleZh = "手速王",
                conditionZh = "60 秒内切换方向 30 次",
                current = stats.maxSwitchesIn60s,
                target = 30
            ),
            // 7. 协议工程师
            build(
                id = "protocol_engineer",
                titleZh = "协议工程师",
                conditionZh = "协议向导里所有已配置的动作都被标为“对”",
                current = if (stats.protocolEngineerUnlocked) 1 else 0,
                target = 1
            ),
            // 8. 调试大师
            build(
                id = "debug_hex_100",
                titleZh = "调试大师",
                conditionZh = "在调试模式累计发送 100 条 HEX",
                current = stats.debugHexSentCount,
                target = 100
            ),
            // 9. 初次实验
            build(
                id = "lab_first",
                titleZh = "初次实验",
                conditionZh = "完成第 1 个课堂实验",
                current = completedLabCount,
                target = 1
            ),
            // 10. 实验达人
            build(
                id = "lab_all_7",
                titleZh = "实验达人",
                conditionZh = "完成全部 7 个课堂实验",
                current = completedLabCount,
                target = 7
            )
        )
    }

    fun titleById(medalId: String): String {
        return when (medalId) {
            "first_connect" -> "初出茅庐"
            "horn_50" -> "鸣笛达人"
            "drive_1h" -> "老司机"
            "steady_5m" -> "稳如泰山"
            "steady_10m" -> "零掉线"
            "speed_hand_30" -> "手速王"
            "protocol_engineer" -> "协议工程师"
            "debug_hex_100" -> "调试大师"
            "lab_first" -> "初次实验"
            "lab_all_7" -> "实验达人"
            else -> medalId
        }
    }
}

/**
 * 兼容旧版调用与时长格式化工具
 */
data class VipTitleStatus(
    val id: String,
    val titleZh: String,
    val conditionZh: String,
    val progressText: String,
    val isClassroomTitle: Boolean,
    val unlocked: Boolean
)

object VipTitleEvaluator {
    fun evaluateAll(
        stats: VipLocalStats,
        completedLabCount: Int,
        unlockDates: Map<String, String> = emptyMap()
    ): List<VipTitleStatus> {
        return VipMedalEvaluator.evaluateAll(
            stats = stats,
            completedLabCount = completedLabCount,
            unlockDates = unlockDates
        ).map { medal ->
            VipTitleStatus(
                id = medal.id,
                titleZh = medal.titleZh,
                conditionZh = medal.conditionZh,
                progressText = medal.progressText,
                isClassroomTitle = medal.id.startsWith("lab_"),
                unlocked = medal.unlocked
            )
        }
    }

    fun formatDurationZh(totalSeconds: Long): String {
        val sec = totalSeconds.coerceAtLeast(0L)
        val hours = sec / 3600
        val minutes = (sec % 3600) / 60
        val remSec = sec % 60
        return when {
            hours > 0 -> "${hours}小时 ${minutes}分 ${remSec}秒"
            minutes > 0 -> "${minutes}分 ${remSec}秒"
            else -> "${remSec}秒"
        }
    }
}

/**
 * 在摇杆页与 VIP 预览卡片中通用的自定义摇杆手柄绘制函数
 */
fun DrawScope.drawCustomJoystickKnob(
    shapeId: String,
    knobCenter: Offset,
    knobRadius: Float,
    mainColor: Color,
    innerColor: Color
) {
    when (shapeId) {
        "square" -> {
            val side = knobRadius * 1.72f
            val topLeft = Offset(knobCenter.x - side / 2f, knobCenter.y - side / 2f)
            drawRoundRect(
                color = mainColor,
                topLeft = topLeft,
                size = Size(side, side),
                cornerRadius = CornerRadius(knobRadius * 0.35f, knobRadius * 0.35f)
            )
            val innerSide = side * 0.42f
            drawRoundRect(
                color = innerColor,
                topLeft = Offset(knobCenter.x - innerSide / 2f, knobCenter.y - innerSide / 2f),
                size = Size(innerSide, innerSide),
                cornerRadius = CornerRadius(knobRadius * 0.15f, knobRadius * 0.15f)
            )
        }

        "star" -> {
            val outerR = knobRadius * 1.18f
            val innerR = knobRadius * 0.38f
            val path = Path().apply {
                moveTo(knobCenter.x, knobCenter.y - outerR)
                lineTo(knobCenter.x + innerR, knobCenter.y - innerR)
                lineTo(knobCenter.x + outerR, knobCenter.y)
                lineTo(knobCenter.x + innerR, knobCenter.y + innerR)
                lineTo(knobCenter.x, knobCenter.y + outerR)
                lineTo(knobCenter.x - innerR, knobCenter.y + innerR)
                lineTo(knobCenter.x - outerR, knobCenter.y)
                lineTo(knobCenter.x - innerR, knobCenter.y - innerR)
                close()
            }
            drawPath(path = path, color = mainColor)
            drawCircle(
                color = innerColor,
                radius = knobRadius * 0.25f,
                center = knobCenter
            )
        }

        "arrow" -> {
            val r = knobRadius * 1.15f
            val path = Path().apply {
                moveTo(knobCenter.x, knobCenter.y - r)
                lineTo(knobCenter.x + r * 0.85f, knobCenter.y + r * 0.65f)
                lineTo(knobCenter.x + r * 0.28f, knobCenter.y + r * 0.35f)
                lineTo(knobCenter.x + r * 0.28f, knobCenter.y + r * 0.92f)
                lineTo(knobCenter.x - r * 0.28f, knobCenter.y + r * 0.92f)
                lineTo(knobCenter.x - r * 0.28f, knobCenter.y + r * 0.35f)
                lineTo(knobCenter.x - r * 0.85f, knobCenter.y + r * 0.65f)
                close()
            }
            drawPath(path = path, color = mainColor)
            drawCircle(
                color = innerColor,
                radius = knobRadius * 0.22f,
                center = Offset(knobCenter.x, knobCenter.y + r * 0.05f)
            )
        }

        "horse" -> {
            drawCircle(
                color = mainColor,
                radius = knobRadius * 1.08f,
                center = knobCenter
            )
            drawCircle(
                color = innerColor,
                radius = knobRadius * 0.92f,
                center = knobCenter
            )
            drawHorseSilhouettePath(
                cx = knobCenter.x,
                cy = knobCenter.y,
                r = knobRadius * 0.72f,
                fillColor = mainColor,
                eyeColor = innerColor
            )
        }

        else -> {
            drawCircle(
                color = mainColor,
                radius = knobRadius,
                center = knobCenter
            )
            drawCircle(
                color = innerColor,
                radius = knobRadius * 0.38f,
                center = knobCenter
            )
            drawCircle(
                color = mainColor.copy(alpha = 0.4f),
                radius = knobRadius * 0.72f,
                center = knobCenter,
                style = Stroke(width = 1.5f)
            )
        }
    }
}

/**
 * 绘制简化马头剪影 Path（供摇杆马头手柄使用）
 */
fun DrawScope.drawHorseSilhouettePath(
    cx: Float,
    cy: Float,
    r: Float,
    fillColor: Color,
    eyeColor: Color
) {
    val horsePath = Path().apply {
        moveTo(cx - r * 0.45f, cy + r * 0.78f)
        lineTo(cx - r * 0.55f, cy + r * 0.18f)
        lineTo(cx - r * 0.78f, cy + r * 0.05f)
        lineTo(cx - r * 0.45f, cy - r * 0.22f)
        lineTo(cx - r * 0.68f, cy - r * 0.42f)
        lineTo(cx - r * 0.28f, cy - r * 0.58f)
        lineTo(cx - r * 0.12f, cy - r * 0.92f)
        lineTo(cx + r * 0.08f, cy - r * 0.66f)
        lineTo(cx + r * 0.65f, cy - r * 0.18f)
        lineTo(cx + r * 0.75f, cy + r * 0.08f)
        lineTo(cx + r * 0.48f, cy + r * 0.22f)
        lineTo(cx + r * 0.12f, cy + r * 0.05f)
        lineTo(cx + r * 0.32f, cy + r * 0.78f)
        close()
    }
    drawPath(path = horsePath, color = fillColor)
    drawCircle(
        color = eyeColor,
        radius = r * 0.12f,
        center = Offset(cx + r * 0.15f, cy - r * 0.35f)
    )
}

/**
 * 勋章墙 10 枚矢量徽章绘制器（完全用 Path 与几何图形绘制，使用 ac、acs、ok、sub 令牌色）
 */
fun DrawScope.drawMedalVectorIcon(
    medalId: String,
    unlocked: Boolean,
    acColor: Color,
    acsColor: Color,
    okColor: Color,
    subColor: Color,
    cardColor: Color
) {
    val r = size.minDimension / 2f
    val c = Offset(size.width / 2f, size.height / 2f)
    val mainTone = if (unlocked) acColor else subColor.copy(alpha = 0.4f)
    val badgeBg = if (unlocked) acsColor else subColor.copy(alpha = 0.14f)
    val accentOk = if (unlocked) okColor else subColor.copy(alpha = 0.4f)

    // 外层圆章底托
    drawCircle(
        color = badgeBg,
        radius = r * 0.92f,
        center = c
    )
    drawCircle(
        color = mainTone,
        radius = r * 0.86f,
        center = c,
        style = Stroke(width = (r * 0.09f).coerceAtLeast(2f))
    )

    val stroke = Stroke(
        width = (r * 0.11f).coerceAtLeast(2.2f),
        cap = StrokeCap.Round,
        join = StrokeJoin.Round
    )

    when (medalId) {
        "first_connect" -> {
            // 蓝牙闪电连接符号
            val p = Path().apply {
                moveTo(c.x - r * 0.22f, c.y - r * 0.22f)
                lineTo(c.x + r * 0.22f, c.y + r * 0.22f)
                lineTo(c.x, c.y + r * 0.44f)
                lineTo(c.x, c.y - r * 0.44f)
                lineTo(c.x + r * 0.22f, c.y - r * 0.22f)
                lineTo(c.x - r * 0.22f, c.y + r * 0.22f)
            }
            drawPath(path = p, color = mainTone, style = stroke)
        }

        "horn_50" -> {
            // 喇叭与声波
            val p = Path().apply {
                moveTo(c.x - r * 0.38f, c.y - r * 0.12f)
                lineTo(c.x - r * 0.16f, c.y - r * 0.12f)
                lineTo(c.x + r * 0.10f, c.y - r * 0.34f)
                lineTo(c.x + r * 0.10f, c.y + r * 0.34f)
                lineTo(c.x - r * 0.16f, c.y + r * 0.12f)
                lineTo(c.x - r * 0.38f, c.y + r * 0.12f)
                close()
            }
            drawPath(path = p, color = mainTone)
            drawArc(
                color = accentOk,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(c.x - r * 0.05f, c.y - r * 0.32f),
                size = Size(r * 0.48f, r * 0.64f),
                style = stroke
            )
        }

        "drive_1h" -> {
            // 方向盘图标
            drawCircle(color = mainTone, radius = r * 0.44f, center = c, style = stroke)
            drawCircle(color = mainTone, radius = r * 0.12f, center = c)
            drawLine(color = mainTone, start = Offset(c.x - r * 0.42f, c.y), end = Offset(c.x + r * 0.42f, c.y), strokeWidth = stroke.width)
            drawLine(color = mainTone, start = c, end = Offset(c.x, c.y + r * 0.42f), strokeWidth = stroke.width)
        }

        "steady_5m", "steady_10m" -> {
            // 盾牌 + 对勾
            val shield = Path().apply {
                moveTo(c.x, c.y - r * 0.46f)
                lineTo(c.x + r * 0.38f, c.y - r * 0.28f)
                lineTo(c.x + r * 0.32f, c.y + r * 0.14f)
                lineTo(c.x, c.y + r * 0.46f)
                lineTo(c.x - r * 0.32f, c.y + r * 0.14f)
                lineTo(c.x - r * 0.38f, c.y - r * 0.28f)
                close()
            }
            drawPath(path = shield, color = mainTone, style = stroke)
            val check = Path().apply {
                moveTo(c.x - r * 0.16f, c.y + r * 0.02f)
                lineTo(c.x - r * 0.03f, c.y + r * 0.16f)
                lineTo(c.x + r * 0.18f, c.y - r * 0.10f)
            }
            drawPath(path = check, color = accentOk, style = stroke)
        }

        "speed_hand_30" -> {
            // 闪电图标
            val bolt = Path().apply {
                moveTo(c.x + r * 0.08f, c.y - r * 0.46f)
                lineTo(c.x - r * 0.28f, c.y + r * 0.04f)
                lineTo(c.x + r * 0.02f, c.y + r * 0.04f)
                lineTo(c.x - r * 0.10f, c.y + r * 0.46f)
                lineTo(c.x + r * 0.28f, c.y - r * 0.06f)
                lineTo(c.x - r * 0.02f, c.y - r * 0.06f)
                close()
            }
            drawPath(path = bolt, color = mainTone)
        }

        "protocol_engineer" -> {
            // 代码尖括号 + 对勾
            val leftBracket = Path().apply {
                moveTo(c.x - r * 0.16f, c.y - r * 0.26f)
                lineTo(c.x - r * 0.40f, c.y)
                lineTo(c.x - r * 0.16f, c.y + r * 0.26f)
            }
            val rightBracket = Path().apply {
                moveTo(c.x + r * 0.16f, c.y - r * 0.26f)
                lineTo(c.x + r * 0.40f, c.y)
                lineTo(c.x + r * 0.16f, c.y + r * 0.26f)
            }
            drawPath(path = leftBracket, color = mainTone, style = stroke)
            drawPath(path = rightBracket, color = mainTone, style = stroke)
            drawCircle(color = accentOk, radius = r * 0.10f, center = c)
        }

        "debug_hex_100" -> {
            // 终端提示符 >_
            val prompt = Path().apply {
                moveTo(c.x - r * 0.34f, c.y - r * 0.22f)
                lineTo(c.x - r * 0.06f, c.y)
                lineTo(c.x - r * 0.34f, c.y + r * 0.22f)
            }
            drawPath(path = prompt, color = mainTone, style = stroke)
            drawLine(
                color = accentOk,
                start = Offset(c.x + r * 0.04f, c.y + r * 0.22f),
                end = Offset(c.x + r * 0.36f, c.y + r * 0.22f),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round
            )
        }

        else -> {
            // 实验烧瓶（lab_first, lab_all_7）
            val flask = Path().apply {
                moveTo(c.x - r * 0.12f, c.y - r * 0.38f)
                lineTo(c.x + r * 0.12f, c.y - r * 0.38f)
                moveTo(c.x - r * 0.08f, c.y - r * 0.38f)
                lineTo(c.x - r * 0.08f, c.y - r * 0.12f)
                lineTo(c.x - r * 0.34f, c.y + r * 0.34f)
                lineTo(c.x + r * 0.34f, c.y + r * 0.34f)
                lineTo(c.x + r * 0.08f, c.y - r * 0.12f)
                lineTo(c.x + r * 0.08f, c.y - r * 0.38f)
            }
            drawPath(path = flask, color = mainTone, style = stroke)
            if (medalId == "lab_all_7") {
                drawCircle(color = accentOk, radius = r * 0.11f, center = Offset(c.x, c.y + r * 0.16f))
            }
        }
    }
}
