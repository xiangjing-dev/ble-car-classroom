package com.example.vip

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.JoystickSessionState
import com.example.ble.BleManagerState
import com.example.ble.VirtualCarState
import com.example.data.AppSettingsState
import com.example.ui.components.AppDivider
import com.example.ui.components.AppPrimaryButton
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppSectionHeader
import com.example.ui.components.AppSwitch
import com.example.ui.icons.AppIcons
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class VipSubPage {
    HOME,
    THEME,
    JOYSTICK,
    DRIVING_REPORT,
    MEDAL_WALL
}

/**
 * 第 1 节：VIP 页重新整理
 * - 未解锁时：只显示一张卡（锁图标、口令输入框、「解锁」按钮），不展示任何未解锁的预览或列表
 * - 已解锁时：标题「VIP」，下方按「外观」与「玩法」两组展示，每组一张卡，一行一项，右侧显示当前值 + `›`，点击进入二级页面
 */
@Composable
fun VipScreen(
    settings: AppSettingsState,
    onUnlockVip: () -> Unit,
    onSelectTheme: (String) -> Unit,
    onSelectJoystickShape: (String) -> Unit,
    onSetJoystickLightTrail: (Boolean) -> Unit = {},
    onSetLightBreathingGlow: (Boolean) -> Unit = {},
    onJumpToLabMode: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    var localUnlocked by remember { mutableStateOf(false) }
    val isUnlocked = settings.vipUnlocked || localUnlocked

    if (!isUnlocked) {
        VipLockScreen(
            onUnlockSuccess = {
                localUnlocked = true
                onUnlockVip()
            }
        )
        return
    }

    var currentSubPage by remember { mutableStateOf(VipSubPage.HOME) }

    BackHandler(enabled = currentSubPage != VipSubPage.HOME) {
        currentSubPage = VipSubPage.HOME
    }

    when (currentSubPage) {
        VipSubPage.HOME -> {
            VipHomeMenuContent(
                settings = settings,
                onNavigate = { page -> currentSubPage = page }
            )
        }

        VipSubPage.THEME -> {
            VipThemeSubPage(
                selectedThemeId = settings.vipThemeId,
                onSelectTheme = onSelectTheme,
                onBack = { currentSubPage = VipSubPage.HOME }
            )
        }

        VipSubPage.JOYSTICK -> {
            VipJoystickSubPage(
                selectedShapeId = settings.vipJoystickShape,
                lightTrailEnabled = settings.vipJoystickLightTrail,
                breathingGlowEnabled = settings.vipLightBreathingGlow,
                onSelectShape = onSelectJoystickShape,
                onToggleLightTrail = onSetJoystickLightTrail,
                onToggleBreathingGlow = onSetLightBreathingGlow,
                onBack = { currentSubPage = VipSubPage.HOME }
            )
        }

        VipSubPage.DRIVING_REPORT -> {
            VipDrivingReportScreen(
                settings = settings,
                onBack = { currentSubPage = VipSubPage.HOME },
                onShowMessage = onShowMessage
            )
        }

        VipSubPage.MEDAL_WALL -> {
            VipMedalWallScreen(
                settings = settings,
                onBack = { currentSubPage = VipSubPage.HOME },
                onJumpToLabMode = onJumpToLabMode
            )
        }
    }
}

@Composable
private fun VipHomeMenuContent(
    settings: AppSettingsState,
    onNavigate: (VipSubPage) -> Unit
) {
    val currentThemeName = remember(settings.vipThemeId) {
        AppPalettes.fromId(settings.vipThemeId).nameZh
    }
    val currentShapeName = remember(settings.vipJoystickShape, settings.vipJoystickLightTrail, settings.vipLightBreathingGlow) {
        val base = VipJoystickShapeOption.fromId(settings.vipJoystickShape).nameZh
        val fxCount = (if (settings.vipJoystickLightTrail) 1 else 0) + (if (settings.vipLightBreathingGlow) 1 else 0)
        if (fxCount > 0) "$base · ${fxCount}项特效" else base
    }
    val unlockedMedalCount = remember(
        settings.vipStats,
        settings.completedLabIds,
        settings.vipMedalUnlockDates
    ) {
        VipMedalEvaluator.evaluateAll(
            stats = settings.vipStats,
            completedLabCount = settings.completedLabIds.size,
            unlockDates = settings.vipMedalUnlockDates
        ).count { it.unlocked }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .padding(horizontal = 16.dp)
            .testTag("vip_unlocked_screen"),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp)
    ) {
        item {
            Text(
                text = "VIP",
                color = Theme.tx,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // 第 1 组：外观（只剩“主题”和“摇杆手柄”）
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSectionHeader(title = "外观")
                AppSectionCard {
                    VipEntryRow(
                        title = "主题",
                        valueText = currentThemeName,
                        testTag = "vip_menu_theme",
                        onClick = { onNavigate(VipSubPage.THEME) }
                    )
                    AppDivider()
                    VipEntryRow(
                        title = "摇杆手柄",
                        valueText = currentShapeName,
                        testTag = "vip_menu_joystick",
                        onClick = { onNavigate(VipSubPage.JOYSTICK) }
                    )
                }
            }
        }

        // 第 2 组：玩法（只剩“驾驶报告”和“勋章墙”）
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSectionHeader(title = "玩法")
                AppSectionCard {
                    VipEntryRow(
                        title = "驾驶报告",
                        valueText = if (settings.vipDrivingReports.isNotEmpty()) {
                            "${settings.vipDrivingReports.size} 份记录"
                        } else {
                            VipTitleEvaluator.formatDurationZh(settings.vipStats.totalDrivingSeconds)
                        },
                        testTag = "vip_menu_reports",
                        onClick = { onNavigate(VipSubPage.DRIVING_REPORT) }
                    )
                    AppDivider()
                    VipEntryRow(
                        title = "勋章墙",
                        valueText = "已获得 $unlockedMedalCount / ${VipMedalEvaluator.TOTAL_MEDAL_COUNT}",
                        testTag = "vip_menu_medals",
                        onClick = { onNavigate(VipSubPage.MEDAL_WALL) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VipEntryRow(
    title: String,
    valueText: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .testTag(testTag)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = Theme.tx,
            fontSize = 15.sp
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = valueText,
                color = Theme.sub,
                fontSize = 13.sp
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

/**
 * 二级页面 1：主题（默认晨雾蓝 + 5 套 VIP 主题）
 */
@Composable
private fun VipThemeSubPage(
    selectedThemeId: String,
    onSelectTheme: (String) -> Unit,
    onBack: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("vip_theme_subpage"),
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
                    modifier = Modifier.testTag("btn_vip_theme_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Text(
                    text = "主题",
                    color = Theme.tx,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    AppSectionCard {
                        VipThemeOption.ALL.forEachIndexed { index, theme ->
                            if (index > 0) AppDivider()
                            val selected = selectedThemeId == theme.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .testTag("vip_theme_option_${theme.id}")
                                    .clickable { onSelectTheme(theme.id) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(theme.bgPreview)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(theme.cardPreview)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(theme.accentPreview)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = theme.nameZh,
                                            color = Theme.tx,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 15.sp
                                        )
                                        Text(
                                            text = theme.subtitleZh,
                                            color = Theme.sub,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                                if (selected) {
                                    Text(
                                        text = "当前使用",
                                        color = Theme.ac,
                                        fontSize = 13.sp,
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

/**
 * 二级页面 2：摇杆手柄（5 种形状 + 光尾开关 + 灯的呼吸光开关，带动态小预览）
 */
@Composable
private fun VipJoystickSubPage(
    selectedShapeId: String,
    lightTrailEnabled: Boolean,
    breathingGlowEnabled: Boolean,
    onSelectShape: (String) -> Unit,
    onToggleLightTrail: (Boolean) -> Unit,
    onToggleBreathingGlow: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val reduceMotion = remember { isSystemReduceMotionEnabled(context) }

    val infiniteTransition = rememberInfiniteTransition(label = "vip_joystick_fx_preview")
    val orbitAngleDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitAngle"
    )
    val breathingAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathingAlpha"
    )

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("vip_joystick_subpage"),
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
                    modifier = Modifier.testTag("btn_vip_joystick_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Text(
                    text = "摇杆手柄",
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
                // 1. 手柄形状（5 种）
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppSectionHeader(title = "手柄形状")
                        AppSectionCard {
                            VipJoystickShapeOption.ALL.forEachIndexed { index, shapeOpt ->
                                if (index > 0) AppDivider()
                                val selected = selectedShapeId == shapeOpt.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .testTag("vip_shape_option_${shapeOpt.id}")
                                        .clickable { onSelectShape(shapeOpt.id) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        val accent = Theme.ac
                                        val onAc = Theme.onAc
                                        val ln = Theme.ln
                                        Canvas(modifier = Modifier.size(36.dp)) {
                                            val c = Offset(size.width / 2f, size.height / 2f)
                                            drawCircle(
                                                color = ln,
                                                radius = size.minDimension * 0.46f,
                                                center = c,
                                                style = Stroke(width = 1.dp.toPx())
                                            )
                                            drawCustomJoystickKnob(
                                                shapeId = shapeOpt.id,
                                                knobCenter = c,
                                                knobRadius = size.minDimension * 0.32f,
                                                mainColor = accent,
                                                innerColor = onAc
                                            )
                                        }
                                        Text(
                                            text = shapeOpt.nameZh,
                                            color = Theme.tx,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 15.sp
                                        )
                                    }
                                    if (selected) {
                                        Text(
                                            text = "当前使用",
                                            color = Theme.ac,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. 特效开关（带动态小预览）
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppSectionHeader(title = "手柄与灯光特效")
                        AppSectionCard {
                            // 光尾开关
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 64.dp)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    val acColor = Theme.ac
                                    val onAcColor = Theme.onAc
                                    val lnColor = Theme.ln
                                    Canvas(modifier = Modifier.size(40.dp)) {
                                        val c = Offset(size.width / 2f, size.height / 2f)
                                        val r = size.minDimension * 0.32f
                                        drawCircle(color = lnColor, radius = size.minDimension * 0.46f, center = c, style = Stroke(width = 1.dp.toPx()))
                                        val deg = if (reduceMotion) 45f else orbitAngleDeg
                                        for (step in 5 downTo 1) {
                                            val trailDeg = deg - step * 18f
                                            val rad = Math.toRadians(trailDeg.toDouble())
                                            val pt = Offset(c.x + cos(rad).toFloat() * r, c.y + sin(rad).toFloat() * r)
                                            val ratio = (6 - step) / 6f
                                            drawCircle(
                                                color = acColor.copy(alpha = ratio * 0.42f),
                                                radius = size.minDimension * 0.14f * ratio,
                                                center = pt
                                            )
                                        }
                                        val headRad = Math.toRadians(deg.toDouble())
                                        val headPt = Offset(c.x + cos(headRad).toFloat() * r, c.y + sin(headRad).toFloat() * r)
                                        drawCircle(color = acColor, radius = size.minDimension * 0.16f, center = headPt)
                                        drawCircle(color = onAcColor, radius = size.minDimension * 0.06f, center = headPt)
                                    }
                                    Column {
                                        Text(text = "光尾", color = Theme.tx, fontSize = 15.sp)
                                        Text(
                                            text = "拖动摇杆时留下约 300ms 渐隐光迹",
                                            color = Theme.sub,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                                AppSwitch(
                                    checked = lightTrailEnabled,
                                    onCheckedChange = onToggleLightTrail,
                                    modifier = Modifier.testTag("switch_vip_light_trail")
                                )
                            }

                            AppDivider()

                            // 灯的呼吸光开关
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 64.dp)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    val acColor = Theme.ac
                                    val onAcColor = Theme.onAc
                                    val glowAlpha = if (reduceMotion) 0.35f else breathingAlpha
                                    Canvas(modifier = Modifier.size(40.dp)) {
                                        val c = Offset(size.width / 2f, size.height / 2f)
                                        drawCircle(
                                            color = acColor.copy(alpha = glowAlpha),
                                            radius = size.minDimension * 0.48f,
                                            center = c
                                        )
                                        drawCircle(
                                            color = acColor,
                                            radius = size.minDimension * 0.30f,
                                            center = c
                                        )
                                        drawCircle(
                                            color = onAcColor,
                                            radius = size.minDimension * 0.12f,
                                            center = c
                                        )
                                    }
                                    Column {
                                        Text(text = "灯的呼吸光", color = Theme.tx, fontSize = 15.sp)
                                        Text(
                                            text = "车灯开启时按钮外圈呈现 1.5s 周期呼吸光晕",
                                            color = Theme.sub,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                                AppSwitch(
                                    checked = breathingGlowEnabled,
                                    onCheckedChange = onToggleBreathingGlow,
                                    modifier = Modifier.testTag("switch_vip_breathing_glow")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 未解锁时：只显示一张卡（锁图标、口令输入框、「解锁」按钮），不展示任何未解锁的预览或列表
 */
@Composable
private fun VipLockScreen(
    onUnlockSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var passwordInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val shakeOffset = remember { Animatable(0f) }

    fun attemptUnlock() {
        val cleaned = passwordInput.trim()
        if (com.example.BuildConfig.CLASSROOM_VIP_CODE.isNotEmpty() &&
            cleaned.equals(com.example.BuildConfig.CLASSROOM_VIP_CODE, ignoreCase = true)) {
            errorMessage = null
            onUnlockSuccess()
        } else {
            errorMessage = "口令错误，请重试"
            scope.launch {
                val offsets = listOf(-18f, 18f, -14f, 14f, -8f, 8f, 0f)
                for (target in offsets) {
                    shakeOffset.animateTo(target, animationSpec = tween(durationMillis = 45))
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.bg)
            .padding(16.dp)
            .testTag("vip_lock_screen"),
        contentAlignment = Alignment.Center
    ) {
        AppSectionCard(
            modifier = Modifier.offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    modifier = Modifier.size(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Theme.acs
                ) {
                    Icon(
                        imageVector = AppIcons.LockClosed,
                        contentDescription = "VIP 锁定",
                        tint = Theme.ac,
                        modifier = Modifier.padding(14.dp)
                    )
                }

                Text(
                    text = "VIP",
                    color = Theme.tx,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = {
                        passwordInput = it
                        if (errorMessage != null) errorMessage = null
                    },
                    label = { Text("输入口令") },
                    singleLine = true,
                    isError = errorMessage != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_vip_password")
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = Theme.dg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("vip_password_error_text")
                    )
                }

                AppPrimaryButton(
                    text = "解锁",
                    onClick = { attemptUnlock() },
                    modifier = Modifier.testTag("btn_vip_unlock")
                )
            }
        }
    }
}
