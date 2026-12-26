package com.example.drive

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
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
import com.example.DriveSubScreen
import com.example.DriveTab
import com.example.MainViewModel
import com.example.protocol.ActionProtocolProfile
import com.example.protocol.ProtocolEditScreen
import com.example.protocol.ProtocolManagementScreen
import com.example.protocol.ProtocolWizardScreen
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppTextActionButton
import com.example.ui.icons.AppIcons
import com.example.ui.theme.Theme
import com.example.vip.VipScreen
import kotlinx.coroutines.launch

/**
 * 驾驶模式主容器：
 * - 在摇杆页（DriveTab.JOYSTICK）时隐藏底部导航栏与顶部状态栏内边距，进入横屏沉浸驾驶
 * - 底部导航栏：card 背景，顶边 1dp ln 细线，4 项平分宽度，图标 22dp + 12sp 文字；选中用 ac，未选中用 sub，不加胶囊底、不加顶线指示条
 */
@Composable
fun DriveScreen(
    viewModel: MainViewModel
) {
    val bleState by viewModel.bleState.collectAsStateWithLifecycle()
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val activeProtocol by viewModel.activeProtocol.collectAsStateWithLifecycle()
    val currentTab by viewModel.currentDriveTab.collectAsStateWithLifecycle()
    val subScreen by viewModel.driveSubScreen.collectAsStateWithLifecycle()
    val joystickSession by viewModel.joystickSession.collectAsStateWithLifecycle()
    val virtualCarState by viewModel.virtualCarState.collectAsStateWithLifecycle()
    val hapticTick by viewModel.hapticTickEvent.collectAsStateWithLifecycle()
    val hasConfirmedWheelLift by viewModel.hasConfirmedWheelLiftThisSession.collectAsStateWithLifecycle()
    val toastBanner by viewModel.uiToastBanner.collectAsStateWithLifecycle()
    val isLowVoltageTriggered by viewModel.isLowVoltageTriggered.collectAsStateWithLifecycle()

    val isImmersiveJoystick = subScreen is DriveSubScreen.MainTabs && currentTab == DriveTab.JOYSTICK

    BackHandler(enabled = subScreen is DriveSubScreen.MainTabs) {
        if (currentTab == DriveTab.JOYSTICK) {
            viewModel.exitJoystickTab()
        } else {
            viewModel.returnToModeSelection()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Theme.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .let { mod ->
                    if (isImmersiveJoystick) mod else mod.windowInsetsPadding(WindowInsets.statusBars)
                }
        ) {
            if (!toastBanner.isNullOrBlank()) {
                AppSectionCard(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("global_toast_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = toastBanner.orEmpty(),
                            color = Theme.tx,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        )
                        AppTextActionButton(
                            text = "关闭",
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
                when (val sub = subScreen) {
                    is DriveSubScreen.VirtualCarConsole -> {
                        VirtualCarScreen(
                            carState = virtualCarState,
                            activeProtocol = activeProtocol,
                            onBack = { viewModel.closeProtocolSubScreen() },
                            onResetPosition = {
                                viewModel.bleManager.virtualCarSimulator.resetPosition()
                            },
                            onObstacleDistanceChange = { mm ->
                                viewModel.bleManager.virtualCarSimulator.setObstacleDistanceMm(mm)
                            },
                            onBatteryMvChange = { mv ->
                                viewModel.bleManager.onVirtualCarBatteryMvChanged(mv)
                            },
                            onAdjustSpeedLimitL = { delta ->
                                viewModel.bleManager.virtualCarSimulator.adjustCarSpeedLimitL(delta)
                            },
                            onSimulatedF1PressChanged = { pressed ->
                                viewModel.bleManager.virtualCarSimulator.setSimulatedF1Pressed(pressed)
                            },
                            onClearActionSelfTest = {
                                viewModel.bleManager.virtualCarSimulator.clearActionSelfTestStats()
                            },
                            onJumpToJoystick = {
                                viewModel.selectDriveTab(DriveTab.JOYSTICK)
                            }
                        )
                    }

                    is DriveSubScreen.ProtocolList -> {
                        ProtocolManagementScreen(
                            activeProtocol = activeProtocol,
                            customProfiles = settings.customProfiles,
                            connectedDeviceMac = bleState.connectedDeviceMac,
                            onBack = { viewModel.closeProtocolSubScreen() },
                            onUseProtocol = { id -> viewModel.useProtocolProfile(id) },
                            onNewProtocol = {
                                val blank = ActionProtocolProfile(
                                    name = "学生协议 ${settings.customProfiles.size + 1}"
                                )
                                viewModel.openProtocolEdit(blank, isNew = true)
                            },
                            onEditProtocol = { p -> viewModel.openProtocolEdit(p, isNew = false) },
                            onDuplicateProtocol = { p -> viewModel.duplicateProtocolProfile(p) },
                            onDeleteProtocol = { id -> viewModel.deleteProtocolProfile(id) },
                            onStartWizard = { p, isNew -> viewModel.openProtocolWizard(p, isNew) },
                            onSaveImportedProfile = { p, selectNow ->
                                viewModel.saveProtocolProfile(p, selectImmediately = selectNow)
                                viewModel.showToastBanner("已导入并保存协议「${p.name}」")
                            },
                            onShowMessage = { msg -> viewModel.showToastBanner(msg) }
                        )
                    }

                    is DriveSubScreen.ProtocolEdit -> {
                        ProtocolEditScreen(
                            initialProfile = sub.profile,
                            hasConfirmedWheelLift = hasConfirmedWheelLift,
                            onConfirmWheelLift = { viewModel.confirmWheelLiftForSession() },
                            onTrialSendAction = { profile, key ->
                                viewModel.trialSendAction(profile, key)
                            },
                            onSave = { updated ->
                                viewModel.saveProtocolProfile(updated, selectImmediately = true) {
                                    viewModel.showToastBanner("已保存协议「${updated.name}」")
                                    viewModel.openProtocolManagement()
                                }
                            },
                            onCancel = { viewModel.openProtocolManagement() },
                            onShowMessage = { msg -> viewModel.showToastBanner(msg) }
                        )
                    }

                    is DriveSubScreen.ProtocolWizard -> {
                        ProtocolWizardScreen(
                            initialProfile = sub.initialProfile,
                            onTrialSendAction = { profile, key ->
                                viewModel.confirmWheelLiftForSession()
                                viewModel.trialSendAction(profile, key)
                            },
                            onTrialSendLineFollow = { profile ->
                                viewModel.confirmWheelLiftForSession()
                                viewModel.trialSendWizardLineFollow(profile)
                            },
                            onAllActionsPassed = {
                                viewModel.unlockProtocolEngineerMedal()
                            },
                            onSaveCompleted = { completed ->
                                viewModel.saveProtocolProfile(completed, selectImmediately = true) {
                                    viewModel.showToastBanner("向导完成，已启用「${completed.name}」")
                                    viewModel.closeProtocolSubScreen()
                                }
                            },
                            onCancel = { viewModel.openProtocolManagement() },
                            onShowMessage = { msg -> viewModel.showToastBanner(msg) }
                        )
                    }

                    is DriveSubScreen.MainTabs -> {
                        when (currentTab) {
                            DriveTab.BLE -> {
                                BleTabScreen(
                                    bleState = bleState,
                                    settings = settings,
                                    activeProtocol = activeProtocol,
                                    isLowVoltageTriggered = isLowVoltageTriggered,
                                    hasHornInProtocol = viewModel.currentProtocolHasHorn(),
                                    hasHornForDevice = { mac -> viewModel.protocolHasHornForMac(mac) },
                                    onRefreshPermissions = {
                                        viewModel.bleManager.refreshPermissionAndAdapterState()
                                    },
                                    onStartScan = { viewModel.bleManager.startScan() },
                                    onStopScan = { viewModel.bleManager.stopScan() },
                                    onConnectDevice = { mac -> viewModel.connectToDevice(mac) },
                                    onFindCar = { mac -> viewModel.findCarByHorn(mac) },
                                    onDisconnect = { viewModel.disconnectBle() },
                                    onToggleAutoReconnect = { enabled ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setAutoReconnect(enabled)
                                        }
                                    },
                                    onToggleHideUnnamed = { hide ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setHideUnnamedDevices(hide)
                                        }
                                    },
                                    onToggleOnlyStrongestFive = { onlyTop5 ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setOnlyStrongestFiveDevices(onlyTop5)
                                        }
                                    },
                                    onSetNickname = { mac, nick ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setDeviceNickname(mac, nick)
                                        }
                                    },
                                    onSelectWriteCharacteristic = { info ->
                                        viewModel.confirmWriteCharacteristic(info)
                                    },
                                    onTestCharacteristicWithHorn = { info ->
                                        viewModel.testCharacteristicWithHorn(info)
                                    },
                                    onOpenProtocolManagement = { viewModel.openProtocolManagement() },
                                    onOpenVirtualCarConsole = { viewModel.openVirtualCarConsole() },
                                    onEnterDriving = { viewModel.selectDriveTab(DriveTab.JOYSTICK) },
                                    onBackToModeSelection = { viewModel.returnToModeSelection() },
                                    onClearBleBanner = { viewModel.bleManager.clearBannerMessage() }
                                )
                            }

                            DriveTab.JOYSTICK -> {
                                JoystickTabScreen(
                                    bleState = bleState,
                                    settings = settings,
                                    activeProtocol = activeProtocol,
                                    sessionState = joystickSession,
                                    virtualCarState = virtualCarState,
                                    hapticTickEvent = hapticTick,
                                    isLowVoltageTriggered = isLowVoltageTriggered,
                                    onStartSession = { viewModel.startJoystickSession() },
                                    onStopSession = { viewModel.stopDrivingAndSendSafetyStop() },
                                    onJoystickVectorChanged = { x, y ->
                                        viewModel.onJoystickVectorChanged(x, y)
                                    },
                                    onRotateButtonChanged = { isCcw, pressed ->
                                        viewModel.onRotateButtonChanged(isCcw, pressed)
                                    },
                                    onHornButtonChanged = { pressed ->
                                        viewModel.onHornButtonChanged(pressed)
                                    },
                                    onLightButtonClicked = { viewModel.onLightButtonClicked() },
                                    onEmergencyStopClicked = { viewModel.onEmergencyStopClicked() },
                                    onActionSpeedStepButton = { isUp ->
                                        viewModel.onActionSpeedStepButton(isUp)
                                    },
                                    onActionSpeedSliderChanged = { step ->
                                        viewModel.onActionSpeedSliderChanged(step)
                                    },
                                    onSelectSubMode = { lineFollow ->
                                        viewModel.onSelectJoystickSubMode(lineFollow)
                                    },
                                    onConfirmFirstLineFollowDialog = {
                                        viewModel.confirmLineFollowFirstStartDialog()
                                    },
                                    onStartLineFollowingClicked = {
                                        viewModel.onStartLineFollowingClicked()
                                    },
                                    onStopLineFollowingClicked = {
                                        viewModel.stopLineFollowingAndReturnToManual(
                                            keepLineFollowSubMode = true,
                                            isEmergencyStop = false
                                        )
                                    },
                                    onBackFromJoystick = { viewModel.exitJoystickTab() },
                                    onShowMessage = { msg -> viewModel.showToastBanner(msg) }
                                )
                            }

                            DriveTab.SETTINGS -> {
                                SettingsTabScreen(
                                    settings = settings,
                                    activeProtocol = activeProtocol,
                                    onOpenProtocolManagement = { viewModel.openProtocolManagement() },
                                    onSetDeadzonePercent = { pct ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setAppDeadzonePercent(pct)
                                        }
                                    },
                                    onSetSpeedCurve = { curve ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setSpeedCurve(curve)
                                        }
                                    },
                                    onSetCarSpeedLimitL = { limitL ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setCarSpeedLimitL(limitL)
                                        }
                                    },
                                    onSetMinStartDuty = { duty ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setMinStartDuty(duty)
                                        }
                                    },
                                    onSetSendFrequencyHz = { hz ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setSendFrequencyHz(hz)
                                        }
                                    },
                                    onSetHapticFeedback = { enabled ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setHapticFeedbackEnabled(enabled)
                                        }
                                    },
                                    onSetTeachingDissectExpanded = { expanded ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setTeachingDissectDefaultExpanded(expanded)
                                        }
                                    },
                                    onSetJoystickOnLeft = { onLeft ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setJoystickOnLeft(onLeft)
                                        }
                                    },
                                    onSetHorizontalBehavior = { b ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setHorizontalBehavior(b)
                                        }
                                    },
                                    onSetControlStyle = { style ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setControlStyle(style)
                                        }
                                    },
                                    onSetPhoneHornEnabled = { enabled ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setPhoneHornSoundEnabled(enabled)
                                        }
                                    },
                                    onSetPhoneHornTone = { tone ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setPhoneHornTone(tone)
                                        }
                                    },
                                    onSetLowVoltageAlert = { enabled, v ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setLowVoltageAlert(enabled, v)
                                        }
                                    },
                                    onSetAutoReconnect = { enabled ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setAutoReconnect(enabled)
                                        }
                                    },
                                    onReselectCharacteristic = {
                                        viewModel.triggerReselectCharacteristicFromSettings()
                                    },
                                    onSwitchMode = { viewModel.returnToModeSelection() }
                                )
                            }

                            DriveTab.VIP -> {
                                VipScreen(
                                    settings = settings,
                                    onUnlockVip = {
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setVipUnlocked(true)
                                            viewModel.showToastBanner("VIP 彩蛋已解锁！")
                                        }
                                    },
                                    onSelectTheme = { themeId ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setVipThemeId(themeId)
                                        }
                                    },
                                    onSelectJoystickShape = { shapeId ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setVipJoystickShape(shapeId)
                                        }
                                    },
                                    onSetJoystickLightTrail = { enabled ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setVipJoystickLightTrail(enabled)
                                        }
                                    },
                                    onSetLightBreathingGlow = { enabled ->
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.setVipLightBreathingGlow(enabled)
                                        }
                                    },
                                    onJumpToLabMode = {
                                        viewModel.selectMode(AppMode.LAB)
                                    },
                                    onShowMessage = { msg -> viewModel.showToastBanner(msg) }
                                )
                            }
                        }
                    }
                }
            }

            // 底部导航栏（在摇杆页隐藏）
            if (subScreen is DriveSubScreen.MainTabs && currentTab != DriveTab.JOYSTICK) {
                CustomCompactBottomNavBar(
                    currentTab = currentTab,
                    onSelectTab = { tab -> viewModel.selectDriveTab(tab) }
                )
            }
        }
    }
}

/**
 * 第 4 节底部导航：
 * `card` 背景，顶边 1dp `ln` 细线，4 项平分宽度，图标 22dp + 12sp 文字；选中用 `ac`，未选中用 `sub`，不加胶囊底、不加顶线指示条。
 */
@Composable
private fun CustomCompactBottomNavBar(
    currentTab: DriveTab,
    onSelectTab: (DriveTab) -> Unit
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
            DriveTab.entries.forEach { tab ->
                val selected = tab == currentTab
                val icon: ImageVector = when (tab) {
                    DriveTab.BLE -> AppIcons.Bluetooth
                    DriveTab.JOYSTICK -> AppIcons.Joystick
                    DriveTab.SETTINGS -> Icons.Default.Settings
                    DriveTab.VIP -> AppIcons.VipCrown
                }
                val itemColor = if (selected) Theme.ac else Theme.sub

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("bottom_nav_tab_${tab.name.lowercase()}")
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
