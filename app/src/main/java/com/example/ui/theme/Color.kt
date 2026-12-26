package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// 开屏动画专用深色（保持不变）
val SplashBackground = Color(0xFF0C0D0F)
val SplashLogoTint = Color(0xFFD6D3CC)

// 虚拟小车“模拟”标签专用橙色（保持不变）
val SimulatedBadgeOrange = Color(0xFFE67E22)
val SimulatedBadgeTextOnOrange = Color(0xFFFFFFFF)

// 电池电压二档警告黄（唯一允许的固定警告黄 #D99A00，亮色和深色主题下清晰可读）
val BatteryWarningYellow = Color(0xFFD99A00)

// 纯代码矢量图标默认底色（实际渲染时由 Icon 的 tint 覆盖）
val VectorPathDefaultColor = Color(0xFFFFFFFF)
val SwitchThumbWhite = Color(0xFFFFFFFF)
val EmergencyStopWhite = Color(0xFFFFFFFF)
val TransparentColor = Color(0x00000000)

data class AppThemeColors(
    val id: String,
    val nameZh: String,
    val subtitleZh: String,
    val isLight: Boolean,
    val bg: Color,
    val card: Color,
    val tx: Color,
    val sub: Color,
    val ac: Color,
    val onAc: Color,
    val acs: Color,
    val ln: Color,
    val ok: Color,
    val dg: Color
)

object AppPalettes {
    const val DEFAULT_THEME_ID = "morning_blue"

    val MorningBlue = AppThemeColors(
        id = "morning_blue",
        nameZh = "默认（晨雾蓝）",
        subtitleZh = "亮色护眼 · 教室强光与投影清晰可读",
        isLight = true,
        bg = Color(0xFFEEF3F8),
        card = Color(0xFFFFFFFF),
        tx = Color(0xFF16212E),
        sub = Color(0xFF5B6B7C),
        ac = Color(0xFF1F5FBF),
        onAc = Color(0xFFFFFFFF),
        acs = Color(0xFFDCE8FA),
        ln = Color(0xFFE3EAF1),
        ok = Color(0xFF1F8F5F),
        dg = Color(0xFFC93A2B)
    )

    val WarmSandGreen = AppThemeColors(
        id = "warm_sand_green",
        nameZh = "暖砂绿（亮）",
        subtitleZh = "温润纸感暖底 + 森林松绿",
        isLight = true,
        bg = Color(0xFFF5F0E6),
        card = Color(0xFFFFFCF6),
        tx = Color(0xFF2B2620),
        sub = Color(0xFF6B6256),
        ac = Color(0xFF1F6F54),
        onAc = Color(0xFFFFFFFF),
        acs = Color(0xFFDDEBE3),
        ln = Color(0xFFE0D7C6),
        ok = Color(0xFF2F8F4E),
        dg = Color(0xFFBE3A27)
    )

    val HeimaDark = AppThemeColors(
        id = "heima",
        nameZh = "黑马（深）",
        subtitleZh = "曜石黑底 + 钛银亮色",
        isLight = false,
        bg = Color(0xFF0E0F11),
        card = Color(0xFF17191C),
        tx = Color(0xFFE6E3DC),
        sub = Color(0xFF9A9EA5),
        ac = Color(0xFFC9CED6),
        onAc = Color(0xFF0E0F11),
        acs = Color(0xFF2A2D32),
        ln = Color(0xFF2A2D33),
        ok = Color(0xFF4CAF7A),
        dg = Color(0xFFE5533D)
    )

    val NeonNight = AppThemeColors(
        id = "neon",
        nameZh = "霓虹夜（深）",
        subtitleZh = "深邃夜紫 + 霓虹电光紫",
        isLight = false,
        bg = Color(0xFF0B0A14),
        card = Color(0xFF16142A),
        tx = Color(0xFFEDEBFF),
        sub = Color(0xFFA29FC8),
        ac = Color(0xFF9B7BFF),
        onAc = Color(0xFF0B0A14),
        acs = Color(0xFF2A2550),
        ln = Color(0xFF2B2850),
        ok = Color(0xFF3DDC97),
        dg = Color(0xFFFF5C7A)
    )

    val AuroraDark = AppThemeColors(
        id = "aurora",
        nameZh = "极光（深）",
        subtitleZh = "极夜墨青 + 极光青绿",
        isLight = false,
        bg = Color(0xFF0A1514),
        card = Color(0xFF11221F),
        tx = Color(0xFFE4F5F1),
        sub = Color(0xFF8FB3AC),
        ac = Color(0xFF4FE0C0),
        onAc = Color(0xFF06201B),
        acs = Color(0xFF17372F),
        ln = Color(0xFF1E3A35),
        ok = Color(0xFF7BE070),
        dg = Color(0xFFFF6B5B)
    )

    val RetroAmber = AppThemeColors(
        id = "amber",
        nameZh = "复古琥珀（深）",
        subtitleZh = "暖炭棕底 + 复古琥珀金",
        isLight = false,
        bg = Color(0xFF17110A),
        card = Color(0xFF231A10),
        tx = Color(0xFFF3E6D0),
        sub = Color(0xFFB5A184),
        ac = Color(0xFFF0A53A),
        onAc = Color(0xFF1A1208),
        acs = Color(0xFF3A2A14),
        ln = Color(0xFF3A2D1C),
        ok = Color(0xFF8BC34A),
        dg = Color(0xFFE5533D)
    )

    val ALL = listOf(
        MorningBlue,
        WarmSandGreen,
        HeimaDark,
        NeonNight,
        AuroraDark,
        RetroAmber
    )

    fun fromId(themeId: String): AppThemeColors {
        return ALL.firstOrNull { it.id == themeId } ?: MorningBlue
    }
}

val LocalAppColors = staticCompositionLocalOf { AppPalettes.MorningBlue }

private var activePaletteState by mutableStateOf(AppPalettes.MorningBlue)

/**
 * 全局 10 令牌主题对象（支持 `Theme.bg`、`Theme.card`、`Theme.tx`、`Theme.sub`、
 * `Theme.ac`、`Theme.onAc`、`Theme.acs`、`Theme.ln`、`Theme.ok`、`Theme.dg`）
 */
object Theme {
    val colors: AppThemeColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAppColors.current

    val isLight: Boolean
        get() = activePaletteState.isLight

    val bg: Color
        get() = activePaletteState.bg

    val card: Color
        get() = activePaletteState.card

    val tx: Color
        get() = activePaletteState.tx

    val sub: Color
        get() = activePaletteState.sub

    val ac: Color
        get() = activePaletteState.ac

    val onAc: Color
        get() = activePaletteState.onAc

    val acs: Color
        get() = activePaletteState.acs

    val ln: Color
        get() = activePaletteState.ln

    val ok: Color
        get() = activePaletteState.ok

    val dg: Color
        get() = activePaletteState.dg
}

// 兼容别名：全部动态映射到 10 个主题令牌，确保全工程零硬编码颜色
val AppBackground: Color
    get() = activePaletteState.bg

val CardBackground: Color
    get() = activePaletteState.card

val CardElevated: Color
    get() = activePaletteState.acs

val CardBorder: Color
    get() = activePaletteState.ln

val TextPrimary: Color
    get() = activePaletteState.tx

val TextSecondary: Color
    get() = activePaletteState.sub

val TextMuted: Color
    get() = activePaletteState.sub

val AccentSilver: Color
    get() = activePaletteState.ac

val OnAccentColor: Color
    get() = activePaletteState.onAc

val WarnRed: Color
    get() = activePaletteState.dg

val WarnAmber: Color
    get() = activePaletteState.dg

val SuccessGreen: Color
    get() = activePaletteState.ok

fun applyAppThemePalette(themeId: String): AppThemeColors {
    val resolved = AppPalettes.fromId(themeId)
    activePaletteState = resolved
    return resolved
}
