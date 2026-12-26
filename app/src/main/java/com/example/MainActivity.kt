package com.example

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.debug.DebugScreen
import com.example.drive.DriveScreen
import com.example.lab.LabScreen
import com.example.ui.ModeSelectionScreen
import com.example.ui.SplashScreen
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.BleCarClassroomTheme
import com.example.ui.theme.applyAppThemePalette
import com.example.vip.MedalUnlockTopToast
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            enableEdgeToEdge()
        }
        setContent {
            val settings by mainViewModel.settingsState.collectAsStateWithLifecycle()
            val resolvedThemeId = if (settings.vipUnlocked) {
                settings.vipThemeId
            } else {
                AppPalettes.DEFAULT_THEME_ID
            }
            BleCarClassroomTheme(themeId = resolvedThemeId) {
                BleCarClassroomApp(viewModel = mainViewModel)
            }
        }
    }
}

@Composable
fun BleCarClassroomApp(viewModel: MainViewModel) {
    val showSplash by viewModel.showSplash.collectAsStateWithLifecycle()
    val currentMode by viewModel.currentMode.collectAsStateWithLifecycle()
    val currentDriveTab by viewModel.currentDriveTab.collectAsStateWithLifecycle()
    val driveSubScreen by viewModel.driveSubScreen.collectAsStateWithLifecycle()
    val bleState by viewModel.bleState.collectAsStateWithLifecycle()
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val newlyUnlockedMedalToast by viewModel.newlyUnlockedMedalToast.collectAsStateWithLifecycle()
    val lowVoltageBannerText by viewModel.lowVoltageBannerText.collectAsStateWithLifecycle()
    val lowVoltageVibrateEvent by viewModel.lowVoltageVibrateEvent.collectAsStateWithLifecycle()

    val effectiveThemeId = if (settings.vipUnlocked) {
        settings.vipThemeId
    } else {
        AppPalettes.DEFAULT_THEME_ID
    }
    applyAppThemePalette(effectiveThemeId)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // 低电压触发时：若开启了“触觉反馈”，震动一次（约 200ms）
    LaunchedEffect(lowVoltageVibrateEvent) {
        if (lowVoltageVibrateEvent > 0L && settings.hapticFeedbackEnabled) {
            runCatching {
                val vibrator = context.getSystemService(android.os.Vibrator::class.java)
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        vibrator.vibrate(
                            android.os.VibrationEffect.createOneShot(
                                200L,
                                android.os.VibrationEffect.DEFAULT_AMPLITUDE
                            )
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(200L)
                    }
                }
            }
        }
    }

    // App 进入后台时立刻停掉驾驶心跳并发停止指令（手柄帧发 3 帧空档帧；动作协议发 3 次 stop）
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.stopDrivingAndSendSafetyStop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // 进入摇杆页时自动切换为横屏，其他页面恢复自由旋转
    val shouldForceLandscape = !showSplash &&
        currentMode == AppMode.DRIVE &&
        driveSubScreen is DriveSubScreen.MainTabs &&
        currentDriveTab == DriveTab.JOYSTICK

    LaunchedEffect(shouldForceLandscape) {
        runCatching {
            val activity = context as? Activity ?: return@LaunchedEffect
            val targetOrientation = if (shouldForceLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            if (activity.requestedOrientation != targetOrientation) {
                activity.requestedOrientation = targetOrientation
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showSplash) {
            SplashScreen(
                onFinished = { viewModel.onSplashFinished() }
            )
        } else {
            when (currentMode) {
                AppMode.MODE_SELECT -> {
                    ModeSelectionScreen(
                        bleState = bleState,
                        settings = settings,
                        onSelectMode = { mode -> viewModel.selectMode(mode) },
                        onToggleEnterLastMode = { enabled ->
                            viewModel.viewModelScope.launch {
                                viewModel.repository.setEnterLastModeOnStartup(enabled)
                            }
                        }
                    )
                }

                AppMode.DRIVE -> {
                    DriveScreen(viewModel = viewModel)
                }

                AppMode.DEBUG -> {
                    DebugScreen(viewModel = viewModel)
                }

                AppMode.LAB -> {
                    LabScreen(viewModel = viewModel)
                }
            }
        }

        if (!showSplash) {
            LowVoltageTopBanner(
                message = lowVoltageBannerText,
                onDismiss = { viewModel.dismissLowVoltageBanner() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .let { mod ->
                        if (shouldForceLandscape) mod else mod.windowInsetsPadding(WindowInsets.statusBars)
                    }
            )

            MedalUnlockTopToast(
                medal = newlyUnlockedMedalToast,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
            )
        }
    }
}

/**
 * 屏幕顶部滑出的低电压提醒横幅（仅在 App 内显示，不遮挡或拦截急停按钮与摇杆，8 秒后自动收起）
 */
@Composable
private fun LowVoltageTopBanner(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = androidx.compose.animation.slideInVertically(initialOffsetY = { -it }) +
            androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.slideOutVertically(targetOffsetY = { -it }) +
            androidx.compose.animation.fadeOut(),
        modifier = modifier
    ) {
        androidx.compose.material3.Surface(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .widthIn(max = 460.dp)
                .testTag("low_voltage_top_banner"),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            color = com.example.ui.theme.Theme.card,
            border = androidx.compose.foundation.BorderStroke(1.dp, com.example.ui.theme.Theme.dg)
        ) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .background(com.example.ui.theme.Theme.dg.copy(alpha = 0.12f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
            ) {
                androidx.compose.material3.Text(
                    text = message.orEmpty(),
                    color = com.example.ui.theme.Theme.dg,
                    fontSize = 13.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 10.dp)
                )
                com.example.ui.components.AppTextActionButton(
                    text = "知道了",
                    isDanger = true,
                    onClick = onDismiss,
                    modifier = Modifier.testTag("btn_dismiss_low_voltage_banner")
                )
            }
        }
    }
}


